package seyir.app.player

import kotlin.test.Test
import kotlin.test.assertEquals

class ThumbnailSourceTest {
    @Test
    fun `bucket step scales with video duration`() {
        assertEquals(2.0, ThumbnailSource.bucketStepFor(null))
        assertEquals(2.0, ThumbnailSource.bucketStepFor(180.0))
        assertEquals(6.0, ThumbnailSource.bucketStepFor(1318.0))
        assertEquals(12.0, ThumbnailSource.bucketStepFor(3600.0))
        assertEquals(20.0, ThumbnailSource.bucketStepFor(7200.0))
    }
}
