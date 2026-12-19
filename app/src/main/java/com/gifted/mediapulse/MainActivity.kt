package com.gifted.mediapulse

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.gifted.mediapulse.data.local.AppThemeMode
import com.gifted.mediapulse.data.model.AudioTrack
import com.gifted.mediapulse.data.model.DownloadMediaType
import com.gifted.mediapulse.data.model.downloadKeyFor
import com.gifted.mediapulse.data.network.McowAudioApiClient
import com.gifted.mediapulse.ui.components.ACTION_PIP_TOGGLE_PLAY_PAUSE
import com.gifted.mediapulse.ui.components.DownloadChoiceDialog
import com.gifted.mediapulse.ui.components.MiniPlayerBar
import com.gifted.mediapulse.ui.components.NowPlayingSheet
import com.gifted.mediapulse.ui.components.OrionAlertBanner
import com.gifted.mediapulse.ui.components.ProVideoPlayerOverlay
import com.gifted.mediapulse.ui.components.UpdateAvailableDialog
import com.gifted.mediapulse.ui.screens.HomeScreen
import com.gifted.mediapulse.ui.screens.LibraryScreen
import com.gifted.mediapulse.ui.screens.SettingsScreen
import com.gifted.mediapulse.ui.theme.PulseWaveTheme
import com.gifted.mediapulse.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

