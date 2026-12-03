package seyir.app

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WindowFullscreenTest {
    @Test
    fun `borderlessStyle strips frame chrome and maximize bit while keeping visibility bits`() {
        val maximizedWindow = 0x17CF0000 // WS_VISIBLE | WS_CLIPSIBLINGS | WS_CLIPCHILDREN | WS_MAXIMIZE | chrome
        val stripped = Win32Borderless.borderlessStyle(maximizedWindow)
        assertEquals(0x16000000, stripped)
        assertEquals(0x16000000, Win32Borderless.borderlessStyle(0x16CF0000))
    }

    @Test
    fun `restoredStyle brings frame back without forcing WS_MAXIMIZE`() {
        assertEquals(0x16CF0000, Win32Borderless.restoredStyle(0x17CF0000))
        assertEquals(0x16CF0000, Win32Borderless.restoredStyle(0x16CF0000))
    }

    @Test
    fun `monitorBounds handles primary secondary and invalid monitor rects`() {
        val primary = intArrayOf(40, 0, 0, 1920, 1080, 0, 0, 1920, 1032, 1)
        assertContentEquals(intArrayOf(0, 0, 1920, 1080), Win32Borderless.monitorBounds(primary))

        val leftMonitor = intArrayOf(40, -1920, 120, 0, 1200, -1920, 120, 0, 1160, 0)
        assertContentEquals(intArrayOf(-1920, 120, 1920, 1080), Win32Borderless.monitorBounds(leftMonitor))

        assertNull(Win32Borderless.monitorBounds(intArrayOf(40, 0, 0, 0, 1080)))
        assertNull(Win32Borderless.monitorBounds(intArrayOf(40, 0, 0)))
    }

    @Test
    fun `normalPlacement clones and resets showCmd to SW_SHOWNORMAL`() {
        val saved = intArrayOf(44, 0, 3, -32000, -32000, -1, -1, 80, 60, 1320, 840)
        val restored = Win32Borderless.normalPlacement(saved)
        assertEquals(1, restored[2])
        assertEquals(3, saved[2])
        assertEquals(80, restored[7])
    }
}
