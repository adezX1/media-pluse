package com.gifted.mediapulse

import com.gifted.mediapulse.ui.components.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatBytesTest {

    private val kb = 1024L
    private val mb = 1024L * kb
    private val gb = 1024L * mb
    private val tb = 1024L * gb

    @Test
    fun `small sizes stay in B KB and MB`() {
        assertEquals("0 B", formatBytes(0L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("2 KB", formatBytes(2L * kb))
        assertEquals("5.0 MB", formatBytes(5L * mb))
        assertEquals("1023 MB", formatBytes(1023L * mb))
    }

    @Test
    fun `1024 MB and above display as GB`() {
        assertEquals("1.0 GB", formatBytes(1024L * mb))
        assertEquals("1.0 GB", formatBytes(gb))
        assertEquals("3.9 GB", formatBytes(3972L * mb))
        assertEquals("500 GB", formatBytes(500L * gb))
    }

    @Test
    fun `1024 GB and above display as TB`() {
        assertEquals("1.0 TB", formatBytes(1024L * gb))
        assertEquals("2.5 TB", formatBytes(5L * tb / 2L))
    }
}
