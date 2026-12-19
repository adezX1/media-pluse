package com.gifted.mediapulse

import androidx.media3.common.Player
import com.gifted.mediapulse.playback.PlaybackMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackModeTest {

    @Test
    fun cycleOrderIsOffAllOneShuffleOff() {
        assertEquals(PlaybackMode.REPEAT_ALL, PlaybackMode.OFF.next())
        assertEquals(PlaybackMode.REPEAT_ONE, PlaybackMode.REPEAT_ALL.next())
        assertEquals(PlaybackMode.SHUFFLE, PlaybackMode.REPEAT_ONE.next())
        assertEquals(PlaybackMode.OFF, PlaybackMode.SHUFFLE.next())
    }

    @Test
    fun modeMappingToPlayerState() {
        assertEquals(Player.REPEAT_MODE_OFF, PlaybackMode.OFF.repeatMode)
        assertFalse(PlaybackMode.OFF.shuffleEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, PlaybackMode.REPEAT_ALL.repeatMode)
        assertFalse(PlaybackMode.REPEAT_ALL.shuffleEnabled)
        assertEquals(Player.REPEAT_MODE_ONE, PlaybackMode.REPEAT_ONE.repeatMode)
        assertFalse(PlaybackMode.REPEAT_ONE.shuffleEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, PlaybackMode.SHUFFLE.repeatMode)
        assertTrue(PlaybackMode.SHUFFLE.shuffleEnabled)
    }

    @Test
    fun fromStateRoundTrips() {
        PlaybackMode.entries.forEach { mode ->
            assertEquals(mode, PlaybackMode.fromState(mode.repeatMode, mode.shuffleEnabled))
        }
        // In-app shuffle toggle on its own reads as Shuffle in the notification.
        assertEquals(PlaybackMode.SHUFFLE, PlaybackMode.fromState(Player.REPEAT_MODE_OFF, true))
    }
}
