package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.web.Comment
import io.github.gthclde.veneer.web.CommentsPage

enum class CommentOrder { Top, Newest }

/**
 * The comments of a video (issue #109): the list in one of two orders, and the replies of the
 * comments whose thread is open. [CommentsModel] sends the events and runs the effects.
 *
 * - Nothing loads until the comments are opened; opening them again keeps what is there.
 * - Another order, or Retry, starts the list anew and closes all threads.
 * - The list and each open thread load on their own, each one part at a time. A part that
 *   fails keeps what is there and can be tried again.
 * - Closing a thread forgets its replies; opening it again loads them again.
 * - Every start of the list or a thread has a number of its own ([Part.id]). An answer to an
 *   earlier one (sorted differently since, or closed and opened again) is ignored.
 */
data class CommentsState(
    val order: CommentOrder = CommentOrder.Top,
    val list: Part = Part(0),
    /** Open threads by the ID of the comment they answer. */
    val threads: Map<String, Part> = emptyMap(),
    private val lastId: Int = 0,
) {
    /** The list or a thread: what is loaded, and whether a further part is on its way. */
    data class Part(val id: Int, val page: Load<CommentsPage> = Load.Idle, val more: Load<Unit> = Load.Idle) {
        val waiting: Boolean get() = page == Load.Loading || more == Load.Loading

        fun answered(answer: CommentsPage?): Part {
            val now = (page as? Load.Done)?.value
            return when {
                now == null -> copy(page = answer?.let { Load.Done(it) } ?: Load.Failed)
                answer == null -> copy(more = Load.Failed)
                else -> copy(page = Load.Done(now.followedBy(answer)), more = Load.Idle)
            }
        }

        private fun CommentsPage.followedBy(next: CommentsPage) = copy(
            comments = (comments + next.comments).distinctBy { it.id },
            // Nothing new, or the same token again: the end, or it would load for ever.
            continuation = next.continuation.takeIf { next.comments.isNotEmpty() && it != continuation },
        )
    }

    sealed interface Event {
        data object Opened : Event
        data class Sorted(val by: CommentOrder) : Event
        data object Retry : Event
        data object MoreWanted : Event
        data class RepliesTapped(val comment: Comment) : Event
        data class RepliesRetry(val comment: Comment) : Event
        data class MoreRepliesWanted(val comment: Comment) : Event
        /** The answer for the list or thread [part]; [page] is null when it failed. */
        data class Answer(val part: Int, val page: CommentsPage?) : Event
    }

    sealed interface Effect {
        /** Loads the list's first part in [order]; it starts at its top. */
        data class LoadList(val part: Int, val order: CommentOrder) : Effect
        data class LoadToken(val part: Int, val token: String) : Effect
    }

    fun on(event: Event): Pair<CommentsState, Effect?> = when (event) {
        Event.Opened -> if (list.page == Load.Idle) startList(order) else this to null
        is Event.Sorted -> if (event.by == order) this to null else startList(event.by)
        Event.Retry -> if (list.page == Load.Failed) startList(order) else this to null
        Event.MoreWanted -> list.wantMore { copy(list = it) }
        is Event.RepliesTapped ->
            if (event.comment.id in threads) copy(threads = threads - event.comment.id) to null else startThread(event.comment)
        is Event.RepliesRetry -> if (threads[event.comment.id]?.page == Load.Failed) startThread(event.comment) else this to null
        is Event.MoreRepliesWanted ->
            threads[event.comment.id]?.wantMore { copy(threads = threads + (event.comment.id to it)) } ?: (this to null)
        is Event.Answer -> answered(event) to null
    }

    private fun startList(by: CommentOrder): Pair<CommentsState, Effect> =
        CommentsState(by, Part(lastId + 1, Load.Loading), lastId = lastId + 1) to Effect.LoadList(lastId + 1, by)

    private fun startThread(comment: Comment): Pair<CommentsState, Effect?> {
        val token = comment.repliesToken ?: return this to null
        val part = Part(lastId + 1, Load.Loading)
        return copy(threads = threads + (comment.id to part), lastId = part.id) to Effect.LoadToken(part.id, token)
    }

    private fun Part.wantMore(put: (Part) -> CommentsState): Pair<CommentsState, Effect?> {
        val token = (page as? Load.Done)?.value?.continuation
        return if (token == null || waiting) this@CommentsState to null else put(copy(more = Load.Loading)) to Effect.LoadToken(id, token)
    }

    private fun answered(event: Event.Answer): CommentsState {
        if (list.id == event.part) return if (list.waiting) copy(list = list.answered(event.page)) else this
        val (comment, thread) = threads.entries.firstOrNull { it.value.id == event.part } ?: return this
        return if (thread.waiting) copy(threads = threads + (comment to thread.answered(event.page))) else this
    }
}
