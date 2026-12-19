package com.gifted.mediapulse.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.gifted.mediapulse.MainActivity
import com.gifted.mediapulse.R
import com.gifted.mediapulse.data.network.TikWmApiClient
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

class PulsePlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        ensurePlaybackNotificationChannel()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(25_000)
            .setReadTimeoutMs(60_000)
            .setDefaultRequestProperties(mapOf("Accept-Encoding" to "identity"))
            .setUserAgent(TikWmApiClient.BROWSER_USER_AGENT)

        // Wrap HTTP factory inside DefaultDataSource.Factory so file://, content://, and http/https all work
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(1001)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setChannelName(R.string.playback_channel_name)
            .build().apply {
                setSmallIcon(R.drawable.ic_notification_pulse)
            }
        setMediaNotificationProvider(notificationProvider)

        // Keep the notification mode button icon in sync when repeat/shuffle
        // is changed from inside the app.
        player.addListener(object : Player.Listener {
            override fun onRepeatModeChanged(repeatMode: Int) = refreshModeButtons()
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
                refreshModeButtons()
        })

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(PlaybackSessionCallback())
            .build()
        refreshModeButtons()
    }

    private fun currentMode(): PlaybackMode {
        val player = mediaSession?.player ?: return PlaybackMode.OFF
        return PlaybackMode.fromState(player.repeatMode, player.shuffleModeEnabled)
    }

    private fun modeButton(mode: PlaybackMode): CommandButton {
        val icon = when (mode) {
            PlaybackMode.OFF -> CommandButton.ICON_REPEAT_OFF
            PlaybackMode.REPEAT_ALL -> CommandButton.ICON_REPEAT_ALL
            PlaybackMode.REPEAT_ONE -> CommandButton.ICON_REPEAT_ONE
            PlaybackMode.SHUFFLE -> CommandButton.ICON_SHUFFLE_ON
        }
        val labelRes = when (mode) {
            PlaybackMode.OFF -> R.string.playback_mode_off
            PlaybackMode.REPEAT_ALL -> R.string.playback_mode_repeat_all
            PlaybackMode.REPEAT_ONE -> R.string.playback_mode_repeat_one
            PlaybackMode.SHUFFLE -> R.string.playback_mode_shuffle
        }
        // SLOT_OVERFLOW is required: Android 13+ system media controls only
        // place custom buttons from the overflow slot (slots 4-5); secondary
        // slots are ignored by System UI / Samsung media panel.
        return CommandButton.Builder(icon)
            .setSessionCommand(SessionCommand(ACTION_CYCLE_PLAYBACK_MODE, Bundle.EMPTY))
            .setDisplayName(getString(labelRes))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    }

    private fun mediaButtonPreferences(mode: PlaybackMode): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .setDisplayName(getString(R.string.previous_track))
            .setSlots(CommandButton.SLOT_BACK)
            .build(),
        CommandButton.Builder(CommandButton.ICON_PLAY)
            .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
            .setDisplayName(getString(R.string.play_track))
            .setSlots(CommandButton.SLOT_CENTRAL)
            .build(),
        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .setDisplayName(getString(R.string.next_track))
            .setSlots(CommandButton.SLOT_FORWARD)
            .build(),
        modeButton(mode),
    )

    private fun refreshModeButtons() {
        val session = mediaSession ?: return
        val mode = currentMode()
        session.setCustomLayout(listOf(modeButton(mode)))
        session.setMediaButtonPreferences(mediaButtonPreferences(mode))
    }

    private inner class PlaybackSessionCallback : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val mode = PlaybackMode.fromState(
                session.player.repeatMode,
                session.player.shuffleModeEnabled,
            )
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(SessionCommand(ACTION_CYCLE_PLAYBACK_MODE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setCustomLayout(listOf(modeButton(mode)))
                .setMediaButtonPreferences(mediaButtonPreferences(mode))
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_CYCLE_PLAYBACK_MODE) {
                val player = session.player
                val next = PlaybackMode.fromState(
                    player.repeatMode,
                    player.shuffleModeEnabled,
                ).next()
                player.shuffleModeEnabled = next.shuffleEnabled
                player.repeatMode = next.repeatMode
                refreshModeButtons()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun ensurePlaybackNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(PLAYBACK_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    PLAYBACK_CHANNEL_ID,
                    getString(R.string.playback_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.playback_channel_description)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "mediapulse_playback"
        const val ACTION_CYCLE_PLAYBACK_MODE =
            "com.gifted.mediapulse.action.CYCLE_PLAYBACK_MODE"
    }
}
