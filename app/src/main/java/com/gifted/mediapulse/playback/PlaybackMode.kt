package com.gifted.mediapulse.playback

import androidx.media3.common.Player

/**
 * Single playback-mode cycle used by the notification button:
 * Off -> Repeat All -> Repeat One -> Shuffle -> Off.
 *
 * It maps onto the same player state the in-app controls use
 * (Player.repeatMode + Player.shuffleModeEnabled), so the notification,
 * mini-player and full player always stay in sync. Shuffle keeps
 * Repeat All on so shuffled playback continues through the queue.
 */
enum class PlaybackMode(val repeatMode: Int, val shuffleEnabled: Boolean) {
    OFF(Player.REPEAT_MODE_OFF, false),
    REPEAT_ALL(Player.REPEAT_MODE_ALL, false),
    REPEAT_ONE(Player.REPEAT_MODE_ONE, false),
    SHUFFLE(Player.REPEAT_MODE_ALL, true);

    fun next(): PlaybackMode = when (this) {
        OFF -> REPEAT_ALL
        REPEAT_ALL -> REPEAT_ONE
        REPEAT_ONE -> SHUFFLE
        SHUFFLE -> OFF
    }

    companion object {
        fun fromState(repeatMode: Int, shuffleEnabled: Boolean): PlaybackMode = when {
            shuffleEnabled -> SHUFFLE
            repeatMode == Player.REPEAT_MODE_ALL -> REPEAT_ALL
            repeatMode == Player.REPEAT_MODE_ONE -> REPEAT_ONE
            else -> OFF
        }
    }
}
