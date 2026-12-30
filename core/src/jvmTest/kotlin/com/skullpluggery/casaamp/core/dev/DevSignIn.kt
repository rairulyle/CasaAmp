package com.skullpluggery.casaamp.core.dev

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Routing
import io.ktor.server.routing.get
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal const val DEV_SCHEMA = 147
const val DEV_APPROVAL_SECONDS = 600
private const val HASS = "homeassistant"
private const val CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val SIGN_IN_EXPIRED = "sign_in_expired"
private val challengeForm = Regex("[A-Za-z0-9_-]{43}")
private val trustedHosts = setOf("localhost", "127.0.0.1", "[::1]")

private class PendingLogin(val state: String, val returnUrl: String?, val challenge: String?)

private class PendingDevice(val userCode: String, val name: String, val until: Double) {
    @Volatile var user: DevUser? = null

    @Volatile var denied = false
    val undecided get() = user == null && !denied
}

/*
 * The ways to sign in without this server's password, as the real server's `auth.py`, `device_sign_in.py` and
 * `redirect_validation.py` have them at each schema. Home Assistant is a page of this server that asks who to be.
 */
internal class DevSignIn(
    private val schema: Int,
    private val passwords: Boolean,
    private val homeAssistant: Boolean,
    private val approvalSeconds: Int,
    private val now: () -> Double,
    private val session: (DevUser) -> JsonObject,
) {
    private val logins = ConcurrentHashMap<String, PendingLogin>()
    private val codes = ConcurrentHashMap<String, Pair<PendingLogin, DevUser>>()
    private val devices = ConcurrentHashMap<String, PendingDevice>()

    val openCommands: Set<String> = buildSet {
        addAll(listOf("auth/providers", "auth/authorization_url"))
        if (schema >= 133) add("auth/exchange")
        if (schema >= 145) add("auth/signin_methods")
        if (schema >= 147) addAll(listOf("auth/device/start", "auth/device/poll"))
    }

    val userCommands: Set<String> = if (schema >= 147) setOf("auth/device/get", "auth/device/approve", "auth/device/deny") else emptySet()

    /* An administrator signs in with a password whatever the setting is. */
    fun refusesPasswordOf(user: DevUser) = !passwords && !user.isAdmin

    fun answer(command: String, args: JsonObject, host: String, user: DevUser?) = when (command) {
        "auth/providers" -> providers()
        "auth/signin_methods" -> buildJsonObject {
            putJsonArray("methods") { if (homeAssistant) add(homeAssistantMethod()) }
            put("password_enabled", passwords)
            put("auto_launch_provider_id", JsonNull)
            put("passkey_rp_id", JsonNull)
        }
        "auth/authorization_url" -> authorizationUrl(args, host)
        "auth/exchange" -> exchange(args)
        "auth/device/start" -> startDevice(args, host)
        "auth/device/poll" -> pollDevice(args)
        "auth/device/get" -> undecided(args, user!!).let { device ->
            buildJsonObject {
                put("user_code", device.userCode)
                put("device_name", device.name)
                put("expires_in", (device.until - now()).toInt())
            }
        }
        "auth/device/approve" -> undecided(args, user!!).let { it.user = user; null }
        else -> undecided(args, user!!).let { it.denied = true; null }
    }

    private fun providers() = buildJsonArray {
        addJsonObject {
            put("provider_id", "builtin")
            put("provider_type", "builtin")
            put("requires_redirect", false)
            if (schema >= 133) put("supports_remote_app", false)
        }
        if (homeAssistant) add(homeAssistantMethod())
    }

    /* A server before 2.12 gives it no name. */
    private fun homeAssistantMethod() = buildJsonObject {
        put("provider_id", HASS)
        put("provider_type", HASS)
        put("requires_redirect", true)
        if (schema >= 133) put("supports_remote_app", false)
        if (schema >= 142) {
            put("name", "Home Assistant")
            put("icon", "home-assistant")
            put("available", true)
        }
    }

    private fun authorizationUrl(args: JsonObject, host: String): JsonObject {
        fun refused(error: String) = buildJsonObject {
            put("authorization_url", JsonNull)
            put("error", error)
        }
        val returnUrl = args.optional("return_url")
        val challenge = args.optional("code_challenge")
        return when {
            returnUrl != null && !isAllowed(returnUrl) -> refused("Invalid return_url")
            challenge != null && (args.optional("code_challenge_method") != "S256" || !challengeForm.matches(challenge)) -> refused("Invalid code_challenge")
            challenge != null && schema < 142 -> refused("code_challenge is only supported with redirect_target app")
            args.optional("provider_id") != HASS || !homeAssistant -> refused("Provider does not support OAuth or does not exist")
            else -> {
                val login = PendingLogin("${if (returnUrl?.startsWith("musicassistant://") == true) "n" else "w"}.${UUID.randomUUID()}", returnUrl, challenge)
                logins[login.state] = login
                buildJsonObject {
                    put("authorization_url", "http://$host/dev/home-assistant?state=${login.state}")
                    if (schema >= 133) {
                        put("state", login.state)
                        put("expires_at", "2030-01-01T00:00:00+00:00")
                    }
                }
            }
        }
    }

    private fun isAllowed(returnUrl: String): Boolean {
        if (returnUrl.any { it <= ' ' || it == '\\' }) return false
        if (returnUrl.startsWith("musicassistant://")) return true
        return (returnUrl.startsWith("http://") || returnUrl.startsWith("https://")) && Url(returnUrl).let { it.host.isNotEmpty() && it.user == null }
    }

    /* Before schema 142 a private address was trusted too, and so was not asked about. */
    private fun isTrusted(returnUrl: String, host: String) = returnUrl.startsWith("musicassistant://") || Url(returnUrl).let {
        it.host in trustedHosts || "${it.host}:${it.port}" == host || (schema < 142 && listOf("10.", "192.168.").any(it.host::startsWith))
    }

    private fun exchange(args: JsonObject): JsonObject {
        val (login, user) = codes.remove(args.required("code")) ?: return failure(SIGN_IN_EXPIRED)
        val verified = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(args.required("code_verifier").toByteArray())) == login.challenge
        return if (verified && login.state == args.required("state")) session(user) else failure(SIGN_IN_EXPIRED)
    }

    private fun startDevice(args: JsonObject, host: String): JsonObject {
        val name = args.required("device_name").trim()
        if (name.length !in 1..64) throw DevError(3, "A device name must be between 1 and 64 characters long")
        val deviceCode = UUID.randomUUID().toString()
        val device = PendingDevice((1..8).map { CODE_LETTERS.random() }.joinToString(""), name, now() + approvalSeconds)
        devices[deviceCode] = device
        return buildJsonObject {
            put("device_code", deviceCode)
            put("user_code", device.userCode)
            put("verification_url", "http://$host/?user_code=${device.userCode}")
            put("expires_in", approvalSeconds)
            put("interval", 2)
        }
    }

    private fun pollDevice(args: JsonObject): JsonObject {
        val deviceCode = args.required("device_code")
        val device = devices[deviceCode]
        val expired = device == null || device.until <= now()
        if (expired || !device.undecided) devices.remove(deviceCode)
        val user = device?.user
        return when {
            expired -> failure(SIGN_IN_EXPIRED, "expired")
            device.undecided -> buildJsonObject {
                put("success", false)
                put("status", "pending")
            }
            user == null -> failure("device_sign_in_denied", "denied")
            else -> JsonObject(session(user) + ("status" to JsonPrimitive("approved")))
        }
    }

    private fun undecided(args: JsonObject, user: DevUser): PendingDevice {
        if (user.isGuest) throw DevError(22, "This user can not sign in a device")
        return undecided(args.required("user_code")) ?: throw DevError(3, "This code is not correct, has expired or was already used")
    }

    private fun undecided(userCode: String): PendingDevice? {
        val code = userCode.filterNot { it.isWhitespace() || it == '-' }.uppercase()
        return devices.values.firstOrNull { it.userCode == code && it.undecided && it.until > now() }
    }

    private fun failure(key: String, status: String? = null) = buildJsonObject {
        put("success", false)
        put("error", "This sign-in failed: $key")
        put("translation_key", key)
        status?.let { put("status", it) }
    }

    fun Routing.pages() {
        get("/dev/home-assistant") {
            val state = call.parameters["state"].orEmpty()
            val callback = "/auth/callback?provider_id=$HASS&state=$state"
            val people = listOf(DEV_USERNAME, DEV_GUEST_USERNAME).map { "Sign in as $it" to "$callback&code=$it" }
            call.page("Fake Home Assistant", "Nothing here is a real sign-in.", people + ("Cancel" to "$callback&error=access_denied"))
        }
        get("/auth/callback") { comeBack(call) }
        get("/") {
            val code = call.parameters["user_code"].orEmpty()
            val device = undecided(code) ?: return@get call.page("Music Assistant", "No device waits with this code.", emptyList())
            call.page("Approve ${device.name}?", "Code ${device.userCode}. You are signed in as $DEV_USERNAME.", listOf("Approve" to "/dev/device?user_code=$code&approve=1", "Deny" to "/dev/device?user_code=$code"))
        }
        get("/dev/device") {
            val device = undecided(call.parameters["user_code"].orEmpty())
            if (call.parameters["approve"] == null) device?.denied = true else device?.user = devUsers.first { it.isAdmin }
            call.page("Music Assistant", if (device == null) "No device waits with this code." else "Done. Go back to the device.", emptyList())
        }
    }

    private suspend fun comeBack(call: ApplicationCall) {
        val login = logins.remove(call.parameters["state"].orEmpty())
        val user = devUsers.firstOrNull { it.username == call.parameters["code"] }
        val host = call.request.headers["Host"].orEmpty()
        val returnUrl = login?.returnUrl
        println("sign-in at the fake Home Assistant ${if (login != null && user != null) "accepted" else "refused"}")
        if (login == null || returnUrl == null) return call.page("Authentication Failed", "Invalid or expired state parameter", emptyList(), HttpStatusCode.BadRequest)
        val coded = login.challenge != null
        val answer = when {
            user == null && !coded -> return call.page("Authentication Failed", "The sign-in was cancelled or refused", emptyList(), HttpStatusCode.BadRequest)
            user == null -> refusalOf(login)
            coded -> mapOf("code" to UUID.randomUUID().toString().also { codes[it] = login to user }, "state" to login.state)
            else -> mapOf("code" to (session(user).getValue("access_token") as JsonPrimitive).content)
        }
        val back = returnUrl.with(answer)
        when {
            !isTrusted(returnUrl, host) -> call.page(
                "Continue to ${Url(returnUrl).let { "${it.protocol.name}://${it.host}:${it.port}" }}?",
                "This address is not one of the server's own.",
                listOf("Continue" to back, "Cancel" to returnUrl.with(refusalOf(login))),
            )
            coded -> call.respondRedirect(back)
            else -> call.page("Authentication Successful", "Redirecting...", listOf("Go on" to back), script = "setTimeout(function () { location.href = document.querySelector('a').href; }, 500);")
        }
    }

    private fun refusalOf(login: PendingLogin) = mapOf("error" to "access_denied", "error_description" to "The sign-in was cancelled", "state" to login.state)

    private fun String.with(query: Map<String, String>) = URLBuilder(this).apply { query.forEach { (key, value) -> parameters.append(key, value) } }.buildString()
}

private fun JsonObject.optional(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.required(name: String): String = optional(name) ?: throw DevError(3, "Missing argument: $name")

private suspend fun ApplicationCall.page(title: String, text: String, links: List<Pair<String, String>>, status: HttpStatusCode = HttpStatusCode.OK, script: String = "") {
    fun String.escaped() = replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
    val buttons = links.joinToString("\n") { (label, target) -> "<p><a href=\"${target.escaped()}\">${label.escaped()}</a></p>" }
    response.header("Cache-Control", "no-store")
    respondText(
        """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"><title>${title.escaped()}</title>
            <style>body { font: 18px system-ui; margin: 32px } a { display: inline-block; padding: 14px 24px; background: #03a9f4; color: #fff; border-radius: 8px; text-decoration: none }</style></head>
            <body><h1>${title.escaped()}</h1><p>${text.escaped()}</p>$buttons<script>$script</script></body></html>""",
        ContentType.Text.Html,
        status,
    )
}
