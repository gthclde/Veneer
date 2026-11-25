package io.github.gthclde.veneer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.QueueItem
import io.github.gthclde.veneer.player.YouTubeLinks

/**
 * First real screen: the player, a field for a link or video ID, and the queue. Subscriptions,
 * search and the rest of the navigation come with the next Phase 2 steps.
 */
@Composable
fun HomeScreen(
    player: PlayerController,
    pictureInPicture: Boolean,
    onPlayerBounds: (android.graphics.Rect) -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val state by player.state.collectAsState()
    val link = rememberTextFieldState()
    var linkError by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(link) { snapshotFlow { link.text.toString() }.collect { linkError = false } }
    val hasLink = link.text.isNotBlank()

    fun submit(action: (List<QueueItem>) -> Unit) {
        val parsed = YouTubeLinks.parse(link.text.toString())
        if (parsed == null) {
            linkError = true
            return
        }
        action(listOf(player.newItem(parsed.videoId, startSeconds = parsed.startSeconds)))
        link.clearText()
    }

    val playerModifier = Modifier.fillMaxWidth()
        .heightIn(max = if (pictureInPicture) androidx.compose.ui.unit.Dp.Infinity else 280.dp)
        .wrapContentWidth()
        .aspectRatio(16f / 9f)
        .onGloballyPositioned {
            val b = it.boundsInWindow()
            onPlayerBounds(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
        }

    if (pictureInPicture) {
        Box(Modifier.fillMaxSize()) { PlayerView(player, state, compact = true, modifier = Modifier.fillMaxSize()) }
        return
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PlayerView(player, state, compact = false, modifier = playerModifier)
            if (state.title != null || state.channelName != null) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    state.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    state.channelName?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            state = link,
                            label = { Text(stringResource(R.string.link_hint)) },
                            isError = linkError,
                            supportingText = if (linkError) { { Text(stringResource(R.string.link_invalid)) } } else null,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { submit { player.playNow(it) } }, enabled = hasLink) { Text(stringResource(R.string.link_play)) }
                            OutlinedButton(onClick = { submit(player::playNext) }, enabled = hasLink) { Text(stringResource(R.string.link_play_next)) }
                            OutlinedButton(onClick = { submit(player::enqueue) }, enabled = hasLink) { Text(stringResource(R.string.link_enqueue)) }
                        }
                        Text(stringResource(R.string.queue_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        if (state.queue.isEmpty) {
                            Text(stringResource(R.string.queue_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                itemsIndexed(state.queue.items, key = { _, item -> item.uid }) { index, item ->
                    val current = index == state.queue.currentIndex
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { player.skipTo(item.uid) }
                            .background(if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                            .padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            val title = if (current) state.title ?: item.title else item.title
                            Text(title.ifEmpty { item.videoId }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (current) {
                                Text(stringResource(R.string.queue_now_playing), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { player.remove(item.uid) }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.queue_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
                item {
                    TextButton(onClick = onOpenDiagnostics, modifier = Modifier.padding(8.dp)) { Text(stringResource(R.string.open_diagnostics)) }
                }
            }
        }
    }
}
