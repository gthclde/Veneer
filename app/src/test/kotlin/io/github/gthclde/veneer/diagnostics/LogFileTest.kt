package io.github.gthclde.veneer.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.concurrent.thread

class LogFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "log.txt") }

    @Test
    fun linesFromManyThreadsAllArriveWhole() {
        val log = LogFile(file)
        (1..8).map { t -> thread { repeat(500) { log.append("thread $t line $it") } } }.forEach { it.join() }
        val lines = log.text().lines().dropLast(1)
        assertEquals((1..8).flatMap { t -> (0 until 500).map { "thread $t line $it" } }.toSet(), lines.toSet())
        assertEquals(4000, lines.size)
        // Each thread's own lines keep their order.
        assertEquals((0 until 500).map { "thread 3 line $it" }, lines.filter { it.startsWith("thread 3 ") })
    }

    @Test
    fun theOldestLinesGoWhenTheFileIsFull() {
        val log = LogFile(file, maxBytes = 1000)
        repeat(500) { log.append("öäü line $it") }
        val lines = log.text().lines().dropLast(1)
        assertTrue("${file.length()} bytes", file.length() <= 1000)
        assertEquals("--- older lines removed ---", lines.first())
        // What is left are whole lines, without a gap, up to the newest.
        val kept = lines.drop(1)
        assertEquals((500 - kept.size until 500).map { "öäü line $it" }, kept)
        assertTrue("only ${kept.size} lines left", kept.size >= 25)
        assertEquals(listOf("log.txt"), folder.root.list()!!.toList())
    }

    @Test
    fun oneLineLargerThanTheLimitDoesNotBreakTheLog() {
        val log = LogFile(file, maxBytes = 100)
        log.append("x".repeat(500))
        log.append("next")
        assertEquals("--- older lines removed ---\nnext\n", log.text())
    }

    @Test
    fun clearEmptiesTheLogAndLaterLinesFollow() {
        val log = LogFile(file)
        log.append("before")
        log.clear()
        log.append("after")
        assertEquals("after\n", log.text())
    }

    @Test
    fun flushWaitsForTheFile() {
        val log = LogFile(file)
        repeat(200) { log.append("line $it") }
        log.flush(5_000)
        assertEquals(200, file.readLines().size)
    }

    @Test
    fun aLogThatCannotBeWrittenIsEmptyAndHarmless() {
        val log = LogFile(File(folder.root, "missing/log.txt"))
        log.append("lost")
        assertEquals("", log.text())
    }
}
