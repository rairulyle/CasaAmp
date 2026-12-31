package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.decodeList
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private const val PREFERENCE = "sidebar.menu"

/* As Music Assistant's web app: every kind is offered, with or without items, but for those this user took out of its menu.
   With all of them out there would be no Library, so then none is. */
internal fun offeredKindsOf(user: JsonElement?): List<LibraryKind> {
    val preferences = (user as? JsonObject)?.get("preferences") as? JsonObject
    val hidden = decodeList<String>((preferences?.get(PREFERENCE) as? JsonObject)?.get("hidden"))
    return LibraryKind.entries.filter { it.path !in hidden }.ifEmpty { LibraryKind.entries }
}
