package io.github.gthclde.veneer.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckTimesTest {
    @Test fun dueAfterTheInterval() {
        val times = CheckTimes.inMemory()
        assertTrue(times.due("UC1", now = 0, intervalMs = 10))
        times.checked("UC1", now = 0)
        assertFalse(times.due("UC1", now = 9, intervalMs = 10))
        assertTrue(times.due("UC1", now = 10, intervalMs = 10))
    }

    @Test fun aForgottenChannelIsDueAtOnceAndTheChangeIsSaved() {
        var saved = emptyMap<String, Long>()
        val times = CheckTimes(load = { mapOf("UC1" to 0L, "UC2" to 0L) }, save = { saved = it })
        times.forget("UC1")
        assertTrue(times.due("UC1", now = 1, intervalMs = 10))
        assertFalse(times.due("UC2", now = 1, intervalMs = 10))
        assertEquals(mapOf("UC2" to 0L), saved)
    }
}
