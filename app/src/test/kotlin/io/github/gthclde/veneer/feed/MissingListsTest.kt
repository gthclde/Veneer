package io.github.gthclde.veneer.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissingListsTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test fun aMissingListIsSkippedForAWeekThenAskedAgain() {
        val lists = MissingLists.inMemory()
        assertFalse(lists.skip("UUSHabc", now = 0))
        lists.missing("UUSHabc", now = 0)
        assertTrue(lists.skip("UUSHabc", now = 6 * day))
        assertFalse(lists.skip("UUSHabc", now = 7 * day))
    }

    @Test fun aListThatIsFoundAgainIsNotSkipped() {
        val lists = MissingLists.inMemory()
        lists.missing("UULFabc", now = 0)
        lists.found("UULFabc")
        assertFalse(lists.skip("UULFabc", now = 1))
    }

    @Test fun storedAndReadBack() {
        var stored = ""
        val lists = MissingLists(load = { MissingLists.decode(stored) }, save = { stored = MissingLists.encode(it) })
        lists.missing("UUSHa", now = 5)
        lists.missing("UULFb", now = 7)
        assertEquals(mapOf("UUSHa" to 5L, "UULFb" to 7L), MissingLists.decode(stored))
        val again = MissingLists(load = { MissingLists.decode(stored) }, save = {})
        assertTrue(again.skip("UUSHa", now = 6))
    }

    @Test fun brokenStoredTextIsIgnored() {
        assertEquals(mapOf("UUSHa" to 5L), MissingLists.decode("UUSHa=5;nonsense;UULFb=x;"))
        assertEquals(emptyMap<String, Long>(), MissingLists.decode(null))
    }
}
