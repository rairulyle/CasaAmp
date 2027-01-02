package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.PathPlace
import com.skullpluggery.casaamp.core.audio.PlayingPath
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.codec
import com.skullpluggery.casaamp.core.audio.followsOutput
import com.skullpluggery.casaamp.core.audio.isLossy
import com.skullpluggery.casaamp.core.audio.kbps
import com.skullpluggery.casaamp.core.audio.outputFor
import com.skullpluggery.casaamp.core.audio.place
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.network.AddressPlace
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.network.placeOf
import com.skullpluggery.casaamp.core.playback.groupLeaderOf
import com.skullpluggery.casaamp.core.playback.sourceOf
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.session.isServerSupported
import com.skullpluggery.casaamp.core.update.AppBuild
import kotlin.time.Duration
import kotlinx.serialization.Serializable

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR
private const val TENTH = 100L
private const val MOST_SPEAKERS = 40

/** `installedBy` is a kind of installer, `features` what this build was made with. */
data class BuildFacts(val build: AppBuild, val installedBy: String, val features: List<String>)

/** What the device tells of itself, in words of the app's own: `more` holds what only one platform knows. */
data class DeviceFacts(val model: String, val system: String, val form: String, val localNetwork: LocalNetworkAccess, val vpnActive: Boolean, val more: List<ReportRow> = emptyList())

/** `sound` is how the last sound got to the output, in what the platform can tell of it. */
data class OwnSpeakerFacts(val used: Boolean, val status: String, val asksFor: String?, val lastStop: String?, val lastStopAt: Long?, val name: String, val streamFormat: StreamFormat, val matchOutput: Boolean, val highSampleRates: Boolean, val output: OutputFormat?, val stage: LocalStage?, val sound: List<ReportRow> = emptyList())

/** The crash that ended the app before, kept on the device until it is reported. */
@Serializable
data class CrashRecord(val at: Long, val build: String, val stack: List<String>, val log: List<String>)

data class ReportRow(val label: String, val value: String)

data class ReportSection(val heading: String, val rows: List<ReportRow> = emptyList(), val lines: List<String> = emptyList())

/**
 * The state of the app at one moment, as it is: with its names, its addresses and its titles. They end here: `sections` turns
 * it into what may leave the device, and is the only way out. `place` is where the server's name leads, if it was looked up.
 */
