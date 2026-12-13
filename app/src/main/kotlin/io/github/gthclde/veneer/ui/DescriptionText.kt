package io.github.gthclde.veneer.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.web.CommentLink
import io.github.gthclde.veneer.web.DescriptionLinks

/**
 * A description cut to [collapsedLines]; a tap on it, or on "Show more", shows all of it, and
 * "Show less" shortens it again. A long press selects text to copy (issue #95). Its web
 * addresses can be tapped, and in a video's own description ([linkVideoId]) its timestamps
 * too ([onLink]).
 */
@Composable
fun ExpandableText(
    text: String,
    collapsedLines: Int,
    modifier: Modifier = Modifier,
    linkVideoId: String? = null,
    onLink: ((CommentLink.Target) -> Unit)? = null,
    /** Kept by the caller (the player page, issue #109); null keeps it here, per text. */
    expandedState: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    var ownExpanded by remember(text) { mutableStateOf(false) }
    val expanded = expandedState ?: ownExpanded
    val setExpanded: (Boolean) -> Unit = { value -> if (onExpandedChange != null) onExpandedChange(value) else ownExpanded = value }
    var overflows by remember(text) { mutableStateOf(false) }
    // Where the cut text ends: links past it are left out, or Compose still places a tappable
    // spot for them (a long press on the description once opened a hidden channel link).
    var visibleEnd by remember(text) { mutableIntStateOf(0) }
    // The theme's primary is near the text colour; links stand out in the app's green.
    val linkColor = NeonText
    val currentOnLink by rememberUpdatedState(onLink)
    val links = remember(text, linkVideoId) { DescriptionLinks.find(text, linkVideoId) }
    val linkedUpTo = if (expanded) text.length else visibleEnd
    val annotated = remember(text, links, linkColor, onLink != null, linkedUpTo) {
        buildAnnotatedString {
            append(text)
            if (onLink == null) return@buildAnnotatedString
            val styles = TextLinkStyles(SpanStyle(color = linkColor))
            for (link in links) {
                if (link.end > linkedUpTo) continue
                addLink(LinkAnnotation.Clickable("link", styles) { currentOnLink?.invoke(link.target) }, link.start, link.end)
            }
        }
    }
    Column(modifier.fillMaxWidth().animateContentSize()) {
        // A long press selects (with Android's copy handles); a tap on the cut text expands it.
        SelectionContainer {
            Text(
                annotated,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout ->
                    if (!expanded) {
                        overflows = layout.hasVisualOverflow
                        visibleEnd = if (layout.lineCount == 0) 0 else layout.getLineEnd(layout.lineCount - 1, visibleEnd = true)
                    }
                },
                // No ripple: it would stay on the whole text while a long press selects in it.
                modifier = if (!expanded && overflows) Modifier.clickable(interactionSource = null, indication = null) { setExpanded(true) } else Modifier,
            )
        }
        if (overflows || expanded) {
            Text(
                stringResource(if (expanded) R.string.details_show_less else R.string.details_show_more),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { setExpanded(!expanded) }.padding(vertical = 4.dp),
            )
        }
    }
}

/**
 * Where a link in a description leads: a YouTube video plays (a time in [playingVideoId] is a
 * seek), a channel or playlist opens its page through [onOpen], anything else the browser.
 */
@Composable
fun rememberLinkOpener(player: PlayerController, playingVideoId: String?, onOpen: (Route) -> Unit): (CommentLink.Target) -> Unit {
    val uri = LocalUriHandler.current
    val currentOnOpen by rememberUpdatedState(onOpen)
    return remember(player, playingVideoId, uri) {
        { target ->
            when (target) {
                is CommentLink.Target.Video ->
                    if (target.videoId == playingVideoId) player.seekTo((target.startSeconds ?: 0) * 1000)
                    else player.playNow(listOf(player.newItem(target.videoId, startSeconds = target.startSeconds)))
                is CommentLink.Target.Channel -> currentOnOpen(Route.Channel(target.channelId, null))
                is CommentLink.Target.Playlist -> currentOnOpen(Route.RemotePlaylist(target.playlistId, null))
                is CommentLink.Target.Web -> runCatching { uri.openUri(target.url) }
            }
        }
    }
}
