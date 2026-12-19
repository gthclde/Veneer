package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The search page through its machine (SearchPageState): words show results, a playlist
 * address opens the playlist page, and back finds the address still typed. Runs with the
 * screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class SearchFlowTest : ScreenshotBase() {
    private fun submit(text: String) {
        val field = compose.onNode(hasSetTextAction())
        field.performTextClearance()
        field.performTextInput(text)
        field.performImeAction()
        settle()
    }

    private fun shown(value: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(value, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun wordsShowResultsAndAPlaylistAddressOpensItsPage() {
        val navigator = Navigator().apply { open(Route.Search) }
        show(world(fixtures = true), navigator = navigator)
        submit("kurzgesagt")
        assertTrue("results show", shown("Kurzgesagt"))

        submit("https://www.youtube.com/playlist?list=PLsample1")
        assertEquals(Route.RemotePlaylist("PLsample1", null), navigator.current)

        back()
        assertEquals(Route.Search, navigator.current)
        assertTrue("the address is still typed, ready to change", shown("PLsample1"))
    }
}
