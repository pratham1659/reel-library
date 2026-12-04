package com.reel_library.app.ui.screens.vault

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reel_library.app.data.local.AppDatabase
import com.reel_library.app.data.model.GroupBy
import com.reel_library.app.data.model.IngestionStatus
import com.reel_library.app.data.model.OrderBy
import com.reel_library.app.data.model.ReelCategory
import com.reel_library.app.data.model.ReelClassifier
import com.reel_library.app.data.model.ReelCleanupPolicy
import com.reel_library.app.data.model.ReelEntity
import com.reel_library.app.data.model.ReelSearchMatcher
import com.reel_library.app.data.model.SortDirection
import com.reel_library.app.data.model.ViewMode
import com.reel_library.app.engine.GroqWhisperEngine
import com.reel_library.app.engine.OpenAIWhisperEngine
import com.reel_library.app.engine.TranscriptOutcome
import com.reel_library.app.engine.Transcripts
import com.reel_library.app.engine.TranscriptionEngine
import com.reel_library.app.worker.InstagramExtractor
import com.reel_library.app.worker.ReelIngestWorker
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class DateGroup(
    val primaryHeader: String,   // e.g. "Today", "Yesterday", "Oct 25"
    val secondaryHeader: String, // e.g. "Oct 28"
    val reels: List<ReelEntity>
)

