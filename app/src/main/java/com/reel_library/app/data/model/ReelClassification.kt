package com.reel_library.app.data.model

import com.reel_library.app.engine.Transcripts
import kotlinx.serialization.json.Json

enum class ReelCategory {
    UNSUPPORTED_LINK,
    API_NOT_SET,
    FAILED,
    PROCESSING,
    READY,
    CONTENT,
    AUDIO_UNAVAILABLE
}

/**
 * Shared classifier determining a reel's status category consistently across
 * feed badges, the Reel Detail screen, and the sidebar drawer filters.
 */
object ReelClassifier {

    private val json = Json { ignoreUnknownKeys = true }

    private val apiErrorMarkers = listOf(
        "api key",
        "api is not",
        "api not configured",
        "key is missing",
        "missing api",
        "key not configured",
        "no api key",
        "api key missing"
    )

    private val hashtagRegex = Regex("""#\S+""")
    private val mentionRegex = Regex("""@\S+""")
    private val nonWordCharsRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val whitespaceRegex = Regex("""\s+""")

    fun isUnsupportedLink(
        status: IngestionStatus,
        canonicalUrl: String?,
        errorMessage: String?
    ): Boolean {
        if (status == IngestionStatus.NOT_SUPPORTED && canonicalUrl != null && !canonicalUrl.contains("instagram.com")) {
            return true
        }
        if (errorMessage != null && errorMessage.contains("unsupported link", ignoreCase = true)) {
            return true
        }
        return false
    }

    fun isApiNotConfigured(
        status: IngestionStatus,
        errorMessage: String?,
        isApiKeyConfigured: Boolean? = null
    ): Boolean {
        if (status != IngestionStatus.FAILED && status != IngestionStatus.QUEUED) {
            return false
        }
        val lower = errorMessage?.lowercase()
        if (lower != null && apiErrorMarkers.any { lower.contains(it) }) {
            return true
        }
        return status == IngestionStatus.FAILED && isApiKeyConfigured == false
    }

    fun decodeStringList(rawJson: String?): List<String> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<String>>(rawJson).filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Returns true when a post caption contains actual prose/information beyond hashtags,
     * @mentions, emojis, or ultra-short filler phrases like "Wait for it".
     */
    fun hasMeaningfulCaption(caption: String?): Boolean {
        if (caption.isNullOrBlank()) return false
        val stripped = caption
            .replace(hashtagRegex, " ")
            .replace(mentionRegex, " ")
            .replace(nonWordCharsRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
        if (stripped.isBlank()) return false

        val words = stripped.split(" ").filter { it.length >= 2 }
        val alphaNumCount = stripped.count { it.isLetterOrDigit() }
        return words.size >= 4 && alphaNumCount >= 15
    }

    fun classify(
        reel: ReelEntity,
        isApiKeyConfigured: Boolean? = null
    ): ReelCategory {
        if (isUnsupportedLink(reel.status, reel.canonicalUrl, reel.errorMessage)) {
            return ReelCategory.UNSUPPORTED_LINK
        }
        if (isApiNotConfigured(reel.status, reel.errorMessage, isApiKeyConfigured)) {
            return ReelCategory.API_NOT_SET
        }
        if (reel.status == IngestionStatus.FAILED) {
            return ReelCategory.FAILED
        }
        if (reel.status in listOf(
                IngestionStatus.QUEUED,
                IngestionStatus.EXTRACTING,
                IngestionStatus.TRANSCRIBING,
                IngestionStatus.SUMMARIZING
            )
        ) {
            return ReelCategory.PROCESSING
        }

        // Terminal states (COMPLETED or Instagram NOT_SUPPORTED)
        val hasSpoken = Transcripts.hasSpokenTranscript(reel.transcript)

        return when (reel.isContentOverride) {
            true -> ReelCategory.CONTENT
            false -> if (hasSpoken) ReelCategory.READY else ReelCategory.AUDIO_UNAVAILABLE
            null -> {
                if (hasSpoken) {
                    ReelCategory.READY
                } else if (isAutomaticallyContentOnly(reel)) {
                    ReelCategory.CONTENT
                } else {
                    ReelCategory.AUDIO_UNAVAILABLE
                }
            }
        }
    }

    private fun isAutomaticallyContentOnly(reel: ReelEntity): Boolean {
        if (reel.engineUsed.equals("Metadata Only", ignoreCase = true)) {
            return true
        }
        if (!hasMeaningfulCaption(reel.caption)) {
            return true
        }
        val takeaways = decodeStringList(reel.takeawaysJson)
        val summaryMissing = reel.oneLineSummary.isNullOrBlank() ||
            reel.oneLineSummary.startsWith("No caption or extractable audio", ignoreCase = true)
        return takeaways.isEmpty() && summaryMissing
    }

    fun ensureContentTag(tags: List<String>): List<String> {
        return if (tags.any { it.removePrefix("#").equals("content", ignoreCase = true) }) {
            tags
        } else {
            tags + "Content"
        }
    }

    fun withoutContentTag(tags: List<String>): List<String> {
        return tags.filterNot { it.removePrefix("#").equals("content", ignoreCase = true) }
    }

    fun syncContentTag(tags: List<String>, isContent: Boolean): List<String> {
        return if (isContent) ensureContentTag(tags) else withoutContentTag(tags)
    }
}

/**
 * Match strategy when multiple tags are selected during AI or standard search.
 */
enum class TagMatchMode(val label: String) {
    ANY("ANY"),
    ALL("ALL")
}

/**
 * Unified multi-field search matcher across tags and all reel text content.
 * Supports multi-word queries where each term can match either a tag or content text,
 * plus multi-tag filtering with ANY (OR) or ALL (AND) semantics.
 */
object ReelSearchMatcher {

