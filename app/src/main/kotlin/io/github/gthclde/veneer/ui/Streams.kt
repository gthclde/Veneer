package io.github.gthclde.veneer.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.LiveOrder
import io.github.gthclde.veneer.web.ViewerCount

/**
 * "Live now" over the streams on air, with the order to show them in: by viewers or by start,
 * either way (most viewers first by default, owner's choice). Used by the feed and the
 * channel pages.
 */
@Composable
fun LiveNowHeader(order: LiveOrder, onOrder: (LiveOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.feed_live_now),
            style = MaterialTheme.typography.titleSmall,
            color = NeonText,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        Box {
            TextButton(onClick = { open = true }) {
                Icon(painterResource(R.drawable.ic_sort), contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(order.label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                LiveOrder.entries.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(stringResource(choice.label)) },
                        onClick = { open = false; onOrder(choice) },
                        trailingIcon = if (choice == order) {
                            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Neon) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

private val LiveOrder.label: Int
    @StringRes get() = when (this) {
        LiveOrder.MostViewers -> R.string.live_sort_viewers
        LiveOrder.FewestViewers -> R.string.live_sort_fewest
        LiveOrder.Newest -> R.string.live_sort_newest
        LiveOrder.Oldest -> R.string.live_sort_oldest
    }

/**
 * [live] in [order]. [live] comes newest first; streams whose viewers cannot be read go last
 * in both orders by viewers.
 */
fun <T> sortedLive(live: List<T>, order: LiveOrder, viewers: (T) -> String?): List<T> = when (order) {
    LiveOrder.MostViewers -> live.sortedWith(compareBy(nullsLast(reverseOrder())) { ViewerCount.parse(viewers(it)) })
    LiveOrder.FewestViewers -> live.sortedWith(compareBy(nullsLast()) { ViewerCount.parse(viewers(it)) })
    LiveOrder.Newest -> live
    LiveOrder.Oldest -> live.reversed()
}

/**
 * YouTube's viewer wording ("8.3 thousand watching", "8.253 aktive Zuschauer") in the app's
 * own short form, as the feed writes views: "8.3K watching". YouTube's text when it holds no
 * number Veneer can read.
 */
@Composable
fun watchingText(youTubeText: String?): String? {
    val count = ViewerCount.parse(youTubeText) ?: return youTubeText
    return pluralStringResource(R.plurals.live_watching, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), compactNumber(count))
}

/** The neon dot on a Streams tab while something is on air. */
@Composable
fun LiveDot() {
    Box(Modifier.size(8.dp).clip(CircleShape).background(Neon))
}
