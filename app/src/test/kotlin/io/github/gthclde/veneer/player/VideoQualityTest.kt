package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoQualityTest {
    @Test
    fun pictureSizeTellsTheQualityOnScreen() {
        assertEquals(VideoQuality.P480, VideoQuality.ofPicture(854, 480))
        assertEquals(VideoQuality.P240, VideoQuality.ofPicture(426, 240))
        assertEquals(VideoQuality.P1080, VideoQuality.ofPicture(1920, 1080))
        // Wide film: 1080p's width, less height.
        assertEquals(VideoQuality.P1080, VideoQuality.ofPicture(1920, 800))
        // Vertical.
        assertEquals(VideoQuality.P720, VideoQuality.ofPicture(720, 1280))
        assertEquals(VideoQuality.P2160, VideoQuality.ofPicture(7680, 4320))
        assertNull(VideoQuality.ofPicture(0, 0))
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
            watchUrl("abc", 95, "original+de", QualityTarget.fixed(VideoQuality.P720)),
        )
        // With Auto the lowest quality goes along: YouTube chooses between the two.
        assertEquals(
            "https://www.youtube.com/watch?v=abc#veneer=quality:hd720,qualitymin:tiny",
            watchUrl("abc", 0, null, QualityTarget(VideoQuality.P144, VideoQuality.P720)),
        )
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
