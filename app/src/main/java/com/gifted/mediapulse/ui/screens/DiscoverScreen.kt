package com.gifted.mediapulse.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.R
import com.gifted.mediapulse.data.model.ActiveDownloadState
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.downloadKeyFor
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.playback.PlaybackUiState
import com.gifted.mediapulse.ui.components.DownloadChoiceDialog
import com.gifted.mediapulse.ui.components.StreamChoiceDialog
import com.gifted.mediapulse.ui.components.TrackListItem
import com.gifted.mediapulse.ui.viewmodel.DiscoverUiState

private val QuickExplorePrompts = listOf(
    "Spectre - Alan walker",
    "Believe Me - Prince Indah",
    "Memories - Maroon 5",
    "Nareiyo - Leshao Leshao",
)

@Composable
fun DiscoverScreen(
    discoverState: DiscoverUiState,
    searchHistory: List<String>,
    downloadedTrackIds: Set<String>,
    downloadedVideoTrackIds: Set<String> = emptySet(),
    activeDownloads: Map<String, ActiveDownloadState>,
    playbackState: PlaybackUiState,
    bottomInsetPadding: Int,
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val detectedYouTubeId = remember(discoverState.query) {
        McowAudioApiClient.extractYouTubeVideoId(discoverState.query)
    }
    var streamChoiceTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var downloadChoiceTrack by remember { mutableStateOf<AudioTrack?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = (24 + bottomInsetPadding).dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Expressive Studio Banner
            item(key = "hero_banner") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_studio_hero_1797486239353),
                            contentDescription = "MediaPulse YouTube Media Studio",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.62f),
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                        ),
                                    ),
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "YOUTUBE MEDIA",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Search or Paste Any Link",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "Supports keywords, youtu.be, Shorts, Music & watch links",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Search / URL Bar
            item(key = "search_bar") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = discoverState.query,
                            onValueChange = onQueryChanged,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_input_field"),
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.search_hint),
                                    maxLines = 1,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (detectedYouTubeId != null) {
                                        Icons.Rounded.Link
                                    } else {
                                        Icons.Rounded.Search
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            trailingIcon = {
                                if (discoverState.query.isNotEmpty()) {
                                    IconButton(
                                        onClick = onClearSearch,
                                        modifier = Modifier.testTag("clear_search_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.clear_search),
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clip = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().trim()
                                            if (clip.isNotBlank()) {
                                                onQueryChanged(clip)
                                                onSearch(clip)
                                            }
                                        },
                                        modifier = Modifier.testTag("youtube_paste_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = "Paste YouTube URL or query",
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    focusManager.clearFocus()
                                    onSearch(null)
                                },
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            ),
                        )

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onSearch(null)
                            },
                            enabled = discoverState.query.isNotBlank() && !discoverState.isLoading,
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                            modifier = Modifier.testTag("search_submit_button"),
                        ) {
                            Text(if (detectedYouTubeId != null) "Fetch" else stringResource(R.string.search_button))
                        }
                    }

                    AnimatedVisibility(visible = detectedYouTubeId != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "YouTube link detected ($detectedYouTubeId) • Ready to fetch audio",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            }

            // Quick Discovery Prompts
            if (!discoverState.hasSearched || discoverState.results.isEmpty()) {
                item(key = "quick_prompts") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Quick Searches",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            QuickExplorePrompts.forEach { prompt ->
                                SuggestionChip(
                                    onClick = {
                                        focusManager.clearFocus()
                                        onSearch(prompt)
                                    },
                                    label = { Text(prompt) },
                                    shape = RoundedCornerShape(50),
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Recent Searches
            if (searchHistory.isNotEmpty() && !discoverState.isLoading && discoverState.results.isEmpty()) {
                item(key = "recent_searches") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Recent Searches",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onClearHistory) {
                                Text("Clear all")
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            searchHistory.forEach { pastQuery ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                focusManager.clearFocus()
                                                onSearch(pastQuery)
                                            }
                                            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (McowAudioApiClient.isYouTubeUrl(pastQuery)) {
                                                Icons.Rounded.Link
                                            } else {
                                                Icons.Rounded.History
                                            },
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = pastQuery,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { onDeleteHistoryItem(pastQuery) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove recent search",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Loading / Error / Results / Empty States
            when {
                discoverState.isLoading -> {
                    item(key = "loading_state") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                val baseMsg = if (detectedYouTubeId != null) {
                                    "Resolving YouTube media…"
                                } else {
                                    "Searching media catalogue…"
                                }
                                Text(
                                    text = if (discoverState.attempt > 1) {
                                        "Retrying (attempt ${discoverState.attempt}/${discoverState.maxAttempts})…"
                                    } else {
                                        baseMsg
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }

                discoverState.errorMessage != null -> {
                    item(key = "error_state") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = discoverState.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                )
                                FilledTonalButton(onClick = { onSearch(null) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.retry))
                                }
                            }
                        }
                    }
                }

                discoverState.hasSearched && discoverState.results.isEmpty() -> {
                    item(key = "no_results") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = "No audio matches found",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Try different keywords or paste a YouTube link directly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                discoverState.results.isNotEmpty() -> {
                    item(key = "results_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${discoverState.results.size} Result${if (discoverState.results.size > 1) "s" else ""}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Tap track to stream audio or video",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = { onPlayAllResults(discoverState.results, false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("discover_play_all_button"),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Play All")
                                }
                                FilledTonalButton(
                                    onClick = { onPlayAllResults(discoverState.results, true) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("discover_shuffle_button"),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Shuffle")
                                }
                            }
                        }
                    }

                    items(discoverState.results, key = { it.id }) { track ->
                        val isCurrent = playbackState.currentTrack?.id == track.id
                        TrackListItem(
                            track = track,
                            isCurrentTrack = isCurrent,
                            isPlaying = isCurrent && playbackState.isPlaying,
                            isAudioDownloaded = downloadedTrackIds.contains(track.id),
                            isVideoDownloaded = downloadedVideoTrackIds.contains(track.id),
                            downloadStates = listOfNotNull(
                                activeDownloads[downloadKeyFor(track.id, DownloadMediaType.AUDIO)],
                                activeDownloads[downloadKeyFor(track.id, DownloadMediaType.VIDEO)],
                            ),
                            onPlayClick = {
                                if (McowAudioApiClient.isYouTubeUrl(track.sourceUrl)) {
                                    streamChoiceTrack = track
                                } else {
                                    onPlayTrack(track, discoverState.results)
                                }
                            },
                            onDownloadClick = {
                                if (McowAudioApiClient.isYouTubeUrl(track.sourceUrl)) {
                                    downloadChoiceTrack = track
                                } else {
                                    onDownloadTrack(track)
                                }
                            },
                            onActiveDownloadClick = {
                                if (McowAudioApiClient.isYouTubeUrl(track.sourceUrl)) {
                                    // Chooser: start the other type or
                                    // cancel this one, per media type.
                                    downloadChoiceTrack = track
                                } else {
                                    onCancelDownload(track.id)
                                }
                            },
                            onPlayNextClick = { onPlayNext(track) },
                            onAddToQueueClick = { onAddToQueue(track) },
                            onExportMusicClick = { onExportMusic(track) },
                            onShareClick = { onShareTrack(track) },
                        )
                    }
                }

                else -> {
                    item(key = "empty_discover") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp),
                                )
                                Text(
                                    text = stringResource(R.string.empty_discover_title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = stringResource(R.string.empty_discover_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
        streamChoiceTrack?.let { track ->
            StreamChoiceDialog(
                track = track,
                onStreamAudio = {
                    streamChoiceTrack = null
                    onPlayTrack(track, discoverState.results)
                },
                onStreamVideo = { quality ->
                    streamChoiceTrack = null
                    onStreamVideo(track, quality)
                },
                onDismiss = { streamChoiceTrack = null },
                onFetchAvailableQualities = onFetchAvailableQualities,
            )
        }

        downloadChoiceTrack?.let { track ->
            DownloadChoiceDialog(
                track = track,
                isAudioDownloaded = downloadedTrackIds.contains(track.id),
                isVideoDownloaded = downloadedVideoTrackIds.contains(track.id),
                audioDownloadState = activeDownloads[
                    downloadKeyFor(track.id, DownloadMediaType.AUDIO)
                ],
                videoDownloadState = activeDownloads[
                    downloadKeyFor(track.id, DownloadMediaType.VIDEO)
                ],
                onCancelDownload = { key ->
                    downloadChoiceTrack = null
                    onCancelDownload(key)
                },
                onDownloadAudio = {
                    downloadChoiceTrack = null
                    onDownloadTrack(track)
                },
                onDownloadVideo = { quality ->
                    downloadChoiceTrack = null
                    onDownloadVideo(track, quality)
                },
                onDismiss = { downloadChoiceTrack = null },
                onFetchAvailableQualities = onFetchAvailableQualities,
            )
        }

    }
}
