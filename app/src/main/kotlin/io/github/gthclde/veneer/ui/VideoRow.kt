package io.github.gthclde.veneer.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.icu.util.MeasureUnit
import android.icu.util.Measure
import android.icu.text.MeasureFormat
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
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
    /** Less where something stands before the picture, such as a playlist's handles. */
    startMargin: Dp = LIST_MARGIN,
) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val duration = video.durationSeconds
    val fraction = when {
        watched -> 1f
        positionMs != null && duration != null && duration > 0 -> (positionMs / 1000f / duration).coerceIn(0f, 1f)
        else -> null
    }
    val liveNow = video.liveStatus == LiveStatus.LIVE || (video.liveStatus == null && video.isLive)
    // Everything the menu offers. A screen reader gets the same list as the row's actions
    // (issue #63), which also stand in for the swipes.
    val menuItems = buildList {
        add(RowAction(stringResource(R.string.video_play_next), onPlayNext))
        add(RowAction(stringResource(R.string.video_enqueue), onEnqueue))
        if (onOpenChannel != null) add(RowAction(stringResource(R.string.video_open_channel), onOpenChannel))
        addAll(actions)
        add(RowAction(stringResource(R.string.video_share)) { shareVideo(context, video.id, video.title) })
    }
    // One sentence for the row: the title first, the length as a length (not "14:00" read as
    // a time of day), and what only the bar and the dimming showed.
    val spoken = listOfNotNull(
        video.title,
        channelLine?.takeIf { it.isNotBlank() },
        metaLine?.takeIf { it.isNotBlank() },
        when {
            liveNow -> stringResource(R.string.video_live_spoken)
            video.liveStatus == LiveStatus.UPCOMING -> stringResource(R.string.video_upcoming)
            video.isShort == true -> stringResource(R.string.video_short)
            duration != null -> spokenDuration(duration)
            else -> null
        },
        when {
            watched -> stringResource(R.string.swipe_watched)
            fraction != null && fraction >= 0.01f -> stringResource(R.string.video_watched_percent, (fraction * 100).toInt())
            else -> null
        },
        stringResource(R.string.video_hidden).takeIf { dimmed },
    ).joinToString(", ")
    val playLabel = stringResource(R.string.player_play)
    Row(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .semantics {
                contentDescription = spoken
                customActions = menuItems.map { item -> CustomAccessibilityAction(item.label) { item.onClick(); true } }
            }
            // Holding a row opens its menu, as the ⋮ does (issue #66: what YouTube and NewPipe
            // users try first).
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.video_more),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menu = true
                },
                onClickLabel = playLabel,
                onClick = onPlay,
            )
            .padding(start = startMargin, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // A hidden video: only the picture is dimmed, and a label says why. Dimming the whole
        // row left its text at 1.7:1 to 2.9:1 (issue #64). A graphics layer only where
        // needed: cheaper while scrolling.
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).background(Color.Black).then(if (dimmed) Modifier.alpha(0.45f) else Modifier)) {
            AsyncImage(
                model = thumbnailUrl(video.id),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            if (fraction != null) {
                // A light track under the neon bar, so even a little progress stands out.
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(fraction).height(3.dp).background(NeonOnMedia))
            }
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
            Text(
                video.title,
                style = ListTitleStyle,
                color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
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
            if (dimmed) {
                Text(
                    stringResource(R.string.video_hidden),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                        .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                menuItems.forEach { action ->
                    DropdownMenuItem(text = { Text(action.label) }, onClick = { menu = false; action.onClick() })
                }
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

/** "25.8 million subscribers" as "25.8M subscribers", like on the channel's page; else YouTube's text. */
@Composable
internal fun subscribers(text: String?): String? = text?.let {
    val count = ViewerCount.parse(it) ?: return@let it
    pluralStringResource(R.plurals.channel_subscribers, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), compactNumber(count, oneDecimal = true))
}

/**
 * The locale numbers are written in: the language the app's texts are shown in, without the
 * device's region. With English texts and a German region, Android would write "4,9M views";
 * this gives "4.9M views", and "4,9 Mio. Aufrufe" with German texts.
 */
@Composable
fun textLocale(): Locale = Locale.forLanguageTag(stringResource(R.string.text_language))

/** A length as a screen reader should say it: "14 minutes, 5 seconds", in the app's language. */
@Composable
fun spokenDuration(seconds: Long): String {
    val total = seconds.coerceAtLeast(0)
    val parts = listOf(MeasureUnit.HOUR to total / 3600, MeasureUnit.MINUTE to total % 3600 / 60, MeasureUnit.SECOND to total % 60)
        .dropWhile { (unit, amount) -> amount == 0L && unit != MeasureUnit.SECOND }
        .map { (unit, amount) -> Measure(amount, unit) }
    return MeasureFormat.getInstance(textLocale(), MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
}

/** "4.9M" ("4,9 Mio."): a short number, for lists; "26M", or "25.8M" with [oneDecimal]. */
@Composable
fun compactNumber(count: Long, oneDecimal: Boolean = false): String =
    CompactDecimalFormat.getInstance(textLocale(), CompactDecimalFormat.CompactStyle.SHORT)
        .apply { if (oneDecimal) maximumFractionDigits = 1 }
        .format(count)

/** "4.9M views" ("4,9 Mio. Aufrufe"). */
@Composable
fun compactViews(count: Long): String =
    pluralStringResource(R.plurals.video_views, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), compactNumber(count))

/** The left edge of every list and of what stands above it (issue #60). */
internal val LIST_MARGIN = 16.dp

/**
 * The name of anything in a list: videos, playlists, channels, the queue (issue #60: channel
 * and playlist names were larger than video titles). A step smaller than body text and a
 * little heavier, so long titles fit.
 */
internal val ListTitleStyle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)

/**
 * "184K views · 2 hours ago" on one line. The last part (the date, the more useful half) is
 * never cut (#53); when the line does not fit, the parts before it are left out: a count cut
 * to "18…" would mislead (#171).
 */
@Composable
private fun MetaLine(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodySmall
    val color = MetaText
    val split = text.lastIndexOf(META_SEPARATOR)
    if (split < 0) {
        Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val last = split + META_SEPARATOR.length
    Layout(
        content = {
            Text(text.substring(0, last), style = style, color = color, maxLines = 1, softWrap = false)
            Text(text.substring(last), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        modifier = modifier,
    ) { (first, second), constraints ->
        val start = first.measure(Constraints())
        val end = second.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val fits = start.width + second.maxIntrinsicWidth(constraints.maxHeight) <= constraints.maxWidth
        val offset = if (fits) start.width else 0
        layout(constraints.constrainWidth(offset + end.width), constraints.constrainHeight(maxOf(start.height, end.height))) {
            if (fits) start.placeRelative(0, 0)
            end.placeRelative(offset, 0)
        }
    }
}

private const val META_SEPARATOR = " · "
