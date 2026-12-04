package com.reel_library.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelClassificationTest {

    private fun baseReel(
        id: Long = 1L,
        status: IngestionStatus = IngestionStatus.COMPLETED,
        title: String? = "Sample Reel",
        caption: String? = null,
        transcript: String? = null,
        oneLineSummary: String? = null,
        takeawaysJson: String = "[]",
        tagsJson: String = "[]",
        userNotes: String? = null,
        creatorHandle: String? = "@creator",
        engineUsed: String? = null,
        errorMessage: String? = null,
        canonicalUrl: String = "https://www.instagram.com/reel/ABC123/",
        isContentOverride: Boolean? = null
    ) = ReelEntity(
        id = id,
        canonicalUrl = canonicalUrl,
        shortcode = "ABC123",
        creatorHandle = creatorHandle,
        caption = caption,
        transcript = transcript,
        title = title,
        oneLineSummary = oneLineSummary,
        takeawaysJson = takeawaysJson,
        tagsJson = tagsJson,
        engineUsed = engineUsed,
        status = status,
        errorMessage = errorMessage,
        userNotes = userNotes,
        isContentOverride = isContentOverride
    )

    @Test
    fun search_matchesTagAlone_caseInsensitiveAndHashPrefix() {
        val reel = baseReel(
            title = "Morning Routine",
            caption = "Daily habits for productivity",
            tagsJson = """["girl","lifestyle","aesthetic"]"""
        )

        assertTrue(ReelSearchMatcher.matches(reel, "girl"))
        assertTrue(ReelSearchMatcher.matches(reel, "Girl"))
        assertTrue(ReelSearchMatcher.matches(reel, "#girl"))
    }

    @Test
    fun search_matchesTagAndContentTextSimultaneously() {
        val reel = baseReel(
            title = "Workout Tips",
            oneLineSummary = "A 15 minute morning stretch routine for beginners.",
            takeawaysJson = """["Warm up shoulders for 2 minutes","Hydrate after stretching"]""",
            caption = "Simple home routine #fitness",
            transcript = "Start with deep breathing and mobility work",
            userNotes = "Try before breakfast",
            tagsJson = """["girl","fitness"]"""
        )

        assertTrue(ReelSearchMatcher.matches(reel, "girl stretch"))
        assertTrue(ReelSearchMatcher.matches(reel, "girl shoulders"))
        assertTrue(ReelSearchMatcher.matches(reel, "girl mobility"))
        assertTrue(ReelSearchMatcher.matches(reel, "girl breakfast"))
        assertTrue(ReelSearchMatcher.matches(reel, "#girl home"))
        assertFalse(ReelSearchMatcher.matches(reel, "girl cooking"))
    }

    @Test
    fun search_blankQueryMatchesAll() {
        val reel = baseReel()
        assertTrue(ReelSearchMatcher.matches(reel, ""))
        assertTrue(ReelSearchMatcher.matches(reel, "   "))
    }

    @Test
    fun classify_readyWhenSpokenTranscriptExists() {
        val reel = baseReel(
            transcript = "Here are three keyboard shortcuts that save hours every week.",
            caption = "Save this for later!"
        )
        assertEquals(ReelCategory.READY, ReelClassifier.classify(reel))
    }

    @Test
    fun classify_audioUnavailableWhenNoAudioButUsefulCaptionSummary() {
        val reel = baseReel(
            transcript = null,
            caption = "5 AI coding tools you can use today: Cursor, Claude Code, and Windsurf for faster shipping.",
            oneLineSummary = "Lists top AI coding assistants for developer productivity.",
            takeawaysJson = """["Use Cursor for inline code edits","Try Windsurf for multi-file workflows"]"""
        )
        assertEquals(ReelCategory.AUDIO_UNAVAILABLE, ReelClassifier.classify(reel))
    }

    @Test
    fun classify_contentWhenNoAudioAndNoCaptionOrMetadataOnly() {
        val metadataOnly = baseReel(
            transcript = null,
            caption = null,
            oneLineSummary = "No caption or extractable audio was found to generate an AI summary.",
            takeawaysJson = "[]",
            engineUsed = "Metadata Only"
        )
        assertEquals(ReelCategory.CONTENT, ReelClassifier.classify(metadataOnly))

        val emojiHashtagOnly = baseReel(
            transcript = null,
            caption = "Wait for it 😍🔥 #girl #reels #fyp #viral",
            oneLineSummary = "Visual clip",
            takeawaysJson = """["Watch until the end"]"""
        )
        assertEquals(ReelCategory.CONTENT, ReelClassifier.classify(emojiHashtagOnly))
    }

    @Test
    fun classify_manualOverrideControlsContentStatus() {
        val readyReelMarkedAsContent = baseReel(
            transcript = "Detailed spoken explanation of Kotlin coroutines.",
            isContentOverride = true
        )
        assertEquals(ReelCategory.CONTENT, ReelClassifier.classify(readyReelMarkedAsContent))

        val metadataOnlyUnmarkedFromContent = baseReel(
            transcript = null,
            caption = null,
            engineUsed = "Metadata Only",
            isContentOverride = false
        )
        assertEquals(ReelCategory.AUDIO_UNAVAILABLE, ReelClassifier.classify(metadataOnlyUnmarkedFromContent))
    }

    @Test
    fun classify_nonTerminalAndErrorStatesTakePrecedence() {
        val processing = baseReel(status = IngestionStatus.TRANSCRIBING, isContentOverride = true)
        assertEquals(ReelCategory.PROCESSING, ReelClassifier.classify(processing))

        val apiNotSet = baseReel(status = IngestionStatus.FAILED, errorMessage = "Groq API key is not configured.")
        assertEquals(ReelCategory.API_NOT_SET, ReelClassifier.classify(apiNotSet))

        val failed = baseReel(status = IngestionStatus.FAILED, errorMessage = "Network timeout")
        assertEquals(ReelCategory.FAILED, ReelClassifier.classify(failed, isApiKeyConfigured = true))

        val unsupported = baseReel(
            status = IngestionStatus.NOT_SUPPORTED,
            canonicalUrl = "https://youtube.com/watch?v=123"
        )
        assertEquals(ReelCategory.UNSUPPORTED_LINK, ReelClassifier.classify(unsupported))
    }

    @Test
    fun cleanupPolicy_deletesNoContentAndUnsupportedReelsAfterSevenDays() {
        val now = 1_700_000_000_000L
        val eightDaysAgo = now - (8L * 24L * 60L * 60L * 1000L)
        val sixDaysAgo = now - (6L * 24L * 60L * 60L * 1000L)

        val oldNoContent = baseReel(
            id = 10L,
            status = IngestionStatus.COMPLETED,
            oneLineSummary = "No caption or extractable audio was found to generate an AI summary.",
            engineUsed = "Metadata Only"
        ).copy(createdAt = eightDaysAgo)
        assertTrue(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(oldNoContent, now))

        val oldUnsupported = baseReel(
            id = 11L,
            status = IngestionStatus.NOT_SUPPORTED,
            canonicalUrl = "https://youtube.com/watch?v=123"
        ).copy(createdAt = eightDaysAgo)
        assertTrue(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(oldUnsupported, now))

        val recentNoContent = oldNoContent.copy(createdAt = sixDaysAgo)
        assertFalse(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(recentNoContent, now))
    }

    @Test
    fun cleanupPolicy_preservesReelsWithThumbnailCaptionDetailsOrNotes() {
        val now = 1_700_000_000_000L
        val thirtyDaysAgo = now - (30L * 24L * 60L * 60L * 1000L)

        val withThumbnail = baseReel(
            status = IngestionStatus.COMPLETED,
            engineUsed = "Metadata Only"
        ).copy(thumbnailUrl = "https://cdn.instagram.com/thumb.jpg", createdAt = thirtyDaysAgo)
        assertFalse(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(withThumbnail, now))

        val withCaption = baseReel(
            status = IngestionStatus.COMPLETED,
            caption = "Visual clip #girl"
        ).copy(createdAt = thirtyDaysAgo)
        assertFalse(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(withCaption, now))

        val withTakeaways = baseReel(
            status = IngestionStatus.COMPLETED,
            takeawaysJson = """["Useful point"]"""
        ).copy(createdAt = thirtyDaysAgo)
        assertFalse(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(withTakeaways, now))

        val withNotes = baseReel(
            status = IngestionStatus.NOT_SUPPORTED,
            userNotes = "Keep this link"
        ).copy(createdAt = thirtyDaysAgo)
        assertFalse(ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(withNotes, now))
    }

    @Test
    fun contentTagSync_addsAndRemovesContentTagCleanly() {
        assertEquals(listOf("girl", "Content"), ReelClassifier.ensureContentTag(listOf("girl")))
        assertEquals(listOf("girl", "content"), ReelClassifier.ensureContentTag(listOf("girl", "content")))
        assertEquals(listOf("girl"), ReelClassifier.withoutContentTag(listOf("girl", "Content")))
        assertEquals(listOf("girl", "Content"), ReelClassifier.syncContentTag(listOf("girl"), isContent = true))
        assertEquals(listOf("girl"), ReelClassifier.syncContentTag(listOf("girl", "Content"), isContent = false))
    }
}
