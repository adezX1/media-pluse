package com.gifted.mediapulse.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.R
import com.gifted.mediapulse.data.model.ActiveDownloadState
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.DownloadStatus
import com.gifted.mediapulse.data.model.TrackOrigin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackListItem(
    track: AudioTrack,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    /** Audio of this item is saved offline (its own tick). */
    isAudioDownloaded: Boolean,
    /** Video of this item is saved (its own tick, independent). */
    isVideoDownloaded: Boolean = false,
    /** Active/queued downloads for this item, per media type. */
    downloadStates: List<ActiveDownloadState> = emptyList(),
    /** Whether this row offers downloading at all (online/YouTube). */
    canDownload: Boolean = true,
    onPlayClick: () -> Unit,
    /** Opens download options; usable even when one type is saved. */
    onDownloadClick: () -> Unit,
    /**
     * Tapping the progress ring: opens download options when those
     * exist (so the other type can start / this one can cancel from
     * the chooser), otherwise cancels the active download.
     */
    onActiveDownloadClick: () -> Unit = onDownloadClick,
    onPlayNextClick: () -> Unit,
    onAddToQueueClick: () -> Unit,
    onDeleteDownloadClick: (() -> Unit)? = null,
    onExportMusicClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onRemoveDeviceImportClick: (() -> Unit)? = null,
    onDeleteDeviceFileClick: (() -> Unit)? = null,
    /** Multi-select (Library): highlight + checkbox, tap toggles. */
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        isCurrentTrack -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        else -> MaterialTheme.colorScheme.surface
    }
    val borderStroke = when {
        isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isCurrentTrack -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("track_item_${track.id}"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = borderStroke,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        if (selectionMode && onToggleSelect != null) {
                            onToggleSelect()
                        } else {
                            onPlayClick()
                        }
                    },
                    onLongClick = onLongClick,
                )
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                thumbnailUrl = track.thumbnailUrl,
                contentDescription = track.title,
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(12.dp),
                isPlaying = isPlaying,
                showEqualizerOverlay = isCurrentTrack,
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrentTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (track.durationText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = track.durationText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (track.origin == TrackOrigin.DEVICE) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = "DEVICE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (track.fileSizeBytes > 0L) {
                        Text(
                            text = formatBytes(track.fileSizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (track.viewsText.isNotBlank()) {
                        Text(
                            text = track.viewsText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            when {
                selectionMode -> {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect?.invoke() },
                        modifier = Modifier.testTag("track_select_${track.id}"),
                    )
                }

                track.origin == TrackOrigin.DEVICE -> {
                    IconButton(
                        onClick = onPlayClick,
                        modifier = Modifier.testTag("device_badge_${track.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = "Device audio file",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                downloadStates.any { it.isActive } -> {
                    val activeStates = downloadStates.filter { it.isActive }
                    val shownState = activeStates.firstOrNull {
                        it.status == DownloadStatus.DOWNLOADING
                    } ?: activeStates.first()
                    IconButton(
                        onClick = onActiveDownloadClick,
                        modifier = Modifier.testTag("active_download_${track.id}"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val progress = shownState.progress
                            if (progress != null &&
                                shownState.status == DownloadStatus.DOWNLOADING
                            ) {
                                CircularProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = when {
                                    activeStates.size > 1 ->
                                        "Downloading audio and video — tap for download options"
                                    shownState.status == DownloadStatus.QUEUED ->
                                        "Download queued — tap for download options"
                                    shownState.mediaType == DownloadMediaType.VIDEO ->
                                        "Downloading video — tap for download options"
                                    else ->
                                        "Downloading audio — tap for download options"
                                },
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                isAudioDownloaded || isVideoDownloaded -> {
                    // Tick shows what is saved, but the button stays
                    // usable: tapping opens download options so the
                    // other media type (or a re-download) is reachable.
                    IconButton(
                        onClick = onDownloadClick,
                        modifier = Modifier.testTag("downloaded_badge_${track.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = when {
                                isAudioDownloaded && isVideoDownloaded ->
                                    "Audio and video downloaded — tap for download options"
                                isVideoDownloaded ->
                                    "Video downloaded — tap to download audio"
                                else ->
                                    "Audio downloaded — tap to download video"
                            },
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                else -> {
                    IconButton(
                        onClick = onDownloadClick,
                        modifier = Modifier.testTag("download_button_${track.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.download_track),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            if (!selectionMode) Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("track_menu_${track.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Track options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Play next") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onPlayNextClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.add_to_queue)) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onAddToQueueClick()
                        },
                    )
                    if (canDownload && track.origin != TrackOrigin.DEVICE) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (isAudioDownloaded || isVideoDownloaded ||
                                        downloadStates.any { it.isActive }
                                    ) {
                                        "Download audio / video"
                                    } else {
                                        stringResource(R.string.download_track)
                                    },
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onDownloadClick()
                            },
                        )
                    }
                    if (isAudioDownloaded && onExportMusicClick != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_music)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.LibraryMusic, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onExportMusicClick()
                            },
                        )
                    }
                    if ((isAudioDownloaded || track.origin == TrackOrigin.DEVICE) && onShareClick != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.share_audio)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onShareClick()
                            },
                        )
                    }
                    if (isAudioDownloaded && onDeleteDownloadClick != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.delete_download),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteDownloadClick()
                            },
                        )
                    }
                    if (track.origin == TrackOrigin.DEVICE && track.id.startsWith("import_") && onRemoveDeviceImportClick != null) {
                        DropdownMenuItem(
                            text = {
                                Text(text = "Remove from library")
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRemoveDeviceImportClick()
                            },
                        )
                    }
                    if (track.origin == TrackOrigin.DEVICE && onDeleteDeviceFileClick != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete from device",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteDeviceFileClick()
                            },
                        )
                    }
                }
            }
        }
    }
}
