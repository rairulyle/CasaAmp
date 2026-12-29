package com.skullpluggery.casaamp.ui.tv.library

/* Where Left and Right cross between Library's tabs and the controls beside them. */
internal enum class TabRowStop { ChosenTab, Jump, Liked }

private fun firstControl(hasLetters: Boolean): TabRowStop = if (hasLetters) TabRowStop.Jump else TabRowStop.Liked

/* Null here and below is where focus finds its own way. The chosen tab and not the nearest: focus selects a tab, so any
   other would change the list on the way. */
internal fun leftOf(control: TabRowStop, hasLetters: Boolean, controlsBelow: Boolean): TabRowStop? =
    TabRowStop.ChosenTab.takeIf { !controlsBelow && control == firstControl(hasLetters) }

/* Browse, the last tab where it is offered, has no controls. */
internal fun rightOfLastTab(hasLetters: Boolean, browseOffered: Boolean, controlsBelow: Boolean): TabRowStop? =
    firstControl(hasLetters).takeIf { !controlsBelow && !browseOffered }
