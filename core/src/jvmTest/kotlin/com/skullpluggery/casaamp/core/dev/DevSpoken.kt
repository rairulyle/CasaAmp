package com.skullpluggery.casaamp.core.dev

private val spokenFormat = Format("mp3", 44_100, 16, bitRate = 64)

private const val BOOK_WITHOUT_ART = "4"
private const val PODCAST_WITHOUT_ART = "2"

internal class DevChapter(val name: String, val start: Double)

/* The real server resumes half a second early, in whole seconds, and counts an item as played when less than a minute of
   it is left, or ten seconds while it is still the one that plays. */
private const val RESUMES_EARLY = 0.5
private const val PLAYED_WITH_LEFT = 60
private const val PLAYED_WITH_LEFT_ON = 10
private const val FEWEST_COUNTED = 5

/* How far it is played is one for every user here, while the real server keeps it for each. */
internal sealed class Spoken(
    itemId: String,
    name: String,
    mediaType: String,
    art: Art?,
    provider: String,
    override val duration: Int,
    val chapters: List<DevChapter>,
    val description: String?,
    fullyPlayed: Boolean?,
    playedSeconds: Int?,
) : Playable(itemId, name, mediaType, art, provider) {
    override val format: Format = spokenFormat
    val playedBefore = fullyPlayed == false

    @Volatile var fullyPlayed: Boolean? = fullyPlayed
        private set

    @Volatile var playedSeconds: Int? = playedSeconds
        private set

    val resumesAt: Double get() = if (fullyPlayed == true) 0.0 else startOf((playedSeconds ?: 0).toDouble())

    fun startOf(seconds: Double): Double = (seconds - RESUMES_EARLY).toInt().coerceAtLeast(0).toDouble()

    fun mark(played: Boolean) {
        fullyPlayed = true.takeIf { played }
        playedSeconds = null
    }

    fun played(seconds: Int, stillOn: Boolean) {
        if (seconds < FEWEST_COUNTED) return
        fullyPlayed = seconds >= duration - if (stillOn) PLAYED_WITH_LEFT_ON else PLAYED_WITH_LEFT
        playedSeconds = seconds
    }
}

/* `linked` is whether its author and narrator are artists of the library, not only names. */
internal class Audiobook(
    itemId: String,
    name: String,
    val author: String,
    val narrator: String,
    val linked: Boolean,
    duration: Int,
    chapters: List<DevChapter> = emptyList(),
    description: String? = null,
    fullyPlayed: Boolean? = null,
    playedSeconds: Int? = null,
) : Spoken(itemId, name, "audiobook", if (itemId == BOOK_WITHOUT_ART) null else Art("audiobooks/$itemId.png"), LIBRARY, duration, chapters, description, fullyPlayed, playedSeconds)

internal class Podcast(itemId: String, name: String, val publisher: String, val description: String, private val specs: List<EpisodeSpec>, provider: String = LIBRARY) :
    LibraryItem(itemId, name, "podcast", if (itemId == PODCAST_WITHOUT_ART) null else Art("podcasts/$itemId.png"), provider) {
    /* Oldest first. */
    val episodes: List<Episode> = specs.mapIndexed { i, spec -> Episode("$itemId-${i + 1}", this, i + 1, spec) }

    /* The service has it whether or not it is in the library. */
    fun atItsService() = Podcast(itemId, name, publisher, description, specs, FILES)
}

internal class EpisodeSpec(
    val name: String,
    val duration: Int,
    val fullyPlayed: Boolean? = null,
    val playedSeconds: Int? = null,
    val chapters: List<DevChapter> = emptyList(),
)

/* As on the real server, episodes are never in the library: they come from the service that has the podcast. */
internal class Episode(itemId: String, val podcast: Podcast, val position: Int, spec: EpisodeSpec) : Spoken(
    itemId, spec.name, "podcast_episode", podcast.art, FILES, spec.duration, spec.chapters, description = null, spec.fullyPlayed, spec.playedSeconds,
)

private fun chapters(length: Int, vararg names: String) = names.mapIndexed { i, name -> DevChapter(name, i * length + if (i == 0) 0.0 else 0.4) }

internal fun devAudiobooks() = listOf(
    Audiobook(
        "1", "The Lighthouse That Kept Its Own Hours", "Petra Saltmarsh", "Osric Thimblewood", linked = true, duration = 34_200,
        chapters = chapters(
            2_850, "The Lamp Room", "A Visitor by the Low Road", "Seventeen Steps", "What the Keeper Wrote Down", "Fog, Then More Fog", "The Second Bell",
            "An Entirely Unreasonable Quantity of Rope and What Was Finally Done with It", "Letters to the Mainland", "The Long Night", "Oil and Brass", "The Tide Table", "Morning",
        ),
        description = "<p>A keeper, a lamp and a clock that will not agree.</p><p>Told over <b>one</b> winter on the rocks off Wenmouth, this is the story of " +
            "Halla Dray, who came for a week &amp; stayed for thirty years. She keeps the light; the light keeps its own hours. When a stranger rows out in the " +
            "worst of the fog with a letter that is older than either of them, the two must decide what the tower is for, and for whom it was built.</p>" +
            "<p>With a note by the author on the real lighthouses of the coast, and a tide table that is only slightly wrong.</p>",
        fullyPlayed = false, playedSeconds = 7_384,
    ),
    Audiobook(
        "2", "Kettles: A Short History", "Bram Oddfellow", "Bram Oddfellow", linked = false, duration = 5_430,
        chapters = chapters(1_810, "Copper", "Steam", "Whistles"),
        description = "Everything there is to know about kettles, and a little more.",
    ),
    Audiobook(
        "3", "The Ferryman's Almanac", "Petra Saltmarsh", "Osric Thimblewood", linked = true, duration = 1_500,
        chapters = chapters(500, "Spring Tides", "Neap Tides", "No Tides at All"), fullyPlayed = false, playedSeconds = 40,
    ),
    Audiobook("4", "A Rough Guide to Quiet Places", "Ines Farrowby", "Tobias Glenn", linked = true, duration = 14_960, fullyPlayed = true, playedSeconds = 14_930),
)

internal fun devPodcasts() = listOf(
    Podcast(
        "1", "The Kettle Hour Podcast", "Kettle Hour Productions", "<p>Two friends put the kettle on and talk until it whistles.</p>",
        listOf(
            EpisodeSpec("Hello, Is This On?", 1_322, fullyPlayed = true, playedSeconds = 1_310),
            EpisodeSpec("The One About Teaspoons", 2_045, fullyPlayed = true, playedSeconds = 2_040),
            EpisodeSpec("Limescale, a Love Story", 2_710, fullyPlayed = false, playedSeconds = 754),
            EpisodeSpec("A Guest Who Prefers Coffee", 3_002),
            EpisodeSpec(
                "Live from the Wenmouth Harbour Festival with Rather More Guests Than We Had Chairs", 5_640, fullyPlayed = false, playedSeconds = 3_905,
                chapters = chapters(1_410, "Finding the Chairs", "The Harbour Master", "Questions from the Pier", "Packing Up"),
            ),
            EpisodeSpec("Whistle Notes", 1_890),
        ),
    ),
    Podcast(
        "2", "Small Machines, Explained", "Velmora Public Workshop", "One small machine each week.",
        listOf(EpisodeSpec("The Zip", 905), EpisodeSpec("The Doorbell", 1_140)),
    ),
    Podcast("3", "Nobody Has Recorded This Yet", "Velmora Public Workshop", "Coming soon.", emptyList()),
)
