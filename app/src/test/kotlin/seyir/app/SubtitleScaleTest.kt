package seyir.app

import seyir.app.ui.MAX_SUBTITLE_SCALE
import seyir.app.ui.MIN_SUBTITLE_SCALE
import seyir.app.ui.canDecreaseSubtitleScale
import seyir.app.ui.canIncreaseSubtitleScale
import seyir.app.ui.formatSubtitleScale
import seyir.app.ui.stepSubtitleScale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubtitleScaleTest {
    @Test
    fun `steps subtitle scale in 10 percent increments and clamps bounds`() {
        assertEquals(1.1, stepSubtitleScale(1.0, 1))
        assertEquals(0.9, stepSubtitleScale(1.0, -1))
        assertEquals(1.4, stepSubtitleScale(1.25, 1))
        assertEquals(1.2, stepSubtitleScale(1.25, -1))
        assertEquals(MIN_SUBTITLE_SCALE, stepSubtitleScale(MIN_SUBTITLE_SCALE, -1))
        assertEquals(MAX_SUBTITLE_SCALE, stepSubtitleScale(MAX_SUBTITLE_SCALE, 1))
    }

    @Test
    fun `formats percentage and reports step bounds`() {
        assertEquals("100%", formatSubtitleScale(1.0))
        assertEquals("125%", formatSubtitleScale(1.25))
        assertFalse(canDecreaseSubtitleScale(MIN_SUBTITLE_SCALE))
        assertTrue(canIncreaseSubtitleScale(MIN_SUBTITLE_SCALE))
        assertTrue(canDecreaseSubtitleScale(MAX_SUBTITLE_SCALE))
        assertFalse(canIncreaseSubtitleScale(MAX_SUBTITLE_SCALE))
    }
}
