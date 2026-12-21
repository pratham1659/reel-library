package com.reel_library.app.ui.screens.vault.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.reel_library.app.data.model.FolderDefaults
import com.reel_library.app.data.model.FolderEntity
import com.reel_library.app.data.model.ReelClassifier
import com.reel_library.app.ui.screens.vault.HomeFeedMode
import com.reel_library.app.ui.theme.NeumorphicCard
import com.reel_library.app.ui.theme.NeumorphicColors
import com.reel_library.app.ui.theme.StatusError

fun folderIconFor(iconKey: String): ImageVector = when (iconKey) {
    "auto_awesome" -> Icons.Default.AutoAwesome
    "code" -> Icons.Default.Code
    "trending_up" -> Icons.Default.TrendingUp
    "business_center" -> Icons.Default.BusinessCenter
    "palette" -> Icons.Default.Palette
    "lightbulb" -> Icons.Default.Lightbulb
    "fitness_center" -> Icons.Default.FitnessCenter
    "restaurant" -> Icons.Default.Restaurant
    "movie" -> Icons.Default.Movie
    "inbox" -> Icons.Default.Inbox
    "bookmark" -> Icons.Default.Bookmark
    "star" -> Icons.Default.Star
    "school" -> Icons.Default.School
    "folder_open" -> Icons.Default.FolderOpen
    else -> Icons.Default.Folder
}

fun parseFolderColor(colorHex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(colorHex))
    } catch (_: Exception) {
        Color(0xFF3B82F6)
    }
}

/**
 * Small segmented toggle/slider placed above the "Today" header.
 * Folders is on the LEFT, Reels is on the RIGHT.
 */
@Composable
fun HomeViewModeSlider(
    currentMode: HomeFeedMode,
    colors: NeumorphicColors,
    isDarkTheme: Boolean,
    onModeChange: (HomeFeedMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.pillBg,
        border = BorderStroke(0.8.dp, colors.border),
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SliderSegment(
                label = "Folders",
                icon = Icons.Default.Folder,
                selected = currentMode == HomeFeedMode.FOLDERS,
                colors = colors,
                isDarkTheme = isDarkTheme,
                onClick = { onModeChange(HomeFeedMode.FOLDERS) }
            )
            SliderSegment(
                label = "Reels",
                icon = Icons.Default.GridView,
                selected = currentMode == HomeFeedMode.REELS,
                colors = colors,
                isDarkTheme = isDarkTheme,
                onClick = { onModeChange(HomeFeedMode.REELS) }
            )
        }
    }
}

@Composable
private fun SliderSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    colors: NeumorphicColors,
    isDarkTheme: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = if (selected) {
            if (isDarkTheme) colors.surface else Color.White
        } else {
            Color.Transparent
        },
        border = if (selected) BorderStroke(0.8.dp, colors.accent.copy(alpha = 0.55f)) else null,
        modifier = Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) colors.accent else colors.textMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colors.textPrimary else colors.textMuted
            )
        }
    }
}

/**
 * 2x2 thumbnail collage preview for folder cards, matching the reel card visual language.
 */
