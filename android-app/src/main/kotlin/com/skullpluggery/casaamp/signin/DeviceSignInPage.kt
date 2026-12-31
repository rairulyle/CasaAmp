package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.theme.BrandIcons
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest
import java.util.Base64

/** The page's words, from the app's string resources; `unreachable` already names the server's address. */
data class DeviceSignInTexts(
    val language: String,
    val title: String,
    val intro: String,
    val username: String,
    val password: String,
    val signIn: String,
    val signingIn: String,
    val done: String,
    val credentials: String,
    val unreachable: String,
    val expired: String,
    val setup: String,
    val failed: String,
    val orphaned: String,
    val with: (method: String) -> String,
    val back: String,
    val backToApp: String,
    val privateTab: String,
    val code: String,
    val toCode: String,
    val wrongCode: String,
)

class DeviceSignInPage(val html: String, val contentSecurityPolicy: String)

private val languageTag = Regex("[A-Za-z]{1,8}(-[A-Za-z0-9]{1,8})*")

/* The script and the style never change, so the policy names them by hash and allows no other inline code. */
private val style = """
    :root { color-scheme: light dark; font-family: system-ui, sans-serif; }
    body { margin: 0; padding: 24px; display: flex; justify-content: center; }
    main { width: 100%; max-width: 420px; }
    h1 { font-size: 1.5rem; margin: 0 0 8px; }
    p { line-height: 1.4; }
    .server { margin: 16px 0; padding: 12px 16px; border-radius: 12px; background: rgba(127, 127, 127, 0.15); }
    .server span { display: block; opacity: 0.75; font-size: 0.9rem; word-break: break-all; }
    label { display: block; margin: 16px 0 6px; font-weight: 600; }
    input { box-sizing: border-box; width: 100%; padding: 12px; font-size: 1rem; border-radius: 8px; border: 1px solid rgba(127, 127, 127, 0.6); }
    .code { font-size: 1.5rem; letter-spacing: 0.15em; text-transform: uppercase; }
    button { margin-top: 24px; width: 100%; padding: 14px; font-size: 1rem; font-weight: 600; border: 0; border-radius: 999px; background: #3a6df0; color: #fff; }
    button:disabled { opacity: 0.6; }
    a { display: block; box-sizing: border-box; margin-top: 16px; width: 100%; padding: 14px; font-weight: 600; text-align: center; text-decoration: none; border-radius: 999px; border: 1px solid #3a6df0; color: inherit; }
    svg { width: 1.5em; height: 1.5em; margin-right: 0.5em; vertical-align: middle; fill: currentColor; }
    #m { min-height: 1.4em; font-weight: 600; }
""".trimIndent()

/* Only the token ever goes to CasaAmp: the username and password are posted to the Music Assistant
   server alone, by this browser, and the form's fields have no names, so even a submission the policy
   failed to block would carry nothing. The page first checks that its code is still live, so a sign-in
   CasaAmp can no longer receive is not created on the server; it cannot revoke one afterwards. */
private val script = """
    (function () {
      var c = JSON.parse(document.getElementById('casaamp').textContent);
      var form = document.getElementById('f');
      var user = document.getElementById('u');
      var pass = document.getElementById('p');
      var button = document.getElementById('b');
      var message = document.getElementById('m');
      function say(text) { message.textContent = text; }
      function busy(on) { button.disabled = on; button.textContent = on ? c.texts.signingIn : c.texts.signIn; }
      function post(url, body) {
        return fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
          credentials: 'omit', cache: 'no-store', redirect: 'error', referrerPolicy: 'no-referrer' });
      }
      form.addEventListener('submit', function (event) {
        event.preventDefault();
        if (button.disabled) return;
        busy(true);
        say('');
        fetch(location.pathname, { method: 'GET', credentials: 'omit', cache: 'no-store', redirect: 'error', referrerPolicy: 'no-referrer' })
          .then(function (reply) { if (reply.status !== 200) throw new Error('expired'); }, function () { throw new Error('expired'); })
          .then(function () {
            return post(c.server + '/auth/login', { provider_id: 'builtin', credentials: { username: user.value, password: pass.value }, device_name: c.deviceName })
              .then(function (reply) {
                return reply.json().catch(function () { return {}; }).then(function (answer) {
                  if (reply.ok && answer.success === true && typeof answer.token === 'string') return answer.token;
                  throw new Error(reply.status === 401 ? 'credentials' : reply.status === 403 ? 'setup' : 'failed');
                });
              }, function () { throw new Error('unreachable'); });
          })
          .then(function (token) {
            pass.value = '';
            return post(c.tokenPath, { token: token }).then(function (reply) {
              token = null;
              if (reply.status !== 204) throw new Error('orphaned');
              form.hidden = true;
              say(c.texts.done);
            }, function () { token = null; throw new Error('orphaned'); });
          })
          .catch(function (error) { say(c.texts[error.message] || c.texts.failed); busy(false); });
      });
    })();
""".trimIndent()

