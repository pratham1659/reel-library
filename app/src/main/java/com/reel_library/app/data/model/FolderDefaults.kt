package com.reel_library.app.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Curated starter folders and deterministic auto-routing engine.
 * Keeps tags general and recognizable instead of letting free-form hashtags explode.
 */
object FolderDefaults {

    const val INBOX_NAME = "Inbox"
    const val CONTENT_NAME = "Content & Entertainment"

    data class FolderSeed(
        val name: String,
        val iconKey: String,
        val colorHex: String,
        val tags: List<String>,
        val isContentFolder: Boolean = false,
        val isDefault: Boolean = false,
        val sortOrder: Int
    )

    val STARTER_FOLDERS: List<FolderSeed> = listOf(
        FolderSeed(
            name = "AI & Tech",
            iconKey = "auto_awesome",
            colorHex = "#8B5CF6",
            tags = listOf("AI", "Tech", "Tools", "Automation", "Apps", "Tips"),
            sortOrder = 1
        ),
        FolderSeed(
            name = "Coding & Dev",
            iconKey = "code",
            colorHex = "#3B82F6",
            tags = listOf("Coding", "Programming", "WebDev", "Mobile", "Data", "Tutorial"),
            sortOrder = 2
        ),
        FolderSeed(
            name = "Career & Finance",
            iconKey = "trending_up",
            colorHex = "#10B981",
            tags = listOf("Career", "Finance", "Investing", "Money", "Jobs", "Interview"),
            sortOrder = 3
        ),
        FolderSeed(
            name = "Business & Marketing",
            iconKey = "business_center",
            colorHex = "#F59E0B",
            tags = listOf("Business", "Marketing", "Startup", "Sales", "Branding", "Growth"),
            sortOrder = 4
        ),
        FolderSeed(
            name = "Design & Creative",
            iconKey = "palette",
            colorHex = "#EC4899",
            tags = listOf("Design", "UIUX", "VideoEditing", "Photography", "Art", "Animation"),
            sortOrder = 5
        ),
        FolderSeed(
            name = "Productivity & Learning",
            iconKey = "lightbulb",
            colorHex = "#06B6D4",
            tags = listOf("Productivity", "Learning", "Books", "Study", "Habits", "Mindset"),
            sortOrder = 6
        ),
        FolderSeed(
            name = "Health & Fitness",
            iconKey = "fitness_center",
            colorHex = "#22C55E",
            tags = listOf("Fitness", "Workout", "Health", "Nutrition", "Wellness", "Sleep"),
            sortOrder = 7
        ),
        FolderSeed(
            name = "Food & Travel",
            iconKey = "restaurant",
            colorHex = "#F97316",
            tags = listOf("Food", "Recipe", "Cooking", "Travel", "Places", "Lifestyle"),
            sortOrder = 8
        ),
        FolderSeed(
            name = CONTENT_NAME,
            iconKey = "movie",
            colorHex = "#14B8A6",
            tags = listOf("Content", "Entertainment", "Inspiration", "Visual", "Music", "Meme"),
            isContentFolder = true,
            isDefault = true,
            sortOrder = 9
        ),
        FolderSeed(
            name = INBOX_NAME,
            iconKey = "inbox",
            colorHex = "#64748B",
            tags = listOf("General", "Saved"),
            isDefault = true,
            sortOrder = 10
        )
    )

    val AVAILABLE_ICON_KEYS: List<String> = listOf(
        "auto_awesome", "code", "trending_up", "business_center",
        "palette", "lightbulb", "fitness_center", "restaurant",
        "movie", "inbox", "folder", "bookmark", "star", "school"
    )

    val AVAILABLE_COLORS: List<String> = listOf(
        "#8B5CF6", "#3B82F6", "#10B981", "#F59E0B", "#EC4899",
        "#06B6D4", "#22C55E", "#F97316", "#14B8A6", "#64748B", "#EF4444"
    )

    fun starterEntities(nowMillis: Long = System.currentTimeMillis()): List<FolderEntity> {
        return STARTER_FOLDERS.map { seed ->
            FolderEntity(
                name = seed.name,
                iconKey = seed.iconKey,
                colorHex = seed.colorHex,
                tagsJson = Json.encodeToString(seed.tags),
                isContentFolder = seed.isContentFolder,
                isDefault = seed.isDefault,
                sortOrder = seed.sortOrder,
                createdAt = nowMillis
            )
        }
    }

    fun canonicalTagsAcross(folders: List<FolderEntity>): List<String> {
        val result = linkedSetOf<String>()
        folders.forEach { folder ->
            ReelClassifier.decodeStringList(folder.tagsJson).forEach { tag ->
                val clean = tag.trim().removePrefix("#")
                if (clean.isNotBlank()) result.add(clean)
            }
        }
        return result.toList()
    }

