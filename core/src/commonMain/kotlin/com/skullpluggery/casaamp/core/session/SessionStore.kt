package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.Settings

/* `serverId` is the server the token belongs to: the token is only ever sent to a server reporting this id. */
data class StoredSession(val baseUrl: String, val username: String, val token: String?, val serverId: String? = null)

interface SessionStore {
    fun load(): StoredSession?
    fun save(session: StoredSession)
}

private const val BASE_URL = "base_url"
private const val USERNAME = "username"
private const val TOKEN = "token"
private const val SERVER_ID = "server_id"

class SettingsSessionStore(private val settings: Settings) : SessionStore {
    override fun load(): StoredSession? {
        val baseUrl = settings.getStringOrNull(BASE_URL) ?: return null
        val username = settings.getStringOrNull(USERNAME) ?: return null
        return StoredSession(baseUrl, username, settings.getStringOrNull(TOKEN), settings.getStringOrNull(SERVER_ID))
    }

    override fun save(session: StoredSession) {
        settings.putString(BASE_URL, session.baseUrl)
        settings.putString(USERNAME, session.username)
        session.token?.let { settings.putString(TOKEN, it) } ?: settings.remove(TOKEN)
        session.serverId?.let { settings.putString(SERVER_ID, it) } ?: settings.remove(SERVER_ID)
    }
}
