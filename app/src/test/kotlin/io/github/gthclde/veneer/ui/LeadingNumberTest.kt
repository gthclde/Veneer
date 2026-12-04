package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeadingNumberTest {
    @Test
    fun countsInSeveralLanguages() {
        assertEquals(246, leadingNumber("246 videos"))
        assertEquals(1234, leadingNumber("1,234 videos"))
        assertEquals(1234, leadingNumber("1.234 Videos"))
        assertEquals(1234, leadingNumber("1 234 vidéos"))
        assertNull(leadingNumber("No videos"))
    }
}