/* A try costs the same guess as the address with the code typed into the browser: it is that very request. */
private val codeScript = """
    (function () {
      var form = document.getElementById('f');
      var field = document.getElementById('c');
      var message = document.getElementById('m');
      var texts = JSON.parse(document.getElementById('casaamp').textContent);
      form.addEventListener('submit', function (event) {
        event.preventDefault();
        var code = field.value.toUpperCase().replace(/[^A-Z0-9]/g, '');
        message.textContent = '';
        if (code.length !== $CODE_LENGTH) { message.textContent = texts.wrong; return; }
        fetch('/' + code, { method: 'GET', credentials: 'omit', cache: 'no-store', redirect: 'error', referrerPolicy: 'no-referrer' })
          .then(function (reply) { if (reply.status === 200) location.replace('/' + code); else message.textContent = texts.wrong; },
            function () { message.textContent = texts.expired; });
      });
    })();
""".trimIndent()

/* The address may hold a token, and stays in the tab for as long as that is open. */
private val forgetAddress = "history.replaceState(null, '', '/');"

private const val homeAssistantMark = "<svg viewBox=\"0 0 ${BrandIcons.VIEWPORT} ${BrandIcons.VIEWPORT}\" aria-hidden=\"true\"><path d=\"${BrandIcons.HOME_ASSISTANT_PATH}\"/></svg>"

private val goBack = "$forgetAddress\nlocation.replace(document.getElementById('a').href);"

private fun sha256(text: String) = "'sha256-" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray())) + "'"

private fun String.escapeHtml() = buildString {
    this@escapeHtml.forEach { char ->
        when (char) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(char)
        }
    }
}

/* JSON inside a script element ends at the first "</script", so the characters that could start a tag are escaped too. */
private fun String.escapeForScriptElement() = replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")

private fun page(texts: DeviceSignInTexts, body: List<String>, script: String?, connectTo: String): DeviceSignInPage {
    val language = texts.language.takeIf { languageTag.matches(it) } ?: "en"
    val html = listOf(
        "<!DOCTYPE html>",
        "<html lang=\"$language\">",
        "<head>",
        "<meta charset=\"utf-8\">",
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">",
        "<meta name=\"referrer\" content=\"no-referrer\">",
        "<title>${texts.title.escapeHtml()}</title>",
        "<style>$style</style>",
        "</head>",
        "<body>",
        "<main>",
        "<h1>${texts.title.escapeHtml()}</h1>",
    ) + body + listOfNotNull(script?.let { "<script>$it</script>" }, "</body>", "</html>")
    val policy = listOf(
        "default-src 'none'",
        "script-src ${script?.let(::sha256) ?: "'none'"}",
        "style-src ${sha256(style)}",
        "connect-src $connectTo",
        "form-action 'none'",
        "frame-ancestors 'none'",
        "base-uri 'none'",
    ).joinToString("; ")
    return DeviceSignInPage(html.joinToString("\n"), policy)
}

