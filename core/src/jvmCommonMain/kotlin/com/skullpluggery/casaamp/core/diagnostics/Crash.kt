package com.skullpluggery.casaamp.core.diagnostics

private const val MOST_CAUSES = 4
private const val TOP_FRAMES = 3
private const val MOST_FRAMES = 14
private val ownPackages = listOf("com.skullpluggery.casaamp", "io.music_assistant.sendspin")

/** What a crash was, by the names of classes, methods and lines alone: an error's own text can hold an address or a name. */
fun crashStackOf(error: Throwable): List<String> = generateSequence(error) { it.cause }.take(MOST_CAUSES).flatMapIndexed { index, cause ->
    val frames = cause.stackTrace.toList()
    val told = frames.filterIndexed { place, frame -> place < TOP_FRAMES || ownPackages.any(frame.className::startsWith) }.take(MOST_FRAMES)
    listOf((if (index == 0) "" else "caused by ") + cause.javaClass.name) + told.map { "  at ${it.className}.${it.methodName}:${it.lineNumber}" }
}.toList()
