package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.cleanText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/* The server's API schemas a way to sign in came with (see docs/reference/ma-auth.md). */
internal const val ONE_TIME_CODE_SCHEMA = 142
internal const val SIGN_IN_METHODS_SCHEMA = 145
internal const val DEVICE_APPROVAL_SCHEMA = 147

/** Off until a stable release of the server has it: only its development branch does. What it needs is all here. */
const val APPROVAL_FROM_ANOTHER_DEVICE = false

/** Off until Home Assistant and Music Assistant have both merged what it needs. A server that has it is offered without it. */
const val HOME_ASSISTANT_SIGN_IN = false

private const val HOME_ASSISTANT = "homeassistant"
private const val BUILTIN = "builtin"
private const val MAX_METHOD_NAME_LENGTH = 40

/** A way to sign in that happens in a browser, such as Home Assistant. */
data class BrowserMethod(val id: String, val name: String) {
    /* The server keeps this id for it; the id of any other method is that of an instance. */
    val isHomeAssistant: Boolean get() = id == HOME_ASSISTANT
}

/** What a server lets someone sign in with. Until it has said so, that is a username and a password. `homeAssistantLeftOut` is
 *  whether it has Home Assistant too, which CasaAmp does not offer. */
data class SignInOffer(
    val password: Boolean = true,
    val inBrowser: List<BrowserMethod> = emptyList(),
    val approval: Boolean = false,
    val homeAssistantLeftOut: Boolean = false,
) {
    /** What is left on a device that has no browser to open. */
    fun without(browser: Boolean): SignInOffer = if (browser) this else copy(inBrowser = emptyList())

    val isEmpty: Boolean get() = !password && inBrowser.isEmpty() && !approval
}

/* The reply of `auth/signin_methods` from schema 145, of `auth/providers` before it. */
internal fun signInOfferOf(schemaVersion: Int, reply: JsonElement?, offersApproval: Boolean, offersHomeAssistant: Boolean): SignInOffer {
    val options = reply as? JsonObject
    val methods = (options?.get("methods") ?: reply) as? JsonArray
    val inBrowser = methods.orEmpty().mapNotNull { (it as? JsonObject)?.let(::browserMethodOf) }.distinctBy { it.id }
    val offered = inBrowser.filter { offersHomeAssistant || !it.isHomeAssistant }
    return SignInOffer(
        password = options?.flag("password_enabled") ?: true,
        inBrowser = offered,
        approval = offersApproval && schemaVersion >= DEVICE_APPROVAL_SCHEMA,
        homeAssistantLeftOut = offered.size < inBrowser.size,
    )
}

private fun browserMethodOf(method: JsonObject): BrowserMethod? {
    val id = method.string("provider_id")?.takeIf { it.isNotBlank() && it != BUILTIN } ?: return null
    if (method.flag("requires_redirect") != true || method.flag("available") == false) return null
    val name = cleanText(method.string("name"), MAX_METHOD_NAME_LENGTH)
        ?: if (method.string("provider_type") == HOME_ASSISTANT) "Home Assistant" else cleanText(id, MAX_METHOD_NAME_LENGTH)
    return name?.let { BrowserMethod(id, it) }
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