/** Shown to a browser that came back from signing in elsewhere: the app says how it went. With an [appLink] the browser is on the app's own device. */
fun afterReturnPage(texts: DeviceSignInTexts, appLink: String? = null): DeviceSignInPage = page(
    texts,
    listOfNotNull(
        "<p>${texts.back.escapeHtml()}</p>",
        appLink?.let { "<a id=\"a\" href=\"${it.escapeHtml()}\">${texts.backToApp.escapeHtml()}</a>" },
        "</main>",
    ),
    script = if (appLink != null) goBack else forgetAddress,
    connectTo = "'none'",
)

/** What the address without a code opens: it asks for the code the app shows, and says nothing about the server. */
fun codePage(texts: DeviceSignInTexts): DeviceSignInPage {
    val config = buildJsonObject {
        put("wrong", texts.wrongCode)
        put("expired", texts.expired)
    }.toString().escapeForScriptElement()
    val body = listOf(
        "<form id=\"f\" novalidate>",
        "<label for=\"c\">${texts.code.escapeHtml()}</label>",
        "<input id=\"c\" class=\"code\" autocomplete=\"off\" autocapitalize=\"characters\" autocorrect=\"off\" spellcheck=\"false\" autofocus required>",
        "<button type=\"submit\">${texts.toCode.escapeHtml()}</button>",
        "</form>",
        "<p id=\"m\" role=\"status\" aria-live=\"polite\"></p>",
        "</main>",
        "<script type=\"application/json\" id=\"casaamp\">$config</script>",
    )
    return page(texts, body, codeScript, connectTo = "'self'")
}

/**
 * The page another device opens to sign in for CasaAmp: one self-contained document with no external
 * resource. [serverBaseUrl] is an address `ServerAddress` produced (scheme, host and port only), so it is
 * also the origin the policy lets the page connect to. The [offer]'s methods in a browser are links to this
 * app, which sends the browser on.
 */
fun deviceSignInPage(
    serverName: String,
    serverBaseUrl: String,
    deviceName: String,
    code: String,
    texts: DeviceSignInTexts,
    offer: SignInOffer = SignInOffer(),
): DeviceSignInPage {
    val config = buildJsonObject {
        put("server", serverBaseUrl)
        put("tokenPath", "/$code/token")
        put("deviceName", deviceName)
        putJsonObject("texts") {
            put("signIn", texts.signIn)
            put("signingIn", texts.signingIn)
            put("done", texts.done)
            put("credentials", texts.credentials)
            put("unreachable", texts.unreachable)
            put("expired", texts.expired)
            put("setup", texts.setup)
            put("failed", texts.failed)
            put("orphaned", texts.orphaned)
        }
    }.toString().escapeForScriptElement()
    val form = listOf(
        "<form id=\"f\" novalidate>",
        "<label for=\"u\">${texts.username.escapeHtml()}</label>",
        "<input id=\"u\" autocomplete=\"username\" autocapitalize=\"none\" autocorrect=\"off\" spellcheck=\"false\" required>",
        "<label for=\"p\">${texts.password.escapeHtml()}</label>",
        "<input id=\"p\" type=\"password\" autocomplete=\"current-password\" required>",
        "<button id=\"b\" type=\"submit\">${texts.signIn.escapeHtml()}</button>",
        "</form>",
        "<p id=\"m\" role=\"status\" aria-live=\"polite\"></p>",
    )
    val body = listOfNotNull(
        texts.intro.takeIf { offer.password }?.let { "<p>${it.escapeHtml()}</p>" },
        "<p class=\"server\">${serverName.escapeHtml()}<span>${serverBaseUrl.escapeHtml()}</span></p>",
    ) + form.takeIf { offer.password }.orEmpty() +
        offer.inBrowser.mapIndexed { number, method -> "<a href=\"/$code/with/$number\">${homeAssistantMark.takeIf { method.isHomeAssistant }.orEmpty()}${texts.with(method.name).escapeHtml()}</a>" } +
        listOfNotNull("<p>${texts.privateTab.escapeHtml()}</p>".takeIf { offer.inBrowser.isNotEmpty() }, "</main>", "<script type=\"application/json\" id=\"casaamp\">$config</script>".takeIf { offer.password })
    return page(texts, body, script.takeIf { offer.password }, connectTo = "'self' $serverBaseUrl")
}
