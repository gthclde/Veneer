package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.web.ViewerCount

/**
 * "Live now" over the streams on air, with the order to show them in: most viewers first (the
 * default, owner's choice) or newest first. Used by the feed and the channel pages.
 */
@Composable
fun LiveNowHeader(byViewers: Boolean, onByViewers: (Boolean) -> Unit) {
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
                    stringResource(if (byViewers) R.string.live_sort_viewers else R.string.live_sort_newest),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                listOf(true to R.string.live_sort_viewers, false to R.string.live_sort_newest).forEach { (value, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        onClick = { open = false; onByViewers(value) },
                        trailingIcon = if (value == byViewers) {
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

/** [live] with the most viewers first when [byViewers]; otherwise in the order given. */
fun <T> sortedLive(live: List<T>, byViewers: Boolean, viewers: (T) -> String?): List<T> =
    if (byViewers) live.sortedByDescending { ViewerCount.parse(viewers(it)) ?: -1 } else live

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
