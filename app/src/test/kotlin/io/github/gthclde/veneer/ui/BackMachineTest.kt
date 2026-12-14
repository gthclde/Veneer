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

/** Back from a page opened out of the player brings the player back up. */
class PlayerReturnTest {
    private val opened = PlayerReturn().on(PlayerReturn.Event.OpenedFromPlayer(2)).first

    @Test fun closingThePageBringsThePlayerBackUpOnce() {
        val (after, up) = opened.on(PlayerReturn.Event.PagesChanged(1))
        assertEquals(true, up)
        assertEquals(PlayerReturn(), after)
        assertEquals(false, after.on(PlayerReturn.Event.PagesChanged(0)).second)
    }

    @Test fun pagesOnTopOfItCloseWithoutThePlayer() {
        val (deeper, up) = opened.on(PlayerReturn.Event.PagesChanged(3))
        assertEquals(false, up)
        val (back, upAgain) = deeper.on(PlayerReturn.Event.PagesChanged(2))
        assertEquals(false, upAgain)
        assertEquals(true, back.on(PlayerReturn.Event.PagesChanged(1)).second)
    }

    @Test fun openingThePlayerInBetweenForgetsThePage() {
        val (forgot, _) = opened.on(PlayerReturn.Event.PlayerOpened)
        assertEquals(false, forgot.on(PlayerReturn.Event.PagesChanged(1)).second)
    }

    @Test fun withoutAPlayerNothingComesUp() {
        val (gone, _) = opened.on(PlayerReturn.Event.PlayerGone)
        assertEquals(false, gone.on(PlayerReturn.Event.PagesChanged(1)).second)
    }

    @Test fun pagesNotOpenedFromThePlayerJustClose() =
        assertEquals(false, PlayerReturn().on(PlayerReturn.Event.PagesChanged(1)).second)
}
