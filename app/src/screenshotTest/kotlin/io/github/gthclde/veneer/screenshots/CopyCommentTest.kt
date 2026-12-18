package io.github.gthclde.veneer.screenshots

import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.gthclde.veneer.R
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A long press on a comment copies its whole text, also while it is shown shortened, and does
 * not open it (owner's request, 2026-12-18). Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class CopyCommentTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    @After fun shortCommentsAgain() {
        SampleAnswers.longComment = null
    }

    @Test fun aLongPressOnAShortenedCommentCopiesAllOfIt() {
        SampleAnswers.longComment = LONG
        val world = world(fixtures = true)
        play(world, withComments = true)
        show(world)
        compose.onNodeWithText(text(R.string.comments_title)).performClick()
        compose.waitUntil(5_000) { count(text(R.string.comments_sort_newest)) > 0 }
        settle()

        // A comment long enough to be shortened: it offers "Show more".
        val shortened = compose.onAllNodes(hasText(text(R.string.details_show_more))).onLast()
        assertEquals("the long comment is the shortened one", LONG, shortened.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().first().text)
        val showMoreBefore = count(text(R.string.details_show_more))
        shortened.performTouchInput { longClick(center) }
        settle()

        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("the whole comment was copied", LONG, copied)
        assertEquals("the long press did not open it", showMoreBefore, count(text(R.string.details_show_more)))
    }

    private companion object {
        val LONG = (1..12).joinToString("\n") { "Line $it of a comment that goes on for a while." }
    }
}