class DiagnosticsReport(
    private val takenAt: Long,
    private val build: BuildFacts,
    private val device: DeviceFacts,
    private val session: SessionState,
    private val accounts: List<Account>,
    private val place: AddressPlace?,
    private val connection: ConnectionHistory,
    private val roundTrip: RoundTrip?,
    private val offer: SignInOffer?,
    private val selected: Player?,
    private val ownPlayerId: String?,
    private val players: List<Player>,
    private val queues: Map<String, PlayerQueue>,
    private val playing: PlayingPath?,
    private val lastStart: MusicStart?,
    private val lastCheck: AddressCheck?,
    private val lastSignIn: SignInAttempt?,
    private val own: OwnSpeakerFacts,
    private val providers: ProviderNames,
    private val aliases: Aliases,
    private val crash: CrashRecord?,
    private val log: List<LogLine>,
    private val screen: ScreenFacts? = null,
) {
    private val addressInUse = addressOf(session, lastCheck, lastSignIn)

    private val server = when (session) {
        is SessionState.Ready -> session.server
        is SessionState.Connecting -> session.server
        is SessionState.SignedOut -> lastCheck?.takeIf { it.baseUrl == addressInUse }?.info
    }

    /** What the form on GitHub asks for. */
    val facts: ProblemFacts get() = ProblemFacts(build.build.identity, "${device.model}, ${device.system}, ${device.form}", server?.serverVersion?.let(::redacted).orEmpty())

    fun sections(includeTitles: Boolean): List<ReportSection> {
        val redactor = Redactor(namesToHide(includeTitles))
        return listOfNotNull(
            buildSection(),
            deviceSection(),
            screen?.let(::screenSection),
            serverSection(),
            signInSection(),
            playingSection(),
            ownSection(),
            speakersSection(),
            ReportSection("Music providers", lines = providers.musicKinds.map { (kind, count) -> "${codeOf(kind)} x$count" }.sorted().ifEmpty { listOf("none known") }),
            titlesSection().takeIf { includeTitles },
            crash?.let { crashSection(it, redactor) },
            ReportSection("Recent log", lines = log.map { "${before(it.timeMillis, takenAt)} ${it.tag}: ${redactor.clean(it.message)}" }).takeIf { log.isNotEmpty() },
        )
    }

    /* By name, what stands for it. A speaker of the group or a track of the queue is named here though the log never does. */
    private fun namesToHide(includeTitles: Boolean): Map<String, String> {
        val titles = if (includeTitles) emptyMap() else queues.values.mapNotNull { it.currentItem?.title }.associateWith(aliases::item) + aliases.titles.entries.associate { (alias, title) -> title to alias }
        val people = accounts.flatMap { listOfNotNull(it.username, it.displayName) } + signedInAs()
        val addresses = (accounts.map { it.baseUrl } + listOfNotNull(session.baseUrl, lastCheck?.baseUrl, lastSignIn?.baseUrl)).mapNotNull(ServerAddress::parse).flatMap { listOf(it.authority, it.host) }
        return titles +
            people.associateWith { "<account>" } +
            listOfNotNull(server?.name, lastCheck?.info?.name).associateWith { "<server>" } +
            addresses.associateWith { "<server>" } +
            queues.values.associate { it.displayName to aliases.speaker(it.queueId) } +
            players.associate { it.name to aliases.speaker(it.playerId) } +
            (own.name to "this device")
    }

    private fun signedInAs(): List<String> = when (session) {
        is SessionState.Ready -> listOf(session.username)
        is SessionState.Connecting -> listOf(session.username)
        is SessionState.SignedOut -> listOfNotNull(session.prefill?.username)
    }

    private fun buildSection() = ReportSection(
        "Build",
        listOf(
            ReportRow("CasaAmp", build.build.identity),
            ReportRow("Build number", build.build.number.toString()),
            ReportRow("Installed by", build.installedBy),
            ReportRow("Made with", build.features.ifEmpty { listOf("nothing extra") }.joinToString(", ")),
        ),
    )

    private fun deviceSection() = ReportSection(
        "Device",
        listOf(
            ReportRow("Model", device.model),
            ReportRow("System", device.system),
            ReportRow("Shown as", device.form),
            ReportRow(
                "Local network access",
                when (device.localNetwork) {
                    LocalNetworkAccess.GRANTED -> "granted"
                    LocalNetworkAccess.MISSING -> "not granted"
                    LocalNetworkAccess.NOT_NEEDED -> "not needed on this version"
                },
            ),
        ) + device.more,
    )

    private fun serverSection(): ReportSection {
        val address = addressInUse?.let(ServerAddress::parse)
        return ReportSection(
            "Server",
            listOfNotNull(
                ReportRow("Music Assistant", server?.run { "${redacted(serverVersion)}, schema $schemaVersion" } ?: "unknown"),
                ReportRow("Address", address?.let(::kindOf) ?: "none"),
                ReportRow("Encrypted", encryptionOf(address)),
                address?.let { ReportRow("Through the VPN", vpnText(it)) },
                lastCheck?.takeIf { session is SessionState.SignedOut }?.let { ReportRow("Address check", checkText(it)) },
                ReportRow("Client certificate", yesOrNo(accounts.any { it.active && it.clientCertificate != null })),
                ReportRow("Connection", connectionText()),
                ReportRow("Connections", "${connection.connections} since the app started, ${connection.drops} dropped"),
                ReportRow("Last failure", connection.lastFailure?.let { "${textOf(it)}, ${ago(connection.lastFailureAt)}" } ?: "none"),
                ReportRow("Round trip", roundTrip?.run { "$latestMs ms (min $minMs, median $medianMs, max $maxMs)" } ?: "not measured"),
            ),
        )
    }

    private fun kindOf(address: ServerAddress): String {
        val scheme = if (address.isSecure) "https" else "http"
        val literal = placeOf(address.host)
        val kind = when {
            literal != null -> "an IP address, ${textOf(literal)}"
            else -> "a name" + (place?.let { " that leads to ${textOf(it)}" } ?: " that was not looked up or not found")
        }
        return "$scheme, $kind"
    }

    private fun textOf(place: AddressPlace) = when (place) {
        AddressPlace.THIS_DEVICE -> "this device"
        AddressPlace.LOCAL_NETWORK -> "the local network"
        AddressPlace.OVERLAY -> "a VPN's own network"
        AddressPlace.INTERNET -> "the internet"
    }

    private fun placeNow(address: ServerAddress) = placeOf(address.host) ?: place

    /* Known from the address alone: a VPN can also lead to an ordinary one. */
    private fun vpnText(address: ServerAddress): String = when {
        placeNow(address) != AddressPlace.OVERLAY -> if (device.vpnActive) "not known from the address, a VPN is active" else "no VPN is active"
        device.vpnActive -> "yes"
        else -> "its address is in a VPN's own network, but no VPN is active"
    }

    private fun checkText(check: AddressCheck): String =
        "${check.failure?.let { "failed, ${textOf(it)}" } ?: if (check.info?.let(::isServerSupported) == true) "a server answered" else "a server answered that is too old"}, ${ago(check.atMillis)}"

    private fun encryptionOf(address: ServerAddress?): String = when {
        address == null -> "no address"
        address.isSecure -> "yes"
        placeNow(address) == AddressPlace.OVERLAY -> "no: the address in use is http, though the VPN encrypts what goes through it"
        else -> "no: the address in use is http"
    }

    private fun connectionText(): String = when (session) {
        is SessionState.Ready -> "signed in, connected ${ago(connection.connectedAt)}"
        is SessionState.Connecting -> listOfNotNull(
            "not connected",
            "a client certificate is wanted".takeIf { session.certificateWanted },
            "the local network is not allowed".takeIf { session.localNetworkWanted },
            "the server's certificate is not trusted".takeIf { session.certificateUntrusted },
        ).joinToString(", ")
        is SessionState.SignedOut -> "signed out"
    }

    private fun signInSection(): ReportSection {
        val signedOut = session is SessionState.SignedOut
        val mark = accounts.firstOrNull { it.active }?.signInMark
        return ReportSection(
            "Sign-in",
            listOfNotNull(
                ReportRow("Signed in by", mark?.let { it.method?.let(::textOf) ?: "another way" } ?: "not known, from an older version").takeUnless { signedOut },
                ReportRow("Token age", mark?.let { days((takenAt - it.at) / DAY) } ?: "not known").takeUnless { signedOut },
                lastSignIn?.let { ReportRow("Last try", "by ${it.method?.let(::textOf) ?: "an account kept here"}, ${ago(it.atMillis)}: ${it.words}") }
                    ?: ReportRow("Last try", "none since the app started").takeIf { signedOut },
                ReportRow("Server offers", offer?.let(::textOf) ?: "not known"),
                ReportRow("Accounts here", accounts.size.toString()),
            ),
        )
    }

    private fun textOf(method: SignInMethod) = when (method) {
        SignInMethod.PASSWORD -> "password"
        SignInMethod.HOME_ASSISTANT -> "Home Assistant"
        SignInMethod.OTHER_BROWSER -> "another page in the browser"
        SignInMethod.ANOTHER_DEVICE -> "the QR code's page on another device"
        SignInMethod.APPROVAL -> "approval on another device"
        SignInMethod.ACCESS_TOKEN -> "an access token"
    }

    /* The name of a way that is not Home Assistant can be a person's own. */
    private fun textOf(offer: SignInOffer): String = listOfNotNull(
        "password".takeIf { offer.password },
        "Home Assistant".takeIf { offer.inBrowser.any { it.isHomeAssistant } },
        "Home Assistant, which CasaAmp does not offer yet".takeIf { offer.homeAssistantLeftOut },
        offer.inBrowser.count { !it.isHomeAssistant }.takeIf { it > 0 }?.let { "$it other in the browser" },
        "approval on another device".takeIf { offer.approval },
    ).joinToString(", ").ifEmpty { "nothing" }

    private fun playingSection(): ReportSection {
        val player = selected ?: return ReportSection("Playing", listOf(ReportRow("Speaker", "none selected")) + startRows())
        val source = sourceOf(player, players, queues)
        val queue = source.activeQueue
        return ReportSection(
            "Playing",
            listOf(
                ReportRow("Speaker", "${aliases.speaker(player.playerId)}, ${kindOf(player)}"),
                ReportRow("State", listOfNotNull(source.state.name.lowercase(), "starting, nothing heard yet".takeIf { source.isStarting }, "unavailable".takeIf { !player.available }).joinToString(", ")),
                ReportRow("Group", groupText(player)),
                ReportRow("Can do", player.supportedFeatures.map(::codeOf).sorted().joinToString(", ").ifEmpty { "nothing listed" }),
                ReportRow("Queue", queue?.let(::queueText) ?: "none"),
                ReportRow("Now", source.transportQueue?.currentItem?.let { "${aliases.item(it.title)}, ${it.mediaItem?.mediaType?.name?.lowercase() ?: "no media item"}" } ?: "nothing"),
            ) + startRows() + pathRows(),
        )
    }

    private fun queueText(queue: PlayerQueue): String = listOfNotNull(
        "${queue.itemCount} items",
        queue.currentIndex?.let { "at ${it + 1}" },
        queue.state.name.lowercase(),
        "shuffle".takeIf { queue.shuffleEnabled },
        "repeat ${queue.repeatMode.name.lowercase()}",
        "endless mix".takeIf { queue.isDynamic },
        queue.crossfadeEnabled?.let { "crossfade ${if (it) "on" else "off"}" },
        queue.autoplayEnabled?.let { "autoplay ${if (it) "on" else "off"}" },
    ).joinToString(", ")

    private fun startRows(): List<ReportRow> {
        val start = lastStart ?: return listOf(ReportRow("Last start", "none asked for here"))
        val outcome = start.outcome?.let { "${textOf(it)} after ${start.answeredAfter?.inWholeMilliseconds} ms" } ?: "not answered yet"
        val named = start.namedAfter?.let { "another item named after ${it.inWholeMilliseconds} ms${since(start.answeredAfter, it)}" }
        val heard = start.heardAfter?.let { "heard after ${it.inWholeMilliseconds} ms${since(start.namedAfter ?: start.answeredAfter, it)}${if (start.positionTold) "" else ", as far as is known: no position was told"}" } ?: "not heard"
        return listOf(
            ReportRow("Last start", listOfNotNull(start.command, start.thing, ago(start.atMillis)).joinToString(", ")),
            ReportRow("How it went", listOfNotNull(outcome, named, heard).joinToString(", ")),
        ) + listOfNotNull(
            listOfNotNull(start.items?.let { "$it items" }, start.source?.let { "from $it" }).joinToString(", ").ifEmpty { null }?.let { ReportRow("Queue it made", it) },
        )
    }

    private fun since(before: Duration?, now: Duration): String =
        before?.takeIf { it < now }?.let { " (${(now - it).inWholeMilliseconds} ms later)" }.orEmpty()

    private fun pathRows(): List<ReportRow> {
        if (playing == null) return listOf(ReportRow("Stream", "no details from the server"))
        val stream = playing.stream
        val processing = stream.details.audioProcessing
        val delivered = outputFor(processing, stream.speakerId, stream.leaderId, playing.local)
        val queue = processing?.queueProcessing
        return listOf(
            ReportRow("Source", "${codeOf(providers.kindOf(stream.details.provider))}, ${textOf(stream.details.audioFormat)}"),
            ReportRow("Sent as", "${textOf(delivered?.outputFormat)}, rated ${delivered?.fidelity?.quality?.name ?: "UNKNOWN"}, bit-perfect ${delivered?.fidelity?.bitPerfect ?: "not said"}"),
            ReportRow("Badge", badgeText(playing)),
            ReportRow("Changes on the way", playing.path.reasons.joinToString(", ", transform = ::textOf).ifEmpty { if (playing.path.judged) "none" else "cannot be judged" }),
            ReportRow("Normalization", queue?.normalization?.let(::textOf) ?: "not said"),
            ReportRow("Crossfade", queue?.crossfadeMode?.name?.lowercase() ?: "not said"),
        )
    }

    /* Why the badge is what it is: the shared decision itself is `qualityLineOf`. */
    private fun badgeText(playing: PlayingPath): String {
        val tier = playing.path.line?.tier
        val lossy = playing.path.reasons.filter { it.place.isLossy || it == NotBitPerfectReason.Bluetooth }
        val rated = playing.path.sourceQuality
        return when {
            tier == null && lossy.isNotEmpty() -> "none, because of ${lossy.joinToString(", ", transform = ::textOf)}"
            tier == null -> "none, the source is rated $rated"
            tier.name == rated.name -> "$tier, as the source is rated"
            else -> "$tier, though the source is rated $rated: ${playing.path.reasons.filter { it.place != PathPlace.SOURCE }.joinToString(", ", transform = ::textOf).ifEmpty { "what is sent is rated so" }}"
        }
    }

    private fun textOf(reason: NotBitPerfectReason): String = when (reason) {
        is NotBitPerfectReason.LossySource -> "lossy source"
        is NotBitPerfectReason.LossyDelivery -> "lossy delivery"
        is NotBitPerfectReason.Resampled -> "resampled ${reason.from} to ${reason.to}"
        is NotBitPerfectReason.ReducedDepth -> "depth ${reason.from} to ${reason.to}"
        is NotBitPerfectReason.ChannelsChanged -> "channels ${reason.from} to ${reason.to}"
        is NotBitPerfectReason.ChannelRouting -> "one channel only"
        is NotBitPerfectReason.PlaybackSpeed -> "speed ${reason.speed}"
        is NotBitPerfectReason.OutputResampled -> "output resamples ${reason.from} to ${reason.to}"
        is NotBitPerfectReason.OutputReducedDepth -> "output depth ${reason.from} to ${reason.to}"
        is NotBitPerfectReason.InAppVolume -> "volume ${reason.level}"
        NotBitPerfectReason.Dsp -> "DSP"
        NotBitPerfectReason.Overlay -> "ambient sound"
        NotBitPerfectReason.Bluetooth -> "Bluetooth"
        NotBitPerfectReason.Normalisation -> "normalization"
        NotBitPerfectReason.Crossfade -> "crossfade"
        NotBitPerfectReason.VoiceOver -> "voice-over"
        NotBitPerfectReason.Muted -> "muted"
        NotBitPerfectReason.ServerUnconfirmed -> "not confirmed by the server"
        NotBitPerfectReason.OutputNotDetected -> "output not detected"
        NotBitPerfectReason.TimingAdjusted -> "timing adjusted"
    }

    private fun textOf(normalization: Normalization): String =
        listOfNotNull(normalization.mode.name.lowercase(), normalization.appliedGainDb?.let { "gain $it dB" }).joinToString(", ")

    private fun textOf(format: AudioFormat?): String = format?.run {
        listOfNotNull(codeOf(codec), "$sampleRate Hz", "$bitDepth bit", "$channels ch", kbps.takeIf { it > 0 }?.let { "$it kbps" }).joinToString(" ")
    } ?: "format not known"

    private fun ownSection() = ReportSection(
        "This device as a speaker",
        listOf(
            ReportRow("Used", yesOrNo(own.used)),
            ReportRow("State", own.status),
            ReportRow("Listed by the server", ownPlayerId?.let { id -> yesOrNo(players.any { it.playerId == id }) } ?: "it has no player yet"),
            ReportRow("Asks for", own.asksFor ?: "nothing yet"),
            ReportRow("Decodes", own.stage?.decoded?.run { "${codeOf(codec)} $sampleRate Hz $bitDepth bit" } ?: "nothing now"),
            ReportRow("Output", own.output?.run { "${device?.route?.name ?: "route not known"}, $sampleRate Hz, ${bitDepth?.let { "$it bit" } ?: "depth not reported"}" } ?: "not detected"),
            ReportRow("Stream format", own.streamFormat.name.lowercase()),
            ReportRow("Match output", if (own.streamFormat.followsOutput) yesOrNo(own.matchOutput) else "not used"),
            ReportRow("Above 48 kHz over USB", if (own.highSampleRates) "allowed" else "not allowed"),
            ReportRow("Volume in the app", own.stage?.run { "$volumeLevel${if (muted) ", muted" else ""}" } ?: "not known"),
            ReportRow("Volume of the device", own.stage?.system?.run { "$level${if (muted) ", muted" else ""}" } ?: "not known"),
            ReportRow("Last stop", own.lastStop?.let { "$it, ${ago(own.lastStopAt)}" } ?: "none since the app started"),
        ) + own.sound,
    )

    private fun speakersSection() = ReportSection(
        "Speakers",
        lines = listOf("${players.size} known to the server, ${players.count { it.available }} available, ${players.count { it.hideInUi }} hidden") + players.take(MOST_SPEAKERS).map { player ->
            listOfNotNull(
                "${aliases.speaker(player.playerId)}: ${kindOf(player)}",
                player.playbackState.name.lowercase(),
                "selected".takeIf { player.playerId == selected?.playerId },
                "unavailable".takeIf { !player.available },
                "disabled".takeIf { !player.enabled },
                "hidden".takeIf { player.hideInUi },
                "private".takeIf { player.private },
                "off".takeIf { player.powered == false },
                player.activeProtocol?.domain?.ifEmpty { null }?.let { "played to by ${codeOf(it)}" },
                groupText(player).takeUnless { it == ALONE },
            ).joinToString(", ")
        },
    )

    private fun kindOf(player: Player): String = listOfNotNull(
        "this device".takeIf { player.playerId == ownPlayerId },
        codeOf(providers.kindOf(player.provider)),
        player.type.ifEmpty { null }?.let(::codeOf),
    ).joinToString(" ")

    private fun groupText(player: Player): String {
        val leader = groupLeaderOf(player, players)
        val members = player.groupMembers.filter { it != player.playerId }
        return when {
            leader.playerId != player.playerId -> "plays along with ${aliases.speaker(leader.playerId)}"
            members.isNotEmpty() -> "leads ${members.joinToString(", ", transform = aliases::speaker)}"
            else -> ALONE
        }
    }

    private fun titlesSection() = ReportSection("Titles", lines = aliases.titles.map { (alias, title) -> "$alias: $title" })

    private fun crashSection(crash: CrashRecord, redactor: Redactor) = ReportSection(
        "Last crash",
        listOf(ReportRow("When", ago(crash.at)), ReportRow("In", crash.build)),
        crash.stack + "The log before it:" + crash.log.map(redactor::clean),
    )

    private fun ago(at: Long?): String {
        val passed = takenAt - (at ?: return "at an unknown time")
        return when {
            passed < MINUTE -> "${(passed / SECOND).coerceAtLeast(0)} s ago"
            passed < HOUR -> "${passed / MINUTE} min ago"
            passed < DAY -> "${passed / HOUR} h ${passed % HOUR / MINUTE} min ago"
            else -> "${days(passed / DAY)} ago"
        }
    }

    private fun days(count: Long) = if (count == 1L) "1 day" else "${count.coerceAtLeast(0)} days"

    private fun yesOrNo(yes: Boolean) = if (yes) "yes" else "no"

    /* Its parts are what this class keeps to itself. */
    override fun toString() = "DiagnosticsReport(…)"
}

