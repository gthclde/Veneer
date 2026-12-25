package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.CommentsState.Effect
import io.github.gthclde.veneer.ui.CommentsState.Event
import io.github.gthclde.veneer.web.Comment
import io.github.gthclde.veneer.web.CommentsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentsMachineTest {
    private fun comment(id: String, replies: String? = null) =
        Comment(id, "Author", null, null, byCreator = false, verified = false, "Text", emptyList(), null, null, null, replies, pinned = false, hearted = false)

    private fun page(vararg ids: String, next: String? = null) = CommentsPage(ids.map { comment(it) }, next)

    private val a = comment("a", replies = "replies of a")
    private val loading = CommentsState().on(Event.Opened).first
    private val shown = loading.on(Event.Answer(1, page("a", "b", next = "2"))).first
    private val thread = shown.on(Event.RepliesTapped(a)).first

    private fun CommentsState.ids() = (list.page as Load.Done).value.comments.map { it.id }

    @Test fun theListLoadsWhenOpenedAndOnlyOnce() {
        assertEquals(Effect.LoadList(1, CommentOrder.Top), CommentsState().on(Event.Opened).second)
        assertEquals(loading to null, loading.on(Event.Opened))
        assertEquals(shown to null, shown.on(Event.Opened))
        assertEquals(listOf("a", "b"), shown.ids())
    }

    @Test fun aFailedListCanBeRetried() {
        val failed = loading.on(Event.Answer(1, null)).first
        assertEquals(Load.Failed, failed.list.page)
        assertEquals(Effect.LoadList(2, CommentOrder.Top), failed.on(Event.Retry).second)
        assertEquals("nothing failed", shown to null, shown.on(Event.Retry))
    }

    @Test fun anotherOrderStartsAnewAndClosesTheThreads() {
        val (sorted, effect) = thread.on(Event.Sorted(CommentOrder.Newest))
        assertEquals(Effect.LoadList(3, CommentOrder.Newest), effect)
        assertEquals(Load.Loading, sorted.list.page)
        assertTrue(sorted.threads.isEmpty())
        assertEquals(sorted to null, sorted.on(Event.Sorted(CommentOrder.Newest)))
        for (late in listOf(1, 2)) assertEquals("for the order before", sorted to null, sorted.on(Event.Answer(late, page("late"))))
    }

    @Test fun onePartOfTheListLoadsAtATime() {
        val (more, effect) = shown.on(Event.MoreWanted)
        assertEquals(Effect.LoadToken(1, "2"), effect)
        assertEquals(more to null, more.on(Event.MoreWanted))
        val longer = more.on(Event.Answer(1, page("b", "c", next = "3"))).first
        assertEquals("nothing twice", listOf("a", "b", "c"), longer.ids())
        assertEquals(Effect.LoadToken(1, "3"), longer.on(Event.MoreWanted).second)
        val failed = more.on(Event.Answer(1, null)).first
        assertEquals(listOf("a", "b") to Load.Failed, failed.ids() to failed.list.more)
        assertEquals(Effect.LoadToken(1, "2"), failed.on(Event.MoreWanted).second)
    }

    @Test fun theListEndsWhenNothingNewComes() {
        val more = shown.on(Event.MoreWanted).first
        for (last in listOf(page("c"), page(next = "3"), page("c", next = "2"))) {
            val whole = more.on(Event.Answer(1, last)).first
            assertEquals(whole to null, whole.on(Event.MoreWanted))
        }
    }

    @Test fun aThreadOpensLoadsAndCloses() {
        assertEquals(Effect.LoadToken(2, "replies of a"), shown.on(Event.RepliesTapped(a)).second)
        assertNull("no replies", shown.on(Event.RepliesTapped(comment("b"))).second)
        val open = thread.on(Event.Answer(2, page("r1", next = "r2"))).first
        val (more, effect) = open.on(Event.MoreRepliesWanted(a))
        assertEquals(Effect.LoadToken(2, "r2"), effect)
        assertEquals(more to null, more.on(Event.MoreRepliesWanted(a)))
        assertEquals("the list is not touched", shown.list, more.list)
        assertTrue(open.on(Event.RepliesTapped(a)).first.threads.isEmpty())
        assertEquals("a closed thread", shown to null, shown.on(Event.MoreRepliesWanted(a)))
    }

    @Test fun failedRepliesCanBeRetried() {
        val failed = thread.on(Event.Answer(2, null)).first
        assertEquals(Load.Failed, failed.threads["a"]?.page)
        assertEquals(Effect.LoadToken(3, "replies of a"), failed.on(Event.RepliesRetry(a)).second)
        assertEquals("nothing failed", thread to null, thread.on(Event.RepliesRetry(a)))
    }

    @Test fun anAnswerForAThreadClosedSinceIsIgnored() {
        val closed = thread.on(Event.RepliesTapped(a)).first
        assertEquals(closed to null, closed.on(Event.Answer(2, page("late"))))
        val again = closed.on(Event.RepliesTapped(a)).first
        assertEquals(again to null, again.on(Event.Answer(2, page("late"))))
        assertEquals(Load.Done(page("r1")), again.on(Event.Answer(3, page("r1"))).first.threads["a"]?.page)
    }

    @Test fun theListAndThreadsLoadSideBySide() {
        val both = thread.on(Event.MoreWanted).first
        val replies = both.on(Event.Answer(2, page("r1"))).first
        assertEquals(Load.Loading, replies.list.more)
        assertEquals(listOf("a", "b", "c"), replies.on(Event.Answer(1, page("c"))).first.ids())
    }

    @Test fun anAnswerNothingWaitsForIsIgnored() {
        assertEquals(shown to null, shown.on(Event.Answer(1, page("late"))))
        assertEquals(shown to null, shown.on(Event.Answer(1, null)))
    }
}
