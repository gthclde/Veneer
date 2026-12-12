package io.github.gthclde.veneer.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import kotlinx.coroutines.launch

/**
 * The channel list. Channels are added from their page (search, or a link pasted into the
 * search) or from the player.
 */
@Composable
fun SubscriptionsScreen(
    subscriptions: SubscriptionRepository,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpenSearch: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // null until the database has answered: no "No subscriptions yet" flash.
    val loaded by remember { subscriptions.observeSubscriptions() }.collectAsState(initial = null)
    val channels = loaded.orEmpty()
    var confirm by remember { mutableStateOf<SubscriptionEntity?>(null) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val listState = rememberLazyListState()
    LazyColumn(modifier.fillMaxSize().fadingTop(listState), state = listState) {
        if (loaded != null) item {
            if (channels.isEmpty()) {
                EmptyState(
                    R.drawable.ic_search,
                    stringResource(R.string.subscriptions_empty),
                    action = EmptyAction(stringResource(R.string.empty_search_channels), onOpenSearch),
                    secondAction = EmptyAction(stringResource(R.string.settings_import_newpipe), onImport),
                )
            } else {
                Text(
                    pluralStringResource(R.plurals.subscriptions_count, channels.size, channels.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(channels, key = { it.channelId }) { channel ->
            // Ending the subscription is in the row's menu (⋮ or holding the row), not a button
            // on every row: it was the most prominent thing on the page (issue #59).
            var menu by remember { mutableStateOf(false) }
            val unsubscribe = stringResource(R.string.unsubscribe)
            Row(
                Modifier.fillMaxWidth()
                    .semantics { customActions = listOf(CustomAccessibilityAction(unsubscribe) { confirm = channel; true }) }
                    .combinedClickable(
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menu = true
                        },
                        onClick = { onOpenChannel(channel.channelId, channel.name) },
                    )
                    .padding(start = 16.dp),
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
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert),
                            contentDescription = stringResource(R.string.video_more),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(unsubscribe) }, onClick = { menu = false; confirm = channel })
                    }
                }
            }
            HorizontalDivider()
        }
    }

    confirm?.let { channel ->
        UnsubscribeDialog(
            channel.name,
            onConfirm = { scope.launch { subscriptions.unsubscribe(channel.channelId) } },
            onDismiss = { confirm = null },
        )
    }
}
