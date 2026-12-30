package com.skullpluggery.casaamp.ui.tv.frame

import com.skullpluggery.casaamp.ui.tv.nav.Destination

/* The top bar, left to right. The compact player shows only while something is queued; the speaker button
   stays so a speaker can be chosen before anything plays. `PlayPause` and `Next` are on the compact player. */
enum class BarItem { Player, PlayPause, Next, Home, Search, Library, Stats, Speakers, Profile }

enum class BarKey { Up, Down, Left, Right }

sealed interface BarMove {
    data class To(val item: BarItem) : BarMove
    /* Into the content, where its own focus memory puts focus back where it was. */
    data object Content : BarMove
    data object Stay : BarMove
}

sealed interface BarAction {
    /* Focus stays on the bar; Down then enters the new screen's content. */
    data class Navigate(val destination: Destination) : BarAction
    data object OpenNowPlaying : BarAction
    data object PlayPause : BarAction
    data object Next : BarAction
    data object OpenSpeakers : BarAction
}

/* A server without statistics has no Stats, except on its page while that is open: focus and Back still need the way out. */
fun barItems(section: Destination, hasPlayer: Boolean, canSkip: Boolean, offersStats: Boolean): List<BarItem> = BarItem.entries.filter {
    when (it) {
        BarItem.Player, BarItem.PlayPause -> hasPlayer
        BarItem.Next -> hasPlayer && canSkip
        BarItem.Stats -> offersStats || section == Destination.Stats
        else -> true
    }
}

/* Where focus lands on the bar when it comes up from a screen: the destination the screen belongs to. */
fun barEntry(section: Destination): BarItem = when (section) {
    Destination.Search -> BarItem.Search
    Destination.Library -> BarItem.Library
    Destination.Stats -> BarItem.Stats
    Destination.Settings -> BarItem.Profile
    else -> BarItem.Home
}

private val playerControls = setOf(BarItem.PlayPause, BarItem.Next)

/* Left into the compact player comes to the player itself, which opens now playing: its controls stand between it and the
   destinations, and are passed on the way out only. */
fun barMove(items: List<BarItem>, from: BarItem, key: BarKey): BarMove {
    /* The compact player still asks while it leaves. */
    val at = items.indexOf(from)
    if (at < 0) return BarMove.Stay
    return when (key) {
        BarKey.Up -> BarMove.Stay
        BarKey.Down -> BarMove.Content
        BarKey.Left -> items.take(at).lastOrNull { from in playerControls || it !in playerControls }?.let { BarMove.To(it) } ?: BarMove.Stay
        BarKey.Right -> items.getOrNull(at + 1)?.let { BarMove.To(it) } ?: BarMove.Stay
    }
}

/* The compact player leaves the bar when the queue empties. Focus on it would go nowhere and a Back would
   then leave the app, so it moves to the item now in the player's place. Stats leave when the server turns out to have
   none, and hand focus to the current destination. */
fun focusWhenItemGoes(focused: BarItem?, items: List<BarItem>, section: Destination): BarItem? = when (focused) {
    null, in items -> null
    BarItem.Player, BarItem.PlayPause, BarItem.Next -> items.first()
    else -> barEntry(section)
}

fun barPress(item: BarItem): BarAction = when (item) {
    BarItem.Player -> BarAction.OpenNowPlaying
    BarItem.PlayPause -> BarAction.PlayPause
    BarItem.Next -> BarAction.Next
    BarItem.Speakers -> BarAction.OpenSpeakers
    BarItem.Home -> BarAction.Navigate(Destination.Home)
    BarItem.Search -> BarAction.Navigate(Destination.Search)
    BarItem.Library -> BarAction.Navigate(Destination.Library)
    BarItem.Stats -> BarAction.Navigate(Destination.Stats)
    BarItem.Profile -> BarAction.Navigate(Destination.Settings)
}

/* Where Down from the bar lands in the screen: after Back has jumped the screen to its top, in its first row
   (that row's own remembered item); otherwise wherever focus was. */
enum class ContentEntry { FirstRow, Remembered }

fun contentEntry(afterJumpToTop: Boolean): ContentEntry = if (afterJumpToTop) ContentEntry.FirstRow else ContentEntry.Remembered

/* Focus left the content without a key and not for the bar: what was focused was replaced. Only the screen
   in front takes it back; one being left (a card opened, now playing opened) must not pull focus to itself. By touch only a
   text field would take it, and open its keyboard again. */
fun pushedOut(lostFocus: Boolean, byKey: Boolean, toBar: Boolean, onTop: Boolean, touch: Boolean = false): Boolean = lostFocus && !byKey && !toBar && onTop && !touch

enum class BackAction {
    /* Scroll the content to its top quickly and put focus on the bar's current destination. */
    ToTopAndBar,
    FocusBar,
    GoHome,
    /* Leave the app, as the system does with nothing to go back to. */
    Leave,
    GoBack,
}

private val topLevel = setOf(Destination.Home, Destination.Search, Destination.Library, Destination.Stats)

/* By touch Back only goes back: no focus has to be led to the bar, and a list is scrolled to its top with a finger. */
fun backAction(screen: Destination, onBar: Boolean, scrolled: Boolean, touch: Boolean = false): BackAction = when {
    touch -> if (screen in topLevel && screen != Destination.Home) BackAction.GoHome else BackAction.GoBack
    screen !in topLevel -> if (scrolled && !onBar) BackAction.ToTopAndBar else BackAction.GoBack
    onBar -> if (screen == Destination.Home) BackAction.Leave else BackAction.GoHome
    scrolled -> BackAction.ToTopAndBar
    else -> BackAction.FocusBar
}
