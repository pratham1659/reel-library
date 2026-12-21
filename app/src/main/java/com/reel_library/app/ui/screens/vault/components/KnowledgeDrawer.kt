package com.reel_library.app.ui.screens.vault.components

import com.reel_library.app.BuildConfig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.reel_library.app.data.model.FolderEntity
import com.reel_library.app.data.model.IngestionStatus
import com.reel_library.app.data.model.ReelCategory
import com.reel_library.app.data.model.ReelClassifier
import com.reel_library.app.data.model.ReelEntity
import com.reel_library.app.data.model.ReelSearchMatcher
import com.reel_library.app.ui.screens.vault.HomeFeedMode
import com.reel_library.app.ui.theme.getNeumorphicColors
import com.reel_library.app.ui.theme.ActiveBlue
import com.reel_library.app.ui.theme.DarkNeumorphic
import com.reel_library.app.ui.theme.NeumorphicColors
import com.reel_library.app.ui.theme.StatusReady
import com.reel_library.app.ui.theme.StatusError
import com.reel_library.app.ui.theme.StatusProcessing
import com.reel_library.app.ui.theme.TextMuted
import com.reel_library.app.ui.theme.TextPrimary
import com.reel_library.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DrawerFilter {
    ALL,
    READY,
    CONTENT,
    AUDIO_UNAVAILABLE,
    PROCESSING,
    API_NOT_SET,
    FAILED,
    NOTES
}

enum class DrawerSortOrder {
    NEWEST,
    OLDEST,
    TITLE
}

fun isApiMissingForReel(reel: ReelEntity): Boolean =
    ReelClassifier.isApiNotConfigured(reel.status, reel.errorMessage)

fun isUnsupportedLinkForReel(reel: ReelEntity): Boolean =
    ReelClassifier.isUnsupportedLink(reel.status, reel.canonicalUrl, reel.errorMessage)