@Composable
private fun FolderThumbnailCollage(
    folder: FolderEntity,
    previewThumbnails: List<String>,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    listOf(tint.copy(alpha = 0.78f), tint.copy(alpha = 0.38f))
                )
            )
    ) {
        if (previewThumbnails.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = folderIconFor(folder.iconKey),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        } else if (previewThumbnails.size == 1) {
            AsyncImage(
                model = previewThumbnails[0],
                contentDescription = folder.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // 2x2 grid collage of up to 4 recent thumbnails
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CollageTile(url = previewThumbnails.getOrNull(0), tint = tint, modifier = Modifier.weight(1f).fillMaxHeight())
                    CollageTile(url = previewThumbnails.getOrNull(1), tint = tint, modifier = Modifier.weight(1f).fillMaxHeight())
                }
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CollageTile(url = previewThumbnails.getOrNull(2), tint = tint, modifier = Modifier.weight(1f).fillMaxHeight())
                    CollageTile(url = previewThumbnails.getOrNull(3), tint = tint, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        // Subtle dark gradient scrim at bottom so badges stay readable
        if (previewThumbnails.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))
                    )
            )
        }

        // Icon badge top-left
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(7.dp)
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(0.8.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = folderIconFor(folder.iconKey),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun CollageTile(
    url: String?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(tint.copy(alpha = 0.28f))
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Grid folder card matching RecallReelGridCard styling.
 * Tap to open the folder's reels; long-press to edit or delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderGridCard(
    folder: FolderEntity,
    reelCount: Int,
    previewThumbnails: List<String>,
    colors: NeumorphicColors,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = parseFolderColor(folder.colorHex)
    val tags = remember(folder.tagsJson) { ReelClassifier.decodeStringList(folder.tagsJson) }

    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = colors,
        elevation = 5.dp,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                FolderThumbnailCollage(
                    folder = folder,
                    previewThumbnails = previewThumbnails,
                    tint = tint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                )

                // Reel count pill top-right (same position as status badge on reel cards)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    border = BorderStroke(0.6.dp, tint.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                ) {
                    Text(
                        text = "$reelCount",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = folder.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "$reelCount reel${if (reelCount == 1) "" else "s"}",
                fontSize = 11.sp,
                color = tint,
                fontWeight = FontWeight.Medium
            )

            if (tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tags.take(4).forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.pillBg,
                            border = BorderStroke(0.5.dp, colors.border)
                        ) {
                            Text(
                                text = "#$tag",
                                fontSize = 9.5.sp,
                                color = colors.textSecondary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * List folder card matching RecallReelCard styling.
 * Tap to open the folder's reels; long-press to edit or delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderListCard(
    folder: FolderEntity,
    reelCount: Int,
    previewThumbnails: List<String>,
    colors: NeumorphicColors,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = parseFolderColor(folder.colorHex)
    val tags = remember(folder.tagsJson) { ReelClassifier.decodeStringList(folder.tagsJson) }

    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = colors,
        elevation = 6.dp,
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FolderThumbnailCollage(
                folder = folder,
                previewThumbnails = previewThumbnails,
                tint = tint,
                modifier = Modifier.size(92.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = folder.name,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "$reelCount reel${if (reelCount == 1) "" else "s"}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tint
                )

                if (tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colors.pillBg,
                                border = BorderStroke(0.5.dp, colors.border)
                            ) {
                                Text(
                                    text = "#$tag",
                                    fontSize = 10.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact "+ New Folder" card matching folder grid cards.
 */
@Composable
fun NewFolderCard(
    colors: NeumorphicColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.pillBg,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.accentBg)
                    .border(1.dp, colors.accent.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Folder",
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "New Folder",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            Text(
                text = "Add custom category",
                fontSize = 10.5.sp,
                color = colors.textMuted
            )
        }
    }
}

/**
 * Horizontal scrollable folder cards strip displayed at the top of the Home screen.
 * Tap a folder to filter; long-press a folder to edit or delete it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeFoldersRow(
    folders: List<FolderEntity>,
    folderCounts: Map<Long, Int>,
    totalReelCount: Int,
    selectedFolderId: Long?,
    colors: NeumorphicColors,
    isDarkTheme: Boolean,
    onSelectFolder: (Long?) -> Unit,
    onLongPressFolder: (FolderEntity) -> Unit,
    onAddFolderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (folders.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // "All" card
        FolderCardChip(
            title = "All",
            count = totalReelCount,
            icon = Icons.Default.GridView,
            accentColor = colors.accent,
            selected = selectedFolderId == null,
            colors = colors,
            isDarkTheme = isDarkTheme,
            onClick = { onSelectFolder(null) },
            onLongClick = null
        )

        folders.forEach { folder ->
            val count = folderCounts[folder.id] ?: 0
            val tint = parseFolderColor(folder.colorHex)
            FolderCardChip(
                title = folder.name,
                count = count,
                icon = folderIconFor(folder.iconKey),
                accentColor = tint,
                selected = selectedFolderId == folder.id,
                colors = colors,
                isDarkTheme = isDarkTheme,
                onClick = { onSelectFolder(folder.id) },
                onLongClick = { onLongPressFolder(folder) }
            )
        }

        // "+ New" folder card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.pillBg,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier
                .height(60.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onAddFolderClick)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Folder",
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "New",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCardChip(
    title: String,
    count: Int,
    icon: ImageVector,
    accentColor: Color,
    selected: Boolean,
    colors: NeumorphicColors,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val bg = if (selected) {
        if (isDarkTheme) accentColor.copy(alpha = 0.20f) else accentColor.copy(alpha = 0.14f)
    } else {
        colors.surface
    }
    val border = if (selected) {
        BorderStroke(1.3.dp, accentColor)
    } else {
        BorderStroke(0.8.dp, colors.border)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = border,
        modifier = Modifier
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accentColor.copy(alpha = if (selected) 0.28f else 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) (if (isDarkTheme) Color.White else colors.textPrimary) else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$count reel${if (count == 1) "" else "s"}",
                    fontSize = 10.sp,
                    color = if (selected) accentColor else colors.textMuted,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/**
 * Dialog to create or edit a folder, including its assigned general tags,
 * icon, accent color, and whether it receives Content-status reels.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderEditorDialog(
    initialFolder: FolderEntity?,
    colors: NeumorphicColors,
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, iconKey: String, colorHex: String, tags: List<String>, isContentFolder: Boolean) -> Unit,
    onDelete: ((FolderEntity) -> Unit)? = null
) {
    val isEditing = initialFolder != null
    var name by remember(initialFolder) { mutableStateOf(initialFolder?.name ?: "") }
    var iconKey by remember(initialFolder) { mutableStateOf(initialFolder?.iconKey ?: "folder") }
    var colorHex by remember(initialFolder) { mutableStateOf(initialFolder?.colorHex ?: "#3B82F6") }
    var tags by remember(initialFolder) {
        mutableStateOf(
            if (initialFolder != null) ReelClassifier.decodeStringList(initialFolder.tagsJson)
            else emptyList()
        )
    }
    var tagInput by remember { mutableStateOf("") }
    var isContentFolder by remember(initialFolder) { mutableStateOf(initialFolder?.isContentFolder ?: false) }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#").trim()
        if (clean.isNotBlank() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isEditing) "Edit Folder" else "New Folder",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    if (isEditing && initialFolder != null && !initialFolder.isDefault && onDelete != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onDelete(initialFolder) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete Folder",
                                tint = StatusError,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Delete", color = StatusError, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.pillBg,
                        unfocusedContainerColor = colors.pillBg,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Color picker row
                Text(
                    text = "Color",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FolderDefaults.AVAILABLE_COLORS.forEach { hex ->
                        val c = parseFolderColor(hex)
                        val selected = colorHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) (if (isDarkTheme) Color.White else Color.Black) else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { colorHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Icon picker row
                Text(
                    text = "Icon",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeColor = parseFolderColor(colorHex)
                    FolderDefaults.AVAILABLE_ICON_KEYS.forEach { key ->
                        val selected = iconKey == key
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) activeColor.copy(alpha = 0.22f) else colors.pillBg)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) activeColor else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { iconKey = key },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = folderIconFor(key),
                                contentDescription = key,
                                tint = if (selected) activeColor else colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Assigned general tags section
                Text(
                    text = "Assigned Tags (used for auto-routing)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        placeholder = { Text("Add a general tag (e.g. AI)", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addTagFromInput() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.pillBg,
                            unfocusedContainerColor = colors.pillBg,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.accent,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { addTagFromInput() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, contentDescription = "Add Tag", tint = Color.White)
                        }
                    }
                }

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = parseFolderColor(colorHex).copy(alpha = 0.16f),
                                border = BorderStroke(0.8.dp, parseFolderColor(colorHex).copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "#$tag",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove $tag",
                                        tint = colors.textMuted,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clickable { tags = tags.filterNot { it == tag } }
                                    )
                                }
                            }
                        }
                    }
                }

                // Content-only folder toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Content-status folder",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Auto-route visual/meme/no-speech reels here",
                            fontSize = 10.5.sp,
                            color = colors.textMuted
                        )
                    }
                    Switch(
                        checked = isContentFolder,
                        onCheckedChange = { isContentFolder = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF14B8A6)
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                    Button(
                        onClick = {
                            if (tagInput.isNotBlank()) addTagFromInput()
                            onSave(name.trim(), iconKey, colorHex, tags, isContentFolder)
                        },
                        enabled = name.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isEditing) "Save" else "Create", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Dialog for moving one or multiple reels into a target folder.
 */
@Composable
fun MoveToFolderDialog(
    title: String = "Move to Folder",
    folders: List<FolderEntity>,
    folderCounts: Map<Long, Int>,
    currentFolderId: Long?,
    colors: NeumorphicColors,
    onSelectFolder: (Long) -> Unit,
    onCreateNewFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.pillBg,
                        border = BorderStroke(0.8.dp, colors.border),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onDismiss()
                                onCreateNewFolder()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                            Text("New", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        val isCurrent = currentFolderId == folder.id
                        val tint = parseFolderColor(folder.colorHex)
                        val count = folderCounts[folder.id] ?: 0
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCurrent) tint.copy(alpha = 0.16f) else colors.pillBg,
                            border = BorderStroke(
                                if (isCurrent) 1.2.dp else 0.7.dp,
                                if (isCurrent) tint else colors.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectFolder(folder.id)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(tint.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = folderIconFor(folder.iconKey),
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (folder.isContentFolder) "$count reel${if (count == 1) "" else "s"} • Content folder" else "$count reel${if (count == 1) "" else "s"}",
                                        fontSize = 10.5.sp,
                                        color = colors.textMuted
                                    )
                                }
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Current folder",
                                        tint = tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Close", color = colors.textSecondary)
                }
            }
        }
    }
}
