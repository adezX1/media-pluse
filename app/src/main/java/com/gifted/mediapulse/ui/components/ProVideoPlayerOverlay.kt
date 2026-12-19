package com.gifted.mediapulse.ui.components

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeMute
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.gifted.mediapulse.data.model.ResolvedVideoStream
import com.gifted.mediapulse.data.model.VideoItem
import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import com.gifted.mediapulse.data.network.TikWmApiClient
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class VideoFitMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    CROP("Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

private val VideoSpeedOptions = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

const val ACTION_PIP_TOGGLE_PLAY_PAUSE = "com.gifted.mediapulse.ACTION_PIP_TOGGLE_PLAY_PAUSE"

@OptIn(UnstableApi::class)
@Composable
fun ProVideoPlayerOverlay(
    playlist: List<VideoItem>,
    initialIndex: Int,
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    onVideoAspectRatioChanged: (Float) -> Unit = {},
    onPlayingStateChanged: (Boolean) -> Unit = {},
    onLoadResumePosition: suspend (String) -> Long,
    onResolveStreamQuality: suspend (sourceUrl: String, quality: String) -> ResolvedVideoStream =
        { _, _ -> throw IllegalStateException("Quality switching is unavailable.") },
    onSaveProgress: (uri: String, title: String, positionMs: Long, durationMs: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current

    var currentIndex by remember(playlist, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (playlist.size - 1).coerceAtLeast(0)))
    }
    val activeVideo = playlist.getOrNull(currentIndex) ?: run {
        onDismiss()
        return
    }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var fitMode by remember { mutableStateOf(VideoFitMode.FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    // Online-stream quality switching (hidden for local/offline video).
    // streamUri/currentQuality track the live stream; the player itself
    // stays keyed to the playlist item so swapping quality reuses it.
    var qualityMenuOpen by remember { mutableStateOf(false) }
    var isSwitchingQuality by remember { mutableStateOf(false) }
    var streamUri by remember(activeVideo.uri) { mutableStateOf(activeVideo.uri) }
    var currentQuality by remember(activeVideo.uri) {
        mutableStateOf(activeVideo.streamQuality)
    }
    // Previous stream to fall back to if a newly resolved quality fails.
    var qualityFallback by remember(activeVideo.uri) {
        mutableStateOf<Triple<String, Long, Boolean>?>(null)
    }
    val qualityScope = rememberCoroutineScope()
    var isLandscapeForced by remember { mutableStateOf(false) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(activeVideo.effectiveDurationMs) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var playerError by remember(activeVideo.uri) { mutableStateOf<String?>(null) }

    // Brightness & Volume HUD state
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeFraction by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume)
    }
    var brightnessFraction by remember {
        val currentWindowBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
        val initial = if (currentWindowBrightness in 0f..1f) {
            currentWindowBrightness
        } else {
            val sysBrightness = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrDefault(128)
            (sysBrightness / 255f).coerceIn(0.05f, 1f)
        }
        mutableFloatStateOf(initial)
    }
    var activeHudType by remember { mutableStateOf<String?>(null) } // "brightness" | "volume" | "seek_back" | "seek_fwd" | "info"
    var hudLabel by remember { mutableStateOf("") }

    val exoPlayer = remember(activeVideo.uri) {
        val isTikTokStream = activeVideo.uri.contains("tikwm", ignoreCase = true) ||
            activeVideo.uri.contains("tiktok", ignoreCase = true)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(
                if (isTikTokStream) TikWmApiClient.BROWSER_USER_AGENT else "MediaPulse/1.0 (Android)",
            )
            .apply {
                if (isTikTokStream) {
                    setDefaultRequestProperties(mapOf("Referer" to "https://www.tikwm.com/"))
                }
            }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(activeVideo.uri)))
                prepare()
                playWhenReady = true
            }
    }

    // Immersive bars & restore orientation/brightness cleanly on exit or PiP transitions
    DisposableEffect(activity, view) {
        val window = activity?.window
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val originalBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

        if (window != null && !isInPipMode) {
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            if (window != null) {
                val attrs = window.attributes
                attrs.screenBrightness = originalBrightness
                window.attributes = attrs
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = originalOrientation
        }
    }

    LaunchedEffect(isInPipMode, activity, view) {
        val window = activity?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, view)
        if (isInPipMode) {
            showControls = false
            speedMenuOpen = false
            qualityMenuOpen = false
            activeHudType = null
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Apply orientation toggle
    LaunchedEffect(isLandscapeForced) {
        activity?.requestedOrientation = if (isLandscapeForced) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Apply playback speed across playlist transitions
    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    // Auto-resume from saved position
    LaunchedEffect(activeVideo.uri, exoPlayer) {
        val savedPos = onLoadResumePosition(activeVideo.uri)
        if (savedPos > 2_000L) {
            val targetDur = activeVideo.effectiveDurationMs
            val safeResume = if (targetDur > 0L && savedPos >= targetDur - 3_000L) 0L else savedPos
            if (safeResume > 2_000L) {
                exoPlayer.seekTo(safeResume)
                positionMs = safeResume
                val pct = if (targetDur > 0L) ((safeResume * 100L) / targetDur).toInt() else 0
                activeHudType = "info"
                hudLabel = if (pct > 0) {
                    "Resumed ${formatDurationMs(safeResume)} ($pct%)"
                } else {
                    "Resumed ${formatDurationMs(safeResume)}"
                }
            }
        }
    }

    // Handle Play/Pause remote action from Picture-in-Picture window
    DisposableEffect(context, exoPlayer) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == ACTION_PIP_TOGGLE_PLAY_PAUSE) {
                    when {
                        exoPlayer.playbackState == Player.STATE_ENDED -> {
                            exoPlayer.seekTo(0L)
                            exoPlayer.play()
                        }
                        exoPlayer.isPlaying || exoPlayer.playWhenReady -> exoPlayer.pause()
                        else -> exoPlayer.play()
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_PIP_TOGGLE_PLAY_PAUSE),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    // Listener & release + save final progress on close/switch
    DisposableEffect(exoPlayer, activeVideo.uri) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                onPlayingStateChanged(playing)
                if (!playing && exoPlayer.duration > 0L) {
                    onSaveProgress(activeVideo.uri, activeVideo.title, exoPlayer.currentPosition, exoPlayer.duration)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = videoSize.width.toFloat() / videoSize.height.toFloat()
                    onVideoAspectRatioChanged(ratio.coerceIn(0.45f, 2.35f))
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playerError = null
                    qualityFallback = null
                    val d = exoPlayer.duration
                    if (d > 0L) durationMs = d
                } else if (state == Player.STATE_ENDED) {
                    val d = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
                    if (d > 0L) {
                        onSaveProgress(activeVideo.uri, activeVideo.title, d, d)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val fallback = qualityFallback
                if (fallback != null && fallback.first != streamUri) {
                    // New quality failed to play: restore the previous
                    // stream at the same position instead of erroring out.
                    qualityFallback = null
                    streamUri = fallback.first
                    exoPlayer.setMediaItem(
                        MediaItem.fromUri(Uri.parse(fallback.first)),
                        fallback.second,
                    )
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = fallback.third
                    playerError = null
                    activeHudType = "info"
                    hudLabel = "Quality switch failed - back to previous stream"
                    Toast.makeText(
                        context,
                        "Couldn't play that quality. Back to the previous stream.",
                        Toast.LENGTH_LONG,
                    ).show()
                    return
                }
                playerError = NetworkErrorSanitizer.userFriendlyMessage(
                    error = error,
                    fallback = "Unable to play this video file.",
                )
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val dur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (dur > 0L) {
                onSaveProgress(activeVideo.uri, activeVideo.title, pos, dur)
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Periodic UI sync & background checkpoint save
    LaunchedEffect(exoPlayer, activeVideo.uri) {
        var tick = 0
        while (isActive) {
            if (!isScrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val d = exoPlayer.duration
                if (d > 0L) durationMs = d
            }
            tick++
            if (tick % 3 == 0 && durationMs > 0L) {
                onSaveProgress(activeVideo.uri, activeVideo.title, exoPlayer.currentPosition.coerceAtLeast(0L), durationMs)
            }
            delay(500L)
        }
    }

    // Auto-hide controls & transient HUDs
    LaunchedEffect(showControls, isPlaying, isLocked) {
        if (showControls && isPlaying && !isLocked && !speedMenuOpen && !qualityMenuOpen && !isSwitchingQuality) {
            delay(3500L)
            showControls = false
        }
    }

    LaunchedEffect(activeHudType, hudLabel) {
        if (activeHudType != null) {
            delay(1300L)
            activeHudType = null
        }
    }

    val handleClose: () -> Unit = {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (dur > 0L) {
            onSaveProgress(activeVideo.uri, activeVideo.title, pos, dur)
        }
        onDismiss()
    }

    BackHandler(onBack = {
        if (isLocked) {
            showControls = true
        } else {
            handleClose()
        }
    })

    val percentPlayed = if (durationMs > 0L) {
        ((positionMs * 100L) / durationMs).toInt().coerceIn(0, 100)
    } else {
        activeVideo.percentPlayed
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("pro_video_player"),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = fitMode.resizeMode
                    keepScreenOn = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { playerView ->
                playerView.player = exoPlayer
                playerView.resizeMode = fitMode.resizeMode
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Interactive gesture layer (disabled during PiP mode so Android handles window drag/tap)
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = {
                            showControls = !showControls
                        },
                        onDoubleTap = { offset ->
                            if (isLocked) {
                                showControls = true
                                return@detectTapGestures
                            }
                            val isLeft = offset.x < size.width / 2f
                            if (isLeft) {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                positionMs = target
                                activeHudType = "seek_back"
                                hudLabel = "-10s"
                            } else {
                                val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                exoPlayer.seekTo(target)
                                positionMs = target
                                activeHudType = "seek_fwd"
                                hudLabel = "+10s"
                            }
                        },
                    )
                }
                .pointerInput(isLocked, activeVideo.uri) {
                    var draggingLeft = true
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            if (!isLocked) {
                                draggingLeft = offset.x < size.width / 2f
                                if (!draggingLeft) {
                                    volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                }
                            }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            if (isLocked) return@detectVerticalDragGestures
                            change.consume()
                            val delta = -dragAmount / (size.height.coerceAtLeast(1) * 0.7f)
                            if (draggingLeft) {
                                val next = (brightnessFraction + delta).coerceIn(0.02f, 1.0f)
                                brightnessFraction = next
                                activity?.window?.let { win ->
                                    val attrs = win.attributes
                                    attrs.screenBrightness = next
                                    win.attributes = attrs
                                }
                                activeHudType = "brightness"
                                hudLabel = "${(next * 100).roundToInt()}%"
                            } else {
                                val next = (volumeFraction + delta).coerceIn(0f, 1f)
                                volumeFraction = next
                                val targetStep = (next * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                if (targetStep != audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                                }
                                activeHudType = "volume"
                                hudLabel = "${(next * 100).roundToInt()}%"
                            }
                        },
                    )
                },
            )
        }

        if ((isBuffering || isSwitchingQuality) && playerError == null && !isInPipMode) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // Brightness / Volume / Seek HUD pills
        AnimatedVisibility(
            visible = activeHudType != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.75f),
            ) {
                when (activeHudType) {
                    "brightness" -> {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.BrightnessHigh, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                            Text("Brightness $hudLabel", color = Color.White, style = MaterialTheme.typography.labelLarge)
                            LinearProgressIndicator(
                                progress = { brightnessFraction },
                                modifier = Modifier.width(120.dp).height(5.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                        }
                    }

                    "volume" -> {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (volumeFraction <= 0.01f) Icons.Rounded.VolumeMute else Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                            Text("Volume $hudLabel", color = Color.White, style = MaterialTheme.typography.labelLarge)
                            LinearProgressIndicator(
                                progress = { volumeFraction },
                                modifier = Modifier.width(120.dp).height(5.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                        }
                    }

                    "seek_back" -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.FastRewind, contentDescription = null, tint = Color.White)
                            Text(hudLabel, color = Color.White, style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    "seek_fwd" -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(hudLabel, color = Color.White, style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.Rounded.FastForward, contentDescription = null, tint = Color.White)
                        }
                    }

                    else -> {
                        Text(
                            text = hudLabel,
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        // Error overlay if file cannot be played
        if (!isInPipMode) {
            playerError?.let { err ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(text = err, style = MaterialTheme.typography.bodyMedium)
                        FilledTonalIconButton(onClick = handleClose) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
            }
        }

        // Locked unlock-only pill
        AnimatedVisibility(
            visible = showControls && isLocked && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            FilledTonalIconButton(
                onClick = { isLocked = false },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.72f),
                    contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = "Unlock player controls")
            }
        }

        // Full Pro Controls Overlay
        AnimatedVisibility(
            visible = showControls && !isLocked && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar Gradient
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent),
                            ),
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = handleClose,
                            modifier = Modifier.testTag("video_player_back"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Close video player",
                                tint = Color.White,
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeVideo.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (activeVideo.supportsQualitySwitch && currentQuality != null) {
                                    "YouTube Stream • $currentQuality • $percentPlayed% played"
                                } else {
                                    "${activeVideo.folderName} • $percentPlayed% played"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Quality switcher (online YouTube streams only)
                        if (activeVideo.supportsQualitySwitch) {
                            Box {
                                Surface(
                                    onClick = { if (!isSwitchingQuality) qualityMenuOpen = true },
                                    shape = RoundedCornerShape(50),
                                    color = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.testTag("video_quality_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (isSwitchingQuality) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.HighQuality,
                                                contentDescription = "Stream quality",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Text(
                                            text = currentQuality ?: "Quality",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = qualityMenuOpen,
                                    onDismissRequest = { qualityMenuOpen = false },
                                ) {
                                    YtGiftedApiClient.SUPPORTED_QUALITIES.forEach { quality ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (quality == currentQuality) {
                                                        "$quality (current)"
                                                    } else {
                                                        quality
                                                    },
                                                    fontWeight = if (quality == currentQuality) {
                                                        FontWeight.Bold
                                                    } else {
                                                        FontWeight.Normal
                                                    },
                                                )
                                            },
                                            onClick = {
                                                qualityMenuOpen = false
                                                val sourceUrl = activeVideo.onlineSourceUrl
                                                if (sourceUrl != null &&
                                                    quality != currentQuality &&
                                                    !isSwitchingQuality
                                                ) {
                                                    val resumePositionMs =
                                                        exoPlayer.currentPosition.coerceAtLeast(0L)
                                                    val wasPlaying = exoPlayer.playWhenReady
                                                    val previousUri = streamUri
                                                    val previousQuality = currentQuality
                                                    isSwitchingQuality = true
                                                    qualityScope.launch {
                                                        try {
                                                            val resolved = onResolveStreamQuality(
                                                                sourceUrl,
                                                                quality,
                                                            )
                                                            qualityFallback = Triple(
                                                                previousUri,
                                                                resumePositionMs,
                                                                wasPlaying,
                                                            )
                                                            streamUri = resolved.streamUrl
                                                            currentQuality = resolved.actualQuality
                                                            // Swap source in the same player,
                                                            // keeping position and play/pause.
                                                            exoPlayer.setMediaItem(
                                                                MediaItem.fromUri(
                                                                    Uri.parse(resolved.streamUrl),
                                                                ),
                                                                resumePositionMs,
                                                            )
                                                            exoPlayer.prepare()
                                                            exoPlayer.playWhenReady = wasPlaying
                                                            exoPlayer.setPlaybackSpeed(playbackSpeed)
                                                            positionMs = resumePositionMs
                                                            activeHudType = "info"
                                                            hudLabel = if (
                                                                resolved.actualQuality == quality
                                                            ) {
                                                                "Quality: ${resolved.actualQuality}"
                                                            } else {
                                                                "Quality: ${resolved.actualQuality} " +
                                                                    "(best available)"
                                                            }
                                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            // Keep playing the current stream.
                                                            currentQuality = previousQuality
                                                            val message =
                                                                NetworkErrorSanitizer
                                                                    .userFriendlyMessage(
                                                                        error = e,
                                                                        fallback = "Couldn't switch " +
                                                                            "quality. Still playing " +
                                                                            "the current stream.",
                                                                    )
                                                            activeHudType = "info"
                                                            hudLabel = message
                                                            Toast.makeText(
                                                                context,
                                                                message,
                                                                Toast.LENGTH_LONG,
                                                            ).show()
                                                        } finally {
                                                            isSwitchingQuality = false
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Speed Selector
                        Box {
                            IconButton(onClick = { speedMenuOpen = true }) {
                                Icon(Icons.Rounded.Speed, contentDescription = "Playback speed", tint = Color.White)
                            }
                            DropdownMenu(
                                expanded = speedMenuOpen,
                                onDismissRequest = { speedMenuOpen = false },
                            ) {
                                VideoSpeedOptions.forEach { spd ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${spd}x",
                                                fontWeight = if (spd == playbackSpeed) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            playbackSpeed = spd
                                            exoPlayer.setPlaybackSpeed(spd)
                                            speedMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }

                        // Fit / Crop / Stretch Toggle
                        Surface(
                            onClick = {
                                val next = VideoFitMode.entries[(fitMode.ordinal + 1) % VideoFitMode.entries.size]
                                fitMode = next
                                activeHudType = "info"
                                hudLabel = "Screen: ${next.label}"
                            },
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.testTag("video_fit_mode_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = "Screen fit mode",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = fitMode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                            }
                        }

                        // Picture-in-Picture button (Android 8+)
                        val supportsPip = remember {
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
                        }
                        if (supportsPip) {
                            IconButton(
                                onClick = onEnterPip,
                                modifier = Modifier.testTag("video_pip_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = "Picture-in-Picture",
                                    tint = Color.White,
                                )
                            }
                        }

                        // Rotate Portrait <-> Landscape
                        IconButton(
                            onClick = { isLandscapeForced = !isLandscapeForced },
                            modifier = Modifier.testTag("video_rotate_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ScreenRotation,
                                contentDescription = "Rotate screen",
                                tint = Color.White,
                            )
                        }
                    }
                }

                // Center Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (playlist.size > 1) {
                        FilledTonalIconButton(
                            onClick = {
                                if (currentIndex > 0) currentIndex--
                            },
                            enabled = currentIndex > 0,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.5f),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous video")
                        }
                    }

                    FilledTonalIconButton(
                        onClick = {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.size(50.dp),
                    ) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10s", modifier = Modifier.size(28.dp))
                    }

                    FilledIconButton(
                        onClick = {
                            when {
                                exoPlayer.playbackState == Player.STATE_ENDED -> {
                                    exoPlayer.seekTo(0L)
                                    exoPlayer.play()
                                }
                                exoPlayer.isPlaying || exoPlayer.playWhenReady -> exoPlayer.pause()
                                else -> exoPlayer.play()
                            }
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .size(66.dp)
                            .testTag("video_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause video" else "Play video",
                            modifier = Modifier.size(36.dp),
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.size(50.dp),
                    ) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10s", modifier = Modifier.size(28.dp))
                    }

                    if (playlist.size > 1) {
                        FilledTonalIconButton(
                            onClick = {
                                if (currentIndex < playlist.lastIndex) currentIndex++
                            },
                            enabled = currentIndex < playlist.lastIndex,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.5f),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next video")
                        }
                    }
                }

                // Bottom Scrubber Bar + Lock + Gesture Tips
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val sliderVal = if (isScrubbing) {
                        scrubFraction
                    } else {
                        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    }
                    val displayedPos = if (isScrubbing) (scrubFraction * safeDuration).toLong() else positionMs

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = formatDurationMs(displayedPos),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                        Slider(
                            value = sliderVal,
                            onValueChange = { v ->
                                isScrubbing = true
                                scrubFraction = v
                            },
                            onValueChangeFinished = {
                                val seekMs = (scrubFraction * safeDuration).toLong()
                                exoPlayer.seekTo(seekMs)
                                positionMs = seekMs
                                isScrubbing = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            ),
                        )
                        Text(
                            text = "${formatDurationMs(durationMs)} • $percentPlayed%",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Left drag: Brightness • Right drag: Volume • Double-tap: ±10s",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.68f),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = { isLocked = true },
                            modifier = Modifier.testTag("video_lock_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = "Lock controls",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}
