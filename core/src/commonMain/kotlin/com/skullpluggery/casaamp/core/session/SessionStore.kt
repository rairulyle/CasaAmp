package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.Serializable

/** How an account was signed in to here. */
enum class SignInMethod(internal val stored: String) {
    PASSWORD("password"),
    HOME_ASSISTANT("home_assistant"),
    OTHER_BROWSER("browser"),
    ANOTHER_DEVICE("another_device"),
    APPROVAL("approval"),

    /** Made by the user in Music Assistant, perhaps not for CasaAmp alone: the app forgets it, but never ends it at the server. */
    ACCESS_TOKEN("access_token"),
}

/** How and when an account was signed in to, by the clock of this device. */
@Serializable
data class SignInMark(private val by: String, val at: Long) {
    constructor(method: SignInMethod, at: Long) : this(method.stored, at)

    /* Null for a way that only a newer version knows. */
    val method: SignInMethod? get() = SignInMethod.entries.firstOrNull { it.stored == by }
}

/* `serverId` is the server the token belongs to: the session sends the token only to a server reporting this id.
   The audio connection does not check it: it goes to the address of the checked session, and after a drop it sends
   the token there again without asking which server answers. `clientCertificate` is only a name in the device's
   certificate store: the certificate and its key never leave it. */
@Serializable
data class StoredSession(
    val baseUrl: String,
    val username: String,
    val token: String?,
    val serverId: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val clientCertificate: String? = null,
    val signedIn: SignInMark? = null,
) {
    val id: String get() = "${serverId?.ifBlank { null } ?: baseUrl}/$username"

    // It holds the token: keep it out of any log or crash report.
    override fun toString(): String = "StoredSession(redacted)"
}

/* One user on one server. A session stored before server ids were kept is known by its address instead. */
internal fun StoredSession.isSameAccount(other: StoredSession) = id == other.id ||
    (username == other.username && baseUrl == other.baseUrl && (serverId.isNullOrBlank() || other.serverId.isNullOrBlank()))

/* `activeId` is the account used last. `removed` fills in the sign-in screen once no account is active. */
@Serializable
data class StoredAccounts(
    val accounts: List<StoredSession> = emptyList(),
    val activeId: String? = null,
    val removed: Prefill? = null,
) {
    val active: StoredSession? get() = find(activeId)
    val prefill: Prefill? get() = active?.prefill ?: removed

    fun find(id: String?): StoredSession? = accounts.firstOrNull { it.id == id }

    internal fun sameAs(session: StoredSession): StoredSession? = accounts.firstOrNull { it.isSameAccount(session) }

    fun activating(session: StoredSession): StoredAccounts {
        val replaced = sameAs(session)
        return StoredAccounts(
            accounts = if (replaced == null) accounts + session else accounts.map { if (it === replaced) session else it },
            activeId = session.id,
        )
    }

    fun updating(old: StoredSession, new: StoredSession): StoredAccounts = copy(
        accounts = accounts.map { if (it.id == old.id) new else it },
        activeId = if (activeId == old.id) new.id else activeId,
    )

    fun without(session: StoredSession): StoredAccounts = StoredAccounts(
        accounts = accounts.filterNot { it.id == session.id },
        activeId = activeId.takeUnless { it == session.id },
        removed = session.prefill,
    )
}

interface SessionStore {
    fun load(): StoredAccounts
    fun save(accounts: StoredAccounts)
}

private const val ACCOUNTS = "accounts"

private const val BASE_URL = "base_url"
private const val USERNAME = "username"
private const val TOKEN = "token"
private const val SERVER_ID = "server_id"

class SettingsSessionStore(private val settings: Settings) : SessionStore {
    override fun load(): StoredAccounts {
        val stored = settings.getStringOrNull(ACCOUNTS) ?: return migrated()
        removeSingleSession()
        return runCatching { maJson.decodeFromString(StoredAccounts.serializer(), stored) }.getOrDefault(StoredAccounts())
    }

    override fun save(accounts: StoredAccounts) =
        settings.putString(ACCOUNTS, maJson.encodeToString(StoredAccounts.serializer(), accounts))

    /* Versions before the account switcher kept a single session, one key per field. */
    private fun migrated(): StoredAccounts {
        val baseUrl = settings.getStringOrNull(BASE_URL) ?: return StoredAccounts()
        val username = settings.getStringOrNull(USERNAME) ?: return StoredAccounts()
        val session = StoredSession(baseUrl, username, settings.getStringOrNull(TOKEN), settings.getStringOrNull(SERVER_ID))
        return StoredAccounts(listOf(session), session.id).also { accounts ->
            save(accounts)
            removeSingleSession()
        }
    }

    /* Also on later loads: a migration cut off between two writes to disk would leave the old token there for good. */
    private fun removeSingleSession() =
        listOf(BASE_URL, USERNAME, TOKEN, SERVER_ID).filter(settings::hasKey).forEach(settings::remove)
}
