package io.github.gthclde.veneer.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** YouTube's wording of viewers on air, as seen on Lofi Girl's Live tab on 2026-12-03. */
class ViewerCountTest {
    @Test fun english() {
        assertEquals(8_300L, ViewerCount.parse("8.3K watching"))
        assertEquals(8_300L, ViewerCount.parse("8.3 thousand watching"))
        assertEquals(18_000L, ViewerCount.parse("18K watching"))
        assertEquals(142L, ViewerCount.parse("142 watching"))
        assertEquals(1_200_000L, ViewerCount.parse("1.2M watching"))
    }

    @Test fun wholeNumbersWithGrouping() {
        assertEquals(8_253L, ViewerCount.parse("8.253 aktive Zuschauer"))
        assertEquals(8_253L, ViewerCount.parse("8253 aktive Zuschauer"))
        assertEquals(8_253L, ViewerCount.parse("8,253 人が視聴中"))
        assertEquals(18_279L, ViewerCount.parse("18 279 spectateurs"))
    }

    @Test fun otherShortForms() {
        assertEquals(8_200L, ViewerCount.parse("8,2 k spectateurs"))
        assertEquals(8_200L, ViewerCount.parse("8,2 mille spectateurs"))
        assertEquals(1_200_000L, ViewerCount.parse("1,2 Mio. Zuschauer"))
        assertEquals(18_000L, ViewerCount.parse("1.8万 人が視聴中"))
        assertEquals(18_000L, ViewerCount.parse("1.8万人正在观看"))
    }

    @Test fun noNumber() {
        assertNull(ViewerCount.parse(null))
        assertNull(ViewerCount.parse("watching"))
    }
}
