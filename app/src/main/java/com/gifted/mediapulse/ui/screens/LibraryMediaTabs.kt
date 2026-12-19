package com.gifted.mediapulse.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.data.local.VideoProgressEntity
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DeviceFolder
import com.gifted.mediapulse.data.model.FolderEntry
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.playback.PlaybackUiState
import com.gifted.mediapulse.ui.components.TrackListItem
import com.gifted.mediapulse.ui.components.formatBytes
import com.gifted.mediapulse.ui.components.formatDurationMs
import com.gifted.mediapulse.ui.viewmodel.FolderBrowserState

internal fun LazyListScope.videoLibraryTabItems(
    videos: List<VideoItem>,
    hasVideoPermission: Boolean,
    onScanDeviceVideos: () -> Unit,
    filterQuery: String,
    onFilterQueryChanged: (String) -> Unit,
    onPickVideoFiles: () -> Unit,
    onOpenFolder: () -> Unit,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    onRemoveVideo: (VideoItem) -> Unit,
    onDeleteDeviceVideo: (VideoItem) -> Unit,
    onLoadThumbnail: suspend (String) -> Bitmap?,
    showActions: Boolean = true,
    emptyTitle: String? = null,
    emptyText: String? = null,
    selectionMode: Boolean = false,
    selectedVideoUris: Set<String> = emptySet(),
    onToggleSelectVideo: (VideoItem) -> Unit = {},
    onLongPressVideo: (VideoItem) -> Unit = {},
) {
    if (showActions) {
    item(key = "video_actions_row") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(
                onClick = onScanDeviceVideos,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_scan_videos_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VideoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (hasVideoPermission) "Rescan Device" else "Scan Device Videos")
            }
            FilledTonalButton(
                onClick = onPickVideoFiles,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_pick_videos_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pick Video Files")
            }
        }
            FilledTonalButton(
                onClick = onOpenFolder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_open_folder_shortcut"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open Folder")
            }
        }
    }
    }

    if (videos.isNotEmpty() || filterQuery.isNotEmpty()) {
        item(key = "video_filter") {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = onFilterQueryChanged,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Filter videos…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(onClick = { onFilterQueryChanged("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear filter")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        }
    }

    if (videos.isEmpty()) {
        item(key = "empty_videos") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = emptyTitle
                            ?: if (hasVideoPermission) "No Videos Yet" else "No Device Videos Loaded",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = emptyText ?: if (hasVideoPermission) {
                            "Videos you download in the app appear here (Movies/MediaPulse), along with all videos on your device. You can also tap Pick Video Files or Open Folder."
                        } else {
                            "Tap Scan Device Videos above and allow video access to see all videos on your phone here, just like device audio. Videos you download in the app appear here too."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    } else {
        items(videos, key = { "vid_${it.uri}" }) { video ->
            VideoLibraryCard(
                video = video,
                onClick = { onPlayVideo(video, videos) },
                onRemoveClick = if (video.id.startsWith("vid_")) ({ onRemoveVideo(video) }) else null,
                onDeleteDeviceClick = { onDeleteDeviceVideo(video) },
                onLoadThumbnail = onLoadThumbnail,
                isSelected = video.uri in selectedVideoUris,
                selectionMode = selectionMode,
                onToggleSelect = { onToggleSelectVideo(video) },
                onLongClick = { onLongPressVideo(video) },
            )
        }
    }
}

internal fun LazyListScope.folderBrowserTabItems(
    folders: List<DeviceFolder>,
    folderState: FolderBrowserState,
    videoProgressMap: Map<String, VideoProgressEntity>,
    playbackState: PlaybackUiState,
    onOpenNewFolder: () -> Unit,
    onBrowseFolder: (DeviceFolder) -> Unit,
    onRemoveFolder: (DeviceFolder) -> Unit,
    onOpenSubFolder: (FolderEntry.SubFolder) -> Unit,
    onNavigateUp: () -> Unit,
    onCloseFolder: () -> Unit,
    onPlayVideo: (VideoItem, List<VideoItem>) -> Unit,
    onDeleteDeviceVideo: (VideoItem) -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onDeleteDeviceTrack: (AudioTrack) -> Unit,
    onLoadThumbnail: suspend (String) -> Bitmap?,
    groupedFolders: List<Pair<String, Int>> = emptyList(),
    onOpenGroupedFolder: (String) -> Unit = {},
    showAudioFiles: Boolean = true,
    showVideoFiles: Boolean = true,
    mediaLabel: String = "media",
    filterQuery: String = "",
    onFilterQueryChanged: (String) -> Unit = {},
    selectionMode: Boolean = false,
    selectedAudioKeys: Set<String> = emptySet(),
    selectedVideoUris: Set<String> = emptySet(),
    onToggleSelectTrack: (AudioTrack) -> Unit = {},
    onLongPressTrack: (AudioTrack) -> Unit = {},
    onToggleSelectVideo: (VideoItem) -> Unit = {},
    onLongPressVideo: (VideoItem) -> Unit = {},
) {
    val activeFolder = folderState.activeFolder
    val query = filterQuery.trim().lowercase()

    if (activeFolder == null) {
        item(key = "open_folder_cta") {
            FilledTonalButton(
                onClick = onOpenNewFolder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_open_folder_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Device Folder")
            }
        }

        val filteredFolders = if (query.isBlank()) {
            folders
        } else {
            folders.filter { it.name.lowercase().contains(query) }
        }
        val filteredGroupedFolders = if (query.isBlank()) {
            groupedFolders
        } else {
            groupedFolders.filter { it.first.lowercase().contains(query) }
        }

        if (folders.isNotEmpty() || groupedFolders.isNotEmpty() || filterQuery.isNotEmpty()) {
            item(key = "folder_filter") {
                FolderFilterField(
                    filterQuery = filterQuery,
                    onFilterQueryChanged = onFilterQueryChanged,
                    placeholder = "Filter folders…",
                )
            }
        }

        if (filteredFolders.isEmpty() && filteredGroupedFolders.isEmpty()) {
            item(key = "empty_folders") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = if (query.isNotBlank()) {
                                "No Matching Folders"
                            } else {
                                "Browse Any Device Folder"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = if (query.isNotBlank()) {
                                "No $mediaLabel folders match your filter. Clear the filter to see all folders."
                            } else {
                                "Open a specific folder on your phone to browse its subfolders and $mediaLabel files. " +
                                    "Folders from your downloaded and device $mediaLabel also appear here once you have some."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            if (filteredFolders.isNotEmpty()) {
                item(key = "opened_folders_header") {
                    Text(
                        text = "Opened folders",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            items(filteredFolders, key = { "folder_${it.treeUri}" }) { folder ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("folder_item_${folder.name}"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onBrowseFolder(folder) }
                            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Tap to open folder",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onRemoveFolder(folder) },
                            modifier = Modifier.testTag("remove_folder_${folder.name}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove folder",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (filteredGroupedFolders.isNotEmpty()) {
                item(key = "grouped_folders_header") {
                    Text(
                        text = "By folder",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                items(filteredGroupedFolders, key = { "group_folder_${it.first}" }) { (name, count) ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("folder_group_$name"),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenGroupedFolder(name) }
                                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$count ${if (mediaLabel == "audio") "audio tracks" else "videos"} • Tap to open folder",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    } else {
        item(key = "folder_browser_header") {
            BackHandler(onBack = onNavigateUp)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.testTag("folder_up_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back folder",
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        val pathText = folderState.breadcrumbs.joinToString(" › ") { it.second }
                        Text(
                            text = folderState.breadcrumbs.lastOrNull()?.second ?: activeFolder.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = pathText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onCloseFolder,
                        modifier = Modifier.testTag("folder_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close folder",
                        )
                    }
                }
            }
        }

        val visibleEntries = folderState.entries.filter { entry ->
            when (entry) {
                is FolderEntry.SubFolder ->
                    query.isBlank() || entry.name.lowercase().contains(query)
                is FolderEntry.VideoFile -> showVideoFiles && (
                    query.isBlank() ||
                        entry.video.title.lowercase().contains(query) ||
                        entry.video.folderName.lowercase().contains(query)
                    )
                is FolderEntry.AudioFile -> showAudioFiles && (
                    query.isBlank() ||
                        entry.track.title.lowercase().contains(query) ||
                        entry.track.artist.lowercase().contains(query) ||
                        entry.track.folderName.lowercase().contains(query)
                    )
            }
        }

        if (folderState.entries.isNotEmpty() || filterQuery.isNotEmpty()) {
            item(key = "folder_browser_filter") {
                FolderFilterField(
                    filterQuery = filterQuery,
                    onFilterQueryChanged = onFilterQueryChanged,
                    placeholder = "Filter this folder…",
                )
            }
        }

        if (folderState.isLoading) {
            item(key = "folder_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (visibleEntries.isEmpty()) {
            item(key = "folder_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = if (query.isNotBlank()) {
                            "No $mediaLabel files or subfolders in this folder match your filter."
                        } else {
                            "No playable $mediaLabel files or subfolders found in this folder. " +
                                "Switch the Audio/Video tab above to see the other kind."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        } else {
            val folderVideos = visibleEntries
                .filterIsInstance<FolderEntry.VideoFile>()
                .map { entry ->
                    val prog = videoProgressMap[entry.video.uri]
                    if (prog != null) {
                        entry.video.copy(
                            lastPositionMs = prog.lastPositionMs,
                            lastDurationMs = prog.durationMs,
                        )
                    } else {
                        entry.video
                    }
                }
            val folderAudios = visibleEntries
                .filterIsInstance<FolderEntry.AudioFile>()
                .map { it.track }

            items(
                items = visibleEntries,
                key = { entry ->
                    when (entry) {
                        is FolderEntry.SubFolder -> "sub_${entry.documentId}"
                        is FolderEntry.VideoFile -> "fvid_${entry.video.uri}"
                        is FolderEntry.AudioFile -> "faud_${entry.track.sourceUrl}"
                    }
                },
            ) { entry ->
                when (entry) {
                    is FolderEntry.SubFolder -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("subfolder_item_${entry.name}"),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSubFolder(entry) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    is FolderEntry.VideoFile -> {
                        val prog = videoProgressMap[entry.video.uri]
                        val merged = if (prog != null) {
                            entry.video.copy(
                                lastPositionMs = prog.lastPositionMs,
                                lastDurationMs = prog.durationMs,
                            )
                        } else {
                            entry.video
                        }
                        VideoLibraryCard(
                            video = merged,
                            onClick = { onPlayVideo(merged, folderVideos) },
                            onRemoveClick = null,
                            onDeleteDeviceClick = { onDeleteDeviceVideo(merged) },
                            onLoadThumbnail = onLoadThumbnail,
                            isSelected = merged.uri in selectedVideoUris,
                            selectionMode = selectionMode,
                            onToggleSelect = { onToggleSelectVideo(merged) },
                            onLongClick = { onLongPressVideo(merged) },
                        )
                    }

                    is FolderEntry.AudioFile -> {
                        val track = entry.track
                        val isCurrent = playbackState.currentTrack?.id == track.id
                        TrackListItem(
                            track = track,
                            isCurrentTrack = isCurrent,
                            isPlaying = isCurrent && playbackState.isPlaying,
                            isDownloaded = false,
                            downloadState = null,
                            onPlayClick = { onPlayTrack(track, folderAudios) },
                            onDownloadClick = {},
                            onCancelDownloadClick = {},
                            onPlayNextClick = { onPlayNext(track) },
                            onAddToQueueClick = { onAddToQueue(track) },
                            onShareClick = { onShareTrack(track) },
                            onDeleteDeviceFileClick = { onDeleteDeviceTrack(track) },
                            isSelected = libraryAudioSelectionKey(track) in selectedAudioKeys,
                            selectionMode = selectionMode,
                            onToggleSelect = { onToggleSelectTrack(track) },
                            onLongClick = { onLongPressTrack(track) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FolderFilterField(
    filterQuery: String,
    onFilterQueryChanged: (String) -> Unit,
    placeholder: String,
) {
    OutlinedTextField(
        value = filterQuery,
        onValueChange = onFilterQueryChanged,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (filterQuery.isNotEmpty()) {
                IconButton(onClick = { onFilterQueryChanged("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear filter")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoLibraryCard(
    video: VideoItem,
    onClick: () -> Unit,
    onRemoveClick: (() -> Unit)?,
    onDeleteDeviceClick: (() -> Unit)?,
    onLoadThumbnail: suspend (String) -> Bitmap?,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = video.uri) {
        value = onLoadThumbnail(video.uri)
    }

    val pct = video.percentPlayed
    val durationLabel = when {
        video.durationText.isNotBlank() -> video.durationText
        video.effectiveDurationMs > 0L -> formatDurationMs(video.effectiveDurationMs)
        else -> ""
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("video_item_${video.id}"),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        if (selectionMode && onToggleSelect != null) {
                            onToggleSelect()
                        } else {
                            onClick()
                        }
                    },
                    onLongClick = onLongClick,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 96.dp, height = 60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = thumbnail
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.size(30.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play video",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (durationLabel.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                        ) {
                            Text(
                                text = durationLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = buildString {
                                append(video.folderName)
                                if (video.fileSizeBytes > 0L) {
                                    append(" • ")
                                    append(formatBytes(video.fileSizeBytes))
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (pct > 0) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = if (pct >= 98) "Played • $pct%" else "$pct% played",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                if (selectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect?.invoke() },
                        modifier = Modifier.testTag("video_select_${video.id}"),
                    )
                } else if (onRemoveClick != null || onDeleteDeviceClick != null) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("video_menu_${video.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Video options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Play video") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onClick()
                                },
                            )
                            if (onRemoveClick != null) {
                                DropdownMenuItem(
                                    text = { Text("Remove from library") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Close, contentDescription = null)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRemoveClick()
                                    },
                                )
                            }
                            if (onDeleteDeviceClick != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Delete from device",
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDeleteDeviceClick()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (pct > 0) {
                LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}


/** Stable multi-select key for a library audio track. */
internal fun libraryAudioSelectionKey(track: AudioTrack): String =
    "${track.origin}_${track.id}_${track.localFilePath ?: track.sourceUrl}"
