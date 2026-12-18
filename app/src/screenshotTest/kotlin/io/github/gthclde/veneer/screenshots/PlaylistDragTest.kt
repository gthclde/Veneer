package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.Route
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Drag to reorder on a playlist's page goes through the same drag as the player's queue
 * (ListReorder, owner's request 2026-12-18), and the new place is saved. Runs with the
 * screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PlaylistDragTest : ScreenshotBase() {
    @Test fun draggingTheFirstEntryDownPastTwoOthersSavesItThere() {
        val world = world()
        val playlist = runBlocking { world.playlists.observePlaylists().first() }.first { it.name == "Weekend projects" }
        val before = runBlocking { world.playlists.observeEntries(playlist.id).first() }.map { it.video.id }
        val navigator = Navigator().apply { open(Route.Playlist(playlist.id)) }
        show(world, navigator = navigator)

        val handles = compose.onAllNodesWithContentDescription(text(R.string.playlist_drag))
        val rows = handles.fetchSemanticsNodes().map { it.boundsInRoot.top }
        val rowHeight = rows[1] - rows[0]
        handles.onFirst().performTouchInput {
            down(center)
            // Two and a half rows down, in small steps as a finger moves.
            repeat(25) { moveBy(Offset(0f, rowHeight * 0.1f), delayMillis = 16) }
            up()
        }
        settle()

        val after = runBlocking { world.playlists.observeEntries(playlist.id).first() }.map { it.video.id }
        assertEquals(listOf(before[1], before[2], before[0], before[3]), after)
    }
}
