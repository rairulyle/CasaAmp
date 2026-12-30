package com.skullpluggery.casaamp.core.playback

const val NORMAL_SPEED = 1.0

private val offered = listOf(0.75, NORMAL_SPEED, 1.25, 1.5, 1.75, 2.0, 3.0)

/* The one in use is always among them, also where another app set it to something in between. */
fun speedChoices(current: Double): List<Double> = (offered + current).distinct().sorted()
