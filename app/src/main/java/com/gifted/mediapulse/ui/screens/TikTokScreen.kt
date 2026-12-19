package com.gifted.mediapulse.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.gifted.mediapulse.R
import com.gifted.mediapulse.data.model.TikTokPost
import com.gifted.mediapulse.data.model.TikTokSaveProgress
import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import com.gifted.mediapulse.data.network.TikWmApiClient
import com.gifted.mediapulse.ui.viewmodel.TikTokUiState

@Composable
fun TikTokScreen(
    tikTokState: TikTokUiState,
    saveProgress: TikTokSaveProgress?,
    bottomInsetPadding: Int,
    onUrlChanged: (String) -> Unit,
    onFetchPost: (String?) -> Unit,
    onClearPost: () -> Unit,
    onSetVideoPreview: (Boolean) -> Unit,
    onSetHdVideo: (Boolean) -> Unit,
    onTogglePhotoSelection: (Int) -> Unit,
    onSelectAllPhotos: () -> Unit,
    onDeselectAllPhotos: () -> Unit,
    onDownloadSelectedPhotos: () -> Unit,
    onDownloadSinglePhoto: (Int) -> Unit,
    onDownloadVideo: (Boolean) -> Unit,
    onOpenProPlayer: () -> Unit,
    onStreamAudio: () -> Unit,
    onDownloadAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var previewPhotoStartIndex by remember { mutableStateOf<Int?>(null) }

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
            // Header
            item(key = "tiktok_header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "TikTok Media Saver",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "Preview & download watermark-free videos, photo slides, and audio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // URL Input & Paste / Fetch Controls
            item(key = "tiktok_url_input") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = tikTokState.urlInput,
                        onValueChange = onUrlChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tiktok_url_field"),
                        placeholder = { Text("Paste TikTok video or photo slide link…") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        trailingIcon = {
                            if (tikTokState.urlInput.isNotEmpty()) {
                                IconButton(onClick = onClearPost) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear URL",
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clipText = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().trim()
                                        if (clipText.isNotBlank()) {
                                            onUrlChanged(clipText)
                                            onFetchPost(clipText)
                                        }
                                    },
                                    modifier = Modifier.testTag("tiktok_paste_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = "Paste TikTok link",
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                focusManager.clearFocus()
                                onFetchPost(null)
                            },
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onFetchPost(null)
                        },
                        enabled = tikTokState.urlInput.isNotBlank() && !tikTokState.isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tiktok_fetch_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (tikTokState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Fetching Media…")
                        } else {
                            Text("Load TikTok Media")
                        }
                    }
                }
            }

            // Active Save Progress Banner
            if (saveProgress != null) {
                item(key = "tiktok_save_progress") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = saveProgress.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            val pct = saveProgress.progress
                            if (pct != null) {
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            // Error State
            if (tikTokState.errorMessage != null) {
                item(key = "tiktok_error") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = tikTokState.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            FilledTonalButton(onClick = { onFetchPost(null) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
            }

            // Resolved Post Content
            val post = tikTokState.post
            if (post != null) {
                // Creator Header
                item(key = "tiktok_post_info") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AsyncImage(
                                    model = post.authorAvatarUrl.ifBlank { null },
                                    contentDescription = post.authorName,
                                    placeholder = painterResource(R.drawable.img_vinyl_placeholder_1797486239848),
                                    error = painterResource(R.drawable.img_vinyl_placeholder_1797486239848),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = post.authorName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (post.authorHandle.isNotBlank()) {
                                        Text(
                                            text = post.authorHandle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = if (post.isSlideshow) "${post.slideImages.size} PHOTOS" else "VIDEO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Text(
                                text = post.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Video Preview & Download Section
                if (!post.isSlideshow && (post.videoUrl != null || post.hdVideoUrl != null)) {
                    item(key = "tiktok_video_section") {
                        val activeStreamUrl = if (tikTokState.useHdVideo && !post.hdVideoUrl.isNullOrBlank()) {
                            post.hdVideoUrl
                        } else {
                            post.videoUrl ?: post.hdVideoUrl.orEmpty()
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VideoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = "Video Stream & Download",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                    if (!post.hdVideoUrl.isNullOrBlank() && !post.videoUrl.isNullOrBlank()) {
                                        FilterChip(
                                            selected = tikTokState.useHdVideo,
                                            onClick = { onSetHdVideo(!tikTokState.useHdVideo) },
                                            label = { Text("HD") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Hd,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                        )
                                    }
                                }

                                if (tikTokState.isStreamingVideoPreview) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(340.dp)
                                            .clip(RoundedCornerShape(16.dp)),
                                    ) {
                                        TikTokInlineVideoPlayer(
                                            videoUrl = activeStreamUrl,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp),
                                        ) {
                                            IconButton(
                                                onClick = onOpenProPlayer,
                                                modifier = Modifier.testTag("tiktok_open_pip_button"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                                    contentDescription = "Open fullscreen & PiP player",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(220.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onSetVideoPreview(true) }
                                            .testTag("tiktok_stream_video_preview"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        AsyncImage(
                                            model = post.coverUrl.ifBlank { null },
                                            contentDescription = post.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.42f)),
                                        )
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayCircle,
                                                contentDescription = "Stream video preview",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(56.dp),
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Tap to stream video preview",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onBackground,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = { onSetVideoPreview(!tikTokState.isStreamingVideoPreview) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (tikTokState.isStreamingVideoPreview) Icons.Rounded.Close else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (tikTokState.isStreamingVideoPreview) "Stop Preview" else "Stream Video")
                                    }
                                    Button(
                                        onClick = { onDownloadVideo(tikTokState.useHdVideo) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("tiktok_download_video_button"),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save Video")
                                    }
                                }
                            }
                        }
                    }
                }

                // Photo Slideshow Section (View before downloading + multi-select save)
                if (post.isSlideshow) {
                    item(key = "tiktok_photos_header") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = "Slide Photos (${post.slideImages.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                    val allSelected = tikTokState.selectedPhotoIndices.size == post.slideImages.size
                                    TextButton(
                                        onClick = {
                                            if (allSelected) onDeselectAllPhotos() else onSelectAllPhotos()
                                        },
                                        modifier = Modifier.testTag("tiktok_select_all_photos"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SelectAll,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (allSelected) "Clear" else "Select All")
                                    }
                                }

                                Text(
                                    text = "Tap any photo to view full screen, or select multiple to save all at once.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                // 2-column grid inside Column
                                val chunkedSlides = post.slideImages.withIndex().chunked(2)
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    chunkedSlides.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            rowItems.forEach { (idx, imageUrl) ->
                                                val isSelected = tikTokState.selectedPhotoIndices.contains(idx)
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(0.8f)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .border(
                                                            width = if (isSelected) 2.5.dp else 1.dp,
                                                            color = if (isSelected) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                                            },
                                                            shape = RoundedCornerShape(14.dp),
                                                        )
                                                        .clickable { previewPhotoStartIndex = idx }
                                                        .testTag("tiktok_photo_slide_$idx"),
                                                ) {
                                                    AsyncImage(
                                                        model = remember(imageUrl) {
                                                            ImageRequest.Builder(context)
                                                                .data(imageUrl)
                                                                .addHeader("User-Agent", TikWmApiClient.BROWSER_USER_AGENT)
                                                                .addHeader("Referer", "https://www.tikwm.com/")
                                                                .build()
                                                        },
                                                        contentDescription = "Slide photo ${idx + 1}",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )

                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(8.dp),
                                                    ) {
                                                        Text(
                                                            text = "#${idx + 1}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                        )
                                                    }

                                                    IconButton(
                                                        onClick = { onTogglePhotoSelection(idx) },
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .testTag("tiktok_photo_checkbox_$idx"),
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isSelected) {
                                                                Icons.Rounded.CheckCircle
                                                            } else {
                                                                Icons.Rounded.RadioButtonUnchecked
                                                            },
                                                            contentDescription = if (isSelected) "Deselect photo" else "Select photo",
                                                            tint = if (isSelected) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.onBackground
                                                            },
                                                            modifier = Modifier.size(26.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            if (rowItems.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                val selectedCount = tikTokState.selectedPhotoIndices.size
                                Button(
                                    onClick = onDownloadSelectedPhotos,
                                    enabled = selectedCount > 0,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tiktok_save_selected_photos_button"),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        if (selectedCount == post.slideImages.size) {
                                            "Save All Photos ($selectedCount)"
                                        } else {
                                            "Save Selected Photos ($selectedCount)"
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Extracted Audio Track Section (Stream + Save to Offline Library)
                if (!post.audioUrl.isNullOrBlank()) {
                    item(key = "tiktok_audio_section") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = post.audioTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = post.audioAuthor,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = onStreamAudio,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("tiktok_stream_audio_button"),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Stream Audio")
                                    }
                                    Button(
                                        onClick = onDownloadAudio,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("tiktok_download_audio_button"),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save Audio")
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (!tikTokState.isLoading && tikTokState.errorMessage == null) {
                item(key = "tiktok_empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(38.dp),
                            )
                            Text(
                                text = "Download Videos, Slides & Audio",
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Paste any TikTok video or photo slideshow URL above to preview slides, stream video or audio live, and save directly to your device.",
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

    // Full-screen swipeable slide photo viewer before downloading
    val startIdx = previewPhotoStartIndex
    val activePost = tikTokState.post
    if (startIdx != null && activePost != null && activePost.slideImages.isNotEmpty()) {
        PhotoSlidePreviewDialog(
            images = activePost.slideImages,
            initialIndex = startIdx.coerceIn(0, activePost.slideImages.lastIndex),
            selectedIndices = tikTokState.selectedPhotoIndices,
            onToggleSelect = onTogglePhotoSelection,
            onDownloadSingle = onDownloadSinglePhoto,
            onDismiss = { previewPhotoStartIndex = null },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TikTokInlineVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var playbackError by remember(videoUrl) { mutableStateOf<String?>(null) }
    var retryToken by remember(videoUrl) { mutableIntStateOf(0) }

    val exoPlayer = remember(videoUrl, retryToken) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(mapOf("Referer" to "https://www.tikwm.com/"))
            .setUserAgent(TikWmApiClient.BROWSER_USER_AGENT)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackError = NetworkErrorSanitizer.userFriendlyMessage(
                    error = error,
                    fallback = "Video preview interrupted. Check your internet connection and tap retry.",
                )
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { playerView ->
                playerView.player = exoPlayer
            },
            modifier = Modifier.fillMaxSize(),
        )

        val err = playbackError
        if (err != null) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = {
                            playbackError = null
                            retryToken++
                        },
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Preview")
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoSlidePreviewDialog(
    images: List<String>,
    initialIndex: Int,
    selectedIndices: Set<Int>,
    onToggleSelect: (Int) -> Unit,
    onDownloadSingle: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { images.size })
    val currentPage = pagerState.currentPage
    val isSelected = selectedIndices.contains(currentPage)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val context = LocalContext.current
                val slideUrl = images[page]
                AsyncImage(
                    model = remember(context, slideUrl) {
                        ImageRequest.Builder(context)
                            .data(slideUrl)
                            .addHeader("User-Agent", TikWmApiClient.BROWSER_USER_AGENT)
                            .addHeader("Referer", "https://www.tikwm.com/")
                            .build()
                    },
                    contentDescription = "Slide ${page + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close photo preview",
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = "${currentPage + 1} / ${images.size}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                IconButton(onClick = { onToggleSelect(currentPage) }) {
                    Icon(
                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = "Toggle selection",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = { onToggleSelect(currentPage) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(if (isSelected) "Selected" else "Select Photo")
                }
                Button(
                    onClick = { onDownloadSingle(currentPage) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Photo")
                }
            }
        }
    }
}