    /**
     * Curated synonyms/keywords paired to starter folder names so local auto-routing
     * works reliably with zero API cost for both existing reels and fallback ingestion.
     */
    val KEYWORD_HINTS: Map<String, List<String>> = mapOf(
        "AI & Tech" to listOf(
            "ai", "artificial intelligence", "llm", "gpt", "chatgpt", "openai", "claude",
            "gemini", "groq", "whisper", "midjourney", "automation", "agent", "agents",
            "prompt", "prompts", "machine learning", "neural", "copilot", "perplexity",
            "n8n", "zapier", "tech", "gadget", "gadgets", "iphone", "macbook", "app", "apps",
            "software", "saas", "tool", "tools", "browser", "extension"
        ),
        "Coding & Dev" to listOf(
            "code", "coding", "programming", "programmer", "developer", "dev", "software engineer",
            "python", "javascript", "typescript", "react", "nextjs", "node", "kotlin", "java",
            "android", "ios", "swift", "flutter", "dart", "rust", "golang", "sql", "database",
            "postgres", "mongodb", "api", "rest", "graphql", "git", "github", "docker",
            "kubernetes", "linux", "bash", "cli", "css", "html", "tailwind", "frontend",
            "backend", "fullstack", "devops", "algorithm", "dsa", "leetcode", "bug", "debug",
            "cursor", "windsurf", "vscode", "xcode", "firebase", "vercel", "supabase", "webdev"
        ),
        "Career & Finance" to listOf(
            "career", "job", "jobs", "resume", "cv", "interview", "linkedin", "salary",
            "promotion", "hiring", "recruiter", "portfolio", "freelance", "freelancing",
            "finance", "investing", "investment", "stock", "stocks", "mutual fund", "etf",
            "sip", "index fund", "money", "saving", "savings", "budget", "tax", "taxes",
            "wealth", "compound", "credit card", "loan", "debt", "crypto", "bitcoin",
            "trading", "passive income", "side hustle", "income", "net worth", "financial"
        ),
        "Business & Marketing" to listOf(
            "business", "startup", "founder", "entrepreneur", "marketing", "digital marketing",
            "sales", "sell", "client", "clients", "agency", "ecommerce", "dropshipping",
            "shopify", "seo", "ads", "meta ads", "google ads", "funnel", "conversion",
            "brand", "branding", "copywriting", "content creation", "creator", "growth",
            "social media", "instagram growth", "followers", "reach", "engagement", "monetize",
            "pricing", "revenue", "b2b", "b2c", "product launch", "saas growth", "newsletter"
        ),
        "Design & Creative" to listOf(
            "design", "ui", "ux", "uiux", "ui/ux", "figma", "canva", "photoshop",
            "illustrator", "graphic design", "logo", "typography", "font", "fonts", "color palette",
            "layout", "wireframe", "prototype", "video editing", "editing", "premiere",
            "after effects", "capcut", "davinci", "color grading", "transition", "transitions",
            "camera", "photo", "photography", "lighting", "composition", "illustration",
            "blender", "3d", "animation", "motion graphics", "aesthetic", "creative"
        ),
        "Productivity & Learning" to listOf(
            "productivity", "productive", "habit", "habits", "routine", "morning routine",
            "study", "studying", "exam", "learn", "learning", "course", "book", "books",
            "reading", "summary", "focus", "deep work", "time management", "procrastination",
            "notion", "obsidian", "calendar", "notes", "note taking", "mindset", "discipline",
            "motivation", "goal", "goals", "psychology", "communication", "speaking",
            "public speaking", "writing", "memory", "framework", "mental model", "self improvement"
        ),
        "Health & Fitness" to listOf(
            "fitness", "workout", "gym", "exercise", "exercises", "muscle", "strength",
            "hypertrophy", "fat loss", "weight loss", "cardio", "running", "marathon", "steps",
            "protein", "calories", "macro", "macros", "nutrition", "diet", "healthy", "health",
            "sleep", "recovery", "stretch", "stretching", "mobility", "posture", "back pain",
            "yoga", "meditation", "breathwork", "mental health", "stress", "anxiety", "skincare",
            "skin care", "hair", "wellness", "supplement", "creatine", "vitamin", "hydration"
        ),
        "Food & Travel" to listOf(
            "recipe", "recipes", "cook", "cooking", "food", "foodie", "meal", "meal prep",
            "breakfast", "lunch", "dinner", "snack", "dessert", "baking", "bread", "pasta",
            "curry", "chicken", "paneer", "vegan", "vegetarian", "kitchen", "ingredients",
            "restaurant", "cafe", "cafes", "coffee", "tea", "street food", "travel", "trip",
            "vacation", "holiday", "itinerary", "hotel", "resort", "flight", "visa",
            "destination", "places", "city guide", "beach", "mountain", "trek", "backpacking"
        ),
        CONTENT_NAME to listOf(
            "meme", "memes", "funny", "comedy", "skit", "joke", "prank", "dance",
            "music", "song", "lyrics", "concert", "vlog", "entertainment", "movie",
            "cinema", "cinematic", "reel trend", "pov", "relatable", "humor", "clip"
        )
    )
}

