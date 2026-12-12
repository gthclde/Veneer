package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import io.github.gthclde.veneer.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a screen reader gets (issues #62 and #63). Runs with the screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class AccessibilityTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    private fun actionsOf(matcher: SemanticsMatcher) =
        compose.onNode(matcher).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    @Test fun theSeekBarIsASliderThatSaysThePosition() {
        val world = world()
        play(world)
        show(world)
        revealControls()
        val bar = compose.onNodeWithContentDescription(text(R.string.player_seek_bar)).fetchSemanticsNode().config
        val range = bar.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        assertNotNull("a range", range)
        assertEquals(534f, range!!.current, 0.5f)
        assertEquals("Position: 8 minutes, 54 seconds. Length: 24 minutes, 17 seconds", bar.getOrNull(SemanticsProperties.StateDescription))
        assertNotNull("can be set", bar.getOrNull(SemanticsActions.SetProgress))
        assertEquals(listOf("Back 10 seconds", "Forward 10 seconds"), bar.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label })
    }

    @Test fun theVideoOffersToShowAndHideTheControls() {
        val world = world()
        play(world)
        show(world)
        revealControls()
        val video = compose.onNodeWithContentDescription(text(R.string.player_video)).fetchSemanticsNode().config
        assertEquals(text(R.string.player_hide_controls), video.getOrNull(SemanticsActions.OnClick)?.label)
    }

    @Test fun thePageUnderTheOpenPlayerIsNotRead() {
        val world = world()
        play(world)
        show(world)
        settle()
        assertEquals("the home tabs are covered", 0, count(text(R.string.tab_history)))
        back()
        settle()
        assertEquals(1, count(text(R.string.tab_history)))
    }

    @Test fun aVideoRowSaysWhatItShowsAndOffersItsMenu() {
        val world = world()
        // The sample world's fourth video is watched.
        val video = world.feed[3]
        show(world)
        settle()
        val row = hasContentDescription(video.title, substring = true) and hasContentDescription(text(R.string.swipe_watched), substring = true)
        val spoken = compose.onNode(row).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue("the length as a length: $spoken", spoken.contains("minutes"))
        assertTrue(spoken.startsWith(video.title))
        val actions = actionsOf(row)
        assertTrue("$actions", actions.containsAll(listOf(text(R.string.video_play_next), text(R.string.video_enqueue), text(R.string.video_mark_unwatched), text(R.string.video_hide))))
    }
}