private const val ALONE = "alone"

/** Without a session it is the address last tried, or typed since. It never leaves the app. */
fun addressOf(session: SessionState, check: AddressCheck?, attempt: SignInAttempt?): String? =
    session.baseUrl.ifEmpty { null } ?: listOfNotNull(check?.run { atMillis to baseUrl }, attempt?.run { atMillis to baseUrl }).filter { it.second != null }.maxByOrNull { it.first }?.second

/** How long before `now` something was logged, as `-1:02:03.4` or `-2:03.4`. */
internal fun before(timeMillis: Long, now: Long): String {
    val passed = (now - timeMillis).coerceAtLeast(0)
    val seconds = "${(passed % MINUTE / SECOND).toString().padStart(2, '0')}.${passed % SECOND / TENTH}"
    val minutes = passed % HOUR / MINUTE
    return if (passed < HOUR) "-$minutes:$seconds" else "-${passed / HOUR}:${minutes.toString().padStart(2, '0')}:$seconds"
}

/** The report as text, laid out as Markdown reads it and plain eyes too. */
fun textOf(sections: List<ReportSection>): String = sections.joinToString("\n\n") { section ->
    (listOf("## ${section.heading}") + section.rows.map { "${it.label}: ${it.value}" } + section.lines).joinToString("\n")
}
