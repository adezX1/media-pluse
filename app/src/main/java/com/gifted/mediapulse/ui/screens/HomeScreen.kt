package com.gifted.mediapulse.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.data.model.ActiveDownloadState
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.TikTokSaveProgress
import com.gifted.mediapulse.playback.PlaybackUiState
import com.gifted.mediapulse.ui.viewmodel.DiscoverUiState
import com.gifted.mediapulse.ui.viewmodel.TikTokUiState

enum class HomeSourceTab {
    YOUTUBE,
    TIKTOK,
}

@Composable
fun HomeScreen(
    isOnline: Boolean,
    discoverState: DiscoverUiState,
    tikTokState: TikTokUiState,
    tikTokSaveProgress: TikTokSaveProgress?,
    searchHistory: List<String>,
    downloadedTrackIds: Set<String>,
    downloadedVideoTrackIds: Set<String> = emptySet(),
    activeDownloads: Map<String, ActiveDownloadState>,
    playbackState: PlaybackUiState,
    bottomInsetPadding: Int,
    onOpenLibrary: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onSearch: (String?) -> Unit,
    onClearSearch: () -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayAllResults: (List<AudioTrack>, Boolean) -> Unit,
    onDownloadTrack: (AudioTrack) -> Unit,
    onStreamVideo: (AudioTrack, String) -> Unit = { _, _ -> },
    onDownloadVideo: (AudioTrack, String) -> Unit = { _, _ -> },
    onFetchAvailableQualities: suspend (AudioTrack) -> List<String> = { emptyList() },
    onCancelDownload: (String) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onExportMusic: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onTikTokUrlChanged: (String) -> Unit,
    onFetchTikTokPost: (String?) -> Unit,
    onClearTikTokPost: () -> Unit,
    onSetTikTokVideoPreview: (Boolean) -> Unit,
    onSetTikTokHdVideo: (Boolean) -> Unit,
    onTogglePhotoSelection: (Int) -> Unit,
    onSelectAllPhotos: () -> Unit,
    onDeselectAllPhotos: () -> Unit,
    onDownloadSelectedPhotos: () -> Unit,
    onDownloadSinglePhoto: (Int) -> Unit,
    onDownloadTikTokVideo: (Boolean) -> Unit,
    onOpenTikTokProPlayer: () -> Unit,
    onStreamTikTokAudio: () -> Unit,
    onDownloadTikTokAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Default source tab is YouTube as requested
    var activeTab by rememberSaveable { mutableStateOf(HomeSourceTab.YOUTUBE) }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Orion Store-inspired header & segmented pill tab switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Text(
                        text = "MediaPulse",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = if (activeTab == HomeSourceTab.YOUTUBE) "YouTube Hub" else "TikTok Saver",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Segmented Pill Switcher (YouTube | TikTok)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SourcePillTab(
                        label = "YouTube",
                        icon = Icons.Rounded.MusicNote,
                        selected = activeTab == HomeSourceTab.YOUTUBE,
                        onClick = { activeTab = HomeSourceTab.YOUTUBE },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_tab_youtube"),
                    )
                    SourcePillTab(
                        label = "TikTok",
                        icon = Icons.Rounded.VideoLibrary,
                        selected = activeTab == HomeSourceTab.TIKTOK,
                        onClick = { activeTab = HomeSourceTab.TIKTOK },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_tab_tiktok"),
                    )
                }
            }

            AnimatedVisibility(
                visible = !isOnline,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_offline_banner"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = "Offline",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "You're offline",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = "Saved & device tracks ready in Library",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                            )
                        }
                        TextButton(
                            onClick = onOpenLibrary,
                            modifier = Modifier.testTag("offline_open_library_button"),
                        ) {
                            Text("Library")
                        }
                    }
                }
            }
        }

        Crossfade(
            targetState = activeTab,
            label = "home_source_crossfade",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { tab ->
            when (tab) {
                HomeSourceTab.YOUTUBE -> DiscoverScreen(
                    discoverState = discoverState,
                    searchHistory = searchHistory,
                    downloadedTrackIds = downloadedTrackIds,
                    downloadedVideoTrackIds = downloadedVideoTrackIds,
                    activeDownloads = activeDownloads,
                    playbackState = playbackState,
                    bottomInsetPadding = bottomInsetPadding,
                    onQueryChanged = onQueryChanged,
                    onSearch = onSearch,
                    onClearSearch = onClearSearch,
                    onDeleteHistoryItem = onDeleteHistoryItem,
                    onClearHistory = onClearHistory,
                    onPlayTrack = onPlayTrack,
                    onPlayAllResults = onPlayAllResults,
                    onDownloadTrack = onDownloadTrack,
                    onStreamVideo = onStreamVideo,
                    onDownloadVideo = onDownloadVideo,
                    onFetchAvailableQualities = onFetchAvailableQualities,
                    onCancelDownload = onCancelDownload,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onExportMusic = onExportMusic,
                    onShareTrack = onShareTrack,
                )

                HomeSourceTab.TIKTOK -> TikTokScreen(
                    tikTokState = tikTokState,
                    saveProgress = tikTokSaveProgress,
                    bottomInsetPadding = bottomInsetPadding,
                    onUrlChanged = onTikTokUrlChanged,
                    onFetchPost = onFetchTikTokPost,
                    onClearPost = onClearTikTokPost,
                    onSetVideoPreview = onSetTikTokVideoPreview,
                    onSetHdVideo = onSetTikTokHdVideo,
                    onTogglePhotoSelection = onTogglePhotoSelection,
                    onSelectAllPhotos = onSelectAllPhotos,
                    onDeselectAllPhotos = onDeselectAllPhotos,
                    onDownloadSelectedPhotos = onDownloadSelectedPhotos,
                    onDownloadSinglePhoto = onDownloadSinglePhoto,
                    onDownloadVideo = onDownloadTikTokVideo,
                    onOpenProPlayer = onOpenTikTokProPlayer,
                    onStreamAudio = onStreamTikTokAudio,
                    onDownloadAudio = onDownloadTikTokAudio,
                )
            }
        }
    }
}

@Composable
private fun SourcePillTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "source_tab_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "source_tab_fg",
    )

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = contentColor,
            )
        }
    }
}
