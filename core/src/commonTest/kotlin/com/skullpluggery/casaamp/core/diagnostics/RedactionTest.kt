package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals

class RedactionTest {
    private fun assertRedacted(vararg expected: Pair<String, String>) =
        assertEquals(expected.map { it.second }, expected.map { redacted(it.first) })

    @Test fun addressesBecomeServer() = assertRedacted(
        "opening https://music.example.com" to "opening <server>",
        "opening ws://192.0.2.7:8095/sendspin, try 2" to "opening <server> try 2",
        "opening HTTP://listener:word@music.example.com/a?b=c" to "opening <server>",
        "no answer from music.example.com:8095" to "no answer from <server>",
        "no answer from Music.Example.Com." to "no answer from <server>.",
        "no answer from music.local" to "no answer from <server>",
        "failed to connect to musicbox/192.0.2.7 (port 8095)" to "failed to connect to <server> (port <removed>)",
        "failed to connect to 192.0.2.7:8095" to "failed to connect to <server>",
        "failed to connect to [2001:db8::7]:8095" to "failed to connect to <server>",
        "failed to connect to fe80::1%wlan0" to "failed to connect to <server>",
        "no answer from musicbox:8095" to "no answer from <server>",
        "no answer from localhost" to "no answer from <server>",
        "Unable to resolve host \"musicbox\"" to "Unable to resolve host <server>",
    )

    @Test fun aPersonAtAHostBecomesServer() = assertRedacted(
        "signed in as listener@musicbox" to "signed in as <server>",
        "signed in as zoë.l@music.example.com:8095" to "signed in as <server>",
    )

    @Test fun tokensAndNamesNeverGetIn() = assertRedacted(
        "token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJsaXN0ZW5lciJ9.c2lnbmF0dXJlX29ubHk done" to "token <removed> done",
        "sent 0123456789abcdef0123456789abcdef" to "sent <removed>",
        "Authorization: Bearer short" to "<removed>",
        "sent bearer short" to "sent <removed>",
        "access_token=short, next" to "<removed> next",
        "{\"password\": \"two words\", \"ok\": true}" to "{\"<removed>, \"ok\": true}",
        "username=listener" to "<removed>",
    )

    @Test fun whatTheAppLogsStaysReadable() = listOf(
        "status Unavailable(cannotConnect), wire SPEC_1_0_RC2",
        "output 48000 Hz, 16 bit, fromDevice=true",
        "own player listed after 2 refreshes",
        "stop failed: SocketTimeoutException",
        "service start command 1, wanted=true",
        "event PlaybackStopped(Starved)",
        "server 2.10.16 schema 65",
        "pausing this device: unprotected (try 1)",
    ).let { lines -> assertEquals(lines, lines.map(::redacted)) }

    @Test fun aPortAloneGoesToo() = assertRedacted("listening on port 8095, try 2" to "listening on port <removed>, try 2", "port=443" to "port <removed>")

    @Test fun knownNamesBecomeWhatStandsForThem() {
        val redactor = Redactor(mapOf("Den" to "speaker#1", "Den (left)" to "speaker#2", "Zoë's Room" to "speaker#3", "musicbox" to "<server>", "7" to "no", "" to "no"))
        assertEquals(
            listOf("speaker#2 follows speaker#1", "SPEAKER#3 off, speaker#3 on".lowercase(), "Denmark after 7 ms", "no answer from <server>"),
            listOf("Den (left) follows den", "zoë's room off, Zoë's Room on", "Denmark after 7 ms", "no answer from musicbox").map(redactor::clean),
        )
    }

    @Test fun onlyPlainWordsPassAsCodes() =
        assertEquals(listOf("filesystem_smb", "other", "other", "other"), listOf("filesystem_smb", "music.example.com", "Zoë's Tidal", "").map(::codeOf))
}