/**
 * Deterministic folder router that maps a reel into the most appropriate folder.
 *
 * Rules:
 * 1. Content-only reels (`ReelCategory.CONTENT`) strictly route to a content folder
 *    (never cluttering knowledge/learning folders).
 * 2. If AI provided a `suggestedFolder` matching an existing folder name, honor it
 *    (unless the reel is Content-only and the suggested folder is not a content folder).
 * 3. Otherwise, score every folder by its assigned tags and curated keyword hints
 *    against the reel's tags, title, summary, caption, transcript, and notes.
 * 4. Fall back to Inbox (or first non-content folder).
 */
object FolderAutoRouter {

    private val wordSplitRegex = Regex("""[^\p{L}\p{N}/#+]+""")

    fun resolveFolderId(
        reel: ReelEntity,
        folders: List<FolderEntity>,
        suggestedFolderName: String? = null,
        isApiKeyConfigured: Boolean? = null
    ): Long? {
        if (folders.isEmpty()) return null

        val category = ReelClassifier.classify(reel, isApiKeyConfigured)
        val contentFolder = folders.firstOrNull { it.isContentFolder }
            ?: folders.firstOrNull { it.name.equals(FolderDefaults.CONTENT_NAME, ignoreCase = true) }
        val inboxFolder = folders.firstOrNull { it.name.equals(FolderDefaults.INBOX_NAME, ignoreCase = true) }
            ?: folders.lastOrNull()

        // Rule 1: Content-status reels always belong in content-related folders
        if (category == ReelCategory.CONTENT) {
            if (!suggestedFolderName.isNullOrBlank()) {
                val suggested = folders.firstOrNull {
                    it.isContentFolder && it.name.equals(suggestedFolderName.trim(), ignoreCase = true)
                }
                if (suggested != null) return suggested.id
            }
            return contentFolder?.id ?: inboxFolder?.id
        }

        // Rule 2: Honor AI-suggested folder if it exists and is valid for non-content reels
        if (!suggestedFolderName.isNullOrBlank()) {
            val cleaned = suggestedFolderName.trim()
            val exact = folders.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }
            if (exact != null && !exact.name.equals(FolderDefaults.INBOX_NAME, ignoreCase = true)) {
                return exact.id
            }
            val partial = folders.firstOrNull {
                !it.name.equals(FolderDefaults.INBOX_NAME, ignoreCase = true) &&
                    (it.name.contains(cleaned, ignoreCase = true) || cleaned.contains(it.name, ignoreCase = true))
            }
            if (partial != null) return partial.id
        }

        // Rule 3: Weighted local tag + keyword scoring
        val reelTags = ReelClassifier.decodeStringList(reel.tagsJson)
            .map { it.trim().removePrefix("#").lowercase() }
            .filter { it.isNotBlank() }
        val titleText = reel.title.orEmpty().lowercase()
        val summaryText = reel.oneLineSummary.orEmpty().lowercase()
        val captionText = reel.caption.orEmpty().lowercase()
        val transcriptText = reel.transcript.orEmpty().lowercase()
        val notesText = reel.userNotes.orEmpty().lowercase()

        val tagSet = reelTags.toSet()
        val titleTokens = tokenize(titleText)
        val summaryTokens = tokenize(summaryText)
        val bodyTokens = tokenize("$captionText $transcriptText $notesText")

        var bestFolder: FolderEntity? = null
        var bestScore = 0

