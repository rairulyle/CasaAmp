package com.skullpluggery.casaamp.ui.tv.frame

import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

private val album = Destination.Item(MediaType.ALBUM, "21", "library", "Quiet Hours", "library://album/21", null)

class FrameFocusTest {
    private val withPlayer = barItems(Destination.Home, hasPlayer = true, canSkip = true, offersStats = true)
    private val withoutPlayer = barItems(Destination.Home, hasPlayer = false, canSkip = true, offersStats = true)
    private val withoutStats = barItems(Destination.Home, hasPlayer = true, canSkip = true, offersStats = false)

    @Test fun upFromTheFirstRowGoesToTheCurrentDestination() {
        assertEquals(BarItem.Home, barEntry(Destination.Home))
        assertEquals(BarItem.Search, barEntry(Destination.Search))
        assertEquals(BarItem.Library, barEntry(Destination.Library))
        assertEquals(BarItem.Stats, barEntry(Destination.Stats))
        assertEquals(BarItem.Profile, barEntry(Destination.Settings))
    }

    @Test fun downReturnsToRememberedFocus() {
        withPlayer.forEach { assertEquals(BarMove.Content, barMove(withPlayer, it, BarKey.Down)) }
        withPlayer.forEach { assertEquals(BarMove.Stay, barMove(withPlayer, it, BarKey.Up)) }
    }

    @Test fun leftAndRightMoveAlongTheBarAndStopAtItsEnds() {
        assertEquals(BarMove.Stay, barMove(withPlayer, BarItem.Player, BarKey.Left))
        assertEquals(BarMove.To(BarItem.PlayPause), barMove(withPlayer, BarItem.Player, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Next), barMove(withPlayer, BarItem.PlayPause, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Home), barMove(withPlayer, BarItem.Next, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Search), barMove(withPlayer, BarItem.Home, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Player), barMove(withPlayer, BarItem.Home, BarKey.Left))
        assertEquals(BarMove.To(BarItem.Stats), barMove(withPlayer, BarItem.Library, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Speakers), barMove(withPlayer, BarItem.Stats, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Profile), barMove(withPlayer, BarItem.Speakers, BarKey.Right))
        assertEquals(BarMove.Stay, barMove(withPlayer, BarItem.Profile, BarKey.Right))
    }

    @Test fun leftComesToThePlayerPastItsControlsAndGoesBackThroughThem() {
        assertEquals(BarMove.To(BarItem.PlayPause), barMove(withPlayer, BarItem.Next, BarKey.Left))
        assertEquals(BarMove.To(BarItem.Player), barMove(withPlayer, BarItem.PlayPause, BarKey.Left))
    }

    @Test fun aPlayerThatIsLeavingLeadsNowhere() = listOf(BarItem.Player, BarItem.PlayPause, BarItem.Next).forEach { gone ->
        BarKey.entries.forEach { assertEquals(BarMove.Stay, barMove(withoutPlayer, gone, it), "$gone, $it") }
    }

    @Test fun aStationAloneHasNoNext() {
        val station = barItems(Destination.Home, hasPlayer = true, canSkip = false, offersStats = true)
        assertEquals(withPlayer - BarItem.Next, station)
        assertEquals(BarMove.To(BarItem.Home), barMove(station, BarItem.PlayPause, BarKey.Right))
        assertEquals(BarItem.Player, focusWhenItemGoes(focused = BarItem.Next, station, Destination.Home))
    }

    @Test fun okOnADestinationKeepsFocusOnTheBar() {
        assertEquals(BarAction.Navigate(Destination.Home), barPress(BarItem.Home))
        assertEquals(BarAction.Navigate(Destination.Search), barPress(BarItem.Search))
        assertEquals(BarAction.Navigate(Destination.Library), barPress(BarItem.Library))
        assertEquals(BarAction.Navigate(Destination.Stats), barPress(BarItem.Stats))
        assertEquals(BarAction.OpenNowPlaying, barPress(BarItem.Player))
        assertEquals(BarAction.PlayPause, barPress(BarItem.PlayPause))
        assertEquals(BarAction.Next, barPress(BarItem.Next))
        assertEquals(BarAction.OpenSpeakers, barPress(BarItem.Speakers))
    }

    @Test fun theProfileOpensSettings() = assertEquals(BarAction.Navigate(Destination.Settings), barPress(BarItem.Profile))

    @Test fun thePlayerIsSkippedWhenNothingIsQueued() {
        assertEquals(listOf(BarItem.Home, BarItem.Search, BarItem.Library, BarItem.Stats, BarItem.Speakers, BarItem.Profile), withoutPlayer)
        assertEquals(listOf(BarItem.Player, BarItem.PlayPause, BarItem.Next) + withoutPlayer, withPlayer)
        assertEquals(BarMove.Stay, barMove(withoutPlayer, BarItem.Home, BarKey.Left))
    }

