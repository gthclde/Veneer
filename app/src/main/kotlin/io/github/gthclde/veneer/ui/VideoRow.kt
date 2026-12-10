package io.github.gthclde.veneer.ui

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.combinedClickable
import android.icu.text.CompactDecimalFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.web.ViewerCount
import io.github.gthclde.veneer.data.db.LiveStatus
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.web.RemoteVideo
import java.util.Locale

/** Thumbnail of a video, from YouTube's image server (no cookies are sent). */
fun thumbnailUrl(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

/** One more entry in a video's menu. */
class RowAction(val label: String, val onClick: () -> Unit)

/**
 * A video in a list: thumbnail with progress, title, channel, age, and a menu. [details]
 * replaces the channel and age line (pages from YouTube bring their own wording). A
 * [watched] video shows a full progress bar; [dimmed] marks one hidden from the feed.
 */
@Composable
fun VideoRow(
    video: VideoEntity,
    positionMs: Long?,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    modifier: Modifier = Modifier,
    /** Second line: the channel (null leaves it out, e.g. on the channel's own page). */
    channelLine: String? = video.channelName,
    /** Third line: age, views, start time … as fits the list. */
    metaLine: String? = video.publishedAt?.let { relativeAge(it) },
    onOpenChannel: (() -> Unit)? = null,
    watched: Boolean = false,
    dimmed: Boolean = false,
    actions: List<RowAction> = emptyList(),
) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            // Holding a row opens its menu, as the ⋮ does (issue #66: what YouTube and NewPipe
            // users try first).
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.video_more),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menu = true
                },
                onClick = onPlay,
            )
            // A graphics layer only where needed: cheaper while scrolling.
            .then(if (dimmed) Modifier.alpha(0.45f) else Modifier)
            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).background(Color.Black)) {
            AsyncImage(
                model = thumbnailUrl(video.id),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            val duration = video.durationSeconds
            val fraction = when {
                watched -> 1f
                positionMs != null && duration != null && duration > 0 -> (positionMs / 1000f / duration).coerceIn(0f, 1f)
                else -> null
            }
            if (fraction != null) {
                // A light track under the neon bar, so even a little progress stands out.
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(fraction).height(3.dp).background(NeonOnMedia))
            }
            val liveNow = video.liveStatus == LiveStatus.LIVE || (video.liveStatus == null && video.isLive)
            val label = when {
                liveNow -> stringResource(R.string.video_live)
                video.liveStatus == LiveStatus.UPCOMING -> stringResource(R.string.video_upcoming)
                video.isShort == true -> stringResource(R.string.video_short)
                duration != null -> formatTime(duration.toDouble())
                else -> null
            }
            if (label != null) {
                // "Live now" in the brand colour; everything else in the usual dark label.
                Text(
                    label,
                    color = if (liveNow) Color.Black else Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                        .background(if (liveNow) NeonOnMedia else Color(0xCC000000))
                        .padding(horizontal = 4.dp),
                )
            }
        }
        // Title, then one line each for the channel and the details, so every row reads the
        // same way and long titles get the room.
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(video.title, style = ListTitleStyle, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (!channelLine.isNullOrBlank()) {
                Text(
                    channelLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (!metaLine.isNullOrBlank()) {
                MetaLine(metaLine, Modifier.padding(top = if (channelLine.isNullOrBlank()) 4.dp else 0.dp))
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.video_play_next)) }, onClick = { menu = false; onPlayNext() })
                DropdownMenuItem(text = { Text(stringResource(R.string.video_enqueue)) }, onClick = { menu = false; onEnqueue() })
                if (onOpenChannel != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.video_open_channel)) }, onClick = { menu = false; onOpenChannel() })
                }
                actions.forEach { action ->
                    DropdownMenuItem(text = { Text(action.label) }, onClick = { menu = false; action.onClick() })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.video_share)) }, onClick = { menu = false; shareVideo(context, video.id, video.title) })
            }
        }
    }
}

/** A listed video in the shape the lists and the player use; nothing is stored by this. */
fun RemoteVideo.toEntity(): VideoEntity = VideoEntity(
    id = id,
    title = title,
    channelId = channelId,
    channelName = channelName,
    durationSeconds = durationSeconds,
    isShort = isShort,
    isLive = isLive,
    updatedAt = System.currentTimeMillis(),
)

/** "8.7 million views · 2 weeks ago" or "8.3K watching", leaving out what is unknown. */
@Composable
fun RemoteVideo.metaLine(): String? =
    listOfNotNull(if (isLive) watchingText(viewsText) else views(viewsText), publishedText).joinToString(" · ").ifEmpty { null }

/**
 * YouTube's view text in the app's own short form ("8.7 million views" becomes "8.7M views",
 * as in the feed; issue #60); its own text when there is no number in it ("No views").
 */
@Composable
private fun views(text: String?): String? = text?.let { ViewerCount.parse(it)?.let { count -> compactViews(count) } ?: it }

/**
 * The locale numbers are written in: the language the app's texts are shown in, without the
 * device's region. With English texts and a German region, Android would write "4,9M views";
 * this gives "4.9M views", and "4,9 Mio. Aufrufe" with German texts.
 */
@Composable
fun textLocale(): Locale = Locale.forLanguageTag(stringResource(R.string.text_language))

/** "4.9M" ("4,9 Mio."): a short number, for lists. */
@Composable
fun compactNumber(count: Long): String =
    CompactDecimalFormat.getInstance(textLocale(), CompactDecimalFormat.CompactStyle.SHORT).format(count)

/** "4.9M views" ("4,9 Mio. Aufrufe"). */
@Composable
fun compactViews(count: Long): String =
    pluralStringResource(R.plurals.video_views, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), compactNumber(count))

/** Video titles: a step smaller than body text and a little heavier, so long titles fit. */
/** Video titles in lists (video rows, the queue). */
internal val ListTitleStyle = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)

/**
 * "184K views · 2 hours ago" on one line. When it does not fit, the parts before the last
 * one are shortened and the last one (the date, the more useful half) is never cut (#53).
 */
@Composable
private fun MetaLine(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
    val split = text.lastIndexOf(META_SEPARATOR)
    if (split < 0) {
        Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    Row(modifier) {
        Text(
            text.substring(0, split),
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(text.substring(split), style = style, color = color, maxLines = 1, softWrap = false)
    }
}

private const val META_SEPARATOR = " · "