@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val dao = db.reelDao()
    private val preferencesRepo = com.reel_library.app.data.repository.PreferencesRepository(application)

    val preferences: StateFlow<com.reel_library.app.data.repository.AppPreferences> = preferencesRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = com.reel_library.app.data.repository.AppPreferences()
    )

    val searchQuery = MutableStateFlow("")
    val isSearchActive = MutableStateFlow(false)
    val isSortMenuOpen = MutableStateFlow(false)
    val isDrawerOpen = MutableStateFlow(false)

    val orderBy = MutableStateFlow(OrderBy.LAST_UPDATED)
    val sortDirection = MutableStateFlow(SortDirection.DESCENDING)
    val groupBy = MutableStateFlow(GroupBy.DAY)
    val viewMode = MutableStateFlow(ViewMode.GRID)

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            cleanupExpiredNoContentReels()
            ensureContentTagsForExistingReels()
            reprocessDemoReelsIfNeeded()
        }
    }

    suspend fun ensureContentTagsForExistingReels() {
        try {
            val allReels = dao.getAllReelsSync()
            allReels.forEach { reel ->
                if (ReelClassifier.classify(reel) == ReelCategory.CONTENT) {
                    val currentTags = ReelClassifier.decodeStringList(reel.tagsJson)
                    val syncedTags = ReelClassifier.ensureContentTag(currentTags)
                    if (syncedTags != currentTags) {
                        dao.updateTags(reel.id, Json.encodeToString(syncedTags))
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("ReelLibrary", "ensureContentTagsForExistingReels error", e)
        }
    }

    suspend fun cleanupExpiredNoContentReels(nowMillis: Long = System.currentTimeMillis()): Int {
        return try {
            val allReels = dao.getAllReelsSync()
            val expiredIds = allReels
                .filter { ReelCleanupPolicy.shouldAutoDeleteAfterSevenDays(it, nowMillis) }
                .map { it.id }
            if (expiredIds.isNotEmpty()) {
                dao.deleteByIds(expiredIds)
                android.util.Log.d("ReelLibrary", "Auto-deleted ${expiredIds.size} expired no-content reel(s) older than 7 days")
            }
            expiredIds.size
        } catch (e: Exception) {
            android.util.Log.e("ReelLibrary", "cleanupExpiredNoContentReels error", e)
            0
        }
    }

    val selectedTag = MutableStateFlow<String?>(null)
    val selectedSource = MutableStateFlow<String?>(null)

    val selectedReelIdForDetail = MutableStateFlow<Long?>(null)
    fun selectReelForDetail(id: Long?) {
        selectedReelIdForDetail.value = id
    }

    val isSelectionMode = MutableStateFlow(false)
    val selectedReelIds = MutableStateFlow<Set<Long>>(emptySet())

    fun toggleSelectionMode(enable: Boolean? = null) {
        val next = enable ?: !isSelectionMode.value
        isSelectionMode.value = next
        if (!next) {
            selectedReelIds.value = emptySet()
        }
    }

    fun toggleSelectReel(id: Long) {
        val current = selectedReelIds.value.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
        } else {
            current.add(id)
        }
        selectedReelIds.value = current
    }

    fun selectAllReels(allIds: List<Long>) {
        if (selectedReelIds.value.size == allIds.size) {
            selectedReelIds.value = emptySet()
        } else {
            selectedReelIds.value = allIds.toSet()
        }
    }

    fun clearSelection() {
        selectedReelIds.value = emptySet()
        isSelectionMode.value = false
    }

    fun deleteSelectedReels() {
        val idsToDelete = selectedReelIds.value.toList()
        if (idsToDelete.isEmpty()) return
        viewModelScope.launch {
            dao.deleteByIds(idsToDelete)
            clearSelection()
        }
    }

    val isAiSearchEnabled = MutableStateFlow(false)

    fun toggleAiSearch() {
        isAiSearchEnabled.value = !isAiSearchEnabled.value
    }

    // Dynamic AI Search Suggestions derived from reel content and tags
    val aiSearchSuggestions: StateFlow<List<String>> = combine(
        dao.getAllReels(),
        searchQuery,
        isAiSearchEnabled
    ) { reels, query, aiEnabled ->
        if (!aiEnabled) {
            emptyList()
        } else {
            val q = query.trim().lowercase()
            val tagFrequency = mutableMapOf<String, Int>()

            // If user typed something, first prioritize tags from reels matching query
            if (q.isNotEmpty()) {
                reels.filter { matchingReel ->
                    ReelSearchMatcher.matches(matchingReel, q)
                }.forEach { matchingReel ->
                    try {
                        val tags = Json.decodeFromString<List<String>>(matchingReel.tagsJson)
                        tags.forEach { tag ->
                            val formatted = if (tag.startsWith("#")) tag else "#$tag"
                            tagFrequency[formatted] = (tagFrequency[formatted] ?: 0) + 3 // Higher weight
                        }
                    } catch (_: Exception) {}
                }
            }

            // Also collect tags from all reels
            reels.forEach { reel ->
                try {
                    val tags = Json.decodeFromString<List<String>>(reel.tagsJson)
                    tags.forEach { tag ->
                        val formatted = if (tag.startsWith("#")) tag else "#$tag"
                        tagFrequency[formatted] = (tagFrequency[formatted] ?: 0) + 1
                    }
                } catch (_: Exception) {}
            }

            if (q.isNotEmpty()) {
                val cleanQ = q.removePrefix("#").removePrefix("@")
                // Sort tags: those containing query first, then by frequency
                val sorted = tagFrequency.keys.sortedWith(
                    compareByDescending<String> { it.contains(cleanQ, ignoreCase = true) }
                        .thenByDescending { tagFrequency[it] ?: 0 }
                )
                sorted.take(10)
            } else {
                // Top frequent tags across vault + standard defaults
                val defaultAi = listOf("#AI", "#Coding", "#Tech", "#Tools", "#Design", "#Productivity")
                (tagFrequency.entries.sortedByDescending { it.value }.map { it.key } + defaultAi)
                    .distinct()
                    .take(10)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Complete, unpaginated vault reels for knowledge drawer and global statistics
    val allVaultReels: StateFlow<List<ReelEntity>> = dao.getAllReels()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    // Comprehensive real-time multi-field search across tags and all reel content text
    private val rawReelsFlow = combine(allVaultReels, searchQuery) { allReels, query ->
        if (query.isBlank()) {
            allReels
        } else {
            allReels.filter { reel -> ReelSearchMatcher.matches(reel, query) }
        }
    }

    // Processed & Filtered Reels Flow
    private val filterConfigFlow = combine(orderBy, sortDirection, groupBy) { order, direction, group ->
        Triple(order, direction, group)
    }

    private val selectionFilterFlow = combine(selectedTag, selectedSource) { tag, source ->
        Pair(tag, source)
    }

    companion object {
        const val INITIAL_PAGE_SIZE = 24
        const val PAGE_SIZE_INCREMENT = 20
    }

    val visibleItemsCount = MutableStateFlow(INITIAL_PAGE_SIZE)
    val isLoadingMore = MutableStateFlow(false)
    val totalMatchingCount = MutableStateFlow(0)
    val hasMoreReels = MutableStateFlow(false)
    val allMatchingReelIds = MutableStateFlow<List<Long>>(emptyList())

    init {
        // Reset pagination window whenever filters or sorting change
        viewModelScope.launch {
            combine(rawReelsFlow, filterConfigFlow, selectionFilterFlow) { _, _, _ -> }
                .collect {
                    visibleItemsCount.value = INITIAL_PAGE_SIZE
                }
        }
    }

    fun loadNextPage() {
        if (isLoadingMore.value || !hasMoreReels.value) return
        viewModelScope.launch {
            isLoadingMore.value = true
            kotlinx.coroutines.delay(180)
            visibleItemsCount.value += PAGE_SIZE_INCREMENT
            isLoadingMore.value = false
        }
    }

    fun resetPagination() {
        visibleItemsCount.value = INITIAL_PAGE_SIZE
    }

    val groupedReels: StateFlow<List<DateGroup>> = combine(
        rawReelsFlow,
        filterConfigFlow,
        selectionFilterFlow,
        visibleItemsCount
    ) { reelsList: List<ReelEntity>, (order, direction, group), (tag, source), visibleCount ->

        // Step 1: Filter by tag & source
        var filtered: List<ReelEntity> = reelsList
        if (tag != null) {
            filtered = filtered.filter { it.tagsJson.contains(tag, ignoreCase = true) }
        }
        if (source != null) {
            filtered = filtered.filter { it.canonicalUrl.contains(source, ignoreCase = true) }
        }

        // Step 2: Sort
        filtered = when (order) {
            OrderBy.LAST_UPDATED, OrderBy.CREATED_AT -> {
                if (direction == SortDirection.DESCENDING) filtered.sortedByDescending { it.createdAt }
                else filtered.sortedBy { it.createdAt }
            }
        }

        totalMatchingCount.value = filtered.size
        hasMoreReels.value = filtered.size > visibleCount
        allMatchingReelIds.value = filtered.map { it.id }

        // Step 3: Lazy Windowing / Slicing - process only visible batch for speed & low memory footprint
        val windowed = filtered.take(visibleCount)

        // Step 4: Group by Date
        if (group == GroupBy.NONE) {
            listOf(DateGroup(primaryHeader = "All Reels", secondaryHeader = "${windowed.size} of ${filtered.size} items", reels = windowed))
        } else {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val dayFormatter = DateTimeFormatter.ofPattern("MMM d")
            val monthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")

            val groupsMap = when (group) {
                GroupBy.DAY -> {
                    windowed.groupBy { entity ->
                        val date = Instant.ofEpochMilli(entity.createdAt).atZone(zone).toLocalDate()
                        val daysDiff = ChronoUnit.DAYS.between(date, today)

                        val (primary, secondary) = when {
                            daysDiff == 0L -> "Today" to date.format(dayFormatter)
                            daysDiff == 1L -> "Yesterday" to date.format(dayFormatter)
                            daysDiff in 2..6 -> date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } to date.format(dayFormatter)
                            else -> date.format(dayFormatter) to "${date.year}"
                        }
                        primary to secondary
                    }
                }
                GroupBy.WEEK -> {
                    windowed.groupBy { entity ->
                        val date = Instant.ofEpochMilli(entity.createdAt).atZone(zone).toLocalDate()
                        val daysDiff = ChronoUnit.DAYS.between(date, today)
                        val weeksDiff = daysDiff / 7

                        val (primary, secondary) = when {
                            weeksDiff == 0L -> "This Week" to "Recent"
                            weeksDiff == 1L -> "Last Week" to "7-14 days ago"
                            weeksDiff in 2..3 -> "$weeksDiff Weeks Ago" to "Past month"
                            else -> "Earlier" to "${date.year}"
                        }
                        primary to secondary
                    }
                }
                GroupBy.MONTH -> {
                    windowed.groupBy { entity ->
                        val date = Instant.ofEpochMilli(entity.createdAt).atZone(zone).toLocalDate()
                        val primary = date.format(monthFormatter)
                        val secondary = date.month.name.lowercase().replaceFirstChar { it.uppercase() }
                        primary to secondary
                    }
                }
                GroupBy.NONE -> emptyMap()
            }

            groupsMap.map { entry ->
                DateGroup(
                    primaryHeader = entry.key.first,
                    secondaryHeader = entry.key.second,
                    reels = entry.value
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun onSearchQueryChange(newQuery: String) {
        searchQuery.value = newQuery
    }

    fun setSearchActive(active: Boolean) {
        isSearchActive.value = active
        if (!active) {
            searchQuery.value = ""
        }
    }

    fun setSortMenuOpen(open: Boolean) {
        isSortMenuOpen.value = open
    }

    fun setDrawerOpen(open: Boolean) {
        isDrawerOpen.value = open
    }

    fun setOrderBy(order: OrderBy) {
        orderBy.value = order
    }

    fun setSortDirection(direction: SortDirection) {
        sortDirection.value = direction
    }

    fun setGroupBy(group: GroupBy) {
        groupBy.value = group
    }

    fun setViewMode(mode: ViewMode) {
        viewMode.value = mode
    }

    fun onTagSelected(tag: String?) {
        selectedTag.value = if (selectedTag.value == tag) null else tag
    }

    fun onSourceSelected(source: String?) {
        selectedSource.value = if (selectedSource.value == source) null else source
    }

    fun deleteReel(id: Long) {
        viewModelScope.launch {
            dao.deleteById(id)
        }
    }

    fun clearAllReels() {
        viewModelScope.launch {
            dao.deleteAll()
        }
    }

    fun retryReel(reel: ReelEntity) {
        viewModelScope.launch {
            dao.updateStatus(reel.id, IngestionStatus.QUEUED, null)
            val workRequest = androidx.work.OneTimeWorkRequestBuilder<ReelIngestWorker>()
                .setInputData(
                    androidx.work.workDataOf(
                        ReelIngestWorker.KEY_REEL_ID to reel.id,
                        ReelIngestWorker.KEY_CANONICAL_URL to reel.canonicalUrl
                    )
                )
                .build()

            androidx.work.WorkManager.getInstance(getApplication()).enqueueUniqueWork(
                "ingest_${reel.shortcode}",
                androidx.work.ExistingWorkPolicy.REPLACE,
                workRequest
            )
        }
    }

    fun getReel(id: Long) = dao.getReelById(id)

    private val reprocessMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun reprocessDemoReelsIfNeeded() {
        try {
            val allReels = dao.getAllReelsSync()
            val currentPrefs = preferencesRepo.preferencesFlow.first()
            val dispatcher = com.reel_library.app.engine.DualEngineDispatcher(getApplication())
            val summarizer = dispatcher.resolveSummarizationEngine(currentPrefs)
            val transcriber = dispatcher.resolveTranscriptionEngine(currentPrefs)
            android.util.Log.d("ReelLibrary", "Starting reprocess: ${allReels.size} reels, summarizer=${summarizer.name}, transcriber=${transcriber.name}")

            for (reel in allReels) {
                val hasOldBogusTranscript = reel.transcript?.contains("likes") == true ||
                                           reel.transcript?.contains("comments - ") == true ||
                                           reel.transcript?.contains("Transcription generated on-device via Whisper", ignoreCase = true) == true

                val isGenericOrDemo = (reel.status == IngestionStatus.NOT_SUPPORTED) || (reel.status == IngestionStatus.COMPLETED && (
                    reel.creatorHandle?.contains("&#") == true ||
                    reel.title.isNullOrBlank() ||
                    reel.oneLineSummary.isNullOrBlank() ||
                    reel.takeawaysJson.isNullOrBlank() ||
                    reel.takeawaysJson == "[]" ||
                    reel.title?.contains("Zero Cloud Cost AI Vision", ignoreCase = true) == true ||
                    reel.title?.contains("Unlocking AI Fish Tool Access", ignoreCase = true) == true ||
                    reel.engineUsed?.contains("Local Gemma/Qwen (On-Device NPU)") == true
                ))

                val needsOptimization = hasOldBogusTranscript || isGenericOrDemo

                android.util.Log.d("ReelLibrary", "Reel ${reel.id} (${reel.shortcode}): needsOptimization=$needsOptimization, currentTitle='${reel.title}'")

                if (needsOptimization) {
                    val extractionRes = com.reel_library.app.worker.InstagramExtractor.extract(
                        reel.canonicalUrl,
                        getApplication<android.app.Application>().cacheDir
                    )
                    val metadata = extractionRes.getOrNull()

                    val cleanCaption = metadata?.caption ?: reel.caption?.let {
                        val unescaped = android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
                        if (unescaped.contains(": \"")) unescaped.substringAfter(": \"").removeSuffix("\"").removeSuffix("\".").trim()
                        else if (unescaped.contains(" - ") && unescaped.contains(": ")) unescaped.substringAfter(": ").trim()
                        else unescaped
                    } ?: ""

                    val cleanHandle = metadata?.creatorHandle ?: reel.creatorHandle?.let {
                        android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
                    }

                    val parsedHandle = if (cleanHandle != null && cleanHandle.contains("@")) {
                        Regex("(@[a-zA-Z0-9._]+)").find(cleanHandle)?.value ?: cleanHandle
                    } else cleanHandle

                    // Step 2: Transcribe real audio if audioFile is present and has real content
                    val outcome = transcribeForReprocess(metadata, transcriber, reel.transcript, hasOldBogusTranscript)

                    android.util.Log.d("ReelLibrary", "Reel ${reel.id} extracted transcript length: ${outcome.text?.length ?: 0}")

                    // Step 3: Summarize using rich caption + real audio transcript
                    val summaryResult = summarizer.summarize(cleanCaption, outcome.summaryInput)
                    val summary = summaryResult.getOrNull()
                    android.util.Log.d("ReelLibrary", "Reel ${reel.id} summary: success=${summaryResult.isSuccess}")

                    if (summary != null) {
                        val rawTags = summary.tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.toMutableSet()
                        if (cleanCaption.isNotBlank()) {
                            val hashRegex = Regex("""#([a-zA-Z0-9_]{2,30})""")
                            hashRegex.findAll(cleanCaption).forEach { match ->
                                val tag = match.groupValues[1].trim()
                                if (tag.isNotBlank() && !tag.equals("reels", ignoreCase = true) && !tag.equals("instagram", ignoreCase = true) && !tag.equals("fyp", ignoreCase = true) && !tag.equals("viral", ignoreCase = true)) {
                                    rawTags.add(tag)
                                }
                            }
                        }
                        val baseTags = rawTags.take(8).toList()

                        val candidate = reel.copy(
                            title = summary.title,
                            oneLineSummary = summary.one_line_summary,
                            takeawaysJson = kotlinx.serialization.json.Json.encodeToString(summary.actionable_takeaways),
                            tagsJson = kotlinx.serialization.json.Json.encodeToString(baseTags),
                            creatorHandle = parsedHandle ?: reel.creatorHandle,
                            caption = cleanCaption.ifBlank { reel.caption },
                            transcript = outcome.text,
                            transcriptNote = outcome.note,
                            thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl,
                            status = IngestionStatus.COMPLETED,
                            engineUsed = if (outcome.text != null) "${transcriber.name} + ${summarizer.name}" else "Caption Analysis + ${summarizer.name}",
                            errorMessage = null,
                            isContentOverride = if (summary.is_content_only) true else null
                        )
                        val finalTags = if (ReelClassifier.classify(candidate) == ReelCategory.CONTENT) {
                            ReelClassifier.ensureContentTag(baseTags)
                        } else {
                            baseTags
                        }
                        dao.update(candidate.copy(tagsJson = kotlinx.serialization.json.Json.encodeToString(finalTags)))
                    } else {
                        val err = summaryResult.exceptionOrNull()?.message ?: "AI summarization failed"
                        val updated = reel.copy(
                            title = cleanCaption.take(60).ifBlank { "Reel #${reel.shortcode}" },
                            oneLineSummary = null,
                            takeawaysJson = "[]",
                            creatorHandle = parsedHandle ?: reel.creatorHandle,
                            caption = cleanCaption.ifBlank { reel.caption },
                            transcript = outcome.text,
                            transcriptNote = outcome.note,
                            thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl,
                            status = IngestionStatus.FAILED,
                            errorMessage = err
                        )
                        dao.update(updated)
                    }
                    // Rate limit protection between batch items
                    kotlinx.coroutines.delay(2000)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("ReelLibrary", "reprocessDemoReelsIfNeeded error", e)
        }
    }

    val isRetryingMap = kotlinx.coroutines.flow.MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val isTranscribingAudioMap = kotlinx.coroutines.flow.MutableStateFlow<Map<Long, Boolean>>(emptyMap())

    fun reprocessReel(id: Long) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (isRetryingMap.value[id] == true) return@launch
            isRetryingMap.value = isRetryingMap.value + (id to true)
            reprocessMutex.withLock {
                try {
                    val reel = dao.getReelById(id).first() ?: return@withLock
                    val currentPrefs = preferencesRepo.preferencesFlow.first()
                    val dispatcher = com.reel_library.app.engine.DualEngineDispatcher(getApplication())
                    val summarizer = dispatcher.resolveSummarizationEngine(currentPrefs)
                    val transcriber = dispatcher.resolveTranscriptionEngine(currentPrefs)
                    android.util.Log.d("ReelLibrary", "reprocessReel EXECUTING for id=$id, mode=${currentPrefs.engineMode}, summarizer=${summarizer.name}")

                    val extractionRes = com.reel_library.app.worker.InstagramExtractor.extract(
                        reel.canonicalUrl,
                        getApplication<android.app.Application>().cacheDir
                    )
                    val metadata = extractionRes.getOrNull()

                    val cleanCaption = metadata?.caption ?: reel.caption?.let {
                        val unescaped = android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
                        if (unescaped.contains(": \"")) unescaped.substringAfter(": \"").removeSuffix("\"").removeSuffix("\".").trim()
                        else if (unescaped.contains(" - ") && unescaped.contains(": ")) unescaped.substringAfter(": ").trim()
                        else unescaped
                    } ?: ""

                    val cleanHandle = metadata?.creatorHandle ?: reel.creatorHandle?.let {
                        android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
                    }

                    val parsedHandle = if (cleanHandle != null && cleanHandle.contains("@")) {
                        Regex("(@[a-zA-Z0-9._]+)").find(cleanHandle)?.value ?: cleanHandle
                    } else cleanHandle

                    val hasBogus = reel.transcript?.contains("Transcription generated on-device via Whisper", ignoreCase = true) == true ||
                                   reel.transcript?.contains("likes", ignoreCase = true) == true ||
                                   reel.transcript?.contains("comments - ", ignoreCase = true) == true
                    val outcome = transcribeForReprocess(metadata, transcriber, reel.transcript, hasBogus)

                    val summaryResult = summarizer.summarize(cleanCaption, outcome.summaryInput)
                    val summary = summaryResult.getOrNull()

                    if (summary != null) {
                        val rawTags = summary.tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.toMutableSet()
                        if (cleanCaption.isNotBlank()) {
                            val hashRegex = Regex("""#([a-zA-Z0-9_]{2,30})""")
                            hashRegex.findAll(cleanCaption).forEach { match ->
                                val tag = match.groupValues[1].trim()
                                if (tag.isNotBlank() && !tag.equals("reels", ignoreCase = true) && !tag.equals("instagram", ignoreCase = true) && !tag.equals("fyp", ignoreCase = true) && !tag.equals("viral", ignoreCase = true)) {
                                    rawTags.add(tag)
                                }
                            }
                        }
                        val baseTags = rawTags.take(8).toList()

                        val candidate = reel.copy(
                            title = summary.title,
                            oneLineSummary = summary.one_line_summary,
                            takeawaysJson = kotlinx.serialization.json.Json.encodeToString(summary.actionable_takeaways),
                            tagsJson = kotlinx.serialization.json.Json.encodeToString(baseTags),
                            creatorHandle = parsedHandle ?: reel.creatorHandle,
                            caption = cleanCaption.ifBlank { reel.caption },
                            transcript = outcome.text,
                            transcriptNote = outcome.note,
                            thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl,
                            status = IngestionStatus.COMPLETED,
                            engineUsed = if (outcome.text != null) "${transcriber.name} + ${summarizer.name}" else "Caption Analysis + ${summarizer.name}",
                            errorMessage = null,
                            isContentOverride = if (summary.is_content_only) true else null
                        )
                        val finalTags = if (ReelClassifier.classify(candidate) == ReelCategory.CONTENT) {
                            ReelClassifier.ensureContentTag(baseTags)
                        } else {
                            baseTags
                        }
                        dao.update(candidate.copy(tagsJson = kotlinx.serialization.json.Json.encodeToString(finalTags)))
                    } else {
                        val err = summaryResult.exceptionOrNull()?.message ?: "Processing failed: Summarization returned no data"
                        val failedReel = reel.copy(
                            title = cleanCaption.take(60).ifBlank { "Reel #${reel.shortcode}" },
                            oneLineSummary = null,
                            takeawaysJson = "[]",
                            creatorHandle = parsedHandle ?: reel.creatorHandle,
                            caption = cleanCaption.ifBlank { reel.caption },
                            transcript = outcome.text,
                            transcriptNote = outcome.note,
                            thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl,
                            status = IngestionStatus.FAILED,
                            errorMessage = err
                        )
                        dao.update(failedReel)
                    }

                    // Strict delay between individual reel calls to respect Groq OTPM/RPM limits
                    kotlinx.coroutines.delay(1500)
                } catch (e: Exception) {
                    android.util.Log.e("ReelLibrary", "reprocessReel $id error", e)
                    try {
                        val r = dao.getReelById(id).first()
                        if (r != null) {
                            dao.update(r.copy(
                                oneLineSummary = null,
                                takeawaysJson = "[]",
                                status = IngestionStatus.FAILED,
                                errorMessage = e.message ?: "Reprocessing error"
                            ))
                        }
                    } catch (_: Exception) {}
                } finally {
                    isRetryingMap.value = isRetryingMap.value - id
                }
            }
        }
    }

    fun retryAudioTranscription(id: Long) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (isTranscribingAudioMap.value[id] == true) return@launch
            isTranscribingAudioMap.value = isTranscribingAudioMap.value + (id to true)
            try {
                val reel = dao.getReelById(id).first() ?: return@launch
                val currentPrefs = preferencesRepo.preferencesFlow.first()
                val dispatcher = com.reel_library.app.engine.DualEngineDispatcher(getApplication())
                val transcriber = dispatcher.resolveTranscriptionEngine(currentPrefs)

                val extractionRes = com.reel_library.app.worker.InstagramExtractor.extract(
                    reel.canonicalUrl,
                    getApplication<android.app.Application>().cacheDir
                )
                val metadata = extractionRes.getOrNull()

                val outcome = transcribeForReprocess(metadata, transcriber, null, previousWasBogus = true)

                if (!outcome.text.isNullOrBlank()) {
                    // Audio transcription succeeded! Now run summarizer with new transcript
                    val summarizer = dispatcher.resolveSummarizationEngine(currentPrefs)
                    val cleanCaption = metadata?.caption ?: reel.caption ?: ""
                    val summaryResult = summarizer.summarize(cleanCaption, outcome.summaryInput)
                    val summary = summaryResult.getOrNull()

                    val rawTags = (summary?.tags ?: emptyList()).map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.toMutableSet()
                    if (cleanCaption.isNotBlank()) {
                        val hashRegex = Regex("""#([a-zA-Z0-9_]{2,30})""")
                        hashRegex.findAll(cleanCaption).forEach { match ->
                            val tag = match.groupValues[1].trim()
                            if (tag.isNotBlank() && !tag.equals("reels", ignoreCase = true) && !tag.equals("instagram", ignoreCase = true) && !tag.equals("fyp", ignoreCase = true) && !tag.equals("viral", ignoreCase = true)) {
                                rawTags.add(tag)
                            }
                        }
                    }
                    val baseTags = rawTags.take(8).toList()

                    val candidate = reel.copy(
                        transcript = outcome.text,
                        transcriptNote = null,
                        audioPath = metadata?.audioFile?.absolutePath ?: reel.audioPath,
                        thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl,
                        title = summary?.title ?: reel.title,
                        oneLineSummary = summary?.one_line_summary ?: reel.oneLineSummary,
                        takeawaysJson = if (summary != null) kotlinx.serialization.json.Json.encodeToString(summary.actionable_takeaways) else reel.takeawaysJson,
                        tagsJson = if (baseTags.isNotEmpty()) kotlinx.serialization.json.Json.encodeToString(baseTags) else reel.tagsJson,
                        engineUsed = "${transcriber.name} + ${summarizer.name}",
                        status = IngestionStatus.COMPLETED,
                        errorMessage = null,
                        isContentOverride = if (summary?.is_content_only == true) true else null
                    )
                    val syncedTags = ReelClassifier.syncContentTag(
                        ReelClassifier.decodeStringList(candidate.tagsJson),
                        ReelClassifier.classify(candidate) == ReelCategory.CONTENT
                    )
                    dao.update(candidate.copy(tagsJson = Json.encodeToString(syncedTags)))
                } else {
                    // Audio still not available; DO NOT run LLM call to save quota.
                    val updated = reel.copy(
                        transcript = null,
                        transcriptNote = outcome.note ?: "Instagram audio stream was not downloadable for this reel.",
                        thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl
                    )
                    dao.update(updated)
                }
            } catch (e: Exception) {
                android.util.Log.e("ReelLibrary", "retryAudioTranscription $id error", e)
            } finally {
                isTranscribingAudioMap.value = isTranscribingAudioMap.value - id
            }
        }
    }

    private suspend fun transcribeForReprocess(
        metadata: InstagramExtractor.ExtractedMetadata?,
        engine: TranscriptionEngine,
        previousTranscript: String?,
        previousWasBogus: Boolean
    ): TranscriptOutcome {
        val audio = metadata?.audioFile
        val bytes = if (audio != null && audio.exists()) audio.length() else null
        val cloudUpload = engine is GroqWhisperEngine || engine is OpenAIWhisperEngine
        val fresh = if (bytes != null && bytes > 0L && !(cloudUpload && bytes > TranscriptOutcome.MAX_UPLOAD_BYTES)) {
            Transcripts.resolve(
                mediaNote = metadata?.audioNote,
                audioBytes = bytes,
                transcription = engine.transcribe(audio!!),
                cloudUpload = cloudUpload
            )
        } else {
            Transcripts.resolve(
                mediaNote = metadata?.audioNote,
                audioBytes = bytes,
                transcription = null,
                cloudUpload = cloudUpload
            )
        }
        if (fresh.text != null) return fresh
        val kept = previousTranscript?.trim().orEmpty()
        if (!previousWasBogus && Transcripts.hasSpokenTranscript(kept)) {
            return TranscriptOutcome.ready(kept)
        }
        return fresh
    }

    fun updateReelNotes(id: Long, notes: String?) {
        viewModelScope.launch {
            dao.updateNotes(id, notes)
        }
    }

    fun updateReelTags(id: Long, tags: List<String>) {
        viewModelScope.launch {
            val json = kotlinx.serialization.json.Json.encodeToString(tags)
            dao.updateTags(id, json)
        }
    }

    fun setContentOverride(id: Long, isContentOverride: Boolean?) {
        viewModelScope.launch {
            val reel = dao.getReelById(id).first() ?: return@launch
            val updated = reel.copy(isContentOverride = isContentOverride)
            val isContent = ReelClassifier.classify(updated) == ReelCategory.CONTENT
            val currentTags = ReelClassifier.decodeStringList(updated.tagsJson)
            val syncedTags = ReelClassifier.syncContentTag(currentTags, isContent)
            dao.update(updated.copy(tagsJson = Json.encodeToString(syncedTags)))
        }
    }
}