    @Test fun backFromScrolledContentGoesToTheTopAndTheBar() {
        listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Stats, Destination.Settings, album).forEach {
            assertEquals(BackAction.ToTopAndBar, backAction(it, onBar = false, scrolled = true))
        }
    }

    @Test fun backAtTheTopOfATopLevelScreenFocusesTheBar() {
        listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Stats).forEach {
            assertEquals(BackAction.FocusBar, backAction(it, onBar = false, scrolled = false))
        }
    }

    @Test fun backOnTheBarLeavesOrGoesHome() {
        assertEquals(BackAction.Leave, backAction(Destination.Home, onBar = true, scrolled = false))
        assertEquals(BackAction.GoHome, backAction(Destination.Search, onBar = true, scrolled = false))
        assertEquals(BackAction.GoHome, backAction(Destination.Library, onBar = true, scrolled = true))
    }

    @Test fun backAtTheTopOfAnItemPageGoesBack() {
        assertEquals(BackAction.GoBack, backAction(album, onBar = false, scrolled = false))
        assertEquals(BackAction.GoBack, backAction(Destination.Settings, onBar = false, scrolled = false))
        assertEquals(BackAction.GoBack, backAction(album, onBar = true, scrolled = true))
        assertEquals(BackAction.GoBack, backAction(Destination.Settings, onBar = true, scrolled = false))
    }

    @Test fun aPlayerThatGoesWhileFocusedHandsFocusToItsNeighbour() {
        listOf(BarItem.Player, BarItem.PlayPause, BarItem.Next).forEach { assertEquals(BarItem.Home, focusWhenItemGoes(focused = it, withoutPlayer, Destination.Library)) }
        assertEquals(null, focusWhenItemGoes(focused = BarItem.Player, withPlayer, Destination.Library))
        assertEquals(null, focusWhenItemGoes(focused = BarItem.Search, withoutPlayer, Destination.Library))
        assertEquals(null, focusWhenItemGoes(focused = null, withoutPlayer, Destination.Library))
    }

    @Test fun aServerWithoutStatsHasNoStatsOnTheBar() {
        assertEquals(withPlayer - BarItem.Stats, withoutStats)
        assertEquals(BarMove.To(BarItem.Speakers), barMove(withoutStats, BarItem.Library, BarKey.Right))
        assertEquals(BarMove.To(BarItem.Library), barMove(withoutStats, BarItem.Speakers, BarKey.Left))
    }

    @Test fun statsStayOnTheBarWhileTheirPageIsOpen() =
        assertEquals(withPlayer, barItems(Destination.Stats, hasPlayer = true, canSkip = true, offersStats = false))

    @Test fun statsThatGoWhileFocusedHandFocusToTheCurrentDestination() =
        assertEquals(BarItem.Library, focusWhenItemGoes(focused = BarItem.Stats, withoutStats, Destination.Library))

    @Test fun downAfterBacksJumpToTheTopEntersTheFirstRow() {
        listOf(Destination.Home, Destination.Library, album).forEach { screen ->
            val jumped = backAction(screen, onBar = false, scrolled = true) == BackAction.ToTopAndBar
            assertEquals(ContentEntry.FirstRow, contentEntry(afterJumpToTop = jumped))
        }
    }

    @Test fun downAfterAPlainUpReturnsToRememberedFocus() = assertEquals(ContentEntry.Remembered, contentEntry(afterJumpToTop = false))

    @Test fun onlyAScreenStillInFrontWinsBackFocusThatWasPushedOut() {
        assertEquals(true, pushedOut(lostFocus = true, byKey = false, toBar = false, onTop = true))
        assertEquals(false, pushedOut(lostFocus = true, byKey = false, toBar = false, onTop = false))
        assertEquals(false, pushedOut(lostFocus = true, byKey = true, toBar = false, onTop = true))
        assertEquals(false, pushedOut(lostFocus = true, byKey = false, toBar = true, onTop = true))
        assertEquals(false, pushedOut(lostFocus = false, byKey = false, toBar = false, onTop = true))
    }

    @Test fun byTouchBackGoesHomeThenLeavesWithoutPassingTheBar() {
        listOf(true, false).forEach { scrolled ->
            assertEquals(BackAction.GoBack, backAction(Destination.Home, onBar = false, scrolled = scrolled, touch = true))
            listOf(Destination.Search, Destination.Library, Destination.Stats).forEach {
                assertEquals(BackAction.GoHome, backAction(it, onBar = false, scrolled = scrolled, touch = true))
            }
            assertEquals(BackAction.GoBack, backAction(Destination.Settings, onBar = false, scrolled = scrolled, touch = true))
        }
    }

    @Test fun byTouchFocusThatLeavesATextFieldIsNotTakenBack() {
        assertTrue(pushedOut(lostFocus = true, byKey = false, toBar = false, onTop = true, touch = false))
        assertFalse(pushedOut(lostFocus = true, byKey = false, toBar = false, onTop = true, touch = true))
    }
}
