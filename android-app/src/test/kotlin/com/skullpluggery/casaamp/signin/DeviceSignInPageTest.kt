package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.SignInOffer
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

val testTexts = DeviceSignInTexts(
    language = "en",
    title = "Sign in to CasaAmp",
    intro = "Your password goes only to this Music Assistant server.",
    username = "Username",
    password = "Password",
    signIn = "Sign in",
    signingIn = "Signing in…",
    done = "Signed in. Go back to CasaAmp.",
    credentials = "Wrong username or password.",
    unreachable = "This device can't reach https://music.example.com. It has to be on the same network as CasaAmp.",
    expired = "This code has expired. Show a new one in CasaAmp.",
    setup = "This server isn't set up yet.",
    failed = "Couldn't sign in. Try again.",
    orphaned = "CasaAmp did not confirm the sign-in.",
    with = { "Sign in with $it" },
    back = "You can go back to CasaAmp now.",
    backToApp = "Go back to CasaAmp",
    privateTab = "Open this page in a private tab.",
    code = "The code CasaAmp shows",
    toCode = "Continue",
    wrongCode = "That code isn't right. Check it in CasaAmp.",
)

class DeviceSignInPageTest {
    private val page = deviceSignInPage("Home", "https://music.example.com", "CasaAmp on Test TV", "ABCDEFGH", testTexts)

    private fun scriptOf(html: String) = html.substringAfter("<script>").substringBefore("</script>")

    private fun configOf(html: String) = html.substringAfter("<script type=\"application/json\" id=\"casaamp\">").substringBefore("</script>")

    @Test fun hasNoExternalResources() {
        val withoutConfig = page.html.replace(configOf(page.html), "")
        listOf("http", "//", "src=", "href=", "url(", "@import", "<link", "<img", "<iframe").forEach { marker ->
            assertFalse(marker in withoutConfig.replace("https://music.example.com", ""), "found $marker")
        }
        val config = configOf(page.html)
        assertEquals(setOf("https://music.example.com"), Regex("https?://[A-Za-z0-9.:-]*[A-Za-z0-9]").findAll(config).map { it.value }.toSet())
        assertTrue("\"tokenPath\":\"/ABCDEFGH/token\"" in config)
    }

    private val homeAssistant = SignInOffer(inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant"), BrowserMethod("oidc", "<b>Us</b>")))

    private fun pageFor(offer: SignInOffer) = deviceSignInPage("Home", "https://music.example.com", "CasaAmp on Test", "ABCDEFGH", testTexts, offer)

    @Test fun linksToTheOtherWaysThroughTheApp() {
        val html = pageFor(homeAssistant).html
        assertTrue(Regex("<a href=\"/ABCDEFGH/with/0\"><svg [^>]*aria-hidden=\"true\"><path d=\"[^\"]+\"/></svg>Sign in with Home Assistant</a>").containsMatchIn(html))
        assertTrue("<a href=\"/ABCDEFGH/with/1\">Sign in with &lt;b&gt;Us&lt;/b&gt;</a>" in html)
        assertTrue("<form" in html)
    }

    @Test fun withoutPasswordsThereIsNoFormAndNoScript() {
        val page = pageFor(homeAssistant.copy(password = false))
        assertFalse("<form" in page.html || "<script" in page.html || testTexts.intro in page.html)
        assertTrue("script-src 'none'" in page.contentSecurityPolicy)
    }

    @Test fun aBrowserThatCameBackIsSentToTheAppOnlyOnItsOwnDevice() {
        val elsewhere = afterReturnPage(testTexts)
        assertFalse("<a" in elsewhere.html)
        assertEquals("history.replaceState(null, '', '/');", scriptOf(elsewhere.html))
        assertScriptAllowed(elsewhere)
        val here = afterReturnPage(testTexts, "com.example.app://sign-in/word")
        assertTrue("<a id=\"a\" href=\"com.example.app://sign-in/word\">Go back to CasaAmp</a>" in here.html)
        assertTrue("connect-src 'none'" in here.contentSecurityPolicy)
        assertTrue(scriptOf(here.html).startsWith("history.replaceState(null, '', '/');"))
        assertScriptAllowed(here)
    }

    private fun assertScriptAllowed(page: DeviceSignInPage) {
        val hash = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(scriptOf(page.html).toByteArray()))
        assertTrue("script-src 'sha256-$hash';" in page.contentSecurityPolicy)
    }

