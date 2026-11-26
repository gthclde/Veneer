package io.github.gthclde.veneer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.feed.ChannelLinks
import io.github.gthclde.veneer.feed.ChannelRef
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.YouTubeLinks
import kotlinx.coroutines.launch

/** The channel list, and a field for channel links (subscribe) or video links (play). */
@Composable
fun SubscriptionsScreen(
    player: PlayerController,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    http: YouTubeHttp,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channels by subscriptions.observeSubscriptions().collectAsState(initial = emptyList())
    val link = rememberTextFieldState()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<SubscriptionEntity?>(null) }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    LaunchedEffect(link) { snapshotFlow { link.text.toString() }.collect { message = null } }

    fun submit() {
        val text = link.text.toString()
        YouTubeLinks.parse(text)?.let { video ->
            player.playNow(listOf(player.newItem(video.videoId, startSeconds = video.startSeconds)))
            link.clearText()
            return
        }
        val ref = ChannelLinks.parse(text)
        if (ref == null) {
            message = resources.getString(R.string.subscriptions_invalid)
            return
        }
        busy = true
        scope.launch {
            val channelId = when (ref) {
                is ChannelRef.Id -> ref.channelId
                is ChannelRef.Path -> runCatching { http.resolveChannelId(ref.path) }.getOrNull()
            }
            val feed = channelId?.let { runCatching { http.fetchFeed(it) }.getOrNull() }
            if (channelId == null || feed == null) {
                message = resources.getString(R.string.subscriptions_resolve_failed)
            } else {
                val name = feed.channelName ?: channelId
                subscriptions.subscribe(channelId, name)
                refresher.refreshChannel(channelId)
                message = resources.getString(R.string.subscriptions_added, name)
                link.clearText()
            }
            busy = false
        }
    }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        state = link,
                        label = { Text(stringResource(R.string.subscriptions_hint)) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = ::submit, enabled = !busy && link.text.isNotBlank(), modifier = Modifier.padding(start = 8.dp)) {
                        Text(stringResource(R.string.subscriptions_add))
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text(
                    if (channels.isEmpty()) stringResource(R.string.subscriptions_empty) else pluralStringResource(R.plurals.subscriptions_count, channels.size, channels.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(channels, key = { it.channelId }) { channel ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenChannel(channel.channelId, channel.name) }.padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(channel.avatarUrl, size = 40)
                Column(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp)) {
                    Text(channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (channel.refreshFailures > 0) {
                        Text(
                            pluralStringResource(R.plurals.subscriptions_failing, channel.refreshFailures, channel.refreshFailures),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(onClick = { confirm = channel }) { Text(stringResource(R.string.unsubscribe)) }
            }
            HorizontalDivider()
        }
        item {
            TextButton(onClick = onOpenDiagnostics, modifier = Modifier.padding(8.dp)) { Text(stringResource(R.string.open_diagnostics)) }
        }
    }

    confirm?.let { channel ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(stringResource(R.string.unsubscribe_confirm, channel.name)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { subscriptions.unsubscribe(channel.channelId) }
                    confirm = null
                }) { Text(stringResource(R.string.unsubscribe)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
