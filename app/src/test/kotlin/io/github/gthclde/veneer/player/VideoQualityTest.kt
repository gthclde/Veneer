package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoQualityTest {
    @Test
    fun backgroundAlwaysLowest() {
        assertEquals(VideoQuality.P144, VideoQuality.effective(VideoQuality.P1080, background = true, meteredCap = null))
        assertEquals(VideoQuality.P144, VideoQuality.effective(null, background = true, meteredCap = VideoQuality.P480))
    }

    @Test
    fun automaticUnlessCapped() {
        assertNull(VideoQuality.effective(null, background = false, meteredCap = null))
        assertEquals(VideoQuality.P480, VideoQuality.effective(null, background = false, meteredCap = VideoQuality.P480))
    }

    @Test
    fun lowerOfChoiceAndCap() {
        assertEquals(VideoQuality.P480, VideoQuality.effective(VideoQuality.P1080, background = false, meteredCap = VideoQuality.P480))
        assertEquals(VideoQuality.P240, VideoQuality.effective(VideoQuality.P240, background = false, meteredCap = VideoQuality.P480))
        assertEquals(VideoQuality.P720, VideoQuality.effective(VideoQuality.P720, background = false, meteredCap = null))
    }

    @Test
    fun names() {
        assertEquals("tiny", VideoQuality.P144.youtubeName)
        assertEquals("1080p", VideoQuality.P1080.label)
        assertEquals(VideoQuality.P360, VideoQuality.fromName("P360"))
        assertNull(VideoQuality.fromName(null))
    }
}