    @Test fun thePageWithoutACodeAsksForItAndKnowsNothingElse() {
        val front = codePage(testTexts)
        assertTrue(testTexts.code in front.html && testTexts.toCode in front.html)
        listOf("http", "//", "src=", "href=", "token", "ABCDEFGH").forEach { assertFalse(it in front.html, "found $it") }
        assertFalse("name=" in front.html.substringAfter("<form").substringBefore("</form>"))
        assertTrue("connect-src 'self';" in front.contentSecurityPolicy && "form-action 'none'" in front.contentSecurityPolicy)
        assertScriptAllowed(front)
    }

    @Test fun suggestsAPrivateTabOnlyWhereABrowserSignsIn() {
        assertTrue(testTexts.privateTab in pageFor(homeAssistant).html)
        assertFalse(testTexts.privateTab in pageFor(SignInOffer()).html)
    }

    @Test fun escapesTheServerNameAndAddress() {
        val name = "</script><script>alert(\"x\")</script> & 'friends'"
        val hostile = deviceSignInPage(name, "https://music.example.com", "CasaAmp on \"</script>", "ABCDEFGH", testTexts.copy(title = "<b>&"))
        assertEquals(2, Regex("</script>").findAll(hostile.html).count())
        assertTrue("&lt;/script&gt;&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp; &#39;friends&#39;" in hostile.html)
        assertTrue("<title>&lt;b&gt;&amp;</title>" in hostile.html)
        val config = configOf(hostile.html)
        assertFalse('<' in config || '>' in config || '&' in config)
        assertTrue("CasaAmp on \\\"\\u003c/script\\u003e" in config)
    }

    @Test fun postsTheTokenOnlyToTheCodePath() {
        val script = scriptOf(page.html)
        val calls = Regex("""(?<!function )post\(([^,]+),""").findAll(script).map { it.groupValues[1].trim() }.toList()
        assertEquals(listOf("c.server + '/auth/login'", "c.tokenPath"), calls)
        assertEquals(listOf("url", "location.pathname"), Regex("""fetch\(([^,]+),""").findAll(script).map { it.groupValues[1] }.toList())
        assertTrue("post(c.tokenPath, { token: token })" in script)
    }

    @Test fun neverPostsCredentialsToTheTv() {
        val script = scriptOf(page.html)
        val handOver = script.substringAfter("post(c.tokenPath,").substringBefore(")")
        assertEquals("{ token: token }", handOver.trim())
        assertFalse("name=" in page.html.substringAfter("<form").substringBefore("</form>"))
        assertTrue("form-action 'none'" in page.contentSecurityPolicy)
        val login = script.substringAfter("post(c.server + '/auth/login',").substringBefore("})")
        assertTrue("password: pass.value" in login)
    }

    @Test fun thePolicyAllowsOnlyThePagesOwnScriptAndStyleAndTheServer() {
        fun hash(text: String) = "'sha256-" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray())) + "'"
        val style = page.html.substringAfter("<style>").substringBefore("</style>")
        val policy = page.contentSecurityPolicy.split("; ")
        assertEquals(
            listOf(
                "default-src 'none'",
                "script-src ${hash(scriptOf(page.html))}",
                "style-src ${hash(style)}",
                "connect-src 'self' https://music.example.com",
                "form-action 'none'",
                "frame-ancestors 'none'",
                "base-uri 'none'",
            ),
            policy,
        )
        assertFalse("unsafe" in page.contentSecurityPolicy)
    }

    @Test fun checksThatTheCodeIsLiveBeforeSendingCredentialsAnywhere() {
        val script = scriptOf(page.html)
        val check = script.indexOf("fetch(location.pathname, { method: 'GET'")
        val login = script.indexOf("post(c.server + '/auth/login'")
        assertTrue(check in 0 until login)
        assertTrue("if (reply.status !== 200) throw new Error('expired')" in script)
        assertTrue("throw new Error('orphaned')" in script)
        assertTrue("\"orphaned\":\"CasaAmp did not confirm the sign-in.\"" in configOf(page.html))
    }

    @Test fun theFieldsAreFilledByPasswordManagers() {
        assertTrue("autocomplete=\"username\"" in page.html)
        assertTrue("type=\"password\" autocomplete=\"current-password\"" in page.html)
    }

    @Test fun aLanguageThatIsNotATagFallsBackToEnglish() {
        assertTrue("<html lang=\"en\">" in deviceSignInPage("Home", "https://music.example.com", "x", "ABCDEFGH", testTexts.copy(language = "\"><script>")).html)
        assertTrue("<html lang=\"pt-BR\">" in deviceSignInPage("Home", "https://music.example.com", "x", "ABCDEFGH", testTexts.copy(language = "pt-BR")).html)
    }
}
