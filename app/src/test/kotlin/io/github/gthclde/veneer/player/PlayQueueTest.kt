package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayQueueTest {
    private fun item(uid: Long, videoId: String = "v$uid") = QueueItem(uid, videoId, "Title $uid")
    private fun PlayQueue.uids() = items.map { it.uid }

    @Test
    fun emptyQueue() {
        val q = PlayQueue()
        assertNull(q.current)
        assertFalse(q.hasNext)
        assertSame(q, q.next())
        assertTrue(q.replaced(emptyList()).isEmpty)
    }

    @Test
    fun replaceAndNavigate() {
        val q = PlayQueue().replaced(listOf(item(1), item(2), item(3)), startIndex = 1)
        assertEquals(2L, q.current?.uid)
        assertEquals(3L, q.next().current?.uid)
        assertEquals(1L, q.previous().current?.uid)
        val last = q.next()
        assertSame("no next at the end", last, last.next())
        assertEquals(2, PlayQueue().replaced(listOf(item(1), item(2), item(3)), startIndex = 9).currentIndex)
    }

    @Test
    fun playNextGoesRightAfterCurrent() {
        val q = PlayQueue().replaced(listOf(item(1), item(2), item(3))).next()
            .withNext(listOf(item(10), item(11)))
        assertEquals(listOf(1L, 2L, 10L, 11L, 3L), q.uids())
        assertEquals(2L, q.current?.uid)
        assertEquals(10L, q.next().current?.uid)
    }

    @Test
    fun addingToAnEmptyQueueMakesItCurrent() {
        assertEquals(5L, PlayQueue().withNext(listOf(item(5))).current?.uid)
        assertEquals(5L, PlayQueue().withAppended(listOf(item(5), item(6))).current?.uid)
    }

    @Test
    fun appendKeepsCurrent() {
        val q = PlayQueue().replaced(listOf(item(1), item(2))).withAppended(listOf(item(3)))
        assertEquals(listOf(1L, 2L, 3L), q.uids())
        assertEquals(1L, q.current?.uid)
    }

    @Test
    fun removeBeforeAtAndAfterCurrent() {
        val q = PlayQueue().replaced(listOf(item(1), item(2), item(3), item(4)), startIndex = 2)
        assertEquals(3L, q.removed(1).current?.uid)
        assertEquals(4L, q.removed(3).current?.uid)
        assertEquals(3L, q.removed(4).current?.uid)
        val atEnd = PlayQueue().replaced(listOf(item(1), item(2)), startIndex = 1)
        assertEquals(1L, atEnd.removed(2).current?.uid)
        assertTrue(PlayQueue().replaced(listOf(item(1))).removed(1).isEmpty)
        assertSame(q, q.removed(99))
    }

    @Test
    fun moveKeepsTheCurrentEntry() {
        val q = PlayQueue().replaced(listOf(item(1), item(2), item(3), item(4)), startIndex = 1)
        val moved = q.moved(from = 1, to = 3)
        assertEquals(listOf(1L, 3L, 4L, 2L), moved.uids())
        assertEquals(2L, moved.current?.uid)
        val other = q.moved(from = 3, to = 0)
        assertEquals(listOf(4L, 1L, 2L, 3L), other.uids())
        assertEquals(2L, other.current?.uid)
        assertSame(q, q.moved(0, 7))
    }

    @Test
    fun sameVideoTwiceIsTwoEntries() {
        val q = PlayQueue().replaced(listOf(item(1, "x"), item(2, "x")))
        assertEquals(2L, q.skippedTo(2).current?.uid)
        assertEquals(listOf(1L), q.removed(2).uids())
    }

    @Test
    fun updateKeepsUidAndPosition() {
        val q = PlayQueue().replaced(listOf(item(1), item(2))).updated(2) { it.copy(title = "Known", uid = 99) }
        assertEquals(listOf(1L, 2L), q.uids())
        assertEquals("Known", q.items[1].title)
    }
}