        for (folder in folders) {
            if (folder.name.equals(FolderDefaults.INBOX_NAME, ignoreCase = true)) continue

            val folderTags = ReelClassifier.decodeStringList(folder.tagsJson)
                .map { it.trim().removePrefix("#").lowercase() }
                .filter { it.isNotBlank() && it != "general" && it != "saved" }
            val hints = FolderDefaults.KEYWORD_HINTS[folder.name].orEmpty()
            val terms = (folderTags + hints).distinct()

            var score = 0
            val folderTagSet = folderTags.toSet()

            // Strong signal: reel tag matches one of the folder's assigned tags
            for (rTag in tagSet) {
                if (rTag in folderTagSet) {
                    score += 10
                } else if (folderTags.any { fTag -> fTag.length >= 3 && rTag.contains(fTag) }) {
                    score += 6
                } else if (hints.any { hint -> hint == rTag }) {
                    score += 5
                }
            }

            // Secondary signal: keywords in title, summary, caption, transcript, notes
            for (term in terms) {
                if (term.length < 2) continue
                if (term.contains(" ")) {
                    if (titleText.contains(term)) score += 6
                    if (summaryText.contains(term)) score += 3
                    if (captionText.contains(term) || transcriptText.contains(term) || notesText.contains(term)) score += 2
                } else {
                    if (term in titleTokens) score += 5
                    if (term in summaryTokens) score += 3
                    if (term in bodyTokens) score += 1
                }
            }

            // Slightly prefer knowledge folders over content folder for informative reels on ties
            val tieAdjustedScore = if (folder.isContentFolder) score - 1 else score
            if (tieAdjustedScore > bestScore && score >= 4) {
                bestScore = tieAdjustedScore
                bestFolder = folder
            }
        }

        return bestFolder?.id ?: inboxFolder?.id
    }

    /**
     * Normalizes tags coming back from the AI or captions to a concise, recognizable set.
     * Prefers canonical tags defined on the user's folders and drops spammy/unusual tags.
     */
    fun normalizeTags(
        rawTags: List<String>,
        folders: List<FolderEntity>,
        targetFolderId: Long? = null,
        maxTags: Int = 5
    ): List<String> {
        val canonicalList = FolderDefaults.canonicalTagsAcross(folders)
        val canonicalByLower = canonicalList.associateBy { it.lowercase() }
        val targetFolder = folders.firstOrNull { it.id == targetFolderId }
        val targetFolderTags = targetFolder?.let {
            ReelClassifier.decodeStringList(it.tagsJson).map { t -> t.trim().removePrefix("#") }
        }.orEmpty()
        val targetByLower = targetFolderTags.associateBy { it.lowercase() }

        val blocked = setOf(
            "reels", "reel", "instagram", "instagood", "fyp", "foryou", "foryoupage",
            "viral", "trending", "explore", "explorepage", "video", "shorts", "saved",
            "general", "misc", "other", "follow", "like", "share", "instadaily"
        )

        val matchedCanonical = linkedSetOf<String>()
        val cleanFallback = linkedSetOf<String>()

        for (raw in rawTags) {
            val cleaned = raw.trim().removePrefix("#").trim()
            if (cleaned.isBlank()) continue
            val lower = cleaned.lowercase()
            if (lower in blocked) continue

            // Direct match against target folder tags first, then all folder canonical tags
            val direct = targetByLower[lower] ?: canonicalByLower[lower]
            if (direct != null) {
                matchedCanonical.add(direct)
                continue
            }

            // Soft match: e.g. "ai tools" -> "AI" & "Tools", "coding tips" -> "Coding"
            val matchedByHint = matchCanonicalFromPhrase(lower, targetFolderTags, canonicalList)
            if (matchedByHint.isNotEmpty()) {
                matchedCanonical.addAll(matchedByHint)
            } else if (cleaned.length in 2..18 && cleaned.count { it == ' ' } <= 1) {
                // Allow at most a couple short, readable tags only when no canonical match covered it
                val formatted = cleaned.split(" ").joinToString("") { part ->
                    part.replaceFirstChar { it.uppercase() }
                }
                cleanFallback.add(formatted)
            }
        }

        val combined = linkedSetOf<String>()
        combined.addAll(matchedCanonical)
        if (combined.size < 2) {
            combined.addAll(cleanFallback)
        }
        // Always ensure at least the primary tag of the matched folder if nothing matched
        if (combined.isEmpty() && targetFolderTags.isNotEmpty()) {
            combined.add(targetFolderTags.first())
        }
        return combined.take(maxTags)
    }

    private fun matchCanonicalFromPhrase(
        phraseLower: String,
        targetFolderTags: List<String>,
        allCanonical: List<String>
    ): List<String> {
        val tokens = tokenize(phraseLower)
        val out = mutableListOf<String>()
        val prioritized = (targetFolderTags + allCanonical).distinct()
        for (tag in prioritized) {
            val tl = tag.lowercase()
            if (tl in tokens) {
                out.add(tag)
            } else if (tl.length >= 4 && phraseLower.contains(tl)) {
                out.add(tag)
            }
            if (out.size >= 2) break
        }
        return out
    }

    private fun tokenize(text: String): Set<String> {
        return text.split(wordSplitRegex)
            .map { it.trim().removePrefix("#").removePrefix("@") }
            .filter { it.length >= 2 }
            .toSet()
    }
}
