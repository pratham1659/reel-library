package com.reel_library.app.ui.screens.vault

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reel_library.app.data.local.AppDatabase
import com.reel_library.app.data.model.FolderAutoRouter
import com.reel_library.app.data.model.FolderDefaults
import com.reel_library.app.data.model.FolderEntity
import com.reel_library.app.data.model.GroupBy
import com.reel_library.app.data.model.IngestionStatus
import com.reel_library.app.data.model.OrderBy
import com.reel_library.app.data.model.ReelCategory
import com.reel_library.app.data.model.ReelClassifier
import com.reel_library.app.data.model.ReelEntity
import com.reel_library.app.data.model.ReelSearchMatcher
import com.reel_library.app.data.model.SortDirection
import com.reel_library.app.data.model.TagMatchMode
import com.reel_library.app.data.model.ViewMode
import com.reel_library.app.ui.screens.vault.components.DrawerFilter
import com.reel_library.app.ui.screens.vault.components.DrawerSortOrder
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

enum class HomeFeedMode {
    FOLDERS,
    REELS
}

@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val dao = db.reelDao()
    private val folderDao = db.folderDao()
    private val tokenUsageDao = db.tokenUsageDao()
    private val preferencesRepo = com.reel_library.app.data.repository.PreferencesRepository(application)

    val preferences: StateFlow<com.reel_library.app.data.repository.AppPreferences> = preferencesRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = com.reel_library.app.data.repository.AppPreferences()
    )

    val todayDateString = MutableStateFlow(preferencesRepo.getTodayDateString())

    fun refreshTodayDate() {
        val today = preferencesRepo.getTodayDateString()
        if (todayDateString.value != today) {
            todayDateString.value = today
        }
    }

    fun acknowledgeGroqUsageWarning(thresholdPercent: Int) {
        viewModelScope.launch {
            preferencesRepo.acknowledgeGroqUsageWarning(thresholdPercent)
        }
    }

    val todayGroqUsage: StateFlow<com.reel_library.app.data.model.DailyGroqUsage> = todayDateString
        .flatMapLatest { dateStr -> tokenUsageDao.getGroqUsageForDate(dateStr) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = com.reel_library.app.data.model.DailyGroqUsage()
        )

    val searchQuery = MutableStateFlow("")
    val isSearchActive = MutableStateFlow(false)
    val isSortMenuOpen = MutableStateFlow(false)
    val isDrawerOpen = MutableStateFlow(false)

    // Persistent Home scroll positions so returning from Reel Detail keeps exact spot
    var savedGridScrollIndex: Int = 0
    var savedGridScrollOffset: Int = 0
    var savedListScrollIndex: Int = 0
    var savedListScrollOffset: Int = 0
    var savedFolderGridScrollIndex: Int = 0
    var savedFolderGridScrollOffset: Int = 0
    var savedFolderListScrollIndex: Int = 0
    var savedFolderListScrollOffset: Int = 0

    // Home view mode toggle: defaults to FOLDERS on launch
    val homeFeedMode = MutableStateFlow(HomeFeedMode.FOLDERS)

    // Persistent Drawer UI state
    val drawerSearchQuery = MutableStateFlow("")
    val drawerIsSearchExpanded = MutableStateFlow(false)
    val drawerIsFilterRowVisible = MutableStateFlow(true)
    val drawerSelectedFilter = MutableStateFlow(DrawerFilter.ALL)
    val drawerSortOrder = MutableStateFlow(DrawerSortOrder.NEWEST)
    val drawerIsCategoryExpanded = MutableStateFlow(true)
    val drawerSectionMode = MutableStateFlow(HomeFeedMode.FOLDERS)

    val orderBy = MutableStateFlow(OrderBy.LAST_UPDATED)
    val sortDirection = MutableStateFlow(SortDirection.DESCENDING)
    val groupBy = MutableStateFlow(GroupBy.DAY)
    val viewMode = MutableStateFlow(ViewMode.GRID)

    // Multi-tag search state (shared across both AI and non-AI search)
    val selectedTags = MutableStateFlow<Set<String>>(emptySet())
    val tagMatchMode = MutableStateFlow(TagMatchMode.ANY)
    val selectedFolderId = MutableStateFlow<Long?>(null)
    val selectedSource = MutableStateFlow<String?>(null)

    val folders: StateFlow<List<FolderEntity>> = folderDao.getAllFolders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            seedFoldersAndBackfillReels()
            ensureContentTagsForExistingReels()
            recoverCancelledAndOfflineFailedReels()
            // Do NOT auto-fire cloud AI reprocessing on every app launch;
            // it wastes free-tier API quota. Users can trigger Retry/Reprocess manually.
        }
    }

    suspend fun seedFoldersAndBackfillReels() {
        try {
            if (folderDao.count() == 0) {
                folderDao.insertAll(FolderDefaults.starterEntities())
            }
            val currentFolders = folderDao.getAllFoldersSync()
            if (currentFolders.isEmpty()) return

            val allReels = dao.getAllReelsSync()
            val validIds = currentFolders.map { it.id }.toSet()
            var movedCount = 0

            for (reel in allReels) {
                val needsFolder = reel.folderId == null || reel.folderId !in validIds
                if (needsFolder && !reel.isFolderManual) {
                    val resolvedId = FolderAutoRouter.resolveFolderId(reel, currentFolders)
                    if (resolvedId != null && resolvedId != reel.folderId) {
                        dao.updateFolder(reel.id, resolvedId, isManual = false)
                        movedCount++
                    }
                }
            }
            if (movedCount > 0) {
                android.util.Log.d("ReelLibrary", "Auto-sorted $movedCount existing reel(s) into folders")
            }
        } catch (e: Exception) {
            android.util.Log.e("ReelLibrary", "seedFoldersAndBackfillReels error", e)
        }
    }

    fun autoSortUnassignedReels(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            var count = 0
            try {
                val currentFolders = folderDao.getAllFoldersSync()
                val inboxId = currentFolders.firstOrNull {
                    it.name.equals(FolderDefaults.INBOX_NAME, ignoreCase = true)
                }?.id
                val allReels = dao.getAllReelsSync()
                for (reel in allReels) {
                    if (reel.isFolderManual) continue
                    if (reel.folderId == null || reel.folderId == inboxId) {
                        val resolvedId = FolderAutoRouter.resolveFolderId(reel, currentFolders)
                        if (resolvedId != null && resolvedId != reel.folderId) {
                            dao.updateFolder(reel.id, resolvedId, isManual = false)
                            count++
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ReelLibrary", "autoSortUnassignedReels error", e)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onDone(count)
            }
        }
    }

    fun createFolder(
        name: String,
        iconKey: String,
        colorHex: String,
        tags: List<String>,
        isContentFolder: Boolean = false
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val cleanTags = tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.distinct()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val nextOrder = (folderDao.getAllFoldersSync().maxOfOrNull { it.sortOrder } ?: 0) + 1
            folderDao.insert(
                FolderEntity(
                    name = cleanName,
                    iconKey = iconKey,
                    colorHex = colorHex,
                    tagsJson = Json.encodeToString(cleanTags),
                    isContentFolder = isContentFolder,
                    isDefault = false,
                    sortOrder = nextOrder
                )
            )
        }
    }

    fun updateFolder(
        folder: FolderEntity,
        name: String,
        iconKey: String,
        colorHex: String,
        tags: List<String>,
        isContentFolder: Boolean
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val cleanTags = tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.distinct()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            folderDao.update(
                folder.copy(
                    name = cleanName,
                    iconKey = iconKey,
                    colorHex = colorHex,
                    tagsJson = Json.encodeToString(cleanTags),
                    isContentFolder = isContentFolder
                )
            )
        }
    }

    fun deleteFolder(folder: FolderEntity) {
        if (folder.isDefault) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val inboxId = folderDao.findByName(FolderDefaults.INBOX_NAME)?.id
            dao.reassignReelsToFolder(folder.id, inboxId)
            folderDao.deleteById(folder.id)
            if (selectedFolderId.value == folder.id) {
                selectedFolderId.value = null
            }
        }
    }

    fun moveReelToFolder(reelId: Long, targetFolderId: Long?) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            dao.updateFolder(reelId, targetFolderId, isManual = true)
        }
    }

    fun moveSelectedReelsToFolder(targetFolderId: Long?) {
        val ids = selectedReelIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            ids.forEach { id ->
                dao.updateFolder(id, targetFolderId, isManual = true)
            }
            clearSelection()
        }
    }

    fun onFolderSelected(folderId: Long?) {
        selectedFolderId.value = if (selectedFolderId.value == folderId) null else folderId
    }

    fun selectFolderDirect(folderId: Long?) {
        selectedFolderId.value = folderId
    }

    fun setHomeFeedMode(mode: HomeFeedMode) {
        homeFeedMode.value = mode
        if (mode == HomeFeedMode.FOLDERS) {
            selectedFolderId.value = null
            savedFolderGridScrollIndex = 0
            savedFolderGridScrollOffset = 0
            savedFolderListScrollIndex = 0
            savedFolderListScrollOffset = 0
        }
    }

    fun openFolder(folderId: Long) {
        selectedFolderId.value = folderId
        homeFeedMode.value = HomeFeedMode.REELS
    }

    fun backToFolders() {
        selectedFolderId.value = null
        homeFeedMode.value = HomeFeedMode.FOLDERS
        savedFolderGridScrollIndex = 0
        savedFolderGridScrollOffset = 0
        savedFolderListScrollIndex = 0
        savedFolderListScrollOffset = 0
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

    val selectedTag: StateFlow<String?> = selectedTags.map { it.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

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

    // Dynamic AI Search Suggestions derived from folder canonical tags + matching reel content
    val aiSearchSuggestions: StateFlow<List<String>> = combine(
        dao.getAllReels(),
        folders,
        searchQuery,
        selectedTags,
        isAiSearchEnabled
    ) { reels, currentFolders, query, activeTags, aiEnabled ->
        if (!aiEnabled) {
            emptyList()
        } else {
            val q = query.trim().lowercase()
            val canonicalSet = FolderDefaults.canonicalTagsAcross(currentFolders)
                .map { it.lowercase() }
                .toSet()
            val tagFrequency = mutableMapOf<String, Int>()

            // Boost canonical folder tags so clean, recognizable tags stay up front
            FolderDefaults.canonicalTagsAcross(currentFolders).forEach { tag ->
                val clean = tag.trim().removePrefix("#")
                if (clean.isNotBlank()) {
                    tagFrequency[clean] = (tagFrequency[clean] ?: 0) + 2
                }
            }

            // If user typed something, strongly prioritize tags from matching reels
            if (q.isNotEmpty()) {
                reels.filter { matchingReel ->
                    ReelSearchMatcher.matches(matchingReel, q)
                }.forEach { matchingReel ->
                    ReelClassifier.decodeStringList(matchingReel.tagsJson).forEach { tag ->
                        val clean = tag.trim().removePrefix("#")
                        if (clean.isNotBlank()) {
                            val boost = if (clean.lowercase() in canonicalSet) 5 else 2
                            tagFrequency[clean] = (tagFrequency[clean] ?: 0) + boost
                        }
                    }
                }
            }

            // Also count frequency across all reels
            reels.forEach { reel ->
                ReelClassifier.decodeStringList(reel.tagsJson).forEach { tag ->
                    val clean = tag.trim().removePrefix("#")
                    if (clean.isNotBlank()) {
                        val weight = if (clean.lowercase() in canonicalSet) 2 else 1
                        tagFrequency[clean] = (tagFrequency[clean] ?: 0) + weight
                    }
                }
            }

            val candidates = if (q.isNotEmpty()) {
                val cleanQ = q.removePrefix("#").removePrefix("@")
                tagFrequency.keys.sortedWith(
                    compareByDescending<String> { it.contains(cleanQ, ignoreCase = true) }
                        .thenByDescending { it.lowercase() in activeTags.map { t -> t.lowercase() } }
                        .thenByDescending { it.lowercase() in canonicalSet }
                        .thenByDescending { tagFrequency[it] ?: 0 }
                )
            } else {
                tagFrequency.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<String, Int>> { it.key.lowercase() in canonicalSet }
                            .thenByDescending { it.value }
                    )
                    .map { it.key }
            }

            // Ensure already-selected tags stay visible at the front
            val ordered = linkedSetOf<String>()
            activeTags.forEach { ordered.add(it.removePrefix("#")) }
            candidates.forEach { ordered.add(it) }
            ordered.take(18).map { "#$it" }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Clean tag picker list for non-AI search (prefers folder canonical tags + popular vault tags)
    val availableSearchTags: StateFlow<List<String>> = combine(
        dao.getAllReels(),
        folders,
        searchQuery,
        selectedTags
    ) { reels, currentFolders, query, activeTags ->
        val canonicalList = FolderDefaults.canonicalTagsAcross(currentFolders)
        val canonicalLower = canonicalList.map { it.lowercase() }.toSet()
        val counts = mutableMapOf<String, Int>()
        reels.forEach { reel ->
            ReelClassifier.decodeStringList(reel.tagsJson).forEach { tag ->
                val clean = tag.trim().removePrefix("#")
                if (clean.isNotBlank()) {
                    counts[clean] = (counts[clean] ?: 0) + 1
                }
            }
        }
        val merged = linkedSetOf<String>()
        activeTags.forEach { merged.add(it.removePrefix("#")) }
        canonicalList.forEach { merged.add(it) }
        counts.entries
            .filter { it.key.lowercase() !in canonicalLower && it.value >= 2 }
            .sortedByDescending { it.value }
            .forEach { merged.add(it.key) }

        val cleanQ = query.trim().removePrefix("#").lowercase()
        val filtered = if (cleanQ.isNotEmpty()) {
            merged.sortedWith(
                compareByDescending<String> { it.lowercase() in activeTags.map { t -> t.lowercase() } }
                    .thenByDescending { it.lowercase().contains(cleanQ) }
                    .thenByDescending { it.lowercase() in canonicalLower }
                    .thenByDescending { counts[it] ?: 0 }
            )
        } else {
            merged.toList()
        }
        filtered.take(24)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Complete, unpaginated vault reels for knowledge drawer, folder counts, and global statistics
    val allVaultReels: StateFlow<List<ReelEntity>> = dao.getAllReels()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val folderReelCounts: StateFlow<Map<Long, Int>> = allVaultReels.map { reels ->
        reels.mapNotNull { it.folderId }.groupingBy { it }.eachCount()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Up to 4 most recent thumbnail URLs per folder for the 2×2 folder card collage
    val folderPreviewThumbnails: StateFlow<Map<Long, List<String>>> = allVaultReels.map { reels ->
        val previews = mutableMapOf<Long, MutableList<String>>()
        for (reel in reels) {
            val fid = reel.folderId ?: continue
            val thumb = reel.thumbnailUrl?.takeIf { it.isNotBlank() } ?: continue
            val list = previews.getOrPut(fid) { mutableListOf() }
            if (list.size < 4 && thumb !in list) {
                list.add(thumb)
            }
        }
        previews
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Processed & Filtered Reels Flow
    private val filterConfigFlow = combine(orderBy, sortDirection, groupBy) { order, direction, group ->
        Triple(order, direction, group)
    }

    private data class SelectionFilters(
        val tags: Set<String>,
        val matchMode: TagMatchMode,
        val folderId: Long?,
        val source: String?
    )

    private val selectionFilterFlow = combine(
        selectedTags,
        tagMatchMode,
        selectedFolderId,
        selectedSource
    ) { tags, mode, folderId, source ->
        SelectionFilters(tags = tags, matchMode = mode, folderId = folderId, source = source)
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
        // Reset pagination window ONLY when user changes search/filter/sort criteria,
        // NOT when a background update or edit emits a fresh list of reels.
        viewModelScope.launch {
            combine(searchQuery, filterConfigFlow, selectionFilterFlow) { _, _, _ -> }
                .collect {
                    visibleItemsCount.value = INITIAL_PAGE_SIZE
                    savedGridScrollIndex = 0
                    savedGridScrollOffset = 0
                    savedListScrollIndex = 0
                    savedListScrollOffset = 0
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
        allVaultReels,
        searchQuery,
        filterConfigFlow,
        selectionFilterFlow,
        visibleItemsCount
    ) { allReels: List<ReelEntity>, query: String, (order, direction, group), filters: SelectionFilters, visibleCount: Int ->

        // Step 1: Text search + folder + multi-tag + source filtering
        var filtered: List<ReelEntity> = if (query.isBlank()) {
            allReels
        } else {
            allReels.filter { reel -> ReelSearchMatcher.matches(reel, query) }
        }
        if (filters.folderId != null) {
            filtered = filtered.filter { it.folderId == filters.folderId }
        }
        if (filters.tags.isNotEmpty()) {
            filtered = filtered.filter { reel ->
                ReelSearchMatcher.matchesTags(reel, filters.tags, filters.matchMode)
            }
        }
        if (filters.source != null) {
            filtered = filtered.filter { it.canonicalUrl.contains(filters.source, ignoreCase = true) }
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
            selectedTags.value = emptySet()
        }
    }

    fun clearAllSearchFilters() {
        searchQuery.value = ""
        selectedTags.value = emptySet()
    }

    fun toggleSearchTag(rawTag: String) {
        val clean = rawTag.trim().removePrefix("#")
        if (clean.isBlank()) return
        val current = selectedTags.value
        val existing = current.firstOrNull { it.equals(clean, ignoreCase = true) }
        selectedTags.value = if (existing != null) {
            current - existing
        } else {
            current + clean
        }
    }

    fun clearSearchTags() {
        selectedTags.value = emptySet()
    }

    fun toggleTagMatchMode() {
        tagMatchMode.value = if (tagMatchMode.value == TagMatchMode.ANY) {
            TagMatchMode.ALL
        } else {
            TagMatchMode.ANY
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
        if (tag == null) {
            selectedTags.value = emptySet()
        } else {
            toggleSearchTag(tag)
        }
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

    /**
     * Automatically re-queues reels that previously failed solely due to
     * cancelled coroutines or temporary DNS/offline errors (does NOT touch API quota/key failures).
     */
    private suspend fun recoverCancelledAndOfflineFailedReels() {
        try {
            val allReels = dao.getAllReelsSync()
            val recoverable = allReels.filter { reel ->
                if (reel.status != IngestionStatus.FAILED) return@filter false
                val msg = reel.errorMessage.orEmpty()
                msg.contains("Job was cancelled", ignoreCase = true) ||
                    com.reel_library.app.engine.ApiRateLimiter.isTransientNetworkMessage(msg)
            }
            for (reel in recoverable) {
                dao.updateStatus(reel.id, IngestionStatus.QUEUED, "Retrying automatically...")
                ReelIngestWorker.enqueue(
                    context = getApplication(),
                    reelId = reel.id,
                    canonicalUrl = reel.canonicalUrl,
                    shortcode = reel.shortcode,
                    replaceExisting = false
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("ReelLibrary", "recoverCancelledAndOfflineFailedReels error", e)
        }
    }

    fun retryReel(reel: ReelEntity) {
        viewModelScope.launch {
            dao.updateStatus(reel.id, IngestionStatus.QUEUED, null)
            ReelIngestWorker.enqueue(
                context = getApplication(),
                reelId = reel.id,
                canonicalUrl = reel.canonicalUrl,
                shortcode = reel.shortcode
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

                    val currentFolders = folderDao.getAllFoldersSync()
                    // Step 3: Summarize using rich caption + real audio transcript
                    val summaryResult = summarizer.summarize(cleanCaption, outcome.summaryInput, currentFolders)
                    val summary = summaryResult.getOrNull()
                    android.util.Log.d("ReelLibrary", "Reel ${reel.id} summary: success=${summaryResult.isSuccess}")

                    if (summary != null) {
                        val initialTags = summary.tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }

                        val candidate = reel.copy(
                            title = summary.title,
                            oneLineSummary = summary.one_line_summary,
                            takeawaysJson = kotlinx.serialization.json.Json.encodeToString(summary.actionable_takeaways),
                            tagsJson = kotlinx.serialization.json.Json.encodeToString(initialTags),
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
                        val targetFolderId = if (reel.isFolderManual && reel.folderId != null) {
                            reel.folderId
                        } else {
                            FolderAutoRouter.resolveFolderId(
                                reel = candidate,
                                folders = currentFolders,
                                suggestedFolderName = summary.suggested_folder
                            )
                        }
                        val normalizedTags = FolderAutoRouter.normalizeTags(
                            rawTags = initialTags,
                            folders = currentFolders,
                            targetFolderId = targetFolderId
                        )
                        val finalTags = if (ReelClassifier.classify(candidate) == ReelCategory.CONTENT) {
                            ReelClassifier.ensureContentTag(normalizedTags)
                        } else {
                            normalizedTags
                        }
                        dao.update(
                            candidate.copy(
                                tagsJson = kotlinx.serialization.json.Json.encodeToString(finalTags),
                                folderId = targetFolderId
                            )
                        )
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

    val activeProcessingIds: StateFlow<Set<Long>> = combine(
        isRetryingMap,
        isTranscribingAudioMap
    ) { retrying, transcribing ->
        (retrying.filterValues { it }.keys + transcribing.filterValues { it }.keys)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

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

                    val hasExistingSpoken = Transcripts.hasSpokenTranscript(reel.transcript)
                    val hasExistingCaption = !reel.caption.isNullOrBlank()
                    val needWebExtract = !hasExistingSpoken || !hasExistingCaption

                    val metadata = if (needWebExtract) {
                        com.reel_library.app.worker.InstagramExtractor.extract(
                            reel.canonicalUrl,
                            getApplication<android.app.Application>().cacheDir
                        ).getOrNull()
                    } else {
                        null
                    }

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
                    // Skip Whisper API call completely when a valid spoken transcript is already saved!
                    val outcome = if (hasExistingSpoken && !hasBogus) {
                        TranscriptOutcome.ready(reel.transcript!!.trim())
                    } else {
                        transcribeForReprocess(metadata, transcriber, reel.transcript, hasBogus)
                    }

                    val currentFolders = folderDao.getAllFoldersSync()
                    val summaryResult = summarizer.summarize(cleanCaption, outcome.summaryInput, currentFolders)
                    val summary = summaryResult.getOrNull()

                    if (summary != null) {
                        val initialTags = summary.tags.map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }

                        val candidate = reel.copy(
                            title = summary.title,
                            oneLineSummary = summary.one_line_summary,
                            takeawaysJson = kotlinx.serialization.json.Json.encodeToString(summary.actionable_takeaways),
                            tagsJson = kotlinx.serialization.json.Json.encodeToString(initialTags),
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
                        val targetFolderId = if (reel.isFolderManual && reel.folderId != null) {
                            reel.folderId
                        } else {
                            FolderAutoRouter.resolveFolderId(
                                reel = candidate,
                                folders = currentFolders,
                                suggestedFolderName = summary.suggested_folder
                            )
                        }
                        val normalizedTags = FolderAutoRouter.normalizeTags(
                            rawTags = initialTags,
                            folders = currentFolders,
                            targetFolderId = targetFolderId
                        )
                        val finalTags = if (ReelClassifier.classify(candidate) == ReelCategory.CONTENT) {
                            ReelClassifier.ensureContentTag(normalizedTags)
                        } else {
                            normalizedTags
                        }
                        dao.update(
                            candidate.copy(
                                tagsJson = kotlinx.serialization.json.Json.encodeToString(finalTags),
                                folderId = targetFolderId
                            )
                        )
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
                    kotlinx.coroutines.delay(com.reel_library.app.engine.ApiRateLimiter.DEFAULT_MIN_INTERVAL_MS)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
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
                    val currentFolders = folderDao.getAllFoldersSync()
                    val summaryResult = summarizer.summarize(cleanCaption, outcome.summaryInput, currentFolders)
                    val summary = summaryResult.getOrNull()

                    val initialTags = (summary?.tags ?: emptyList()).map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }

                    val candidate = reel.copy(
                        transcript = outcome.text,
                        transcriptNote = null,
                        audioPath = metadata?.audioFile?.absolutePath ?: reel.audioPath,
                        thumbnailUrl = metadata?.thumbnailUrl ?: reel.thumbnailUrl,
                        title = summary?.title ?: reel.title,
                        oneLineSummary = summary?.one_line_summary ?: reel.oneLineSummary,
                        takeawaysJson = if (summary != null) kotlinx.serialization.json.Json.encodeToString(summary.actionable_takeaways) else reel.takeawaysJson,
                        tagsJson = if (initialTags.isNotEmpty()) kotlinx.serialization.json.Json.encodeToString(initialTags) else reel.tagsJson,
                        engineUsed = "${transcriber.name} + ${summarizer.name}",
                        status = IngestionStatus.COMPLETED,
                        errorMessage = null,
                        isContentOverride = if (summary?.is_content_only == true) true else null
                    )
                    val targetFolderId = if (reel.isFolderManual && reel.folderId != null) {
                        reel.folderId
                    } else {
                        FolderAutoRouter.resolveFolderId(
                            reel = candidate,
                            folders = currentFolders,
                            suggestedFolderName = summary?.suggested_folder
                        )
                    }
                    val normalizedTags = if (initialTags.isNotEmpty()) {
                        FolderAutoRouter.normalizeTags(initialTags, currentFolders, targetFolderId)
                    } else {
                        ReelClassifier.decodeStringList(candidate.tagsJson)
                    }
                    val syncedTags = ReelClassifier.syncContentTag(
                        normalizedTags,
                        ReelClassifier.classify(candidate) == ReelCategory.CONTENT
                    )
                    dao.update(
                        candidate.copy(
                            tagsJson = Json.encodeToString(syncedTags),
                            folderId = targetFolderId
                        )
                    )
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
            val currentFolders = folderDao.getAllFoldersSync()
            val targetFolderId = if (updated.isFolderManual && updated.folderId != null) {
                updated.folderId
            } else {
                FolderAutoRouter.resolveFolderId(updated, currentFolders)
            }
            dao.update(
                updated.copy(
                    tagsJson = Json.encodeToString(syncedTags),
                    folderId = targetFolderId
                )
            )
        }
    }
}

