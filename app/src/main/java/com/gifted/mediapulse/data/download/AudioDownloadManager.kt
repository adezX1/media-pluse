package com.gifted.mediapulse.data.download

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.gifted.mediapulse.data.local.AudioDao
import com.gifted.mediapulse.data.local.DownloadedTrackEntity
import com.gifted.mediapulse.data.local.DownloadedVideoEntity
import com.gifted.mediapulse.data.local.PreferencesRepository
import com.gifted.mediapulse.data.model.ActiveDownloadState
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.DownloadStatus
import com.gifted.mediapulse.data.model.downloadKeyFor
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import com.gifted.mediapulse.data.network.NetworkMonitor
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ProtocolException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AudioDownloadManager(
    private val context: Context,
    private val apiClient: McowAudioApiClient,
    private val ytGiftedApiClient: YtGiftedApiClient,
    private val audioDao: AudioDao,
    private val preferencesRepository: PreferencesRepository,
    private val notificationHelper: DownloadNotificationHelper,
    private val networkMonitor: NetworkMonitor,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Jobs keyed by download key (track id for audio, "video_<id>"
     * for video), so audio and video of the same item are fully
     * independent downloads. Guarded by [enqueueLock] for the
     * check-then-register step so rapid double taps cannot start two
     * jobs for the same item+type.
     */
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val enqueueLock = Any()

    /**
     * At most [DownloadGate.MAX_CONCURRENT_DOWNLOADS] downloads
     * (audio + video combined) progress at once; the rest queue in
     * QUEUED state and start automatically as slots free.
     */
    private val downloadGate = DownloadGate()

    private val _activeDownloads = MutableStateFlow<Map<String, ActiveDownloadState>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, ActiveDownloadState>> = _activeDownloads.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val audioDir: File
        get() = File(context.filesDir, "audio").apply { if (!exists()) mkdirs() }

    fun enqueueDownload(track: AudioTrack) {
        val key = downloadKeyFor(track.id, DownloadMediaType.AUDIO)
        val job: Job
        synchronized(enqueueLock) {
            if (activeJobs.containsKey(key)) return
            job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    downloadGate.withSlot {
                        performDownloadWithRetries(track)
                    }
                } catch (_: CancellationException) {
                    // Only clear state if no newer download for the
                    // same item+type has already replaced this one.
                    val registered = activeJobs[key]
                    if (registered == null || registered == coroutineContext[Job]) {
                        _activeDownloads.update { it - key }
                        notificationHelper.cancelNotification(key)
                    }
                } catch (t: Throwable) {
                    val msg = NetworkErrorSanitizer.userFriendlyMessage(
                        error = t,
                        fallback = "Download failed after $MAX_ATTEMPTS attempts. Tap retry to try again.",
                        isOffline = !networkMonitor.isCurrentlyOnline(),
                    )
                    _activeDownloads.update { current ->
                        current + (key to ActiveDownloadState(
                            track = track,
                            status = DownloadStatus.FAILED,
                            mediaType = DownloadMediaType.AUDIO,
                            attempt = MAX_ATTEMPTS,
                            maxAttempts = MAX_ATTEMPTS,
                            errorMessage = msg,
                        ))
                    }
                    notificationHelper.showFailed(key, track.title, msg)
                } finally {
                    coroutineContext[Job]?.let { activeJobs.remove(key, it) }
                }
            }
            activeJobs[key] = job
            _activeDownloads.update { current ->
                current + (key to ActiveDownloadState(
                    track = track,
                    status = DownloadStatus.QUEUED,
                    mediaType = DownloadMediaType.AUDIO,
                    attempt = 1,
                    maxAttempts = MAX_ATTEMPTS,
                ))
            }
            notificationHelper.showProgress(
                downloadId = key,
                title = track.title,
                statusText = if (downloadGate.availableSlots > 0) {
                    "Preparing audio stream…"
                } else {
                    "Queued — starts automatically when a download slot frees"
                },
                progressPercent = null,
            )
            job.start()
        }
    }

    /**
     * Cancel exactly one download, identified by its download key
     * (track id for audio, "video_<id>" for video). Cancelling the
     * audio of an item never touches its video download, and the
     * other way round. Works for queued downloads too: they are
     * removed before ever taking a slot.
     */
    fun cancelDownload(downloadKey: String) {
        val job = synchronized(enqueueLock) { activeJobs.remove(downloadKey) }
        job?.cancel()
        _activeDownloads.update { it - downloadKey }
        notificationHelper.cancelNotification(downloadKey)
        if (!downloadKey.startsWith("video_")) {
            val tempFile = File(audioDir, "${sanitizeFileName(downloadKey)}.part")
            if (tempFile.exists()) tempFile.delete()
        }
    }

    fun dismissFailedDownload(downloadKey: String) {
        _activeDownloads.update { it - downloadKey }
        notificationHelper.cancelNotification(downloadKey)
    }

    /**
     * Delete a downloaded audio track and verify it is gone. Both
     * the path on the in-memory track and the path stored in the DB
     * are removed (they can differ after re-downloads), plus any
     * leftover .part file. The DB row is removed only once the file
     * is verified absent; returns false (keeping the row, so the
     * track stays visible) when the file could not be deleted.
     */
    suspend fun deleteDownloadedTrack(track: AudioTrack): Boolean = withContext(Dispatchers.IO) {
        val storedPath = runCatching {
            audioDao.getDownloadedTrackById(track.id)?.localFilePath
        }.getOrNull()
        val locations = listOfNotNull(track.localFilePath, storedPath)
            .filter { it.isNotBlank() }
            .distinct()

        var allGone = true
        for (location in locations) {
            if (location.startsWith("content://")) {
                val uri = runCatching { Uri.parse(location) }.getOrNull()
                if (uri != null) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    val stillThere = runCatching {
                        context.contentResolver.query(uri, arrayOf("_id"), null, null, null)
                            ?.use { it.moveToFirst() } ?: false
                    }.getOrDefault(false)
                    if (stillThere) allGone = false
                }
                continue
            }
            val file = if (location.startsWith("file://")) {
                runCatching { Uri.parse(location).path }.getOrNull()?.let { File(it) }
            } else {
                File(location)
            }
            if (file == null) continue
            if (file.exists()) runCatching { file.delete() }
            // Leftover partial download for the same track.
            val part = File(file.parentFile, file.name + ".part")
            if (part.exists()) runCatching { part.delete() }
            val namedPart = File(audioDir, "${sanitizeFileName(track.id)}.part")
            if (namedPart.exists()) runCatching { namedPart.delete() }
            if (file.exists()) allGone = false
        }

        if (allGone) {
            audioDao.deleteDownloadedTrack(track.id)
        }
        allGone
    }

    suspend fun exportToMusicFolder(track: AudioTrack): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sourcePath = track.localFilePath
                ?: throw IOException("Track is not downloaded yet.")
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists()) throw IOException("Downloaded file not found.")

            val safeTitle = sanitizeExactTitleFileName(track.title)
            val extension = extensionForMime(track.mimeType, sourceFile.extension)
            val fileName = "$safeTitle.$extension"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.TITLE, track.title)
                    put(MediaStore.Audio.Media.ARTIST, track.artist)
                    put(MediaStore.Audio.Media.MIME_TYPE, track.mimeType)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/MediaPulse")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Could not create MediaStore entry.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IOException("Unable to open Music destination.")
                    values.clear()
                    values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Throwable) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                "Saved to Music/MediaPulse/$fileName"
            } else {
                val extMusicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                    ?: throw IOException("External music directory unavailable.")
                val target = File(extMusicDir, fileName)
                sourceFile.copyTo(target, overwrite = true)
                "Saved to ${target.name}"
            }
        }
    }

    suspend fun createShareIntent(track: AudioTrack): Intent? = withContext(Dispatchers.IO) {
        val rawLocation = track.localFilePath?.takeIf { it.isNotBlank() }
            ?: track.sourceUrl.takeIf {
                it.startsWith("content://") || it.startsWith("file://")
            }
            ?: return@withContext null

        val sharedDir = File(context.cacheDir, "shared_audio").apply { if (!exists()) mkdirs() }
        pruneOldSharedCache(sharedDir)

        val exactTitle = sanitizeExactTitleFileName(track.title)

        // Case 1: Content URI (Device Files via MediaStore or Document Provider)
        if (rawLocation.startsWith("content://")) {
            val contentUri = Uri.parse(rawLocation)
            val resolvedMime = context.contentResolver.getType(contentUri)
                ?.takeIf { it.isNotBlank() }
                ?: track.mimeType.ifBlank { "audio/mpeg" }
            val originalExt = resolveContentExtension(contentUri)
            val ext = extensionForMime(resolvedMime, originalExt)
            val exactFileName = "$exactTitle.$ext"
            val stagedFile = File(sharedDir, exactFileName)

            val staged = runCatching {
                context.contentResolver.openInputStream(contentUri)?.use { input ->
                    FileOutputStream(stagedFile).use { output ->
                        input.copyTo(output)
                    }
                }
                stagedFile.exists() && stagedFile.length() > 0L
            }.getOrDefault(false)

            if (staged) {
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    stagedFile,
                )
                return@withContext buildAudioShareIntent(
                    shareUri = shareUri,
                    mimeType = resolvedMime,
                    subject = track.title,
                    exactFileName = exactFileName,
                )
            }

            // Fallback directly to content URI if provider refuses stream read
            return@withContext buildAudioShareIntent(
                shareUri = contentUri,
                mimeType = resolvedMime,
                subject = track.title,
                exactFileName = exactFileName,
            )
        }

        // Case 2: Local disk file (Downloaded audio or file:// URI)
        val localFile = if (rawLocation.startsWith("file://")) {
            Uri.parse(rawLocation).path?.let { File(it) }
        } else {
            File(rawLocation)
        }
        if (localFile == null || !localFile.exists()) return@withContext null

        val mime = track.mimeType.ifBlank { "audio/mpeg" }
        val ext = extensionForMime(mime, localFile.extension)
        val exactFileName = "$exactTitle.$ext"
        val stagedFile = File(sharedDir, exactFileName)

        runCatching {
            localFile.copyTo(stagedFile, overwrite = true)
        }
        val fileToShare = if (stagedFile.exists() && stagedFile.length() > 0L) stagedFile else localFile

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            fileToShare,
        )
        buildAudioShareIntent(
            shareUri = uri,
            mimeType = mime,
            subject = track.title,
            exactFileName = exactFileName,
        )
    }

    private fun buildAudioShareIntent(
        shareUri: Uri,
        mimeType: String,
        subject: String,
        exactFileName: String,
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "audio/*" }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TITLE, exactFileName)
            clipData = ClipData.newUri(context.contentResolver, exactFileName, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveContentExtension(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx).orEmpty()
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (ext.isNotBlank() && ext.length <= 5) return@runCatching ext
                    }
                }
                ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun pruneOldSharedCache(sharedDir: File) {
        val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
        val files = sharedDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.forEachIndexed { index, file ->
            if (index >= 3 || file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }

    private suspend fun performDownloadWithRetries(track: AudioTrack) {
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IOException("No internet connection. Reconnect and tap retry.")
        }
        var lastError: Throwable? = null
        var ytFallbackTried = false
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                performDownloadOnce(track, attempt)
                return
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                lastError = t
                val tempFile = File(audioDir, "${sanitizeFileName(track.id)}.part")
                if (tempFile.exists()) tempFile.delete()
                if (!networkMonitor.isCurrentlyOnline()) {
                    throw IOException("Internet connection lost. Reconnect and tap retry.")
                }
                // mcow is the default audio source; after two failed mcow
                // attempts, fall back to yt.gifted.co.ke audio once before
                // continuing with the remaining mcow attempts.
                if (attempt == 2 && !ytFallbackTried &&
                    McowAudioApiClient.isYouTubeUrl(track.sourceUrl)
                ) {
                    ytFallbackTried = true
                    val ytResult = runCatching { performYtAudioDownload(track, attempt) }
                    if (ytResult.isSuccess) return
                    if (ytResult.exceptionOrNull() is CancellationException) {
                        throw ytResult.exceptionOrNull() as CancellationException
                    }
                    val ytTemp = File(audioDir, "${sanitizeFileName(track.id)}.part")
                    if (ytTemp.exists()) ytTemp.delete()
                }
                if (attempt < MAX_ATTEMPTS) {
                    _activeDownloads.update { current ->
                        current + (track.id to ActiveDownloadState(
                            track = track,
                            status = DownloadStatus.DOWNLOADING,
                            attempt = attempt + 1,
                            maxAttempts = MAX_ATTEMPTS,
                        ))
                    }
                    notificationHelper.showProgress(
                        downloadId = track.id,
                        title = track.title,
                        statusText = "Retrying download (${attempt + 1}/$MAX_ATTEMPTS)…",
                        progressPercent = null,
                    )
                    delay(attempt * 800L)
                }
            }
        }
        throw lastError ?: IOException("Download failed after $MAX_ATTEMPTS attempts.")
    }

    /** Audio download via yt.gifted.co.ke (fallback when mcow fails). */
    private suspend fun performYtAudioDownload(track: AudioTrack, attempt: Int) {
        val info = ytGiftedApiClient.resolveMedia(track.sourceUrl)
        val url = info.downloadAudioUrl.takeIf { it.startsWith("http") }
            ?: throw IOException("Video service returned no audio download link.")
        _activeDownloads.update { current ->
            current + (track.id to ActiveDownloadState(
                track = track,
                status = DownloadStatus.DOWNLOADING,
                attempt = attempt,
                maxAttempts = MAX_ATTEMPTS,
            ))
        }
        notificationHelper.showProgress(
            downloadId = track.id,
            title = track.title,
            statusText = "Downloading audio (backup source)…",
            progressPercent = null,
        )
        apiClient.openStreamCall(url).use { response ->
            if (!response.isSuccessful) {
                throw IOException("Audio download failed (HTTP ${response.code})")
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val body = response.body ?: throw IOException("Empty audio stream body.")
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                throw IOException("Audio host returned metadata instead of audio bytes.")
            }
            val headerMime = detectMimeType(
                contentType,
                response.header("Content-Disposition"),
                if (info.audioFormat.contains("mp3", ignoreCase = true)) {
                    "audio/mpeg"
                } else {
                    "audio/mp4"
                },
            )
            streamWithSniffing(
                track = track,
                input = body.byteStream(),
                totalBytes = body.contentLength(),
                headerMime = headerMime,
                attempt = attempt,
                onJsonPayloadFound = {
                    throw IOException("Audio host returned metadata instead of audio bytes.")
                },
            )
        }
    }

    /**
     * Video download via yt.gifted.co.ke at the requested quality
     * (720p default; the API falls back to the best available quality).
     * Saved to Movies/MediaPulse so it appears in the Library videos tab.
     */
    fun enqueueVideoDownload(
        track: AudioTrack,
        quality: String = YtGiftedApiClient.DEFAULT_QUALITY,
    ) {
        val key = downloadKeyFor(track.id, DownloadMediaType.VIDEO)
        synchronized(enqueueLock) {
            if (activeJobs.containsKey(key)) return
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val (actualQuality, mediaUri) = downloadGate.withSlot {
                        performVideoDownload(track, quality)
                    }
                    // Record the video half of the per-type downloaded
                    // state; the audio record (if any) is untouched.
                    audioDao.upsertDownloadedVideo(
                        DownloadedVideoEntity(
                            trackId = track.id,
                            title = track.title,
                            quality = actualQuality,
                            mediaUri = mediaUri,
                        ),
                    )
                    _activeDownloads.update { it - key }
                    notificationHelper.showCompleted(
                        downloadId = key,
                        title = track.title,
                        message = "Saved video ($actualQuality) to Movies/MediaPulse",
                    )
                    _events.tryEmit("Saved video ($actualQuality) to Library")
                } catch (_: CancellationException) {
                    val registered = activeJobs[key]
                    if (registered == null || registered == coroutineContext[Job]) {
                        _activeDownloads.update { it - key }
                        notificationHelper.cancelNotification(key)
                    }
                } catch (t: Throwable) {
                    val msg = NetworkErrorSanitizer.userFriendlyMessage(
                        error = t,
                        fallback = "Video download failed. Please check your connection and try again.",
                        isOffline = !networkMonitor.isCurrentlyOnline(),
                    )
                    _activeDownloads.update { current ->
                        current + (key to ActiveDownloadState(
                            track = track,
                            status = DownloadStatus.FAILED,
                            mediaType = DownloadMediaType.VIDEO,
                            attempt = 1,
                            maxAttempts = 1,
                            errorMessage = msg,
                            quality = quality,
                        ))
                    }
                    notificationHelper.showFailed(key, track.title, msg)
                    _events.tryEmit(msg)
                } finally {
                    coroutineContext[Job]?.let { activeJobs.remove(key, it) }
                }
            }
            activeJobs[key] = job
            _activeDownloads.update { current ->
                current + (key to ActiveDownloadState(
                    track = track,
                    status = DownloadStatus.QUEUED,
                    mediaType = DownloadMediaType.VIDEO,
                    attempt = 1,
                    maxAttempts = 1,
                    quality = quality,
                ))
            }
            notificationHelper.showProgress(
                downloadId = key,
                title = track.title,
                statusText = if (downloadGate.availableSlots > 0) {
                    "Preparing video download ($quality)…"
                } else {
                    "Queued — starts automatically when a download slot frees"
                },
                progressPercent = null,
            )
            job.start()
        }
    }

    private suspend fun performVideoDownload(
        track: AudioTrack,
        quality: String,
    ): Pair<String, String> {
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IOException("No internet connection. Reconnect and tap retry.")
        }
        val jobId = downloadKeyFor(track.id, DownloadMediaType.VIDEO)
        val info = ytGiftedApiClient.resolveMedia(track.sourceUrl, quality)
        val url = info.downloadVideoUrl.takeIf { it.startsWith("http") }
            ?: throw IOException("Video service returned no video download link.")
        val actualQuality = info.videoQuality.ifBlank { quality }
        val extension = info.videoFormat.lowercase()
            .takeIf { it in setOf("mp4", "webm", "mkv") } ?: "mp4"
        val fileName = sanitizeExactTitleFileName(track.title) + " [$actualQuality]." + extension
        val mimeType = if (extension == "webm") "video/webm" else "video/mp4"

        _activeDownloads.update { current ->
            current + (jobId to ActiveDownloadState(
                track = track,
                status = DownloadStatus.DOWNLOADING,
                mediaType = DownloadMediaType.VIDEO,
                attempt = 1,
                maxAttempts = 1,
                quality = quality,
            ))
        }

        var savedMediaUri = ""
        apiClient.openStreamCall(url).use { response ->
            if (!response.isSuccessful) {
                throw IOException("Video download failed (HTTP ${response.code})")
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val body = response.body ?: throw IOException("Empty video stream body.")
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                throw IOException("Video host returned metadata instead of video bytes.")
            }
            val totalBytes = body.contentLength()

            suspend fun copyVideoTo(output: java.io.OutputStream) {
                val input = body.byteStream()
                val buffer = ByteArray(16 * 1024)
                var downloaded = 0L
                var lastEmitTime = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    downloaded += read
                    val now = System.currentTimeMillis()
                    if (now - lastEmitTime >= 200L) {
                        lastEmitTime = now
                        val progress = if (totalBytes > 0L) {
                            (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        _activeDownloads.update { current ->
                            current + (jobId to ActiveDownloadState(
                                track = track,
                                status = DownloadStatus.DOWNLOADING,
                                mediaType = DownloadMediaType.VIDEO,
                                bytesDownloaded = downloaded,
                                totalBytes = totalBytes,
                                progress = progress,
                                attempt = 1,
                                maxAttempts = 1,
                                quality = quality,
                            ))
                        }
                        val pct = progress?.let { (it * 100).toInt() }
                        notificationHelper.showProgress(
                            downloadId = jobId,
                            title = track.title,
                            statusText = if (pct != null) {
                                "Downloading video $actualQuality ($pct%)"
                            } else {
                                "Downloading video $actualQuality…"
                            },
                            progressPercent = pct,
                        )
                    }
                }
                output.flush()
                if (downloaded < 16 * 1024L) {
                    throw IOException("Video stream was incomplete ($downloaded bytes).")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.TITLE, track.title)
                    put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_MOVIES + "/MediaPulse",
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Unable to create video entry in Gallery.")
                try {
                    resolver.openOutputStream(uri)?.use { out -> copyVideoTo(out) }
                        ?: throw IOException("Unable to open Gallery output.")
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    savedMediaUri = uri.toString()
                } catch (e: Throwable) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    ?: throw IOException("Movies folder unavailable.")
                val mediaPulseDir = File(dir, "MediaPulse").apply {
                    if (!exists()) mkdirs()
                }
                val targetFile = File(mediaPulseDir, fileName)
                FileOutputStream(targetFile).use { out ->
                    copyVideoTo(out)
                }
                savedMediaUri = targetFile.absolutePath
            }
        }
        return actualQuality to savedMediaUri
    }

    private suspend fun performDownloadOnce(track: AudioTrack, attempt: Int) {
        val settings = preferencesRepository.settingsFlow.first()
        val isDirectAudioUrl = track.id.startsWith("tiktok_audio_") ||
            track.sourceUrl.contains("tikwm.com", ignoreCase = true)

        val streamBufferUrl = if (isDirectAudioUrl) {
            track.sourceUrl
        } else {
            apiClient.buildStreamBufferUrl(settings.apiBaseUrl, track.sourceUrl)
        }

        _activeDownloads.update { current ->
            current + (track.id to ActiveDownloadState(
                track = track,
                status = DownloadStatus.DOWNLOADING,
                attempt = attempt,
                maxAttempts = MAX_ATTEMPTS,
            ))
        }

        var effectiveUrl = streamBufferUrl
        var resolvedMime = "audio/mpeg"

        // On odd attempts for YouTube tracks, resolve direct CDN link first (fast + Content-Length),
        // and fall back to &stream=true on even attempts or if JSON returns no separate link.
        if (!isDirectAudioUrl && attempt % 2 == 1) {
            val resolvedInfo = runCatching {
                apiClient.resolveAudioInfo(settings.apiBaseUrl, track.sourceUrl)
            }.getOrNull()
            if (resolvedInfo != null && resolvedInfo.downloadUrl.startsWith("http")) {
                effectiveUrl = resolvedInfo.downloadUrl
                resolvedMime = resolvedInfo.mimeType
            }
        }

        var completed = false
        apiClient.openStreamCall(effectiveUrl).use { initialResponse ->
            if (!initialResponse.isSuccessful) {
                throw IOException("Download failed (HTTP ${initialResponse.code})")
            }

            val contentType = initialResponse.header("Content-Type").orEmpty().lowercase()
            val body = initialResponse.body ?: throw IOException("Empty audio stream body.")

            if (contentType.contains("application/json") || contentType.contains("text/")) {
                val textPayload = body.string()
                val trimmed = textPayload.trimStart()
                if (trimmed.startsWith("{")) {
                    val info = apiClient.parseAudioStreamInfo(trimmed, streamBufferUrl, settings.apiBaseUrl)
                    effectiveUrl = info.downloadUrl
                    resolvedMime = info.mimeType
                } else {
                    throw IOException("Server returned text/HTML instead of audio stream.")
                }
            } else {
                val headerMime = detectMimeType(contentType, initialResponse.header("Content-Disposition"), resolvedMime)
                var redirectedViaJson = false
                streamWithSniffing(
                    track = track,
                    input = body.byteStream(),
                    totalBytes = body.contentLength(),
                    headerMime = headerMime,
                    attempt = attempt,
                    onJsonPayloadFound = { jsonString ->
                        redirectedViaJson = true
                        val info = apiClient.parseAudioStreamInfo(jsonString, streamBufferUrl, settings.apiBaseUrl)
                        effectiveUrl = info.downloadUrl
                        resolvedMime = info.mimeType
                    },
                )
                if (!redirectedViaJson) {
                    completed = true
                }
            }
        }

        if (completed) return

        // Avoid infinite loop on the same streamBufferUrl if JSON didn't give a distinct CDN URL
        val targetDownloadUrl = if (effectiveUrl == streamBufferUrl && !isDirectAudioUrl) {
            streamBufferUrl
        } else {
            effectiveUrl
        }

        apiClient.openStreamCall(targetDownloadUrl).use { cdnResponse ->
            if (!cdnResponse.isSuccessful) {
                throw IOException("Stream transfer failed (HTTP ${cdnResponse.code})")
            }
            val contentType = cdnResponse.header("Content-Type").orEmpty().lowercase()
            val body = cdnResponse.body ?: throw IOException("Empty audio stream body.")
            if (contentType.contains("text/html")) {
                throw IOException("Audio host returned HTML instead of audio bytes.")
            }
            val headerMime = detectMimeType(contentType, cdnResponse.header("Content-Disposition"), resolvedMime)
            streamWithSniffing(
                track = track,
                input = body.byteStream(),
                totalBytes = body.contentLength(),
                headerMime = headerMime,
                attempt = attempt,
                onJsonPayloadFound = {
                    throw IOException("Audio host returned metadata instead of audio bytes.")
                },
            )
        }
    }

    private suspend fun streamWithSniffing(
        track: AudioTrack,
        input: InputStream,
        totalBytes: Long,
        headerMime: String,
        attempt: Int,
        onJsonPayloadFound: (String) -> Unit,
    ) {
        val probeBuffer = ByteArray(4096)
        val probeRead = readUpTo(input, probeBuffer)
        if (probeRead <= 0) {
            throw IOException("Received 0 bytes from audio stream.")
        }

        val firstNonSpace = (0 until probeRead)
            .firstOrNull { !probeBuffer[it].toInt().toChar().isWhitespace() }
            ?.let { probeBuffer[it].toInt().toChar() }

        if (firstNonSpace == '{') {
            val rest = ByteArrayOutputStream().apply {
                write(probeBuffer, 0, probeRead)
                input.copyTo(this)
            }.toString(Charsets.UTF_8.name())
            onJsonPayloadFound(rest)
            return
        }
        if (firstNonSpace == '<') {
            throw IOException("Server returned HTML page instead of audio stream.")
        }

        val safeTrackId = sanitizeFileName(track.id)
        val sniffedMime = sniffAudioMimeFromMagicBytes(probeBuffer, probeRead) ?: headerMime
        val ext = extensionForMime(sniffedMime, "")
        val partFile = File(audioDir, "$safeTrackId.part")
        val finalFile = File(audioDir, "$safeTrackId.$ext")

        var downloaded = 0L
        var lastEmitTime = 0L

        FileOutputStream(partFile).use { output ->
            output.write(probeBuffer, 0, probeRead)
            downloaded += probeRead

            val buffer = ByteArray(16 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val read = try {
                    input.read(buffer)
                } catch (eof: ProtocolException) {
                    // Proxy streams (&stream=true) often close socket after piping all audio
                    // without a trailing chunked terminator. Preserve valid audio payloads >= 64 KB.
                    val nearComplete = totalBytes > 0L && downloaded >= (totalBytes * 0.98).toLong()
                    if (downloaded >= 64 * 1024L && (totalBytes <= 0L || nearComplete)) {
                        -1
                    } else {
                        throw eof
                    }
                } catch (eof: EOFException) {
                    val nearComplete = totalBytes > 0L && downloaded >= (totalBytes * 0.98).toLong()
                    if (downloaded >= 64 * 1024L && (totalBytes <= 0L || nearComplete)) {
                        -1
                    } else {
                        throw eof
                    }
                }
                if (read == -1) break
                output.write(buffer, 0, read)
                downloaded += read

                val now = System.currentTimeMillis()
                if (now - lastEmitTime >= 150L) {
                    lastEmitTime = now
                    val progress = if (totalBytes > 0L) {
                        (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    _activeDownloads.update { current ->
                        current + (track.id to ActiveDownloadState(
                            track = track,
                            status = DownloadStatus.DOWNLOADING,
                            bytesDownloaded = downloaded,
                            totalBytes = totalBytes,
                            progress = progress,
                            attempt = attempt,
                            maxAttempts = MAX_ATTEMPTS,
                        ))
                    }
                    val pct = progress?.let { (it * 100).toInt() }
                    val mbDownloaded = String.format(java.util.Locale.US, "%.1f MB", downloaded / (1024.0 * 1024.0))
                    val statusMsg = if (pct != null && totalBytes > 0L) {
                        val mbTotal = String.format(java.util.Locale.US, "%.1f MB", totalBytes / (1024.0 * 1024.0))
                        "Downloading $pct% ($mbDownloaded / $mbTotal)"
                    } else {
                        "Downloading ($mbDownloaded buffered)"
                    }
                    notificationHelper.showProgress(
                        downloadId = track.id,
                        title = track.title,
                        statusText = statusMsg,
                        progressPercent = pct,
                    )
                }
            }
            output.flush()
        }

        if (downloaded < 4 * 1024L || !partFile.exists()) {
            if (partFile.exists()) partFile.delete()
            throw IOException("Audio stream was incomplete ($downloaded bytes).")
        }

        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }

        // Remove any older cached files for this track with a different extension (e.g. .mp3 vs .m4a)
        audioDir.listFiles()?.forEach { existing ->
            if (existing.nameWithoutExtension == safeTrackId && existing.name != finalFile.name) {
                existing.delete()
            }
        }

        audioDao.upsertDownloadedTrack(
            DownloadedTrackEntity(
                id = track.id,
                title = track.title,
                artist = track.artist,
                durationText = track.durationText,
                durationSeconds = track.durationSeconds,
                thumbnailUrl = track.thumbnailUrl,
                sourceUrl = track.sourceUrl,
                localFilePath = finalFile.absolutePath,
                fileSizeBytes = finalFile.length(),
                mimeType = sniffedMime,
            )
        )

        _activeDownloads.update { it - track.id }
        notificationHelper.showCompleted(
            downloadId = track.id,
            title = track.title,
            message = "Saved to Offline Library",
        )
    }

    private fun readUpTo(input: InputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val r = input.read(target, total, target.size - total)
            if (r == -1) break
            total += r
        }
        return total
    }

    private fun sniffAudioMimeFromMagicBytes(bytes: ByteArray, length: Int): String? {
        if (length >= 3 && bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) {
            return "audio/mpeg"
        }
        if (length >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0) {
            val layerBits = bytes[1].toInt() and 0x06
            return if (layerBits == 0x00) "audio/aac" else "audio/mpeg"
        }
        if (length >= 8 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() && bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()) {
            return "audio/mp4"
        }
        if (length >= 4 && (bytes[0].toInt() and 0xFF) == 0x1A && (bytes[1].toInt() and 0xFF) == 0x45 && (bytes[2].toInt() and 0xFF) == 0xDF && (bytes[3].toInt() and 0xFF) == 0xA3) {
            return "audio/webm"
        }
        if (length >= 4 && bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() && bytes[2] == 'g'.code.toByte() && bytes[3] == 'S'.code.toByte()) {
            return "audio/ogg"
        }
        if (length >= 4 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()) {
            return "audio/wav"
        }
        if (length >= 4 && bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()) {
            return "audio/flac"
        }
        return null
    }

    private fun detectMimeType(
        contentType: String,
        contentDisposition: String?,
        fallback: String = "audio/mpeg",
    ): String {
        val disposition = contentDisposition.orEmpty().lowercase()
        return when {
            contentType.contains("mp4") || disposition.contains(".m4a") -> "audio/mp4"
            contentType.contains("aac") || disposition.contains(".aac") -> "audio/aac"
            contentType.contains("webm") || contentType.contains("opus") || disposition.contains(".webm") -> "audio/webm"
            contentType.contains("ogg") || disposition.contains(".ogg") -> "audio/ogg"
            contentType.contains("wav") || disposition.contains(".wav") -> "audio/wav"
            contentType.contains("flac") || disposition.contains(".flac") -> "audio/flac"
            contentType.contains("mpeg") || contentType.contains("mp3") || disposition.contains(".mp3") -> "audio/mpeg"
            else -> fallback
        }
    }

    private fun extensionForMime(mimeType: String, existingExt: String): String {
        if (existingExt.isNotBlank()) return existingExt
        return when (mimeType.lowercase()) {
            "audio/mp4" -> "m4a"
            "audio/aac" -> "aac"
            "audio/webm" -> "webm"
            "audio/ogg" -> "ogg"
            "audio/wav" -> "wav"
            "audio/flac" -> "flac"
            else -> "mp3"
        }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "audio_track" }.take(64)
    }

    private fun sanitizeExactTitleFileName(raw: String): String {
        return raw
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .trimEnd('.')
            .ifBlank { "MediaPulse Audio" }
            .take(180)
    }

    companion object {
        const val MAX_ATTEMPTS = 5
    }
}
