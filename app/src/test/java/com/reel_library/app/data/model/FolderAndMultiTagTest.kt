package com.reel_library.app.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderAndMultiTagTest {

    private fun testFolders(): List<FolderEntity> {
        return FolderDefaults.starterEntities(nowMillis = 1000L).mapIndexed { index, entity ->
            entity.copy(id = (index + 1).toLong())
        }
    }

    private fun folderIdByName(folders: List<FolderEntity>, name: String): Long =
        folders.first { it.name == name }.id

    private fun sampleReel(
        title: String? = null,
        summary: String? = null,
        caption: String? = null,
        transcript: String? = null,
        tags: List<String> = emptyList(),
        engineUsed: String? = null,
        status: IngestionStatus = IngestionStatus.COMPLETED,
        isContentOverride: Boolean? = null
    ) = ReelEntity(
        id = 1L,
        canonicalUrl = "https://www.instagram.com/reel/XYZ/",
        shortcode = "XYZ",
        title = title,
        oneLineSummary = summary,
        caption = caption,
        transcript = transcript,
        tagsJson = Json.encodeToString(tags),
        engineUsed = engineUsed,
        status = status,
        isContentOverride = isContentOverride
    )

    @Test
    fun starterFolders_includeContentAndInboxAndCleanGeneralTags() {
        val folders = testFolders()
        assertEquals(10, folders.size)
        assertTrue(folders.any { it.isContentFolder && it.name == FolderDefaults.CONTENT_NAME })
        assertTrue(folders.any { it.isDefault && it.name == FolderDefaults.INBOX_NAME })

        val canonical = FolderDefaults.canonicalTagsAcross(folders)
        assertTrue(canonical.contains("AI"))
        assertTrue(canonical.contains("Coding"))
        assertTrue(canonical.contains("Finance"))
        assertTrue(canonical.contains("Content"))
    }

    @Test
    fun autoRouter_routesContentStatusReelsStrictlyToContentFolder() {
        val folders = testFolders()
        val contentFolderId = folderIdByName(folders, FolderDefaults.CONTENT_NAME)

        val contentReel = sampleReel(
            title = "Cool dance clip",
            caption = "Wait for it 🔥 #fyp",
            engineUsed = "Metadata Only",
            tags = listOf("Content")
        )
        // Even if AI wrongly suggests "Coding & Dev", Content-status reels stay in Content folder
        val resolved = FolderAutoRouter.resolveFolderId(
            reel = contentReel,
            folders = folders,
            suggestedFolderName = "Coding & Dev"
        )
        assertEquals(contentFolderId, resolved)
    }

    @Test
    fun autoRouter_honorsValidSuggestedFolderForKnowledgeReels() {
        val folders = testFolders()
        val codingId = folderIdByName(folders, "Coding & Dev")
        val reel = sampleReel(
            title = "Helpful tip",
            transcript = "Here is a quick workflow tip that saves time every single day.",
            tags = listOf("Tutorial")
        )
        assertEquals(codingId, FolderAutoRouter.resolveFolderId(reel, folders, suggestedFolderName = "Coding & Dev"))
    }

    @Test
    fun autoRouter_scoresTagsAndKeywordsLocallyWithZeroApiCost() {
        val folders = testFolders()
        val aiId = folderIdByName(folders, "AI & Tech")
        val foodId = folderIdByName(folders, "Food & Travel")
        val financeId = folderIdByName(folders, "Career & Finance")
        val inboxId = folderIdByName(folders, FolderDefaults.INBOX_NAME)

        val aiReel = sampleReel(
            title = "Top 5 AI Prompt Workflows",
            summary = "Uses ChatGPT and Claude automation agents.",
            transcript = "Here is how to automate tasks using AI agents.",
            tags = listOf("AI", "Automation")
        )
        assertEquals(aiId, FolderAutoRouter.resolveFolderId(aiReel, folders))

        val recipeReel = sampleReel(
            title = "15 Minute Garlic Pasta Recipe",
            summary = "Easy weeknight dinner cooking guide.",
            transcript = "Boil the pasta and prepare the garlic sauce in a pan.",
            tags = listOf("Recipe", "Cooking")
        )
        assertEquals(foodId, FolderAutoRouter.resolveFolderId(recipeReel, folders))

        val financeReel = sampleReel(
            title = "How to Negotiate Your Salary",
            summary = "Interview tips for higher compensation and investing.",
            transcript = "Prepare market numbers before your final interview.",
            tags = listOf("Career", "Interview")
        )
        assertEquals(financeId, FolderAutoRouter.resolveFolderId(financeReel, folders))

        val vagueReel = sampleReel(
            title = "Random thoughts",
            summary = "Something unspecified.",
            transcript = "Today I was thinking about various random things.",
            tags = emptyList()
        )
        assertEquals(inboxId, FolderAutoRouter.resolveFolderId(vagueReel, folders))
    }

    @Test
    fun normalizeTags_prefersCanonicalTagsAndDropsHashtagSpam() {
        val folders = testFolders()
        val aiId = folderIdByName(folders, "AI & Tech")
        val normalized = FolderAutoRouter.normalizeTags(
            rawTags = listOf("#fyp", "viral", "ai tools", "automation", "reels", "some_weird_super_long_hashtag_spam"),
            folders = folders,
            targetFolderId = aiId
        )
        assertTrue(normalized.contains("AI"))
        assertTrue(normalized.contains("Automation"))
        assertFalse(normalized.any { it.equals("fyp", ignoreCase = true) })
        assertFalse(normalized.any { it.equals("viral", ignoreCase = true) })
        assertFalse(normalized.any { it.equals("reels", ignoreCase = true) })
        assertFalse(normalized.any { it.contains("super_long") })
    }

    @Test
    fun multiTagSearch_supportsAnyAndAllModes() {
        val reel = sampleReel(
            title = "Build an AI Coding Agent",
            tags = listOf("AI", "Coding", "Tutorial")
        )

        assertTrue(ReelSearchMatcher.matchesTags(reel, emptySet(), TagMatchMode.ANY))
        assertTrue(ReelSearchMatcher.matchesTags(reel, emptySet(), TagMatchMode.ALL))

        assertTrue(ReelSearchMatcher.matchesTags(reel, setOf("AI", "Finance"), TagMatchMode.ANY))
        assertFalse(ReelSearchMatcher.matchesTags(reel, setOf("AI", "Finance"), TagMatchMode.ALL))

        assertTrue(ReelSearchMatcher.matchesTags(reel, setOf("#ai", "coding"), TagMatchMode.ALL))
        assertFalse(ReelSearchMatcher.matchesTags(reel, setOf("Design", "Finance"), TagMatchMode.ANY))
    }
}
