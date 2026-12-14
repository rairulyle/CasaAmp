package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SignedIn(val client: MaClient, val session: MaSession)

suspend fun TestScope.signedIn(server: FakeMaServer): SignedIn {
    server.on("auth/login") {
        Reply.Ok(buildJsonObject { put("success", true); put("access_token", "tok-1") })
    }
    server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true) }) }
    val client = MaClient(server, backgroundScope)
    val session = MaSession(client, SettingsSessionStore(MapSettings()), "CasaAmp test", backgroundScope)
    session.start()
    session.signIn("https://music.example.com", "dev", "pw")
    return SignedIn(client, session)
}
