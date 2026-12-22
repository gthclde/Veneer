package io.github.gthclde.veneer.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

/** What it lists is tested with the screen tests (ScreenHoldersTest). */
class ScreenWatchTest {
    @Test fun overdueAfterTheTimeoutAndAMargin() {
        assertEquals(45_000L, ScreenWatch.overdueIn(now = 1_000, quietSince = 1_000, timeout = 30_000))
        assertEquals(0L, ScreenWatch.overdueIn(now = 46_000, quietSince = 1_000, timeout = 30_000))
    }
}