const val ROUTE_HOME = "home"
const val ROUTE_LIBRARY = "library"
const val ROUTE_SETTINGS = "settings"

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val TopDestinations = listOf(
    TopDestination(
        route = ROUTE_HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    TopDestination(
        route = ROUTE_LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Rounded.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
    ),
    TopDestination(
        route = ROUTE_SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
)

class MainActivity : ComponentActivity() {

    private val appContainer: AppContainer
        get() = (application as PulseWaveApp).container

    override fun onStart() {
        super.onStart()
        appContainer.playbackManager.connect()
    }

    override fun onStop() {
        appContainer.playbackManager.release()
        super.onStop()
    }

    private var isVideoSessionActive: Boolean = false
    private var pipAspectRatioFloat: Float = 16f / 9f
    private var isPipVideoPlaying: Boolean = true

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            isVideoSessionActive &&
            supportsPip()
        ) {
            enterVideoPipMode()
        }
    }

    private fun supportsPip(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun updateVideoPipState(
        active: Boolean = isVideoSessionActive,
        aspectRatio: Float = pipAspectRatioFloat,
        isPlaying: Boolean = isPipVideoPlaying,
    ) {
        isVideoSessionActive = active
        pipAspectRatioFloat = aspectRatio.coerceIn(0.45f, 2.35f)
        isPipVideoPlaying = isPlaying
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && supportsPip()) {
            runCatching {
                setPictureInPictureParams(buildVideoPipParams())
            }
        }
    }

    private fun enterVideoPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && supportsPip() && isVideoSessionActive) {
            runCatching {
                enterPictureInPictureMode(buildVideoPipParams())
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildVideoPipParams(): PictureInPictureParams {
        val clampedRatio = pipAspectRatioFloat.coerceIn(0.45f, 2.35f)
        val aspectRational = Rational((clampedRatio * 1000f).toInt(), 1000)

        val toggleIntent = Intent(ACTION_PIP_TOGGLE_PLAY_PAUSE).setPackage(packageName)
        val togglePendingIntent = PendingIntent.getBroadcast(
            this,
            1001,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val iconRes = if (isPipVideoPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val title = if (isPipVideoPlaying) "Pause" else "Play"
        val playPauseAction = RemoteAction(
            AndroidIcon.createWithResource(this, iconRes),
            title,
            title,
            togglePendingIntent,
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRational)
            .setActions(listOf(playPauseAction))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(isVideoSessionActive)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(appContainer),
            )
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = when (settings.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            LaunchedEffect(isDarkTheme) {
                val barStyle = if (isDarkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    )
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            PulseWaveTheme(darkTheme = isDarkTheme) {
                MediaPulseRoot(
                    activity = this,
                    viewModel = viewModel,
                    onUpdatePipState = ::updateVideoPipState,
                    onEnterPip = ::enterVideoPipMode,
                )
            }
        }
    }
}

@Composable
private fun MediaPulseRoot(
    activity: ComponentActivity,
    viewModel: MainViewModel,
    onUpdatePipState: (active: Boolean, aspectRatio: Float, isPlaying: Boolean) -> Unit,
    onEnterPip: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    val discoverState by viewModel.discoverState.collectAsStateWithLifecycle()
    val tikTokState by viewModel.tikTokState.collectAsStateWithLifecycle()
    val tikTokSaveProgress by viewModel.tikTokSaveProgress.collectAsStateWithLifecycle()
    val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val downloadedVideoTrackIds by viewModel.downloadedVideoTrackIds
        .collectAsStateWithLifecycle()
    val deviceTracks by viewModel.deviceTracks.collectAsStateWithLifecycle()
    val deviceVideos by viewModel.deviceVideos.collectAsStateWithLifecycle()
    val deviceFolders by viewModel.deviceFolders.collectAsStateWithLifecycle()
    val videoProgressMap by viewModel.videoProgressMap.collectAsStateWithLifecycle()
    val folderBrowserState by viewModel.folderBrowserState.collectAsStateWithLifecycle()
    val videoPlayerSession by viewModel.videoPlayerSession.collectAsStateWithLifecycle()
    val pendingSystemDelete by viewModel.pendingSystemDelete.collectAsStateWithLifecycle()
    val hasDevicePermission by viewModel.hasDevicePermission.collectAsStateWithLifecycle()
    val hasVideoPermission by viewModel.hasVideoPermission.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    var showFullPlayer by rememberSaveable { mutableStateOf(false) }
    var nowPlayingDownloadChoiceTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var hasRequestedNotifPermission by rememberSaveable { mutableStateOf(false) }
    var videoAspectRatio by remember { mutableStateOf(16f / 9f) }
    var isVideoPlayingForPip by remember { mutableStateOf(true) }
    var isInPipMode by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity.isInPictureInPictureMode,
        )
    }

    DisposableEffect(activity) {
        val pipListener = Consumer<PictureInPictureModeChangedInfo> { info ->
            isInPipMode = info.isInPictureInPictureMode
            if (!info.isInPictureInPictureMode &&
                !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) {
                viewModel.closeVideoPlayer()
            }
        }
        activity.addOnPictureInPictureModeChangedListener(pipListener)
        onDispose {
            activity.removeOnPictureInPictureModeChangedListener(pipListener)
        }
    }

    LaunchedEffect(videoPlayerSession, videoAspectRatio, isVideoPlayingForPip) {
        onUpdatePipState(
            videoPlayerSession != null,
            videoAspectRatio,
            isVideoPlayingForPip,
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDeviceAudio()
                // Silent, throttled update check on foreground visits.
                viewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {},
    )

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            val perm = viewModel.requiredAudioPermission()
            val actuallyGranted = granted ||
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            if (actuallyGranted) {
                viewModel.refreshDeviceAudio()
                uiScope.launch {
                    snackbarHostState.showSnackbar("Device audio library updated")
                }
            } else {
                val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
                uiScope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = if (permanentlyDenied) {
                            "Enable Audio permission in App Settings, or use Pick Audio Files."
                        } else {
                            "Permission not granted. You can also use Pick Audio Files."
                        },
                        actionLabel = if (permanentlyDenied) "Settings" else null,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                        runCatching { context.startActivity(intent) }
                    }
                }
            }
        },
    )

    val videoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            val perm = viewModel.requiredVideoPermission()
            val actuallyGranted = granted ||
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            if (actuallyGranted) {
                viewModel.refreshDeviceAudio()
                uiScope.launch {
                    snackbarHostState.showSnackbar("Device video library updated")
                }
            } else {
                val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
                uiScope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = if (permanentlyDenied) {
                            "Enable Video permission in App Settings, or use Pick Video Files."
                        } else {
                            "Permission not granted. You can also use Pick Video Files."
                        },
                        actionLabel = if (permanentlyDenied) "Settings" else null,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                        runCatching { context.startActivity(intent) }
                    }
                }
            }
        },
    )

    val safAudioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            viewModel.importDeviceAudio(uris)
        },
    )

    val safVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            viewModel.importDeviceVideos(uris)
        },
    )

    val safFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            viewModel.openPickedFolder(uri)
        },
    )

    val systemDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
        onResult = { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                viewModel.onSystemDeleteConfirmed()
            } else {
                viewModel.onSystemDeleteCancelled()
            }
        },
    )

    LaunchedEffect(pendingSystemDelete) {
        val pending = pendingSystemDelete ?: return@LaunchedEffect
        runCatching {
            systemDeleteLauncher.launch(
                IntentSenderRequest.Builder(pending.intentSender).build(),
            )
        }.onFailure {
            viewModel.onSystemDeleteCancelled()
        }
    }

    val ensureNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRequestedNotifPermission) {
            hasRequestedNotifPermission = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        ensureNotificationPermission()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(playbackState.errorMessage) {
        val err = playbackState.errorMessage
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.clearPlaybackError()
        }
    }

    val downloadedIds = remember(downloadedTracks) {
        downloadedTracks.map { it.id }.toSet()
    }
    val downloadedMap = remember(downloadedTracks) {
        downloadedTracks.associateBy { it.id }
    }

    val shareTrackAction: (AudioTrack) -> Unit = { track ->
        val localTrack = downloadedMap[track.id] ?: track
        uiScope.launch {
            val intent = viewModel.createShareIntent(localTrack)
            if (intent != null) {
                context.startActivity(Intent.createChooser(intent, "Share Audio"))
            } else {
                snackbarHostState.showSnackbar("Audio file is unavailable to share.")
            }
        }
    }

    val bottomMiniPlayerExtraPadding = if (playbackState.currentTrack != null) 78 else 0

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    OrionAlertBanner(snackbarData = data)
                }
            },
            bottomBar = {
                Column {
                    if (playbackState.currentTrack != null) {
                        MiniPlayerBar(
                            playbackState = playbackState,
                            onOpenFullPlayer = { showFullPlayer = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                            onSkipPrevious = viewModel::skipPrevious,
                            onClose = {
                                showFullPlayer = false
                                viewModel.closePlayer()
                            },
                        )
                    }

                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentDestination = navBackStackEntry?.destination

                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars,
                        tonalElevation = 0.dp,
                    ) {
                        TopDestinations.forEach { destination ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == destination.route
                            } == true

                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                modifier = Modifier.testTag("nav_${destination.route}"),
                                icon = {
                                    if (destination.route == ROUTE_SETTINGS &&
                                        updateState.availableUpdate != null
                                    ) {
                                        BadgedBox(badge = { Badge() }) {
                                            Icon(
                                                imageVector = if (selected) {
                                                    destination.selectedIcon
                                                } else {
                                                    destination.unselectedIcon
                                                },
                                                contentDescription = stringResource(
                                                    destination.labelRes,
                                                ) + " (update available)",
                                            )
                                        }
                                    } else if (destination.route == ROUTE_LIBRARY &&
                                        activeDownloads.isNotEmpty()
                                    ) {
                                        BadgedBox(
                                            badge = {
                                                Badge { Text(activeDownloads.size.toString()) }
                                            },
                                        ) {
                                            Icon(
                                                imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                                contentDescription = stringResource(destination.labelRes),
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                            contentDescription = stringResource(destination.labelRes),
                                        )
                                    }
                                },
                                label = { Text(stringResource(destination.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = ROUTE_HOME,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(ROUTE_HOME) {
                    HomeScreen(
                        isOnline = isOnline,
                        discoverState = discoverState,
                        tikTokState = tikTokState,
                        tikTokSaveProgress = tikTokSaveProgress,
                        searchHistory = searchHistory,
                        downloadedTrackIds = downloadedIds,
                        downloadedVideoTrackIds = downloadedVideoTrackIds,
                        activeDownloads = activeDownloads,
                        playbackState = playbackState,
                        bottomInsetPadding = bottomMiniPlayerExtraPadding,
                        onOpenLibrary = {
                            navController.navigate(ROUTE_LIBRARY) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onQueryChanged = viewModel::onQueryChanged,
                        onSearch = viewModel::search,
                        onClearSearch = viewModel::clearSearch,
                        onDeleteHistoryItem = viewModel::deleteHistoryItem,
                        onClearHistory = viewModel::clearSearchHistory,
                        onPlayTrack = { track, list ->
                            ensureNotificationPermission()
                            viewModel.playTrack(track, list)
                        },
                        onPlayAllResults = { list, shuffle ->
                            ensureNotificationPermission()
                            viewModel.playTrackList(list, shuffle)
                        },
                        onDownloadTrack = { track ->
                            ensureNotificationPermission()
                            viewModel.downloadTrack(track)
                        },
                        onStreamVideo = { track, quality ->
                            ensureNotificationPermission()
                            viewModel.streamVideo(track, quality)
                        },
                        onDownloadVideo = { track, quality ->
                            ensureNotificationPermission()
                            viewModel.downloadVideo(track, quality)
                        },
                        onFetchAvailableQualities = { track ->
                            viewModel.fetchAvailableVideoQualities(track)
                        },
                        onCancelDownload = viewModel::cancelDownload,
                        onPlayNext = { track ->
                            ensureNotificationPermission()
                            viewModel.playNext(track)
                        },
                        onAddToQueue = { track ->
                            ensureNotificationPermission()
                            viewModel.addToQueue(track)
                        },
                        onExportMusic = { track ->
                            viewModel.exportToMusic(downloadedMap[track.id] ?: track)
                        },
                        onShareTrack = shareTrackAction,
                        onTikTokUrlChanged = viewModel::onTikTokUrlChanged,
                        onFetchTikTokPost = viewModel::fetchTikTokPost,
                        onClearTikTokPost = viewModel::clearTikTokPost,
                        onSetTikTokVideoPreview = viewModel::setTikTokVideoPreview,
                        onSetTikTokHdVideo = viewModel::setTikTokHdVideo,
                        onTogglePhotoSelection = viewModel::togglePhotoSelection,
                        onSelectAllPhotos = viewModel::selectAllPhotos,
                        onDeselectAllPhotos = viewModel::deselectAllPhotos,
                        onDownloadSelectedPhotos = {
                            ensureNotificationPermission()
                            viewModel.downloadSelectedTikTokPhotos()
                        },
                        onDownloadSinglePhoto = { idx ->
                            ensureNotificationPermission()
                            viewModel.downloadSingleTikTokPhoto(idx)
                        },
                        onDownloadTikTokVideo = { hd ->
                            ensureNotificationPermission()
                            viewModel.downloadTikTokVideo(hd)
                        },
                        onOpenTikTokProPlayer = viewModel::openTikTokVideoInProPlayer,
                        onStreamTikTokAudio = {
                            ensureNotificationPermission()
                            viewModel.streamTikTokAudio()
                        },
                        onDownloadTikTokAudio = {
                            ensureNotificationPermission()
                            viewModel.downloadTikTokAudio()
                        },
                    )
                }

                composable(ROUTE_LIBRARY) {
                    LibraryScreen(
                        downloadedTracks = downloadedTracks,
                        deviceTracks = deviceTracks,
                        deviceVideos = deviceVideos,
                        deviceFolders = deviceFolders,
                        videoProgressMap = videoProgressMap,
                        folderBrowserState = folderBrowserState,
                        hasDevicePermission = hasDevicePermission,
                        hasVideoPermission = hasVideoPermission,
                        activeDownloads = activeDownloads,
                        downloadedVideoTrackIds = downloadedVideoTrackIds,
                        playbackState = playbackState,
                        bottomInsetPadding = bottomMiniPlayerExtraPadding,
                        onPlayTrack = { track, list ->
                            ensureNotificationPermission()
                            viewModel.playTrack(track, list)
                        },
                        onPlayTrackList = { list, shuffle ->
                            ensureNotificationPermission()
                            viewModel.playTrackList(list, shuffle)
                        },
                        onScanDeviceAudio = {
                            val perm = viewModel.requiredAudioPermission()
                            val isGrantedNow = ContextCompat.checkSelfPermission(
                                context,
                                perm,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (isGrantedNow) {
                                viewModel.refreshDeviceAudio()
                                uiScope.launch {
                                    snackbarHostState.showSnackbar("Device audio library updated")
                                }
                            } else {
                                audioPermissionLauncher.launch(perm)
                            }
                        },
                        onImportDeviceFiles = {
                            safAudioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onRemoveImportedDeviceTrack = viewModel::removeImportedAudio,
                        onPickVideoFiles = {
                            safVideoPickerLauncher.launch(arrayOf("video/*"))
                        },
                        onScanDeviceVideos = {
                            val perm = viewModel.requiredVideoPermission()
                            val isGrantedNow = ContextCompat.checkSelfPermission(
                                context,
                                perm,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (isGrantedNow) {
                                viewModel.refreshDeviceAudio()
                                uiScope.launch {
                                    snackbarHostState.showSnackbar("Device video library updated")
                                }
                            } else {
                                videoPermissionLauncher.launch(perm)
                            }
                        },
                        onRemoveImportedVideo = viewModel::removeImportedVideo,
                        onPlayVideo = viewModel::playVideo,
                        onLoadVideoThumbnail = viewModel::loadVideoThumbnail,
                        onOpenNewFolder = {
                            safFolderPickerLauncher.launch(null)
                        },
                        onBrowseFolder = viewModel::browseFolder,
                        onRemoveFolder = viewModel::removeDeviceFolder,
                        onOpenSubFolder = viewModel::openSubFolder,
                        onNavigateFolderUp = viewModel::navigateFolderUp,
                        onCloseFolderBrowser = viewModel::closeFolderBrowser,
                        onRetryDownload = { state ->
                            ensureNotificationPermission()
                            viewModel.retryDownload(state)
                        },
                        onDownloadTrack = { track ->
                            ensureNotificationPermission()
                            viewModel.downloadTrack(track)
                        },
                        onDownloadVideo = { track, quality ->
                            ensureNotificationPermission()
                            viewModel.downloadVideo(track, quality)
                        },
                        onFetchAvailableQualities = { track ->
                            viewModel.fetchAvailableVideoQualities(track)
                        },
                        onCancelDownload = viewModel::cancelDownload,
                        onDismissFailedDownload = viewModel::dismissFailedDownload,
                        onDeleteDownload = viewModel::deleteDownload,
                        onDeleteDeviceAudio = viewModel::deleteDeviceAudio,
                        onDeleteDeviceVideo = viewModel::deleteDeviceVideo,
                        onDeleteLibrarySelection = viewModel::deleteLibrarySelection,
                        onExportMusic = viewModel::exportToMusic,
                        onShareTrack = shareTrackAction,
                        onPlayNext = { track ->
                            ensureNotificationPermission()
                            viewModel.playNext(track)
                        },
                        onAddToQueue = { track ->
                            ensureNotificationPermission()
                            viewModel.addToQueue(track)
                        },
                    )
                }

                composable(ROUTE_SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        downloadedTracks = downloadedTracks,
                        updateState = updateState,
                        bottomInsetPadding = bottomMiniPlayerExtraPadding,
                        onSelectThemeMode = viewModel::setThemeMode,
                        onToggleDirectStreamBuffer = viewModel::setDirectStreamBuffer,
                        onCheckUpdates = { viewModel.checkForUpdates(manual = true) },
                        onOpenUpdateDialog = viewModel::openUpdateDialogIfAvailable,
                        onDownloadUpdate = {
                            val update = updateState.availableUpdate
                            if (update != null) {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(update.apkUrl),
                                )
                                runCatching { context.startActivity(intent) }
                                    .onFailure {
                                        uiScope.launch {
                                            snackbarHostState.showSnackbar(
                                                "Could not open browser for update link",
                                            )
                                        }
                                    }
                            }
                        },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showFullPlayer && playbackState.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            val currentTrack = playbackState.currentTrack
            val resolvedTrack = currentTrack?.let { downloadedMap[it.id] ?: it }
            if (resolvedTrack != null) {
                NowPlayingSheet(
                    playbackState = playbackState.copy(currentTrack = resolvedTrack),
                    isAudioDownloaded = downloadedIds.contains(resolvedTrack.id),
                    isVideoDownloaded = downloadedVideoTrackIds.contains(resolvedTrack.id),
                    activeDownloads = listOfNotNull(
                        activeDownloads[
                            downloadKeyFor(resolvedTrack.id, DownloadMediaType.AUDIO)
                        ],
                        activeDownloads[
                            downloadKeyFor(resolvedTrack.id, DownloadMediaType.VIDEO)
                        ],
                    ),
                    onDismiss = { showFullPlayer = false },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onSkipForward10s = viewModel::skipForward10s,
                    onSkipBackward10s = viewModel::skipBackward10s,
                    onSkipNext = viewModel::skipNext,
                    onSkipPrevious = viewModel::skipPrevious,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                    onSetSleepTimer = viewModel::setSleepTimerMinutes,
                    onSelectQueueIndex = viewModel::jumpToQueueIndex,
                    onRemoveQueueIndex = viewModel::removeFromQueue,
                    onDownloadClick = { track ->
                        ensureNotificationPermission()
                        if (McowAudioApiClient.isYouTubeUrl(track.sourceUrl)) {
                            // Audio/video chooser, usable even when
                            // one type is already downloaded.
                            nowPlayingDownloadChoiceTrack = track
                        } else {
                            viewModel.downloadTrack(track)
                        }
                    },
                    onCancelDownloadClick = viewModel::cancelDownload,
                    onExportMusicClick = viewModel::exportToMusic,
                    onShareClick = shareTrackAction,
                    onAddToQueueClick = viewModel::addToQueue,
                )
            }
        }

        AnimatedVisibility(
            visible = videoPlayerSession != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val session = videoPlayerSession
            if (session != null) {
                ProVideoPlayerOverlay(
                    playlist = session.playlist,
                    initialIndex = session.initialIndex,
                    isInPipMode = isInPipMode,
                    onEnterPip = onEnterPip,
                    onVideoAspectRatioChanged = { ratio -> videoAspectRatio = ratio },
                    onPlayingStateChanged = { playing -> isVideoPlayingForPip = playing },
                    onLoadResumePosition = viewModel::loadVideoResumePosition,
                    onResolveStreamQuality = viewModel::resolveVideoStreamQuality,
                    onSaveProgress = viewModel::saveVideoProgress,
                    onDismiss = viewModel::closeVideoPlayer,
                )
            }
        }

        nowPlayingDownloadChoiceTrack?.let { track ->
            DownloadChoiceDialog(
                track = track,
                isAudioDownloaded = downloadedIds.contains(track.id),
                isVideoDownloaded = downloadedVideoTrackIds.contains(track.id),
                audioDownloadState = activeDownloads[
                    downloadKeyFor(track.id, DownloadMediaType.AUDIO)
                ],
                videoDownloadState = activeDownloads[
                    downloadKeyFor(track.id, DownloadMediaType.VIDEO)
                ],
                onCancelDownload = { key ->
                    nowPlayingDownloadChoiceTrack = null
                    viewModel.cancelDownload(key)
                },
                onDownloadAudio = {
                    nowPlayingDownloadChoiceTrack = null
                    ensureNotificationPermission()
                    viewModel.downloadTrack(track)
                },
                onDownloadVideo = { quality ->
                    nowPlayingDownloadChoiceTrack = null
                    ensureNotificationPermission()
                    viewModel.downloadVideo(track, quality)
                },
                onDismiss = { nowPlayingDownloadChoiceTrack = null },
                onFetchAvailableQualities = { t ->
                    viewModel.fetchAvailableVideoQualities(t)
                },
            )
        }

        val pendingUpdate = updateState.availableUpdate
        if (updateState.showDialog && pendingUpdate != null) {
            UpdateAvailableDialog(
                update = pendingUpdate,
                onUpdateNow = {
                    viewModel.closeUpdateDialog()
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(pendingUpdate.apkUrl))
                    runCatching { context.startActivity(intent) }.onFailure {
                        uiScope.launch {
                            snackbarHostState.showSnackbar("Could not open browser for update link")
                        }
                    }
                },
                onViewReleaseNotes = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(pendingUpdate.releaseNotesUrl))
                    runCatching { context.startActivity(intent) }
                },
                onLater = viewModel::dismissUpdateLater,
            )
        }
    }
}
