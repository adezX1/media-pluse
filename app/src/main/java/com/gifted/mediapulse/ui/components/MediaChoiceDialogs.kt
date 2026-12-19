package com.gifted.mediapulse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import kotlinx.coroutines.CancellationException

/**
 * Two-step chooser shown when a YouTube search result is tapped.
 *
 * Step 1 shows only "Stream audio" / "Stream video". Audio plays
 * immediately (mcow, yt fallback). Only after "Stream video" is
 * tapped does step 2 open: a quality-selection screen listing the
 * qualities available for that video (fetched then, not before).
 * Tapping a quality starts streaming at that quality.
 */
@Composable
fun StreamChoiceDialog(
    track: AudioTrack,
    onStreamAudio: () -> Unit,
    onStreamVideo: (quality: String) -> Unit,
    onDismiss: () -> Unit,
    onFetchAvailableQualities: suspend (AudioTrack) -> List<String> = { emptyList() },
) {
    MediaChoiceDialog(
        track = track,
        prompt = "How do you want to play this?",
        audioLabel = "Stream audio",
        videoLabel = "Stream video",
        videoIcon = Icons.Rounded.Movie,
        qualityPrompt = "Stream video — choose a quality",
        onAudio = onStreamAudio,
        onVideoQuality = onStreamVideo,
        onDismiss = onDismiss,
        onFetchAvailableQualities = onFetchAvailableQualities,
    )
}

/**
 * Two-step chooser shown when the download button on a YouTube
 * search result is tapped.
 *
 * Step 1 shows only "Download audio" / "Download video". Audio
 * downloads immediately (mcow, yt fallback). Only after
 * "Download video" is tapped does step 2 open: the same
 * quality-selection screen as streaming. Tapping a quality starts
 * the download at that quality.
 */
@Composable
fun DownloadChoiceDialog(
    track: AudioTrack,
    onDownloadAudio: () -> Unit,
    onDownloadVideo: (quality: String) -> Unit,
    onDismiss: () -> Unit,
    onFetchAvailableQualities: suspend (AudioTrack) -> List<String> = { emptyList() },
) {
    MediaChoiceDialog(
        track = track,
        prompt = "What do you want to download?",
        audioLabel = "Download audio",
        videoLabel = "Download video",
        videoIcon = Icons.Rounded.Download,
        qualityPrompt = "Download video — choose a quality",
        onAudio = onDownloadAudio,
        onVideoQuality = onDownloadVideo,
        onDismiss = onDismiss,
        onFetchAvailableQualities = onFetchAvailableQualities,
    )
}

private enum class ChoiceStep {
    CHOICE,
    QUALITY,
}

@Composable
private fun MediaChoiceDialog(
    track: AudioTrack,
    prompt: String,
    audioLabel: String,
    videoLabel: String,
    videoIcon: ImageVector,
    qualityPrompt: String,
    onAudio: () -> Unit,
    onVideoQuality: (quality: String) -> Unit,
    onDismiss: () -> Unit,
    onFetchAvailableQualities: suspend (AudioTrack) -> List<String>,
) {
    var step by remember(track.id) { mutableStateOf(ChoiceStep.CHOICE) }

    AlertDialog(
        // Back / tap-outside on the quality step returns to step 1;
        // on step 1 it dismisses. Cancel always dismisses outright.
        onDismissRequest = {
            if (step == ChoiceStep.QUALITY) {
                step = ChoiceStep.CHOICE
            } else {
                onDismiss()
            }
        },
        title = {
            Text(
                text = track.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            when (step) {
                ChoiceStep.CHOICE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onAudio,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("media_choice_audio"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(audioLabel)
                        }
                        OutlinedButton(
                            onClick = { step = ChoiceStep.QUALITY },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("media_choice_video"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = videoIcon,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(videoLabel)
                        }
                    }
                }

                ChoiceStep.QUALITY -> {
                    VideoQualityStep(
                        track = track,
                        qualityPrompt = qualityPrompt,
                        onFetchAvailableQualities = onFetchAvailableQualities,
                        onQualitySelected = onVideoQuality,
                        onBack = { step = ChoiceStep.CHOICE },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("media_choice_cancel"),
            ) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Step 2: quality selection for one video. Fetches the video's
 * availableQualities when this step opens, preselects/highlights
 * 720p (or the best quality at/below it, else the best overall),
 * and starts on tap. If the fetch fails or reports nothing, the
 * standard 240p/480p/720p/1080p list is shown with a short note;
 * the API still falls back to the best available quality.
 */
@Composable
private fun VideoQualityStep(
    track: AudioTrack,
    qualityPrompt: String,
    onFetchAvailableQualities: suspend (AudioTrack) -> List<String>,
    onQualitySelected: (quality: String) -> Unit,
    onBack: () -> Unit,
) {
    var isLoading by remember(track.id) { mutableStateOf(true) }
    var qualities by remember(track.id) { mutableStateOf<List<String>>(emptyList()) }
    var usedFallback by remember(track.id) { mutableStateOf(false) }

    LaunchedEffect(track.id) {
        isLoading = true
        try {
            val fetched = onFetchAvailableQualities(track)
                .map { it.trim().lowercase() }
                .filter { it in YtGiftedApiClient.KNOWN_QUALITIES }
                .distinct()
                .sortedBy { YtGiftedApiClient.qualityHeight(it) }
            if (fetched.isEmpty()) {
                qualities = YtGiftedApiClient.FALLBACK_QUALITIES
                usedFallback = true
            } else {
                qualities = fetched
                usedFallback = false
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            qualities = YtGiftedApiClient.FALLBACK_QUALITIES
            usedFallback = true
        } finally {
            isLoading = false
        }
    }

    val preferred = remember(qualities) {
        YtGiftedApiClient.preferredQuality(qualities)
    }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag("media_choice_back"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Back")
            }
            Text(
                text = qualityPrompt,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }

        if (isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Loading available qualities…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            if (usedFallback) {
                Text(
                    text = "Couldn't load this video's qualities, so here are the standard ones. " +
                        "If a quality is unavailable, the best available is used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Available for this video. Tap a quality to start.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            qualities.forEach { quality ->
                val isPreferred = quality == preferred
                if (isPreferred) {
                    Button(
                        onClick = { onQualitySelected(quality) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("media_choice_quality_$quality"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("$quality • Recommended")
                    }
                } else {
                    OutlinedButton(
                        onClick = { onQualitySelected(quality) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("media_choice_quality_$quality"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(quality)
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
