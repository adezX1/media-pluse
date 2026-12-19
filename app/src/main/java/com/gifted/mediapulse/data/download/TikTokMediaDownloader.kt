package com.gifted.mediapulse.data.download

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.gifted.mediapulse.data.model.TikTokPost
import com.gifted.mediapulse.data.model.TikTokSaveProgress
import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import com.gifted.mediapulse.data.network.NetworkMonitor
import com.gifted.mediapulse.data.network.TikWmApiClient
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

class TikTokMediaDownloader(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val notificationHelper: DownloadNotificationHelper,
    private val networkMonitor: NetworkMonitor,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _saveProgress = MutableStateFlow<TikTokSaveProgress?>(null)
    val saveProgress: StateFlow<TikTokSaveProgress?> = _saveProgress.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun cancelJob(jobId: String) {
        activeJobs.remove(jobId)?.cancel()
        notificationHelper.cancelNotification(jobId)
        _saveProgress.value = null
    }

    fun downloadVideo(post: TikTokPost, videoUrl: String, label: String) {
        val jobId = "tiktok_vid_${post.id}"
        if (activeJobs.containsKey(jobId)) return

        val job = scope.launch {
            try {
                _saveProgress.value = TikTokSaveProgress(
                    label = "Downloading $label…",
                    currentStep = 1,
                    totalSteps = 1,
                    progress = 0f,
                )
                notificationHelper.showProgress(
                    downloadId = jobId,
                    title = post.title.take(40),
                    statusText = "Downloading $label…",
                    progressPercent = 0,
                )

                val safeName = sanitize("${post.authorName}_${post.id}") + ".mp4"
                saveStreamToVideoGallery(
                    jobId = jobId,
                    displayTitle = post.title.take(40),
                    url = videoUrl,
                    fileName = safeName,
                )

                notificationHelper.showCompleted(
                    downloadId = jobId,
                    title = post.title.take(40),
                    message = "Saved video to Movies/MediaPulse",
                )
                _events.tryEmit("Saved $label to Movies/MediaPulse")
            } catch (_: CancellationException) {
                notificationHelper.cancelNotification(jobId)
            } catch (t: Throwable) {
                val msg = NetworkErrorSanitizer.userFriendlyMessage(
                    error = t,
                    fallback = "Video download failed. Please check your connection and try again.",
                    isOffline = !networkMonitor.isCurrentlyOnline(),
                )
                notificationHelper.showFailed(jobId, post.title.take(40), msg)
                _events.tryEmit(msg)
            } finally {
                activeJobs.remove(jobId)
                _saveProgress.value = null
            }
        }
        activeJobs[jobId] = job
    }

    fun downloadPhotos(post: TikTokPost, photoUrls: List<String>) {
        if (photoUrls.isEmpty()) return
        val jobId = "tiktok_photos_${post.id}"
        if (activeJobs.containsKey(jobId)) return

        val job = scope.launch {
            val total = photoUrls.size
            try {
                photoUrls.forEachIndexed { index, url ->
                    val step = index + 1
                    val overallPercent = ((index.toFloat() / total.toFloat()) * 100f).toInt()
                    _saveProgress.value = TikTokSaveProgress(
                        label = "Saving photo $step of $total…",
                        currentStep = step,
                        totalSteps = total,
                        progress = index.toFloat() / total.toFloat(),
                    )
                    notificationHelper.showProgress(
                        downloadId = jobId,
                        title = "TikTok Photos (${post.authorName})",
                        statusText = "Saving photo $step of $total…",
                        progressPercent = overallPercent,
                    )

                    val fileName = sanitize("${post.authorName}_${post.id}_slide_$step") + ".jpg"
                    saveImageToGallery(url = url, fileName = fileName)
                }

                notificationHelper.showCompleted(
                    downloadId = jobId,
                    title = "TikTok Photos Saved",
                    message = "Saved $total photo${if (total > 1) "s" else ""} to Pictures/MediaPulse",
                )
                _events.tryEmit("Saved $total photo${if (total > 1) "s" else ""} to Pictures/MediaPulse")
            } catch (_: CancellationException) {
                notificationHelper.cancelNotification(jobId)
            } catch (t: Throwable) {
                val msg = NetworkErrorSanitizer.userFriendlyMessage(
                    error = t,
                    fallback = "Photo download failed. Please check your connection and try again.",
                    isOffline = !networkMonitor.isCurrentlyOnline(),
                )
                notificationHelper.showFailed(jobId, "TikTok Photos", msg)
                _events.tryEmit(msg)
            } finally {
                activeJobs.remove(jobId)
                _saveProgress.value = null
            }
        }
        activeJobs[jobId] = job
    }

    private suspend fun saveStreamToVideoGallery(
        jobId: String,
        displayTitle: String,
        url: String,
        fileName: String,
    ) {
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
        }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("Referer", "https://www.tikwm.com/")
            .header("User-Agent", TikWmApiClient.BROWSER_USER_AGENT)
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Video download failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw IOException("Empty video stream")
            val totalBytes = body.contentLength()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MediaPulse")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Unable to create video entry in Gallery.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        copyWithProgress(body.byteStream(), out, totalBytes) { pct, loaded ->
                            _saveProgress.value = TikTokSaveProgress(
                                label = "Downloading video ($pct%)…",
                                currentStep = 1,
                                totalSteps = 1,
                                progress = if (totalBytes > 0) loaded.toFloat() / totalBytes else null,
                            )
                            notificationHelper.showProgress(
                                downloadId = jobId,
                                title = displayTitle,
                                statusText = if (totalBytes > 0) "Downloading $pct%" else "Downloading video…",
                                progressPercent = if (totalBytes > 0) pct else null,
                            )
                        }
                    } ?: throw IOException("Unable to open Gallery output.")
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Throwable) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    ?: throw IOException("Movies folder unavailable.")
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { out ->
                    copyWithProgress(body.byteStream(), out, totalBytes) { pct, loaded ->
                        _saveProgress.value = TikTokSaveProgress(
                            label = "Downloading video ($pct%)…",
                            currentStep = 1,
                            totalSteps = 1,
                            progress = if (totalBytes > 0) loaded.toFloat() / totalBytes else null,
                        )
                        notificationHelper.showProgress(
                            downloadId = jobId,
                            title = displayTitle,
                            statusText = if (totalBytes > 0) "Downloading $pct%" else "Downloading video…",
                            progressPercent = if (totalBytes > 0) pct else null,
                        )
                    }
                }
            }
        }
    }

    private fun saveImageToGallery(url: String, fileName: String) {
        if (!networkMonitor.isCurrentlyOnline()) {
            throw IOException("No internet connection. Check your Wi-Fi or mobile data and try again.")
        }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "image/*,*/*")
            .header("Accept-Encoding", "identity")
            .header("Referer", "https://www.tikwm.com/")
            .header("User-Agent", TikWmApiClient.BROWSER_USER_AGENT)
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Photo download failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw IOException("Empty photo body")
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val mime = when {
                contentType.contains("png") -> "image/png"
                contentType.contains("webp") -> "image/webp"
                else -> "image/jpeg"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MediaPulse")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Unable to create photo entry.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        body.byteStream().copyTo(out)
                    } ?: throw IOException("Unable to write photo.")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Throwable) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    ?: throw IOException("Pictures folder unavailable.")
                FileOutputStream(File(dir, fileName)).use { out ->
                    body.byteStream().copyTo(out)
                }
            }
        }
    }

    private suspend fun copyWithProgress(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        totalBytes: Long,
        onProgress: (percent: Int, bytesLoaded: Long) -> Unit,
    ) {
        val buf = ByteArray(16 * 1024)
        var loaded = 0L
        var lastUpdate = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buf)
            if (read == -1) break
            output.write(buf, 0, read)
            loaded += read
            val now = System.currentTimeMillis()
            if (now - lastUpdate >= 150L) {
                lastUpdate = now
                val pct = if (totalBytes > 0L) ((loaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                onProgress(pct, loaded)
            }
        }
        output.flush()
    }

    private fun sanitize(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "tiktok_media" }.take(54)
}
