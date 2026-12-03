package io.github.gthclde.veneer.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessCpuTest {
    @Test fun usePerProcessLargestFirst() {
        val before = mapOf("main" to 10.0, "gpu" to 100.0, "media" to 2.0)
        val after = mapOf("main" to 10.8, "gpu" to 118.0, "media" to 2.0)
        assertEquals("gpu 18.0 s, main 0.8 s, media 0.0 s", ProcessCpu.difference(before, after))
    }

    @Test fun aProcessStartedInBetweenCountsFromZero() {
        assertEquals("gpu 3.0 s, main 0.0 s", ProcessCpu.difference(mapOf("main" to 1.0), mapOf("main" to 1.0, "gpu" to 3.0)))
    }

    @Test fun aRestartedProcessIsLeftOut() {
        // A process that was killed and started again has less CPU time than before.
        assertEquals("nothing measurable", ProcessCpu.difference(mapOf("gpu" to 50.0), mapOf("gpu" to 1.0)))
    }
}
