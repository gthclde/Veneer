package io.github.gthclde.veneer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.QueueItem
import java.util.Locale
import kotlinx.coroutines.launch

/** Loading state of something fetched from YouTube. */
sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data object Failed : Load<Nothing>
}

/** The top of a page: back arrow, title, what [actions] adds at the end, and the line below. */
@Composable
fun PageHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BackButton(onBack)
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
    HorizontalDivider()
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The title of a part of a page. A heading, so a screen reader can jump from part to part
 * (issue #63). By default quieter than the neon, which stays for switches (issue #61).
 */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = SectionText) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = color, modifier = modifier.semantics { heading() })
}

/**
 * The end of a list that continues: shown means "load the next part". A spinner while it
 * loads, a retry button when it failed.
 */
@Composable
fun LoadMoreFooter(state: Load<Unit>, next: String?, onLoad: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        if (state == Load.Failed) {
            Button(onClick = onLoad) { Text(stringResource(R.string.retry)) }
        } else {
            // Keyed on the next-page token: each loaded part brings a new one, so the footer
            // asks again even when it stays in view (a part with only known items, for one).
            LaunchedEffect(next) { onLoad() }
            CircularProgressIndicator(color = Neon)
        }
    }
}

@Composable
fun Avatar(url: String?, size: Int) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun Centered(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun LoadFailed(modifier: Modifier, onRetry: () -> Unit, message: String = stringResource(R.string.load_failed)) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(12.dp))
        Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
fun SubscribeButton(
    channelId: String,
    channelName: String?,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    avatarUrl: String? = null,
) {
    val subscribed by remember(channelId) { subscriptions.observeIsSubscribed(channelId) }.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    // Both wordings take part in the width, so the button, and what stands next to it, keeps
    // its place when the word changes (issue #58).
    val label: @Composable (Int) -> Unit = { shown ->
        Box(contentAlignment = Alignment.Center) {
            for (word in listOf(R.string.subscribe, R.string.subscribed)) {
                if (word == shown) Text(stringResource(word), maxLines = 1)
                else Text(stringResource(word), maxLines = 1, modifier = Modifier.alpha(0f).clearAndSetSemantics { })
            }
        }
    }
    // Ending a subscription asks first, here as in the Subscriptions list (issue #59).
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        UnsubscribeDialog(channelName, onConfirm = { scope.launch { subscriptions.unsubscribe(channelId) } }, onDismiss = { confirm = false })
    }
    if (subscribed) {
        OutlinedButton(onClick = { confirm = true }) { label(R.string.subscribed) }
    } else {
        Button(onClick = {
            scope.launch {
                subscriptions.subscribe(channelId, channelName ?: channelId, avatarUrl)
                refresher.startChannel(channelId)
            }
        }) { label(R.string.subscribe) }
    }
}

/** Asks before a subscription ends; [channelName] is null where only the id is known. */
@Composable
fun UnsubscribeDialog(channelName: String?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Text(
                if (channelName != null) stringResource(R.string.unsubscribe_confirm, channelName)
                else stringResource(R.string.unsubscribe_confirm_unnamed),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(stringResource(R.string.unsubscribe)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A stored video as an entry of the queue. */
fun PlayerController.queueItem(video: VideoEntity): QueueItem =
    newItem(video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)

/** "24:17", or "1:02:03" from an hour on. */
internal fun formatTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}
