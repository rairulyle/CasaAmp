package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

private const val URL = "https://music.example.com"

class SettingsSessionStoreTest {
    private val settings = MapSettings()
    private val store = SettingsSessionStore(settings)

    private fun legacy(token: String?, serverId: String? = "srv") {
        settings.putString("base_url", URL)
        settings.putString("username", "dev")
        token?.let { settings.putString("token", it) }
        serverId?.let { settings.putString("server_id", it) }
    }

    @Test fun nothingStoredIsNoAccounts() = assertEquals(StoredAccounts(), store.load())

    @Test fun aLegacySingleSessionLoadsAsOneActiveAccountWithItsToken() {
        legacy(token = "tok-1")
        val migrated = store.load()
        val session = StoredSession(URL, "dev", "tok-1", "srv")
        assertEquals(listOf(session), migrated.accounts)
        assertEquals(session, migrated.active)
        assertEquals(setOf("accounts"), settings.keys)
        assertEquals(migrated, SettingsSessionStore(settings).load())
    }

    @Test fun aLegacySignedOutSessionLoadsAsASignedOutAccount() {
        legacy(token = null, serverId = null)
        assertEquals(StoredSession(URL, "dev", null), store.load().active)
    }

    @Test fun oldKeysLeftByAnInterruptedMigrationAreRemoved() {
        val stored = StoredAccounts(listOf(StoredSession(URL, "guest", "tok-2", "srv")), "srv/guest")
        store.save(stored)
        legacy(token = "tok-1")
        assertEquals(stored, store.load())
        assertEquals(setOf("accounts"), settings.keys)
    }

    @Test fun accountsAreReadBackAsStored() {
        val dev = StoredSession(URL, "dev", "tok-1", "srv", "Dev Listener", "https://music.example.com/dev.png")
        val guest = StoredSession(URL, "guest", null, "srv")
        val stored = StoredAccounts(listOf(dev, guest), activeId = guest.id)
        store.save(stored)
        assertEquals(stored, SettingsSessionStore(settings).load())
        assertEquals(guest, store.load().active)
    }

    @Test fun anUnreadableValueIsNoAccounts() {
        settings.putString("accounts", "{not json")
        assertEquals(StoredAccounts(), store.load())
    }

    @Test fun activatingAnAccountReplacesTheOneOfTheSameUserOnTheSameServer() {
        val old = StoredSession(URL, "dev", "tok-1", "srv")
        val guest = StoredSession(URL, "guest", "tok-2", "srv")
        val moved = StoredSession("https://other.example.com", "dev", "tok-3", "srv")
        assertEquals(
            StoredAccounts(listOf(moved, guest), moved.id),
            StoredAccounts(listOf(old, guest), guest.id).activating(moved),
        )
    }

    @Test fun anAccountStoredWithoutAServerIdIsReplacedAtTheSameAddressOnly() {
        val unknown = StoredSession(URL, "dev", "tok-1")
        val here = StoredSession(URL, "dev", "tok-2", "srv")
        val elsewhere = StoredSession("https://other.example.com", "dev", "tok-3", "other")
        val stored = StoredAccounts(listOf(unknown), unknown.id)
        assertEquals(listOf(here), stored.activating(here).accounts)
        assertEquals(listOf(unknown, elsewhere), stored.activating(elsewhere).accounts)
    }

    @Test fun aRemovedActiveAccountLeavesNoneActive() {
        val dev = StoredSession(URL, "dev", "tok-1", "srv")
        val guest = StoredSession(URL, "guest", "tok-2", "srv")
        val left = StoredAccounts(listOf(dev, guest), dev.id).without(dev)
        assertEquals(listOf(guest), left.accounts)
        assertNull(left.active)
        assertEquals(guest, StoredAccounts(listOf(dev, guest), guest.id).without(dev).active)
    }

    @Test fun aTokenIsNeverInAToString() {
        val stored = StoredAccounts(listOf(StoredSession(URL, "dev", "tok-1", "srv")), "srv/dev")
        assertFalse("tok-1" in stored.toString())
    }
}