@Composable
fun KnowledgeDrawerContent(
    reels: List<ReelEntity>,
    onSelectReel: (ReelEntity) -> Unit,
    onSelectFolder: (Long) -> Unit = {},
    onAddReel: () -> Unit = {},
    onStartMultiSelect: () -> Unit = {},
    onToggleViewMode: () -> Unit = {},
    onReprocessAll: () -> Unit = {},
    onClose: () -> Unit,
    isDarkTheme: Boolean = true,
    viewModel: com.reel_library.app.ui.screens.vault.VaultViewModel? = null
) {
    val activeProcessingIds = viewModel?.activeProcessingIds?.collectAsState()?.value ?: emptySet()
    val folders = viewModel?.folders?.collectAsState()?.value ?: emptyList()
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    // Use ViewModel-backed state when provided so drawer filters/search stay static across open/close & navigation
    var localSearchQuery by remember { mutableStateOf("") }
    var localIsSearchExpanded by remember { mutableStateOf(false) }
    var localIsFilterRowVisible by remember { mutableStateOf(true) }
    var localSelectedFilter by remember { mutableStateOf(DrawerFilter.ALL) }
    var localSortOrder by remember { mutableStateOf(DrawerSortOrder.NEWEST) }
    var localIsCategoryExpanded by remember { mutableStateOf(true) }
    var localSectionMode by remember { mutableStateOf(HomeFeedMode.FOLDERS) }

    var showDrawerFolderEditor by remember { mutableStateOf(false) }
    var drawerFolderBeingEdited by remember { mutableStateOf<FolderEntity?>(null) }

    val searchQuery = viewModel?.drawerSearchQuery?.collectAsState()?.value ?: localSearchQuery
    val isSearchExpanded = viewModel?.drawerIsSearchExpanded?.collectAsState()?.value ?: localIsSearchExpanded
    val isFilterRowVisible = viewModel?.drawerIsFilterRowVisible?.collectAsState()?.value ?: localIsFilterRowVisible
    val selectedFilter = viewModel?.drawerSelectedFilter?.collectAsState()?.value ?: localSelectedFilter
    val sortOrder = viewModel?.drawerSortOrder?.collectAsState()?.value ?: localSortOrder
    val isCategoryExpanded = viewModel?.drawerIsCategoryExpanded?.collectAsState()?.value ?: localIsCategoryExpanded
    val sectionMode = viewModel?.drawerSectionMode?.collectAsState()?.value ?: localSectionMode

    fun setSearchQuery(value: String) {
        if (viewModel != null) viewModel.drawerSearchQuery.value = value else localSearchQuery = value
    }
    fun setSearchExpanded(value: Boolean) {
        if (viewModel != null) viewModel.drawerIsSearchExpanded.value = value else localIsSearchExpanded = value
    }
    fun setFilterRowVisible(value: Boolean) {
        if (viewModel != null) viewModel.drawerIsFilterRowVisible.value = value else localIsFilterRowVisible = value
    }
    fun setSelectedFilter(value: DrawerFilter) {
        if (viewModel != null) viewModel.drawerSelectedFilter.value = value else localSelectedFilter = value
    }
    fun setSortOrder(value: DrawerSortOrder) {
        if (viewModel != null) viewModel.drawerSortOrder.value = value else localSortOrder = value
    }
    fun setCategoryExpanded(value: Boolean) {
        if (viewModel != null) viewModel.drawerIsCategoryExpanded.value = value else localIsCategoryExpanded = value
    }
    fun setSectionMode(value: HomeFeedMode) {
        if (viewModel != null) viewModel.drawerSectionMode.value = value else localSectionMode = value
    }

    var showMenu by remember { mutableStateOf(false) }

    // Counts for filters (AUDIO_UNAVAILABLE stays in backend classification; folded into Ready in UI)
    val totalCount = reels.size

    val readyCount = remember(reels, activeProcessingIds) {
        reels.count {
            if (it.id in activeProcessingIds) return@count false
            val c = ReelClassifier.classify(it)
            c == ReelCategory.READY || c == ReelCategory.AUDIO_UNAVAILABLE || c == ReelCategory.CONTENT
        }
    }
    val processingCount = remember(reels, activeProcessingIds) {
        reels.count { it.id in activeProcessingIds || ReelClassifier.classify(it) == ReelCategory.PROCESSING }
    }
    val apiNotSetCount = remember(reels, activeProcessingIds) {
        reels.count { it.id !in activeProcessingIds && ReelClassifier.classify(it) == ReelCategory.API_NOT_SET }
    }
    val failedCount = remember(reels, activeProcessingIds) {
        reels.count { it.id !in activeProcessingIds && ReelClassifier.classify(it) == ReelCategory.FAILED }
    }
    val notesCount = remember(reels) { reels.count { !it.userNotes.isNullOrBlank() } }

    // Colors according to theme
    val drawerBg = if (isDarkTheme) Color(0xFF13141B) else Color(0xFFFFFFFF)
    val dividerColor = if (isDarkTheme) Color(0xFF222430) else Color(0xFFE2E8F0)
    val textPrimaryColor = if (isDarkTheme) TextPrimary else Color(0xFF0F172A)
    val textSecondaryColor = if (isDarkTheme) TextSecondary else Color(0xFF475569)
    val textMutedColor = if (isDarkTheme) TextMuted else Color(0xFF94A3B8)

    // Filter and Sort Pipeline
    val filteredReels = remember(reels, selectedFilter, searchQuery, sortOrder, activeProcessingIds) {
        var list = reels

        // 1. Text Search Filter (tags + all content text)
        if (searchQuery.isNotBlank()) {
            list = list.filter { ReelSearchMatcher.matches(it, searchQuery) }
        }

        // 2. Category / Status Filter
        list = when (selectedFilter) {
            DrawerFilter.ALL -> list
            DrawerFilter.READY -> list.filter {
                if (it.id in activeProcessingIds) return@filter false
                val c = ReelClassifier.classify(it)
                c == ReelCategory.READY || c == ReelCategory.AUDIO_UNAVAILABLE || c == ReelCategory.CONTENT
            }
            DrawerFilter.CONTENT -> list.filter {
                if (it.id in activeProcessingIds) return@filter false
                val c = ReelClassifier.classify(it)
                c == ReelCategory.READY || c == ReelCategory.AUDIO_UNAVAILABLE || c == ReelCategory.CONTENT
            }
            DrawerFilter.AUDIO_UNAVAILABLE -> list.filter {
                if (it.id in activeProcessingIds) return@filter false
                val c = ReelClassifier.classify(it)
                c == ReelCategory.READY || c == ReelCategory.AUDIO_UNAVAILABLE || c == ReelCategory.CONTENT
            }
            DrawerFilter.PROCESSING -> list.filter {
                it.id in activeProcessingIds || ReelClassifier.classify(it) == ReelCategory.PROCESSING
            }
            DrawerFilter.API_NOT_SET -> list.filter {
                it.id !in activeProcessingIds && ReelClassifier.classify(it) == ReelCategory.API_NOT_SET
            }
            DrawerFilter.FAILED -> list.filter {
                it.id !in activeProcessingIds && ReelClassifier.classify(it) == ReelCategory.FAILED
            }
            DrawerFilter.NOTES -> list.filter { !it.userNotes.isNullOrBlank() }
        }

        // 3. Sorting
        when (sortOrder) {
            DrawerSortOrder.NEWEST -> list.sortedByDescending { it.createdAt }
            DrawerSortOrder.OLDEST -> list.sortedBy { it.createdAt }
            DrawerSortOrder.TITLE -> list.sortedBy { it.title?.lowercase() ?: "" }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .width(320.dp),
        color = drawerBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // TOP ACTION ROW (5 Fully Functional Neumorphic Buttons)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Add Reel Button
                NeumorphicDrawerButton(
                    icon = Icons.Default.Add,
                    contentDescription = "Add Reel",
                    isDark = isDarkTheme,
                    onClick = {
                        onClose()
                        onAddReel()
                    }
                )

                // 2. Filter Toggle Button
                NeumorphicDrawerButton(
                    icon = Icons.Default.FilterList,
                    contentDescription = "Filter",
                    active = isFilterRowVisible,
                    isDark = isDarkTheme,
                    onClick = { setFilterRowVisible(!isFilterRowVisible) }
                )

                // 3. Sort Order Button
                NeumorphicDrawerButton(
                    icon = Icons.Default.SwapVert,
                    contentDescription = "Sort: ${sortOrder.name}",
                    active = sortOrder != DrawerSortOrder.NEWEST,
                    isDark = isDarkTheme,
                    onClick = {
                        setSortOrder(
                            when (sortOrder) {
                                DrawerSortOrder.NEWEST -> DrawerSortOrder.OLDEST
                                DrawerSortOrder.OLDEST -> DrawerSortOrder.TITLE
                                DrawerSortOrder.TITLE -> DrawerSortOrder.NEWEST
                            }
                        )
                    }
                )

                // 4. Filter by Notes Toggle
                NeumorphicDrawerButton(
                    icon = Icons.Default.Edit,
                    contentDescription = "Filter Reels with Notes",
                    active = selectedFilter == DrawerFilter.NOTES,
                    isDark = isDarkTheme,
                    onClick = {
                        setSelectedFilter(
                            if (selectedFilter == DrawerFilter.NOTES) {
                                DrawerFilter.ALL
                            } else {
                                DrawerFilter.NOTES
                            }
                        )
                    }
                )

                // 5. Search Button
                NeumorphicDrawerButton(
                    icon = Icons.Default.Search,
                    contentDescription = "Search Drawer",
                    active = isSearchExpanded,
                    isDark = isDarkTheme,
                    onClick = {
                        setSearchExpanded(!isSearchExpanded)
                        if (isSearchExpanded) setSearchQuery("")
                    }
                )
            }

            // EXPANDABLE SEARCH INPUT (Neumorphic recessed field)
            AnimatedVisibility(
                visible = isSearchExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDarkTheme) Color(0xFF0F1015) else Color(0xFFF1F5F9))
                            .border(1.dp, if (isDarkTheme) Color(0xFF262838) else Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = textMutedColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search in library...",
                                        color = textMutedColor,
                                        fontSize = 12.sp
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { setSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = textPrimaryColor,
                                        fontSize = 12.sp
                                    ),
                                    cursorBrush = SolidColor(ActiveBlue),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { setSearchQuery("") },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        tint = textMutedColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // FILTER FUNCTIONS ABOVE "REEL LIBRARY" (Neumorphic Horizontal Filter Chips)
            AnimatedVisibility(
                visible = isFilterRowVisible,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DrawerFilterChip(
                            label = "All",
                            count = totalCount,
                            selected = selectedFilter == DrawerFilter.ALL,
                            isDark = isDarkTheme,
                            onClick = { setSelectedFilter(DrawerFilter.ALL) }
                        )
                        DrawerFilterChip(
                            label = "Ready",
                            count = readyCount,
                            selected = selectedFilter == DrawerFilter.READY,
                            isDark = isDarkTheme,
                            onClick = { setSelectedFilter(DrawerFilter.READY) }
                        )
                        DrawerFilterChip(
                            label = "Failed",
                            count = failedCount,
                            selected = selectedFilter == DrawerFilter.FAILED,
                            isDark = isDarkTheme,
                            onClick = { setSelectedFilter(DrawerFilter.FAILED) }
                        )
                        DrawerFilterChip(
                            label = "Notes",
                            count = notesCount,
                            selected = selectedFilter == DrawerFilter.NOTES,
                            isDark = isDarkTheme,
                            onClick = { setSelectedFilter(DrawerFilter.NOTES) }
                        )
                        DrawerFilterChip(
                            label = "Processing",
                            count = processingCount,
                            selected = selectedFilter == DrawerFilter.PROCESSING,
                            isDark = isDarkTheme,
                            onClick = { setSelectedFilter(DrawerFilter.PROCESSING) }
                        )
                        DrawerFilterChip(
                            label = "API Not Set",
                            count = apiNotSetCount,
                            selected = selectedFilter == DrawerFilter.API_NOT_SET,
                            isDark = isDarkTheme,
                            onClick = { setSelectedFilter(DrawerFilter.API_NOT_SET) }
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            Divider(color = dividerColor, thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // COMPACT [Folders | Reels] SLIDER (matches Home screen!)
            val drawerColors = getNeumorphicColors(isDarkTheme)
            val filteredFolderCounts = remember(filteredReels) {
                filteredReels.mapNotNull { it.folderId }.groupingBy { it }.eachCount()
            }
            val visibleFolders = remember(folders, searchQuery, sortOrder, filteredFolderCounts) {
                var list = if (searchQuery.isNotBlank()) {
                    folders.filter { f ->
                        f.name.contains(searchQuery.trim(), ignoreCase = true) ||
                            ReelClassifier.decodeStringList(f.tagsJson).any { it.contains(searchQuery.trim().removePrefix("#"), ignoreCase = true) }
                    }
                } else {
                    folders
                }
                when (sortOrder) {
                    DrawerSortOrder.TITLE -> list.sortedBy { it.name.lowercase() }
                    DrawerSortOrder.OLDEST -> list.sortedBy { it.createdAt }
                    DrawerSortOrder.NEWEST -> list
                }
            }
            val activeFilterAccent = when (selectedFilter) {
                DrawerFilter.READY -> StatusReady
                DrawerFilter.FAILED -> StatusError
                DrawerFilter.NOTES -> Color(0xFFFACC15)
                else -> ActiveBlue
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HomeViewModeSlider(
                    currentMode = sectionMode,
                    colors = drawerColors,
                    isDarkTheme = isDarkTheme,
                    onModeChange = { setSectionMode(it) }
                )

                if (sectionMode == HomeFeedMode.FOLDERS && viewModel != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDarkTheme) Color(0xFF1B1C26) else Color(0xFFF1F5F9),
                        border = androidx.compose.foundation.BorderStroke(
                            0.8.dp,
                            if (isDarkTheme) Color(0xFF2B2E3D) else Color(0xFFE2E8F0)
                        ),
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                drawerFolderBeingEdited = null
                                showDrawerFolderEditor = true
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "New Folder",
                                tint = ActiveBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            // SECTION HEADER: "Folders" or "Reel Library" with 3-Dot Options Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { setCategoryExpanded(!isCategoryExpanded) }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = if (isCategoryExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                        contentDescription = "Expand/Collapse",
                        tint = textSecondaryColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Icon(
                        imageVector = if (sectionMode == HomeFeedMode.FOLDERS) Icons.Default.Folder else Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = ActiveBlue,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (sectionMode == HomeFeedMode.FOLDERS) "Folders" else "Reel Library",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimaryColor
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDarkTheme) Color(0xFF222432) else Color(0xFFEFF6FF),
                        border = androidx.compose.foundation.BorderStroke(
                            0.6.dp,
                            if (isDarkTheme) Color(0xFF2E3144) else Color(0xFFDBEAFE)
                        )
                    ) {
                        Text(
                            text = if (sectionMode == HomeFeedMode.FOLDERS) "${visibleFolders.size}" else "${filteredReels.size}",
                            fontSize = 11.sp,
                            color = ActiveBlue,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                // 3-DOT OPTIONS BUTTON (Opens Neumorphic Action Dropdown)
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (isDarkTheme) Color(0xFF1B1C26) else Color(0xFFF1F5F9))
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Library Options",
                            tint = textSecondaryColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier
                            .background(if (isDarkTheme) Color(0xFF1A1C27) else Color(0xFFFFFFFF))
                            .border(1.dp, if (isDarkTheme) Color(0xFF2E3144) else Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
                    ) {
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(16.dp))
                                    Text("Select Multiple to Delete", color = Color(0xFFFF5252), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            },
                            onClick = {
                                showMenu = false
                                onStartMultiSelect()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Add, contentDescription = null, tint = textPrimaryColor, modifier = Modifier.size(16.dp))
                                    Text("Add New Reel", color = textPrimaryColor, fontSize = 13.sp)
                                }
                            },
                            onClick = {
                                showMenu = false
                                onClose()
                                onAddReel()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = textPrimaryColor, modifier = Modifier.size(16.dp))
                                    Text(if (selectedFilter == DrawerFilter.NOTES) "Show All Reels" else "Filter Reels with Notes", color = textPrimaryColor, fontSize = 13.sp)
                                }
                            },
                            onClick = {
                                showMenu = false
                                setSelectedFilter(if (selectedFilter == DrawerFilter.NOTES) DrawerFilter.ALL else DrawerFilter.NOTES)
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.FilterList, contentDescription = null, tint = textMutedColor, modifier = Modifier.size(16.dp))
                                    Text("Reset Filters", color = textSecondaryColor, fontSize = 13.sp)
                                }
                            },
                            onClick = {
                                showMenu = false
                                setSelectedFilter(DrawerFilter.ALL)
                                setSearchQuery("")
                                setSortOrder(DrawerSortOrder.NEWEST)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // FOLDERS OR REELS LIST (Optimized Neumorphic Cards)
            if (isCategoryExpanded) {
                if (sectionMode == HomeFeedMode.FOLDERS) {
                    if (visibleFolders.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (searchQuery.isNotEmpty()) "No matching folders found" else "No folders yet",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                    } else {
                        val folderScrollState = rememberLazyListState()
                        LaunchedEffect(sectionMode) {
                            if (sectionMode == HomeFeedMode.FOLDERS) {
                                folderScrollState.scrollToItem(0)
                            }
                        }
                        LazyColumn(
                            state = folderScrollState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            items(visibleFolders, key = { it.id }) { folder ->
                                val count = filteredFolderCounts[folder.id] ?: 0
                                val isFiltered = selectedFilter != DrawerFilter.ALL
                                DrawerFolderRow(
                                    folder = folder,
                                    count = count,
                                    countAccent = if (isFiltered && count > 0) activeFilterAccent else parseFolderColor(folder.colorHex),
                                    isDark = isDarkTheme,
                                    onClick = { onSelectFolder(folder.id) },
                                    onLongClick = {
                                        if (viewModel != null) {
                                            drawerFolderBeingEdited = folder
                                            showDrawerFolderEditor = true
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else if (filteredReels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (searchQuery.isNotEmpty()) "No matching reels found" else "No reels in library",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                } else {
                    val drawerScrollState = rememberLazyListState()

                    // Reels List using native Compose LazyColumn virtualization
                    LazyColumn(
                        state = drawerScrollState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(filteredReels, key = { it.id }) { reel ->
                            val folder = reel.folderId?.let { folderMap[it] }
                            DrawerReelCard(
                                reel = reel,
                                isDark = isDarkTheme,
                                isProcessingOverride = reel.id in activeProcessingIds,
                                folderName = folder?.name,
                                folderColorHex = folder?.colorHex,
                                onClick = {
                                    // Navigate directly to Reel Detail Page!
                                    onSelectReel(reel)
                                }
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            if (showDrawerFolderEditor && viewModel != null) {
                FolderEditorDialog(
                    initialFolder = drawerFolderBeingEdited,
                    colors = drawerColors,
                    isDarkTheme = isDarkTheme,
                    onDismiss = {
                        showDrawerFolderEditor = false
                        drawerFolderBeingEdited = null
                    },
                    onSave = { name, iconKey, colorHex, folderTags, isContentFolder ->
                        val existing = drawerFolderBeingEdited
                        if (existing == null) {
                            viewModel.createFolder(name, iconKey, colorHex, folderTags, isContentFolder)
                        } else {
                            viewModel.updateFolder(existing, name, iconKey, colorHex, folderTags, isContentFolder)
                        }
                        showDrawerFolderEditor = false
                        drawerFolderBeingEdited = null
                    },
                    onDelete = { folder ->
                        viewModel.deleteFolder(folder)
                        showDrawerFolderEditor = false
                        drawerFolderBeingEdited = null
                    }
                )
            }

            // Bottom drawer footer
            Divider(color = dividerColor, thickness = 0.8.dp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Reel Library Engine v${BuildConfig.VERSION_NAME}",
                    fontSize = 11.sp,
                    color = textMutedColor
                )
                Text(
                    text = "${filteredReels.size} of $totalCount",
                    fontSize = 11.sp,
                    color = ActiveBlue,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun NeumorphicDrawerButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    isDark: Boolean = true,
    onClick: () -> Unit
) {
    val bgColor = if (isDark) {
        if (active) Color(0xFF222536) else Color(0xFF191B24)
    } else {
        if (active) Color(0xFFEFF6FF) else Color(0xFFF1F5F9)
    }
    val borderColor = if (isDark) {
        if (active) ActiveBlue.copy(alpha = 0.7f) else Color(0xFF2B2E3D)
    } else {
        if (active) ActiveBlue else Color(0xFFE2E8F0)
    }
    val iconTint = if (active) ActiveBlue else (if (isDark) TextSecondary else Color(0xFF475569))

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun DrawerFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    isDark: Boolean = true,
    onClick: () -> Unit
) {
    val bgColor = if (isDark) {
        if (selected) {
            when (label) {
                "Ready" -> Color(0xFF132819)
                "Failed" -> Color(0xFF331616)
                "Notes" -> Color(0xFF2E2307)
                else -> Color(0xFF202336)
            }
        } else Color(0xFF171822)
    } else {
        if (selected) {
            when (label) {
                "Ready" -> Color(0xFFDCFCE7)
                "Failed" -> Color(0xFFFEE2E2)
                "Notes" -> Color(0xFFFEF3C7)
                else -> Color(0xFFEFF6FF)
            }
        } else {
            when (label) {
                "Ready" -> Color(0xFFF0FDF4)
                "Failed" -> Color(0xFFFEF2F2)
                "Notes" -> Color(0xFFFFFBEB)
                else -> Color(0xFFF1F5F9)
            }
        }
    }

    val borderColor = if (isDark) {
        if (selected) {
            when (label) {
                "Ready" -> StatusReady
                "Failed" -> StatusError
                "Notes" -> Color(0xFFFACC15)
                else -> ActiveBlue
            }
        } else Color(0xFF272A3A)
    } else {
        if (selected) {
            when (label) {
                "Ready" -> Color(0xFF86EFAC)
                "Failed" -> Color(0xFFFCA5A5)
                "Notes" -> Color(0xFFFCD34D)
                else -> ActiveBlue
            }
        } else {
            when (label) {
                "Ready" -> Color(0xFFBBF7D0)
                "Failed" -> Color(0xFFFECACA)
                "Notes" -> Color(0xFFFDE68A)
                else -> Color(0xFFE2E8F0)
            }
        }
    }

    val labelColor = if (isDark) {
        if (selected) {
            when (label) {
                "Ready" -> StatusReady
                "Failed" -> StatusError
                "Notes" -> Color(0xFFFACC15)
                else -> TextPrimary
            }
        } else {
            when (label) {
                "Ready" -> StatusReady.copy(alpha = 0.85f)
                "Failed" -> StatusError.copy(alpha = 0.85f)
                "Notes" -> Color(0xFFFACC15).copy(alpha = 0.85f)
                else -> TextSecondary
            }
        }
    } else {
        if (selected) {
            when (label) {
                "Ready" -> Color(0xFF15803D)
                "Failed" -> Color(0xFFDC2626)
                "Notes" -> Color(0xFFB45309)
                else -> ActiveBlue
            }
        } else {
            when (label) {
                "Ready" -> Color(0xFF166534)
                "Failed" -> Color(0xFF991B1B)
                "Notes" -> Color(0xFF92400E)
                else -> Color(0xFF475569)
            }
        }
    }

    val countColor = if (selected) {
        when (label) {
            "Ready" -> if (isDark) StatusReady else Color(0xFF15803D)
            "Failed" -> if (isDark) StatusError else Color(0xFFDC2626)
            "Notes" -> if (isDark) Color(0xFFFACC15) else Color(0xFFB45309)
            else -> ActiveBlue
        }
    } else {
        when (label) {
            "Ready" -> if (isDark) StatusReady.copy(alpha = 0.7f) else Color(0xFF15803D)
            "Failed" -> if (isDark) StatusError.copy(alpha = 0.7f) else Color(0xFFDC2626)
            "Notes" -> if (isDark) Color(0xFFFACC15).copy(alpha = 0.7f) else Color(0xFF92400E)
            else -> (if (isDark) TextMuted else Color(0xFF94A3B8))
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = androidx.compose.foundation.BorderStroke(
            0.8.dp,
            borderColor
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = labelColor
            )
            Text(
                text = "$count",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = countColor
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerFolderRow(
    folder: FolderEntity,
    count: Int,
    countAccent: Color,
    isDark: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val cardBg = if (isDark) Color(0xFF181A24) else Color(0xFFECEFF5)
    val cardBorder = if (isDark) Color(0xFF242736) else Color(0xFFDCE2ED)
    val titleColor = if (isDark) TextPrimary else Color(0xFF0F172A)
    val mutedColor = if (isDark) TextMuted else Color(0xFF64748B)
    val tint = parseFolderColor(folder.colorHex)
    val tagPreview = remember(folder.tagsJson) {
        ReelClassifier.decodeStringList(folder.tagsJson).take(3).joinToString(" ") { "#$it" }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(0.8.dp, cardBorder, RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tint.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = folderIconFor(folder.iconKey),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tagPreview.isNotBlank()) {
                Text(
                    text = tagPreview,
                    fontSize = 10.sp,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = countAccent.copy(alpha = 0.16f),
            border = androidx.compose.foundation.BorderStroke(0.6.dp, countAccent.copy(alpha = 0.45f))
        ) {
            Text(
                text = "$count",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = countAccent,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun DrawerReelCard(
    reel: ReelEntity,
    isDark: Boolean = true,
    isProcessingOverride: Boolean = false,
    folderName: String? = null,
    folderColorHex: String? = null,
    onClick: () -> Unit
) {
    val cardBg = if (isDark) Color(0xFF181A24) else Color(0xFFECEFF5)
    val cardBorder = if (isDark) Color(0xFF242736) else Color(0xFFDCE2ED)
    val thumbBg = if (isDark) Color(0xFF0F1015) else Color(0xFFDEE4EE)
    val titleColor = if (isDark) TextPrimary else Color(0xFF0F172A)
    val handleColor = if (isDark) TextMuted else Color(0xFF64748B)
    val dateColor = if (isDark) Color(0xFF6B7280) else Color(0xFF94A3B8)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(0.8.dp, cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Thumbnail with play badge
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(thumbBg)
        ) {
            if (!reel.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = reel.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = handleColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Status indicator dot (AUDIO_UNAVAILABLE displays as Ready green dot)
            val dotColor = if (isProcessingOverride) {
                Color(0xFF3B82F6)
            } else {
                when (ReelClassifier.classify(reel)) {
                    ReelCategory.UNSUPPORTED_LINK -> Color(0xFFFB923C)
                    ReelCategory.API_NOT_SET -> Color(0xFFFBBF24)
                    ReelCategory.FAILED -> StatusError
                    ReelCategory.CONTENT -> StatusReady
                    ReelCategory.AUDIO_UNAVAILABLE -> StatusReady
                    ReelCategory.READY -> StatusReady
                    ReelCategory.PROCESSING -> Color(0xFF3B82F6)
                }
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .align(Alignment.TopEnd)
                    .padding(1.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }

        // Text Info
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = reel.title ?: (reel.caption?.take(60) ?: "Reel #${reel.shortcode}"),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!reel.creatorHandle.isNullOrBlank()) {
                    val handle = reel.creatorHandle
                        .replace("&#064;", "@")
                        .replace("&#x2022;", "•")
                        .replace("&amp;", "&")
                    Text(
                        text = handle.take(20),
                        fontSize = 10.5.sp,
                        color = handleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val dateStr = remember(reel.createdAt) {
                    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(reel.createdAt))
                }
                Text(
                    text = "• $dateStr",
                    fontSize = 10.5.sp,
                    color = dateColor
                )
                if (!folderName.isNullOrBlank()) {
                    val fColor = folderColorHex?.let { parseFolderColor(it) } ?: ActiveBlue
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(fColor)
                        )
                        Text(
                            text = folderName,
                            fontSize = 9.5.sp,
                            color = fColor,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!reel.userNotes.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = if (isDark) Color(0xFF2A200B) else Color(0xFFFEF3C7),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, if (isDark) Color(0xFFFFC107).copy(alpha = 0.4f) else Color(0xFFFDE68A)),
                        modifier = Modifier.height(13.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 3.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                tint = if (isDark) Color(0xFFFFC107) else Color(0xFFB45309),
                                modifier = Modifier.size(6.dp)
                            )
                            Text(
                                text = "Notes",
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFFFFC107) else Color(0xFFB45309),
                                lineHeight = 7.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

