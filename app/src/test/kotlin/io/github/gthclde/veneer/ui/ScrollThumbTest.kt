package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScrollThumbTest {
    @Test fun nothingToScrollShowsNoBar() {
        assertNull(scrollThumb(offset = 0, content = 300, viewport = 300, minLength = 10f))
        assertNull(scrollThumb(offset = 0, content = 200, viewport = 300, minLength = 10f))
        assertNull(scrollThumb(offset = 0, content = 0, viewport = 0, minLength = 10f))
        // A lazy list that is not measured yet.
        assertNull(scrollThumb(offset = 0, content = Int.MAX_VALUE, viewport = 0, minLength = 10f))
    }

    @Test fun theBarGoesFromTopToBottom() {
        assertEquals(ScrollThumb(0f, 100f), scrollThumb(offset = 0, content = 900, viewport = 300, minLength = 10f))
        assertEquals(ScrollThumb(100f, 100f), scrollThumb(offset = 300, content = 900, viewport = 300, minLength = 10f))
        assertEquals(ScrollThumb(200f, 100f), scrollThumb(offset = 600, content = 900, viewport = 300, minLength = 10f))
    }

    @Test fun aLongListKeepsABarThatCanBeSeen() {
        assertEquals(ScrollThumb(0f, 32f), scrollThumb(offset = 0, content = 90_000, viewport = 300, minLength = 32f))
        assertEquals(ScrollThumb(268f, 32f), scrollThumb(offset = 89_700, content = 90_000, viewport = 300, minLength = 32f))
    }
}
