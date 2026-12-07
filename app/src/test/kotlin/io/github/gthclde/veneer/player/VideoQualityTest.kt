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

    @Test
    fun startQualityGoesInTheFragment() {
        // Issue #90: the adapter presets it before YouTube picks its first stream.
        assertEquals(
            "https://www.youtube.com/watch?v=abc&t=95s#veneer=audio:original+de,quality:hd720",
            watchUrl("abc", 95, "original+de", VideoQuality.P720),
        )
        assertEquals("https://www.youtube.com/watch?v=abc#veneer=quality:tiny", watchUrl("abc", 0, null, VideoQuality.P144))
        assertEquals("https://www.youtube.com/watch?v=abc", watchUrl("abc", null, null, null))
    }

    @Test
    fun adapterKnowsEveryQualityStep() {
        // content.js maps YouTube's names to heights for YouTube's quality memory.
        val script = java.io.File("src/main/assets/extensions/veneer/content.js").readText()
        val line = script.lines().single { it.startsWith("const QUALITY_HEIGHTS") }
        val heights = Regex("""(\w+): (\d+)""").findAll(line).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        assertEquals(VideoQuality.entries.associate { it.youtubeName to it.height }, heights)
    }
}
