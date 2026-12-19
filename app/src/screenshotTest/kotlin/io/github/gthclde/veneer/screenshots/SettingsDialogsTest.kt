package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.Route
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The settings page's questions (SettingsMachine): Cancel deletes nothing and leaves adapter
 * updates off; agreeing deletes. Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class SettingsDialogsTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    private fun scrollTo(label: String) {
        compose.onNodeWithText(label).performScrollTo()
        settle()
    }

    @Test fun clearSearchesAsksAndOnlyClearsWhenAgreed() {
        val world = world()
        world.settings.searchHistoryEnabled = true
        runBlocking { world.searchHistory.record("lofi beats") }
        show(world, navigator = Navigator().apply { open(Route.Settings) })
        val searches = { runBlocking { world.searchHistory.suggestions("").first() }.size }
        val before = searches()
        assertTrue("has searches to clear", before > 0)

        scrollTo(text(R.string.settings_clear_searches))
        compose.onNodeWithText(text(R.string.settings_clear_searches)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.cancel)).performClick()
        settle()
        assertEquals("Cancel deleted nothing", before, searches())

        compose.onNodeWithText(text(R.string.settings_clear_searches)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.history_clear_do)).performClick()
        settle()
        assertEquals("agreeing deleted them", 0, searches())
    }

    @Test fun adapterUpdatesStayOffWhenTheQuestionIsCancelled() {
        val world = world()
        world.settings.remoteAdapterUpdates = false
        show(world, navigator = Navigator().apply { open(Route.Settings) })
        scrollTo(text(R.string.settings_adapter_updates))
        compose.onNodeWithText(text(R.string.settings_adapter_updates)).performClick()
        settle()
        assertEquals("asked first", 1, count(text(R.string.settings_adapter_confirm_title)))
        compose.onNodeWithText(text(R.string.cancel)).performClick()
        settle()
        assertEquals(0, count(text(R.string.settings_adapter_confirm_title)))
        assertFalse("still off", world.settings.remoteAdapterUpdates)
        assertEquals("no Check now while off", 0, count(text(R.string.settings_adapter_check_now)))
    }
}
