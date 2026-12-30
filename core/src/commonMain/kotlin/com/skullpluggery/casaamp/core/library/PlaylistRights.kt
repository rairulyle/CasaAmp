package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.model.PlaylistAccess
import com.skullpluggery.casaamp.core.session.MANAGE_LIBRARY
import com.skullpluggery.casaamp.core.session.grantedScopes
import com.skullpluggery.casaamp.core.session.grants
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val ADMIN_ROLE = "admin"

/* What the user may do with playlists of Music Assistant's own (controllers/music/media/playlists.py in the server, from 2.11).
   One without `access` is everyone's, and so are all of them before 2.11. */
internal class PlaylistRights(private val userId: String?, private val managesLibrary: Boolean) {
    /* To delete it, too. */
    fun mayManage(access: PlaylistAccess?) = userId == null || managesLibrary || access == null || access.owner == userId

    fun mayAddTo(access: PlaylistAccess?) = mayManage(access) || access?.collaborative == true
}

internal suspend fun MaClient.playlistRights(): PlaylistRights {
    val user = call("auth/me") as? JsonObject
    val text = { key: String -> (user?.get(key) as? JsonPrimitive)?.contentOrNull }
    val role = text("role")
    val manages = role == ADMIN_ROLE || grantedScopes(role)?.let { grants(it, MANAGE_LIBRARY) } == true
    return PlaylistRights(text("user_id"), manages)
}
