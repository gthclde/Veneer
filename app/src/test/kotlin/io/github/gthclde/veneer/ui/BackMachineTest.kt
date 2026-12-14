package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What Back does (issue #109): the order from the top of the screen downwards. */
class BackMachineTest {
    private val everything = BackSituation(fullscreen = true, playerOpen = true, commentsShown = true, pageOpen = true)

    @Test fun fullScreenIsLeftFirst() = assertEquals(BackAction.LeaveFullscreen, everything.action)

    @Test fun thenTheCommentsClose() = assertEquals(BackAction.CloseComments, everything.copy(fullscreen = false).action)

    @Test fun thenThePlayerGoesDown() =
        assertEquals(BackAction.CollapsePlayer, everything.copy(fullscreen = false, commentsShown = false).action)

    @Test fun thenThePageOnTopCloses() =
        assertEquals(BackAction.ClosePage, BackSituation(pageOpen = true).action)

    @Test fun commentsUnderAMiniPlayerDoNotTakeBack() {
        assertEquals(BackAction.ClosePage, BackSituation(commentsShown = true, pageOpen = true).action)
        assertEquals(BackAction.Home, BackSituation(commentsShown = true).action)
    }

    @Test fun atTheBottomTheHomeTabs() = assertEquals(BackAction.Home, BackSituation().action)

    @Test fun inPictureInPictureNothingOfTheAppTakesBack() {
        assertNull(everything.copy(pictureInPicture = true).action)
        assertNull(BackSituation(pictureInPicture = true).action)
    }
}
