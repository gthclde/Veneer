package io.github.gthclde.veneer.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.system.Os
import android.system.OsConstants
import java.io.File

/**
 * CPU time used by the app's own processes (the main one and Gecko's GPU, media and other
 * helpers), read from /proc. Gecko's page processes are isolated and cannot be read; they are
 * left out. Used to log what background playback costs (issue #7).
 */
class ProcessCpu(context: Context) {
    private val activityManager = context.getSystemService(ActivityManager::class.java)
    private val ticksPerSecond = Os.sysconf(OsConstants._SC_CLK_TCK).toDouble()
    private val packageName = context.packageName

    /** CPU seconds per process ("main", "gpu", "media" …) since each process started. */
    fun snapshot(): Map<String, Double> = readable().filterValues { it != null }.mapValues { it.value!! }

    /** Every running process of the app, with its CPU seconds, or null where /proc cannot be read. */
    fun readable(): Map<String, Double?> = activityManager.runningAppProcesses.orEmpty()
        .groupBy({ shortName(it.processName) }, { cpuSeconds(it.pid) })
        .mapValues { (_, values) -> if (values.all { it == null }) null else values.filterNotNull().sum() }

    private fun cpuSeconds(pid: Int): Double? = runCatching {
        val stat = File("/proc/$pid/stat").readText()
        // Fields after the process name in parentheses; utime and stime are the 14th and 15th.
        val fields = stat.substringAfterLast(')').trim().split(' ')
        (fields[11].toLong() + fields[12].toLong()) / ticksPerSecond
    }.getOrNull()

    /** "io.github.gthclde.veneer:gpu_disable_art_image_" -> "gpu". */
    private fun shortName(process: String): String =
        if (process == packageName) "main" else process.substringAfter(':').substringBefore("_disable").substringBefore('_')

    companion object {
        /** What each process used between two snapshots, as "gpu 12.3 s, main 0.8 s". */
        fun difference(before: Map<String, Double>, after: Map<String, Double>): String =
            after.mapValues { (name, seconds) -> seconds - (before[name] ?: 0.0) }
                .filterValues { it >= 0 }
                .entries.sortedByDescending { it.value }
                .joinToString { "%s %.1f s".format(java.util.Locale.ROOT, it.key, it.value) }
                .ifEmpty { "nothing measurable" }
    }
}
