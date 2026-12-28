package com.skullpluggery.casaamp.core.dev

internal class LyricsText(val plain: String?, val lrc: String?)

internal const val LONG_TRACK_ID = "16"
internal const val LONG_TRACK_SECONDS = 240
internal const val SHOWCASE_TRACK_ID = "24"
internal const val SHOWCASE_TRACK_SECONDS = 218
internal val songLengths = mapOf(LONG_TRACK_ID to LONG_TRACK_SECONDS, SHOWCASE_TRACK_ID to SHOWCASE_TRACK_SECONDS)

/* Every line below is invented for the dev server; none comes from a real song. */
private val metadataTagged = """
    [ti:Dev Track One]
    [ar:CasaAmp Dev]
    [al:Dev Library]
    [by:CasaAmp]
    [length:00:30]
    [00:00.50]Put the kettle on the windowsill
    [00:04.20]let the weather do the stirring
    [00:08.75]every cup a little postcard
    [00:13.10]every steam a borrowed signal
    [00:18.40]we will drink it when the tram comes
    [00:23.00]we will drink it when it doesn't
""".trimIndent()

private val awkward = """
    [offset:+250]
    [re:typed by hand]
    [00:01.000]Hollow staircase, hollow tune
    [00:03.125]count the steps and lose the count
    [00:06.5][00:15.5]Oh, the lantern keeps the time
    [00:09.875]
    [00:11.250]the ferry hums a number
    [00:18.000]and the harbour hums it back
    [00:13.40]somewhere north of Ostrel
    [00:20.75]
    [00:22.500]la da, la da, la dee
""".trimIndent()

private val shortForms = """
    [0:02]Tram bells, tram bells
    [0:05:50]ring them down the hill
    [00:09:25]all the way to Marrowby
    [0:13]and back again until
""".trimIndent()

private val showcase = """
    [00:12.00]Morning comes in on the harbour wall
    [00:17.00]salt on the rail and a gull on the call
    [00:22.00]You left your coat on the garden gate
    [00:27.00]I kept the kettle on, I kept it late
    [00:33.00]
    [00:36.00]Oh, hollow gardens, hold the light
    [00:41.00]the boats are coming home tonight
    [00:46.00]Hang every window with a flame
    [00:51.00]and let the harbour learn your name
    [00:57.00]
    [01:06.00]Evening folds up like a paper sail
    [01:11.00]I read the tide as if it were mail
    [01:16.00]Half of the letters are only rain
    [01:21.00]I read them over and over again
    [01:27.00]
    [01:30.00]Oh, hollow gardens, hold the light
    [01:35.00]the boats are coming home tonight
    [01:40.00]Hang every window with a flame
    [01:45.00]and let the harbour learn your name
""".trimIndent()

private val openings = listOf("Down by the", "Up past the", "Over the", "Under the", "Round the back of the", "Halfway to the")
private val things = listOf(
    "copper kettle", "folded harbour", "sleepless tram", "amber window",
    "paper lighthouse", "borrowed compass", "tidal staircase", "quiet orchard",
)
private val endings = listOf(
    "humming in the rain", "waiting for the post", "counting all the gulls",
    "keeping time for no one", "leaning on the wind", "singing it again",
)
private val steps = listOf(3_000, 4_500, 3_500, 5_000, 4_000)
private val gapLines = setOf(20, 41)

private fun stamp(ms: Int) = "[%02d:%02d.%02d]".format(ms / 60_000, ms / 1_000 % 60, ms % 1_000 / 10)

private fun longLine(index: Int) = when {
    index in gapLines -> ""
    index % 8 == 7 -> "(la la, la la)"
    else -> "${openings[index % openings.size]} ${things[index * 3 % things.size]}, ${endings[index * 5 % endings.size]}"
}

private val longLrc: String = generateSequence(0 to 2_000) { (index, ms) -> index + 1 to ms + steps[index % steps.size] }
    .takeWhile { (_, ms) -> ms < (LONG_TRACK_SECONDS - 2) * 1_000 }
    .joinToString("\n") { (index, ms) -> stamp(ms) + longLine(index) }

private fun withoutStamps(lrc: String) =
    lrc.lines().filterNot { it.matches(Regex("""\[[a-z]+:.*]""")) }.joinToString("\n") { it.substringAfterLast(']') }

/* What `music/tracks/get` carries in `metadata`, by track id. */
internal val storedLyrics: Map<String, LyricsText> = mapOf(
    "1" to LyricsText(withoutStamps(metadataTagged), metadataTagged),
    "2" to LyricsText("Paper comets over Saltgrave\nfolded twice and thrown at noon\n\nNobody counts them coming down\nnobody minds the afternoon", null),
    "4" to LyricsText(null, awkward),
    "5" to LyricsText(
        "[00:02.00]Velvet thimble, silver thread\n[00:06.00]stitch the morning to the bed\n" +
            "[00:10.00]pull it tight and pull it slow\n[00:14.00]where the needle goes, we go",
        null,
    ),
    "8" to LyricsText(null, shortForms),
    LONG_TRACK_ID to LyricsText(null, longLrc),
    SHOWCASE_TRACK_ID to LyricsText(null, showcase),
)

/* What only `metadata/get_track_lyrics` finds, as an online lookup would. */
internal val lookedUpLyrics: Map<String, LyricsText> = mapOf(
    "6" to LyricsText(
        "The signal box is blinking green\nthe signal box is blinking amber\nI wrote it down in borrowed ink\nand posted it to last September",
        "[00:01.50]The signal box is blinking green\n[00:05.50]the signal box is blinking amber\n" +
            "[00:09.50]I wrote it down in borrowed ink\n[00:13.50]and posted it to last September",
    ),
    "7" to LyricsText("Compass in a coat pocket\npointing at the bakery", null),
)
