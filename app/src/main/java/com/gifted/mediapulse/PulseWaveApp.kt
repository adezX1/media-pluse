package com.gifted.mediapulse

import android.app.Application
import com.gifted.mediapulse.data.download.AudioDownloadManager
import com.gifted.mediapulse.data.download.DownloadNotificationHelper
import com.gifted.mediapulse.data.download.TikTokMediaDownloader
import com.gifted.mediapulse.data.local.DeviceAudioScanner
import com.gifted.mediapulse.data.local.DeviceMediaManager
import com.gifted.mediapulse.data.local.PreferencesRepository
import com.gifted.mediapulse.data.local.PulseWaveDatabase
import com.gifted.mediapulse.data.network.AppUpdateChecker
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.data.network.NetworkMonitor
import com.gifted.mediapulse.data.network.TikWmApiClient
import com.gifted.mediapulse.data.network.YtGiftedApiClient
import com.gifted.mediapulse.data.repository.AudioRepository
import com.gifted.mediapulse.playback.PlaybackControllerManager

class AppContainer(application: Application) {
    val networkMonitor = NetworkMonitor(application)
    val apiClient = McowAudioApiClient(
        isOnlineProvider = { networkMonitor.isCurrentlyOnline() },
    )
    val ytGiftedApiClient = YtGiftedApiClient(
        okHttpClient = apiClient.okHttpClient,
        isOnlineProvider = { networkMonitor.isCurrentlyOnline() },
    )
    val tikWmApiClient = TikWmApiClient(
        okHttpClient = apiClient.okHttpClient,
        isOnlineProvider = { networkMonitor.isCurrentlyOnline() },
    )
    val appUpdateChecker = AppUpdateChecker(
        okHttpClient = apiClient.okHttpClient,
        isOnlineProvider = { networkMonitor.isCurrentlyOnline() },
    )
    private val database = PulseWaveDatabase.getInstance(application)
    val preferencesRepository = PreferencesRepository(application)
    private val deviceAudioScanner = DeviceAudioScanner(application)
    val deviceMediaManager = DeviceMediaManager(application)
    val notificationHelper = DownloadNotificationHelper(application)

    val audioRepository = AudioRepository(
        apiClient = apiClient,
        ytGiftedApiClient = ytGiftedApiClient,
        audioDao = database.audioDao(),
        preferencesRepository = preferencesRepository,
        deviceAudioScanner = deviceAudioScanner,
        deviceMediaManager = deviceMediaManager,
    )
    val downloadManager = AudioDownloadManager(
        context = application,
        apiClient = apiClient,
        ytGiftedApiClient = ytGiftedApiClient,
        audioDao = database.audioDao(),
        preferencesRepository = preferencesRepository,
        notificationHelper = notificationHelper,
        networkMonitor = networkMonitor,
    )
    val tikTokMediaDownloader = TikTokMediaDownloader(
        context = application,
        okHttpClient = apiClient.okHttpClient,
        notificationHelper = notificationHelper,
        networkMonitor = networkMonitor,
    )
    val playbackManager = PlaybackControllerManager(
        context = application,
        audioRepository = audioRepository,
        apiClient = apiClient,
        ytGiftedApiClient = ytGiftedApiClient,
        networkMonitor = networkMonitor,
    )
}

class PulseWaveApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
