package com.gifted.mediapulse.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.TrackOrigin
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import com.gifted.mediapulse.data.network.NetworkMonitor
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import com.gifted.mediapulse.data.repository.AudioRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolvingStream: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val isSeekable: Boolean = true,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingMs: Long? = null,
    val errorMessage: String? = null,
)

class PlaybackControllerManager(
    private val context: Context,
    private val audioRepository: AudioRepository,
    private val apiClient: McowAudioApiClient,
    private val ytGiftedApiClient: YtGiftedApiClient,
    private val networkMonitor: NetworkMonitor,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var queueResolveJob: Job? = null
    private var mcowFallbackAttemptedTrackId: String? = null
    private var ytFallbackAttemptedTrackId: String? = null
    private var localRetryAttemptedTrackId: String? = null
    private var queueGeneration: Long = 0L

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private val queueLock = mutableListOf<AudioTrack>()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromPlayer()
            if (isPlaying) startPositionUpdates() else stopPositionUpdates()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            syncFromPlayer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromPlayer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromPlayer()
            ensureActiveTrackSeekableIfNeeded()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            syncFromPlayer()
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            syncFromPlayer()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            syncFromPlayer()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            syncFromPlayer()
        }

        override fun onPlayerError(error: PlaybackException) {
            val current = _uiState.value.currentTrack
            val activeUri = controller?.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
            val isLocalSource = current != null && (
                current.isDownloaded ||
                    current.origin == TrackOrigin.DEVICE ||
                    activeUri.startsWith("file://") ||
                    activeUri.startsWith("content://")
                )

            if (isLocalSource && current != null && localRetryAttemptedTrackId != current.id) {
                localRetryAttemptedTrackId = current.id
                scope.launch {
                    retryLocalTrack(current)
                }
                return
            }

            val isOffline = !networkMonitor.isCurrentlyOnline()
            val isConnectivityErr = !isLocalSource &&
                (isOffline || NetworkErrorSanitizer.isConnectivityFailure(error))

            if (current != null &&
                !isLocalSource &&
                current.origin == TrackOrigin.ONLINE &&
                !isConnectivityErr &&
                (mcowFallbackAttemptedTrackId != current.id ||
                    ytFallbackAttemptedTrackId != current.id)
            ) {
                scope.launch {
                    tryFallbackAudioUrl(current)
                }
            } else {
                val friendlyError = when {
                    isLocalSource -> {
                        "Unable to play this audio file. Please try again."
                    }
                    isConnectivityErr -> {
                        "No internet connection. Connect to stream or play a downloaded track."
                    }
                    else -> {
                        NetworkErrorSanitizer.userFriendlyMessage(
                            error = error,
                            fallback = "Unable to play this audio track right now.",
                            isOffline = false,
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isResolvingStream = false,
                        playWhenReady = false,
                        errorMessage = friendlyError,
                    )
                }
            }
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PulsePlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val mediaController = future.get()
                    controller = mediaController
                    mediaController.addListener(playerListener)
                    syncFromPlayer()
                    if (mediaController.isPlaying) startPositionUpdates()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun release() {
        stopPositionUpdates()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }

    fun playTrack(track: AudioTrack, contextQueue: List<AudioTrack> = listOf(track)) {
        val list = if (contextQueue.any { it.id == track.id }) contextQueue else listOf(track)
        val startIndex = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playQueue(list, startIndex)
    }

    fun playQueue(tracks: List<AudioTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val targetTrack = tracks[safeIndex]
        mcowFallbackAttemptedTrackId = null
        ytFallbackAttemptedTrackId = null
        localRetryAttemptedTrackId = null
        queueResolveJob?.cancel()
        val generation = ++queueGeneration

        queueLock.clear()
        queueLock.addAll(tracks)

        _uiState.update {
            it.copy(
                currentTrack = targetTrack,
                queue = tracks,
                currentIndex = safeIndex,
                isResolvingStream = true,
                playWhenReady = true,
                errorMessage = null,
            )
        }

        scope.launch {
            val isOffline = !networkMonitor.isCurrentlyOnline()
            if (isOffline &&
                targetTrack.origin == TrackOrigin.ONLINE &&
                !targetTrack.isDownloaded
            ) {
                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        playWhenReady = false,
                        errorMessage = "You're offline. Connect to stream or play tracks from your Library.",
                    )
                }
                return@launch
            }

            val settings = audioRepository.settingsFlow.first()
            // Resolve ONLY the selected track first so playback starts immediately without waiting on 20 items
            val targetUri = audioRepository.resolvePlayableUri(targetTrack)
            if (generation != queueGeneration) return@launch

            val mediaItems = tracks.mapIndexed { idx, track ->
                val uri = if (idx == safeIndex) {
                    targetUri
                } else {
                    quickInitialUri(track, settings.apiBaseUrl)
                }
                buildMediaItem(track, uri)
            }

            val readyCtrl = awaitController()
            if (readyCtrl != null && generation == queueGeneration) {
                if (readyCtrl.playerError != null || readyCtrl.playbackState == Player.STATE_ENDED) {
                    readyCtrl.stop()
                }
                readyCtrl.setMediaItems(mediaItems, safeIndex, 0L)
                readyCtrl.setPlaybackSpeed(_uiState.value.playbackSpeed)
                readyCtrl.prepare()
                readyCtrl.play()
                _uiState.update { it.copy(isResolvingStream = false) }
                syncFromPlayer()

                // Lazily resolve remaining online tracks in background for instant seekable Next/Prev
                if (!settings.useDirectStreamBuffer && tracks.size > 1) {
                    queueResolveJob = scope.launch {
                        for (idx in tracks.indices) {
                            if (idx == safeIndex || generation != queueGeneration) continue
                            val item = tracks[idx]
                            if (item.origin != TrackOrigin.ONLINE || item.id.startsWith("tiktok_audio_")) continue
                            val resolved = audioRepository.resolvePlayableUri(item)
                            if (generation != queueGeneration) return@launch
                            val activeCtrl = controller ?: return@launch
                            if (idx in 0 until activeCtrl.mediaItemCount &&
                                activeCtrl.currentMediaItemIndex != idx
                            ) {
                                activeCtrl.replaceMediaItem(idx, buildMediaItem(item, resolved))
                            }
                        }
                    }
                }
            } else {
                _uiState.update { it.copy(isResolvingStream = false) }
            }
        }
    }

    private suspend fun quickInitialUri(track: AudioTrack, apiBaseUrl: String): String {
        if (track.origin == TrackOrigin.DEVICE ||
            track.sourceUrl.startsWith("content://") ||
            track.sourceUrl.startsWith("file://") ||
            track.id.startsWith("tiktok_audio_") ||
            track.sourceUrl.contains("tikwm.com", ignoreCase = true)
        ) {
            return track.sourceUrl
        }
        return if (track.isDownloaded && !track.localFilePath.isNullOrBlank()) {
            Uri.fromFile(java.io.File(track.localFilePath)).toString()
        } else {
            apiClient.buildStreamBufferUrl(apiBaseUrl, track.sourceUrl)
        }
    }

    private suspend fun awaitController(): MediaController? {
        controller?.let { return it }
        connect()
        repeat(15) {
            delay(100L)
            controller?.let { return it }
        }
        return controller
    }

    fun addToQueue(track: AudioTrack) {
        scope.launch {
            val ctrl = awaitController() ?: return@launch
            if (queueLock.isEmpty() || ctrl.mediaItemCount == 0) {
                playTrack(track)
                return@launch
            }
            val uri = audioRepository.resolvePlayableUri(track)
            queueLock.add(track)
            ctrl.addMediaItem(buildMediaItem(track, uri))
            syncFromPlayer()
        }
    }

    fun playNext(track: AudioTrack) {
        scope.launch {
            val ctrl = awaitController() ?: return@launch
            if (queueLock.isEmpty() || ctrl.mediaItemCount == 0) {
                playTrack(track)
                return@launch
            }
            val insertIndex = (ctrl.currentMediaItemIndex + 1).coerceAtMost(queueLock.size)
            val uri = audioRepository.resolvePlayableUri(track)
            queueLock.add(insertIndex, track)
            ctrl.addMediaItem(insertIndex, buildMediaItem(track, uri))
            syncFromPlayer()
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val ctrl = controller ?: return
        if (index in 0 until ctrl.mediaItemCount) {
            ctrl.seekToDefaultPosition(index)
            if (ctrl.playbackState == Player.STATE_IDLE) ctrl.prepare()
            ctrl.play()
            syncFromPlayer()
        }
    }

    fun removeFromQueue(index: Int) {
        val ctrl = controller ?: return
        if (index in 0 until ctrl.mediaItemCount && index in queueLock.indices) {
            queueLock.removeAt(index)
            ctrl.removeMediaItem(index)
            syncFromPlayer()
        }
    }

    fun togglePlayPause() {
        val ctrl = controller ?: return
        when {
            ctrl.playbackState == Player.STATE_ENDED -> {
                ctrl.seekTo(0L)
                ctrl.prepare()
                ctrl.play()
            }
            ctrl.playbackState == Player.STATE_IDLE -> {
                ctrl.prepare()
                ctrl.play()
            }
            ctrl.playWhenReady || ctrl.isPlaying -> {
                ctrl.pause()
            }
            else -> {
                ctrl.play()
            }
        }
        syncFromPlayer()
    }

    fun pause() {
        controller?.pause()
        syncFromPlayer()
    }

    /**
     * Close the player completely (mini-player X): stop playback,
     * clear the queue/current track so the mini-player disappears
     * and does not reappear, and stop the playback service so its
     * notification is dismissed. Playing a new track afterwards
     * reconnects to a fresh service via [awaitController].
     */
    fun stopAndClearPlayback() {
        // Invalidate any in-flight stream resolution / queue work so
        // nothing restarts playback after the close.
        queueGeneration++
        queueResolveJob?.cancel()
        queueResolveJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        stopPositionUpdates()
        mcowFallbackAttemptedTrackId = null
        ytFallbackAttemptedTrackId = null
        localRetryAttemptedTrackId = null
        queueLock.clear()

        val ctrl = controller
        if (ctrl != null) {
            ctrl.removeListener(playerListener)
            runCatching {
                ctrl.pause()
                ctrl.stop()
                ctrl.clearMediaItems()
            }
        }
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        runCatching {
            context.stopService(Intent(context, PulsePlaybackService::class.java))
        }

        _uiState.update {
            PlaybackUiState(
                shuffleEnabled = it.shuffleEnabled,
                repeatMode = it.repeatMode,
                playbackSpeed = it.playbackSpeed,
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val ctrl = controller ?: return
        val maxDur = effectiveDurationMs(ctrl)
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)

        if (!ctrl.isCurrentMediaItemSeekable) {
            val current = _uiState.value.currentTrack
            if (current != null && current.origin == TrackOrigin.ONLINE && !current.isDownloaded) {
                upgradeCurrentStreamAndSeek(current, clamped)
                return
            }
        }

        ctrl.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
    }

    fun skipForward10s() {
        val ctrl = controller ?: return
        val maxDur = effectiveDurationMs(ctrl)
        val rawTarget = ctrl.currentPosition.coerceAtLeast(0L) + 10_000L
        val target = if (maxDur > 0L) rawTarget.coerceAtMost(maxDur) else rawTarget
        seekTo(target)
    }

    fun skipBackward10s() {
        val ctrl = controller ?: return
        val target = (ctrl.currentPosition.coerceAtLeast(0L) - 10_000L).coerceAtLeast(0L)
        seekTo(target)
    }

    fun skipNext() {
        val ctrl = controller ?: return
        if (ctrl.hasNextMediaItem()) {
            ctrl.seekToNextMediaItem()
            if (ctrl.playbackState == Player.STATE_IDLE) ctrl.prepare()
            ctrl.play()
            syncFromPlayer()
        } else if (queueLock.isNotEmpty() && ctrl.currentMediaItemIndex in 0 until queueLock.lastIndex) {
            ctrl.seekToDefaultPosition(ctrl.currentMediaItemIndex + 1)
            if (ctrl.playbackState == Player.STATE_IDLE) ctrl.prepare()
            ctrl.play()
            syncFromPlayer()
        }
    }

    fun skipPrevious() {
        val ctrl = controller ?: return
        if (ctrl.currentPosition > 3_000L) {
            ctrl.seekTo(0L)
        } else if (ctrl.hasPreviousMediaItem()) {
            ctrl.seekToPreviousMediaItem()
        } else if (ctrl.currentMediaItemIndex > 0) {
            ctrl.seekToDefaultPosition(ctrl.currentMediaItemIndex - 1)
        } else {
            ctrl.seekTo(0L)
        }
        if (ctrl.playbackState == Player.STATE_IDLE) ctrl.prepare()
        ctrl.play()
        syncFromPlayer()
    }

    fun toggleShuffle() {
        val ctrl = controller ?: return
        ctrl.shuffleModeEnabled = !ctrl.shuffleModeEnabled
        syncFromPlayer()
    }

    fun cycleRepeatMode() {
        val ctrl = controller ?: return
        ctrl.repeatMode = when (ctrl.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncFromPlayer()
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        controller?.setPlaybackSpeed(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        val totalMs = minutes * 60_000L
        _uiState.update { it.copy(sleepTimerRemainingMs = totalMs) }
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L && isActive) {
                delay(1000L)
                remaining = (remaining - 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(sleepTimerRemainingMs = remaining) }
            }
            if (isActive) {
                controller?.pause()
                _uiState.update { it.copy(sleepTimerRemainingMs = null) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun effectiveDurationMs(ctrl: MediaController): Long {
        val playerDur = ctrl.duration.takeIf { it > 0L }
        if (playerDur != null) return playerDur
        val trackDur = (_uiState.value.currentTrack?.durationSeconds ?: 0L) * 1000L
        return if (trackDur > 0L) trackDur else 0L
    }

    private fun ensureActiveTrackSeekableIfNeeded() {
        val ctrl = controller ?: return
        val current = _uiState.value.currentTrack ?: return
        if (current.origin == TrackOrigin.ONLINE &&
            !current.isDownloaded &&
            !current.id.startsWith("tiktok_audio_") &&
            !ctrl.isCurrentMediaItemSeekable
        ) {
            val activeUri = ctrl.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
            if (activeUri.contains("stream=true")) {
                upgradeCurrentStreamAndSeek(current, ctrl.currentPosition.coerceAtLeast(0L))
            }
        }
    }

    private fun upgradeCurrentStreamAndSeek(track: AudioTrack, targetPositionMs: Long) {
        scope.launch {
            val settings = audioRepository.settingsFlow.first()
            val resolved = runCatching {
                apiClient.resolveAudioInfo(settings.apiBaseUrl, track.sourceUrl)
            }.getOrNull()
            // mcow first; if it cannot resolve a seekable link, use yt.gifted.co.ke audio.
            val seekableUrl = resolved?.downloadUrl
                ?.takeIf { it.startsWith("http") && !it.contains("stream=true") }
                ?: audioRepository.resolveYtAudioStreamUrl(track.sourceUrl)
                ?: return@launch

            val ctrl = controller ?: return@launch
            val index = ctrl.currentMediaItemIndex
            if (index !in 0 until ctrl.mediaItemCount) return@launch
            if (seekableUrl.startsWith("http")) {
                val shouldPlay = ctrl.playWhenReady || ctrl.isPlaying
                ctrl.replaceMediaItem(index, buildMediaItem(track, seekableUrl))
                ctrl.seekTo(index, targetPositionMs)
                ctrl.prepare()
                if (shouldPlay) ctrl.play() else ctrl.pause()
                syncFromPlayer()
            }
        }
    }

    private suspend fun tryFallbackAudioUrl(track: AudioTrack) {
        val settings = audioRepository.settingsFlow.first()
        val activeUri = controller?.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()

        // Stage 1: mcow resolved direct link (when the mcow stream buffer failed).
        // Stage 2: yt.gifted.co.ke audio stream (when mcow itself is failing).
        val candidateUrl: String? = when {
            mcowFallbackAttemptedTrackId != track.id &&
                !YtGiftedApiClient.isYtGiftedUrl(activeUri) -> {
                mcowFallbackAttemptedTrackId = track.id
                val resolved = runCatching {
                    apiClient.resolveAudioInfo(settings.apiBaseUrl, track.sourceUrl)
                }.getOrNull()
                resolved?.downloadUrl?.takeIf { it.startsWith("http") && it != activeUri }
                    ?: audioRepository.resolveYtAudioStreamUrl(track.sourceUrl)
                        ?.also { ytFallbackAttemptedTrackId = track.id }
            }
            ytFallbackAttemptedTrackId != track.id -> {
                ytFallbackAttemptedTrackId = track.id
                audioRepository.resolveYtAudioStreamUrl(track.sourceUrl)
            }
            else -> null
        }

        val ctrl = controller
        if (ctrl != null && candidateUrl != null) {
            val index = ctrl.currentMediaItemIndex
            if (index in 0 until ctrl.mediaItemCount) {
                ctrl.replaceMediaItem(index, buildMediaItem(track, candidateUrl))
                ctrl.prepare()
                ctrl.play()
                return
            }
        }
        _uiState.update {
            it.copy(
                isBuffering = false,
                isResolvingStream = false,
                playWhenReady = false,
                errorMessage = if (!networkMonitor.isCurrentlyOnline()) {
                    "Internet connection lost while streaming."
                } else {
                    "Audio stream failed for \"${track.title}\"."
                },
            )
        }
    }

    private suspend fun retryLocalTrack(track: AudioTrack) {
        val resolvedUri = runCatching { audioRepository.resolvePlayableUri(track) }
            .getOrElse { "" }
        if (resolvedUri.startsWith("file://")) {
            val filePath = Uri.parse(resolvedUri).path
            val file = filePath?.let { java.io.File(it) }
            if (file == null || !file.exists() || file.length() <= 0L) {
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isResolvingStream = false,
                        playWhenReady = false,
                        errorMessage = "Downloaded audio file could not be found. Re-download to play.",
                    )
                }
                return
            }
        }

        val ctrl = controller
        if (ctrl != null && resolvedUri.isNotBlank()) {
            val index = ctrl.currentMediaItemIndex
            if (index in 0 until ctrl.mediaItemCount) {
                ctrl.stop()
                ctrl.replaceMediaItem(index, buildMediaItem(track, resolvedUri))
                ctrl.seekTo(index, 0L)
                ctrl.prepare()
                ctrl.play()
                syncFromPlayer()
                return
            }
        }

        _uiState.update {
            it.copy(
                isBuffering = false,
                isResolvingStream = false,
                playWhenReady = false,
                errorMessage = "Unable to play \"${track.title}\" right now.",
            )
        }
    }

    private fun syncFromPlayer() {
        val ctrl = controller ?: return

        // Player closed/cleared: never resurrect a stale track.
        if (ctrl.mediaItemCount == 0 && queueLock.isEmpty()) {
            if (_uiState.value.currentTrack != null) {
                _uiState.update {
                    PlaybackUiState(
                        shuffleEnabled = it.shuffleEnabled,
                        repeatMode = it.repeatMode,
                        playbackSpeed = it.playbackSpeed,
                    )
                }
            }
            return
        }

        // Rebuild queue if Activity reconnected to a running background PulsePlaybackService
        if (queueLock.isEmpty() && ctrl.mediaItemCount > 0) {
            for (i in 0 until ctrl.mediaItemCount) {
                val item = ctrl.getMediaItemAt(i)
                val meta = item.mediaMetadata
                val extras = meta.extras
                val src = extras?.getString("source_url").orEmpty()
                val localPath = extras?.getString("local_file_path")
                val originStr = extras?.getString("track_origin").orEmpty()
                val origin = runCatching { TrackOrigin.valueOf(originStr) }.getOrDefault(TrackOrigin.ONLINE)
                val durSecs = extras?.getLong("duration_seconds", 0L) ?: 0L
                queueLock.add(
                    AudioTrack(
                        id = item.mediaId,
                        title = meta.title?.toString().orEmpty().ifBlank { "Audio Track" },
                        artist = meta.artist?.toString().orEmpty().ifBlank { "MediaPulse" },
                        durationText = if (durSecs > 0L) McowAudioApiClient.formatSeconds(durSecs) else "",
                        durationSeconds = durSecs,
                        thumbnailUrl = meta.artworkUri?.toString().orEmpty(),
                        sourceUrl = src,
                        localFilePath = localPath,
                        origin = origin,
                    ),
                )
            }
        }

        val index = ctrl.currentMediaItemIndex
        val current = queueLock.getOrNull(index) ?: _uiState.value.currentTrack
        val duration = ctrl.duration.takeIf { it > 0L }
            ?: ((current?.durationSeconds ?: 0L) * 1000L)

        _uiState.update {
            it.copy(
                currentTrack = current,
                queue = queueLock.toList(),
                currentIndex = index,
                isPlaying = ctrl.isPlaying,
                playWhenReady = ctrl.playWhenReady,
                isBuffering = ctrl.playbackState == Player.STATE_BUFFERING,
                positionMs = ctrl.currentPosition.coerceAtLeast(0L),
                durationMs = duration.coerceAtLeast(0L),
                hasNext = ctrl.hasNextMediaItem() || (index >= 0 && index < queueLock.lastIndex),
                hasPrevious = ctrl.hasPreviousMediaItem() || index > 0 || ctrl.currentPosition > 3_000L,
                isSeekable = ctrl.isCurrentMediaItemSeekable,
                shuffleEnabled = ctrl.shuffleModeEnabled,
                repeatMode = ctrl.repeatMode,
            )
        }
    }

    private fun startPositionUpdates() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val ctrl = controller
                if (ctrl != null) {
                    val duration = ctrl.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                    _uiState.update {
                        it.copy(
                            positionMs = ctrl.currentPosition.coerceAtLeast(0L),
                            durationMs = duration.coerceAtLeast(0L),
                            hasNext = ctrl.hasNextMediaItem() ||
                                (ctrl.currentMediaItemIndex in 0 until queueLock.lastIndex),
                            hasPrevious = ctrl.hasPreviousMediaItem() ||
                                ctrl.currentMediaItemIndex > 0 ||
                                ctrl.currentPosition > 3_000L,
                            isSeekable = ctrl.isCurrentMediaItemSeekable,
                        )
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionUpdates() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun buildMediaItem(track: AudioTrack, playableUri: String): MediaItem {
        val extras = Bundle().apply {
            putString("track_id", track.id)
            putString("source_url", track.sourceUrl)
            track.localFilePath?.let { putString("local_file_path", it) }
            putString("track_origin", track.origin.name)
            putLong("duration_seconds", track.durationSeconds)
        }
        val artworkUri = track.thumbnailUrl
            .takeIf { it.startsWith("http") || it.startsWith("content://") }
            ?.let(Uri::parse)

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setArtworkUri(artworkUri)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(playableUri)
            .setMediaMetadata(metadata)
            .build()
    }
}
