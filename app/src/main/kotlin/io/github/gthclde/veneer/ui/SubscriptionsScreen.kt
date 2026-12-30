package io.github.gthclde.veneer.ui

import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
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
    /** Off while the player covers the list: Back then belongs to the player. */
    backEnabled: Boolean = true,
) {
    // null until the database has answered: no "No subscriptions yet" flash.
    val loaded by remember { subscriptions.observeSubscriptions() }.collectAsState(initial = null)
    val channels = loaded.orEmpty()
    var confirm by remember { mutableStateOf<SubscriptionEntity?>(null) }
    // Holding a row starts selecting; several channels can then be unsubscribed at once.
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmSelected by remember { mutableStateOf(false) }
    // A channel that went away (unsubscribed elsewhere) leaves the selection.
    val present = channels.map { it.channelId }.toSet()
    val selection = selected intersect present
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = backEnabled && selecting) { selected = emptySet() }
    fun toggle(id: String) {
        selected = if (id in selection) selection - id else selection + id
    }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val listState = rememberLazyListState()
    LazyColumn(modifier.fillMaxSize().fadingTop(listState), state = listState) {
        if (selecting) stickyHeader(key = "selection") {
            SelectionBar(
                count = selection.size,
                allSelected = selection.size == channels.size,
                onClear = { selected = emptySet() },
                onSelectAll = { selected = present },
                onUnsubscribe = { confirmSelected = true },
            )
        } else if (loaded != null) item(key = "count") {
            if (channels.isEmpty()) {
                EmptyState(
                    R.drawable.ic_search,
                    stringResource(R.string.subscriptions_empty),
                    action = EmptyAction(stringResource(R.string.empty_search_channels), onOpenSearch),
                    secondAction = EmptyAction(stringResource(R.string.settings_import), onImport),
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
            // Ending one subscription is in the row's menu (⋮), not a button on every row: it
            // was the most prominent thing on the page. Holding a row selects it (issue #59).
            var menu by remember { mutableStateOf(false) }
            val unsubscribe = stringResource(R.string.unsubscribe)
            val selectLabel = stringResource(R.string.select)
            val isSelected = channel.channelId in selection
            Row(
                Modifier.fillMaxWidth()
                    .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .semantics {
                        if (selecting) this.selected = isSelected
                        customActions = buildList {
                            if (!selecting) add(CustomAccessibilityAction(selectLabel) { toggle(channel.channelId); true })
                            add(CustomAccessibilityAction(unsubscribe) { confirm = channel; true })
                        }
                    }
                    .combinedClickable(
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            toggle(channel.channelId)
                        },
                        onClick = { if (selecting) toggle(channel.channelId) else onOpenChannel(channel.channelId, channel.name) },
                    )
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A column of checkboxes slides in while selecting (owner's choice over a tick on
                // the picture). The row takes the taps; the box only shows the state.
                AnimatedVisibility(
                    visible = selecting,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut(),
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = Neon, checkmarkColor = Color.Black),
                        modifier = Modifier.padding(end = 16.dp),
                    )
                }
                Avatar(channel.avatarUrl, size = 40)
                Column(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp)) {
                    Text(channel.name, style = ListTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (channel.refreshFailures > 0) {
                        Text(
                            pluralStringResource(R.plurals.subscriptions_failing, channel.refreshFailures, channel.refreshFailures),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                // While selecting, the menu makes way; its place stays, so names do not move.
                if (selecting) Spacer(Modifier.size(48.dp)) else Box {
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

    if (confirmSelected) {
        val chosen = channels.filter { it.channelId in selection }
        val close = { confirmSelected = false }
        val end = {
            scope.launch { for (channel in chosen) subscriptions.unsubscribe(channel.channelId) }
            selected = emptySet()
        }
        if (chosen.size == 1) {
            UnsubscribeDialog(chosen.single().name, onConfirm = { end() }, onDismiss = close)
        } else if (chosen.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = close,
                text = { Text(pluralStringResource(R.plurals.unsubscribe_confirm_many, chosen.size, chosen.size)) },
                confirmButton = { TextButton(onClick = { end(); close() }) { Text(stringResource(R.string.unsubscribe)) } },
                dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
            )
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

/** Over the list while channels are selected: how many, all of them, and unsubscribe. */
@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onUnsubscribe: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClear) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.selection_clear), tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                pluralStringResource(R.plurals.subscriptions_selected, count, count),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!allSelected) TextButton(onClick = onSelectAll) { Text(stringResource(R.string.select_all), maxLines = 1) }
            TextButton(onClick = onUnsubscribe) { Text(stringResource(R.string.unsubscribe), maxLines = 1) }
        }
    }
}
