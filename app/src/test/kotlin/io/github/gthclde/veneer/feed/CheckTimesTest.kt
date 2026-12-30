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

    @Test fun storedAndReadBack() {
        var stored = ""
        val times = CheckTimes(load = { CheckTimes.decode(stored) }, save = { stored = CheckTimes.encode(it) })
        times.checked("UUSHa", now = 5)
        times.checked("UULFb", now = 7)
        assertEquals("UUSHa=5;UULFb=7", stored)
        val again = CheckTimes(load = { CheckTimes.decode(stored) }, save = {})
        assertFalse(again.due("UUSHa", now = 6, intervalMs = 10))
    }

    @Test fun brokenStoredTextIsIgnored() {
        assertEquals(mapOf("UUSHa" to 5L), CheckTimes.decode("UUSHa=5;nonsense;UULFb=x;"))
        assertEquals(emptyMap<String, Long>(), CheckTimes.decode(null))
    }
}