    private val whitespaceRegex = Regex("""\s+""")

    fun matchesTags(
        reel: ReelEntity,
        selectedTags: Set<String>,
        mode: TagMatchMode = TagMatchMode.ANY
    ): Boolean {
        val cleanedSelected = selectedTags
            .map { it.trim().removePrefix("#").lowercase() }
            .filter { it.isNotBlank() }
        if (cleanedSelected.isEmpty()) return true

        val reelTags = ReelClassifier.decodeStringList(reel.tagsJson)
            .map { it.trim().removePrefix("#").lowercase() }
            .filter { it.isNotBlank() }
        if (reelTags.isEmpty()) return false

        fun matchesOneTag(target: String): Boolean = reelTags.any { it == target || it.contains(target) }

        return when (mode) {
            TagMatchMode.ANY -> cleanedSelected.any { matchesOneTag(it) }
            TagMatchMode.ALL -> cleanedSelected.all { matchesOneTag(it) }
        }
    }

    fun matches(reel: ReelEntity, query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true

        val terms = trimmed.split(whitespaceRegex).filter { it.isNotBlank() }
        if (terms.isEmpty()) return true

        val tags = ReelClassifier.decodeStringList(reel.tagsJson)
        val takeaways = ReelClassifier.decodeStringList(reel.takeawaysJson)

        return terms.all { rawTerm ->
            val term = rawTerm.trim()
            val cleanTerm = term.removePrefix("#").removePrefix("@").ifBlank { term }

            fun String?.matchesField(): Boolean {
                if (this.isNullOrBlank()) return false
                return contains(term, ignoreCase = true) || contains(cleanTerm, ignoreCase = true)
            }

            val tagMatch = if (tags.isNotEmpty()) {
                tags.any { tag ->
                    val normalizedTag = tag.removePrefix("#")
                    tag.matchesField() || normalizedTag.matchesField()
                }
            } else {
                reel.tagsJson.matchesField()
            }

            val takeawayMatch = if (takeaways.isNotEmpty()) {
                takeaways.any { it.matchesField() }
            } else {
                reel.takeawaysJson.matchesField()
            }

            tagMatch ||
                reel.title.matchesField() ||
                reel.oneLineSummary.matchesField() ||
                takeawayMatch ||
                reel.caption.matchesField() ||
                reel.transcript.matchesField() ||
                reel.userNotes.matchesField() ||
                reel.creatorHandle.matchesField() ||
                reel.canonicalUrl.matchesField()
        }
    }
}

/**
 * Automatic retention policy that purges reels showing "no content available" / unsupported
 * after 7 days while strictly preserving any reel with a thumbnail, caption, transcript,
 * takeaways/details, or user notes.
 */
object ReelCleanupPolicy {
    const val AUTO_DELETE_AGE_DAYS = 7L
    const val AUTO_DELETE_AGE_MILLIS = AUTO_DELETE_AGE_DAYS * 24L * 60L * 60L * 1000L

    fun shouldAutoDeleteAfterSevenDays(
        reel: ReelEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (nowMillis - reel.createdAt < AUTO_DELETE_AGE_MILLIS) {
            return false
        }
        if (reel.isContentOverride == false) {
            return false
        }

        val hasThumbnail = !reel.thumbnailUrl.isNullOrBlank()
        val hasCaption = !reel.caption.isNullOrBlank()
        val hasSpoken = Transcripts.hasSpokenTranscript(reel.transcript)
        val hasTakeaways = ReelClassifier.decodeStringList(reel.takeawaysJson).isNotEmpty()
        val hasUserNotes = !reel.userNotes.isNullOrBlank()

        if (hasThumbnail || hasCaption || hasSpoken || hasTakeaways || hasUserNotes) {
            return false
        }

        val category = ReelClassifier.classify(reel)
        return category == ReelCategory.CONTENT ||
            category == ReelCategory.UNSUPPORTED_LINK ||
            reel.status == IngestionStatus.NOT_SUPPORTED ||
            reel.engineUsed.equals("Metadata Only", ignoreCase = true) ||
            reel.oneLineSummary?.startsWith("No caption or extractable audio", ignoreCase = true) == true
    }
}
