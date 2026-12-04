package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekTapsTest {
    private val taps = SeekTaps(stepSeconds = 10.0, doubleTapMs = 300)

    @Test
    fun `a double tap is one step`() {
        assertFalse(taps.tap(forward = true, nowMs = 0))
        assertTrue(taps.tap(forward = true, nowMs = 200))
        assertEquals(10.0, taps.finish(), 0.0)
        assertFalse(taps.seeking)
    }

    @Test
    fun `six quick taps on the left are five steps back`() {
        var t = 0L
        val counted = (1..6).map { taps.tap(forward = false, nowMs = t).also { t += 250 } }
        assertEquals(listOf(false, true, true, true, true, true), counted)
        assertEquals(-50.0, taps.seconds, 0.0)
        assertEquals(-50.0, taps.finish(), 0.0)
    }

    @Test
    fun `taps on the other side count in their own direction`() {
        taps.tap(forward = true, nowMs = 0)
        taps.tap(forward = true, nowMs = 100)
        taps.tap(forward = true, nowMs = 200)
        taps.tap(forward = false, nowMs = 300)
        assertEquals(10.0, taps.finish(), 0.0)
    }

    @Test
    fun `two slow taps are two ordinary taps`() {
        assertFalse(taps.tap(forward = true, nowMs = 0))
        assertFalse(taps.tap(forward = true, nowMs = 500))
        assertFalse(taps.seeking)
    }

    @Test
    fun `after finishing, the next tap is an ordinary one again`() {
        taps.tap(forward = true, nowMs = 0)
        taps.tap(forward = true, nowMs = 100)
        taps.finish()
        assertFalse(taps.tap(forward = true, nowMs = 150))
    }
}
