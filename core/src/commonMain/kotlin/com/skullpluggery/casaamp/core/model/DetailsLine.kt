package com.skullpluggery.casaamp.core.model

const val DETAIL_SEPARATOR = " · "

fun detailsLine(vararg details: String?): String = details.filterNot { it.isNullOrEmpty() }.joinToString(DETAIL_SEPARATOR)
