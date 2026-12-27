package com.skullpluggery.casaamp.core.speech

/** What a speech recogniser most likely heard, from its candidates with the likeliest first; null when that is nothing. */
fun bestHeard(candidates: List<String>): String? = candidates.map { it.trim() }.firstOrNull { it.isNotEmpty() }
