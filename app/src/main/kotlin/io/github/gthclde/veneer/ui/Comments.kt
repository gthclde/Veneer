package io.github.gthclde.veneer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.web.Comment
import io.github.gthclde.veneer.web.CommentLink
import io.github.gthclde.veneer.web.CommentsEntry
import io.github.gthclde.veneer.web.CommentsPage
import io.github.gthclde.veneer.web.ViewerCount
import io.github.gthclde.veneer.web.WebClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class CommentOrder { Top, Newest }

/**
 * The comments of the playing video (issue #3). Nothing is loaded until the comments are
 * opened, so a video played in the background makes no extra request. Read-only: Veneer has
 * no sign-in. Requests ask for the app's text language, so times and counts read like the rest
 * of the app.
 */
@Stable
class CommentsModel(
    private val http: YouTubeHttp,
    private val scope: CoroutineScope,
    private val entry: CommentsEntry,
    client: WebClient,
    language: String,
) {
    private val client = client.copy(hl = language)
    var order by mutableStateOf(CommentOrder.Top)
        private set
    var page: Load<CommentsPage> by mutableStateOf(Load.Idle)
        private set
    var more: Load<Unit> by mutableStateOf(Load.Idle)
        private set

    /** Replies by comment ID, for the threads that are open. */
    val replies = mutableStateMapOf<String, Load<CommentsPage>>()
    val moreReplies = mutableStateMapOf<String, Load<Unit>>()

    /**
     * Where the list is scrolled and which long comments are shown in full: kept here, with
     * the video's comments, so full screen or the mini bar in between loses neither (#109).
     */
    val listState = LazyListState()
    val fullTexts = mutableStateMapOf<String, Boolean>()
    private var job: Job? = null

    val canSort: Boolean get() = entry.newest != null

    fun start() {
        if (page == Load.Idle) load()
    }

    fun sort(by: CommentOrder) {
        if (by == order || !canSort) return
        order = by
        load()
    }

    fun load() {
        val token = (if (order == CommentOrder.Newest) entry.newest else null) ?: entry.top ?: return
        job?.cancel()
        replies.clear()
        moreReplies.clear()
        fullTexts.clear()
        listState.requestScrollToItem(0)
        page = Load.Loading
        more = Load.Idle
        job = scope.launch {
            page = request("comments") { http.comments(token, client) }?.let { Load.Done(it) } ?: Load.Failed
        }
    }

    /** The next part of the list; called when its end comes into view. */
    fun loadMore() {
        val current = (page as? Load.Done)?.value ?: return
        val token = current.continuation ?: return
        if (more == Load.Loading) return
        more = Load.Loading
        job = scope.launch {
            val next = request("more comments") { http.comments(token, client) }
            if (next == null) {
                more = Load.Failed
                return@launch
            }
            page = Load.Done(
                current.copy(
                    comments = (current.comments + next.comments).distinctBy { it.id },
                    continuation = next.continuation.takeIf { next.comments.isNotEmpty() && it != token },
                ),
            )
            more = Load.Idle
        }
    }

    fun toggleReplies(comment: Comment) {
        if (replies.remove(comment.id) != null) {
            moreReplies.remove(comment.id)
            return
        }
        val token = comment.repliesToken ?: return
        replies[comment.id] = Load.Loading
        scope.launch {
            val loaded = request("replies") { http.comments(token, client) }
            if (comment.id in replies) replies[comment.id] = loaded?.let { Load.Done(it) } ?: Load.Failed
        }
    }

    fun retryReplies(comment: Comment) {
        replies.remove(comment.id)
        toggleReplies(comment)
    }

    fun loadMoreReplies(comment: Comment) {
        val current = (replies[comment.id] as? Load.Done)?.value ?: return
        val token = current.continuation ?: return
        if (moreReplies[comment.id] == Load.Loading) return
        moreReplies[comment.id] = Load.Loading
        scope.launch {
            val next = request("more replies") { http.comments(token, client) }
            if (comment.id !in replies) return@launch
            if (next == null) {
                moreReplies[comment.id] = Load.Failed
                return@launch
            }
            replies[comment.id] = Load.Done(
                current.copy(
                    comments = (current.comments + next.comments).distinctBy { it.id },
                    continuation = next.continuation.takeIf { next.comments.isNotEmpty() && it != token },
                ),
            )
            moreReplies.remove(comment.id)
        }
    }

    private suspend fun request(what: String, block: suspend () -> CommentsPage): CommentsPage? =
        try {
            block().also { DebugLog.add("$what: ${it.comments.size}, more: ${it.continuation != null}") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("$what failed: $e")
            null
        }
}

/** The row on the video page that opens the comments: their count, or that they are turned off. */
@Composable
fun CommentsRow(entry: CommentsEntry, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (entry.canLoad) Modifier.clickable(onClick = onOpen) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_comment), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.comments_title), style = MaterialTheme.typography.titleSmall)
        val count = entry.countText?.let { text -> ViewerCount.parse(text)?.let { compactNumber(it) } ?: text }
        // The page's own wording is in the page language; the app says it in its own.
        val note = if (entry.canLoad) count else stringResource(R.string.comments_off)
        if (note != null) {
            Text(
                "  $note",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (entry.canLoad) {
            // Points sideways: the comments open as a page of their own, nothing folds out here.
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * The comments, in place of the video page below the player. Back or the close button
 * return to the video page.
 */
@Composable
fun CommentsPanel(
    model: CommentsModel,
    playingVideoId: String?,
    topSpace: Dp,
    onSeek: (seconds: Long) -> Unit,
    onPlayVideo: (videoId: String, startSeconds: Long?) -> Unit,
    onOpenChannel: (channelId: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    LaunchedEffect(model) { model.start() }
    val uri = LocalUriHandler.current
    val onLink: (CommentLink.Target) -> Unit = { target ->
        when (target) {
            is CommentLink.Target.Video ->
                if (target.videoId == playingVideoId) onSeek(target.startSeconds ?: 0) else onPlayVideo(target.videoId, target.startSeconds)
            is CommentLink.Target.Channel -> onOpenChannel(target.channelId)
            // Comments bring no playlist links (only descriptions do): to YouTube's page.
            is CommentLink.Target.Playlist -> runCatching { uri.openUri("https://www.youtube.com/playlist?list=${target.playlistId}") }
            is CommentLink.Target.Web -> runCatching { uri.openUri(target.url) }
        }
    }
    Surface(modifier) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(topSpace))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.comments_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.comments_close), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            if (model.canSort) {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(model.order == CommentOrder.Top, onClick = { model.sort(CommentOrder.Top) }, label = { Text(stringResource(R.string.comments_sort_top)) })
                    FilterChip(model.order == CommentOrder.Newest, onClick = { model.sort(CommentOrder.Newest) }, label = { Text(stringResource(R.string.comments_sort_newest)) })
                }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))
            when (val page = model.page) {
                Load.Idle, Load.Loading -> Centered(Modifier) { CircularProgressIndicator(color = Neon) }
                Load.Failed -> LoadFailed(Modifier, onRetry = model::load, message = stringResource(R.string.comments_failed))
                is Load.Done -> {
                    if (page.value.comments.isEmpty()) {
                        Centered(Modifier) {
                            Text(stringResource(R.string.comments_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), state = model.listState) {
                            for (comment in page.value.comments) {
                                item(key = comment.id) {
                                    CommentItem(comment, onLink, model, repliesOpen = model.replies[comment.id] != null, onToggleReplies = { model.toggleReplies(comment) })
                                }
                                replies(model, comment, onLink)
                            }
                            if (page.value.continuation != null) {
                                item(key = "more") { LoadMoreFooter(model.more, next = page.value.continuation, onLoad = model::loadMore) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.replies(model: CommentsModel, comment: Comment, onLink: (CommentLink.Target) -> Unit) {
    when (val replies = model.replies[comment.id] ?: return) {
        Load.Idle, Load.Loading -> item(key = comment.id + "/loading") {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Neon, modifier = Modifier.size(24.dp))
            }
        }
        Load.Failed -> item(key = comment.id + "/failed") {
            TextButton(onClick = { model.retryReplies(comment) }, modifier = Modifier.padding(start = 56.dp)) {
                Text(stringResource(R.string.retry))
            }
        }
        is Load.Done -> {
            items(replies.value.comments, key = { comment.id + "/" + it.id }) { reply ->
                CommentItem(reply, onLink, model, repliesOpen = false, onToggleReplies = {}, indent = 44.dp)
            }
            if (replies.value.continuation != null) {
                item(key = comment.id + "/more") {
                    if (model.moreReplies[comment.id] == Load.Loading) {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Neon, modifier = Modifier.size(24.dp))
                        }
                    } else {
                        TextButton(onClick = { model.loadMoreReplies(comment) }, modifier = Modifier.padding(start = 56.dp)) {
                            Text(stringResource(if (model.moreReplies[comment.id] == Load.Failed) R.string.retry else R.string.comments_more_replies))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentItem(
    comment: Comment,
    onLink: (CommentLink.Target) -> Unit,
    model: CommentsModel,
    repliesOpen: Boolean,
    onToggleReplies: () -> Unit,
    indent: Dp = 0.dp,
) {
    // One stop for a screen reader instead of one per piece (issue #63); what can be tapped
    // inside (links, the replies) stays a stop of its own.
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(start = 16.dp + indent, end = 16.dp, top = 10.dp, bottom = 2.dp)) {
        Avatar(comment.avatarUrl, size = if (indent > 0.dp) 24 else 32)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            if (comment.pinned) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_push_pin), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                    Text(" " + stringResource(R.string.comments_pinned), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val authorStyle = MaterialTheme.typography.labelMedium
                if (comment.byCreator) {
                    Text(
                        comment.author,
                        style = authorStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                } else {
                    Text(comment.author, style = authorStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                if (comment.verified) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.comments_verified), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp).size(12.dp))
                }
                comment.publishedText?.let {
                    Text(" · $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            LinkedText(comment, onLink, full = model.fullTexts[comment.id] == true, onFullChange = { model.fullTexts[comment.id] = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                val likes = stringResource(R.string.comments_likes_count, comment.likesText ?: "0")
                Icon(
                    painterResource(R.drawable.ic_thumb_up),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    comment.likesText?.let { "  $it" }.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { contentDescription = likes },
                )
                if (comment.hearted) {
                    val hearted = stringResource(R.string.comments_hearted)
                    Icon(
                        painterResource(R.drawable.ic_favorite),
                        contentDescription = hearted,
                        tint = HeartRed,
                        modifier = Modifier.padding(start = 12.dp).size(14.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                val replyCount = comment.replyCount
                if (replyCount != null && comment.repliesToken != null) {
                    TextButton(onClick = onToggleReplies) {
                        Text(
                            if (repliesOpen) stringResource(R.string.comments_hide_replies)
                            else pluralStringResource(R.plurals.comments_replies, replyCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), compactNumber(replyCount)),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/**
 * A comment's text with its links; long comments open in full on a tap. A long press copies the
 * whole text, also while the comment is shown shortened (owner's request, 2026-12-18): never
 * only the part on screen. Android shows its own note that something was copied.
 */
@Composable
private fun LinkedText(comment: Comment, onLink: (CommentLink.Target) -> Unit, full: Boolean, onFullChange: (Boolean) -> Unit) {
    val expanded = full
    var overflows by remember(comment.id) { mutableStateOf(false) }
    val linkColor = MaterialTheme.colorScheme.primary
    val text = remember(comment, linkColor) { annotated(comment, linkColor, onLink) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier.fillMaxWidth().animateContentSize().combinedClickable(
            onClickLabel = stringResource(if (expanded) R.string.details_show_less else R.string.details_show_more),
            onLongClickLabel = stringResource(R.string.comments_copy),
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                copyComment(context, comment)
            },
            onClick = { onFullChange(!expanded) },
        ),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
            modifier = Modifier.padding(top = 2.dp),
        )
        if (overflows || expanded) {
            Text(
                stringResource(if (expanded) R.string.details_show_less else R.string.details_show_more),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun copyComment(context: Context, comment: Comment) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(comment.author, comment.text))
}

private fun annotated(comment: Comment, linkColor: Color, onLink: (CommentLink.Target) -> Unit): AnnotatedString =
    buildAnnotatedString {
        append(comment.text)
        val styles = TextLinkStyles(SpanStyle(color = linkColor))
        for (link in comment.links) {
            // Offsets come from YouTube; one that does not fit the text is left out.
            if (link.start < 0 || link.end > comment.text.length || link.start >= link.end) continue
            addLink(LinkAnnotation.Clickable("link", styles) { onLink(link.target) }, link.start, link.end)
        }
    }

private const val COLLAPSED_LINES = 6
private val HeartRed = Color(0xFFE53935)
