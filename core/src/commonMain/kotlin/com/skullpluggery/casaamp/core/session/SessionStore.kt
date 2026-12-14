package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.Settings

data class StoredSession(val baseUrl: String, val username: String, val token: String?)

interface SessionStore {
    fun load(): StoredSession?
    fun save(session: StoredSession)
    fun clear()
}

private const val BASE_URL = "base_url"
private const val USERNAME = "username"
private const val TOKEN = "token"

class SettingsSessionStore(private val settings: Settings) : SessionStore {
    override fun load(): StoredSession? {
        val baseUrl = settings.getStringOrNull(BASE_URL) ?: return null
        val username = settings.getStringOrNull(USERNAME) ?: return null
        return StoredSession(baseUrl, username, settings.getStringOrNull(TOKEN))
    }

    override fun save(session: StoredSession) {
        settings.putString(BASE_URL, session.baseUrl)
        settings.putString(USERNAME, session.username)
        session.token?.let { settings.putString(TOKEN, it) } ?: settings.remove(TOKEN)
    }

    override fun clear() = listOf(BASE_URL, USERNAME, TOKEN).forEach(settings::remove)
}
