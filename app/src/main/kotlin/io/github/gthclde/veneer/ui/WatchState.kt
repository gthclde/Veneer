package io.github.gthclde.veneer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.Progress
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import kotlinx.coroutines.launch

/** "Mark as watched" or "Mark as unwatched" for a video's menu (issue #15). */
@Composable
fun watchedAction(history: HistoryRepository, video: VideoEntity, watched: Boolean): RowAction {
    val scope = rememberCoroutineScope()
    val label = stringResource(if (watched) R.string.video_mark_unwatched else R.string.video_mark_watched)
    return RowAction(label) {
        scope.launch { if (watched) history.markUnwatched(video.id) else history.markWatched(video) }
    }
}

/** How far each of [videoIds] was watched, for lists that come from YouTube. */
@Composable
fun rememberProgress(history: HistoryRepository, videoIds: List<String>): Map<String, Progress> =
    remember(videoIds) { history.observeProgress(videoIds) }.collectAsState(initial = emptyMap()).value

/** Which of [videoIds] are hidden from the feed, for lists that come from YouTube. */
@Composable
fun rememberHidden(subscriptions: SubscriptionRepository, videoIds: List<String>): Set<String> =
    remember(videoIds) { subscriptions.observeHidden(videoIds) }.collectAsState(initial = emptySet()).value
