package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.maJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignInOfferTest {
    private fun offer(schema: Int, json: String, offersApproval: Boolean = true) = signInOfferOf(schema, maJson.parseToJsonElement(json), offersApproval)

    private val passwordForm = """{"provider_id":"builtin","provider_type":"builtin","requires_redirect":false}"""
    private val homeAssistant = """{"provider_id":"homeassistant","provider_type":"homeassistant","requires_redirect":true}"""

    @Test fun aServerWithPasswordsAloneOffersOnlyThose() = assertEquals(SignInOffer(), offer(65, "[$passwordForm]"))

    @Test fun homeAssistantHasItsNameThoughAReleasedServerGivesNone() = assertEquals(
        SignInOffer(inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant"))),
        offer(133, "[$passwordForm,$homeAssistant]"),
    )

    @Test fun homeAssistantIsKnownByItsIdNotByAName() {
        assertTrue(offer(133, "[$homeAssistant]").inBrowser.single().isHomeAssistant)
        assertFalse(offer(147, """{"methods":[{"provider_id":"oidc--1","provider_type":"oidc","name":"Home Assistant","requires_redirect":true}]}""").inBrowser.single().isHomeAssistant)
    }

    @Test fun aServerWithPasswordsSwitchedOffOffersNone() = assertEquals(
        SignInOffer(password = false, inBrowser = listOf(BrowserMethod("oidc--1", "Family")), approval = true),
        offer(147, """{"methods":[{"provider_id":"oidc--1","provider_type":"oidc","name":" Family ","requires_redirect":true}],"password_enabled":false}"""),
    )

    @Test fun approvalCameWithItsOwnSchema() {
        assertFalse(offer(146, """{"methods":[],"password_enabled":true}""").approval)
        assertTrue(offer(147, """{"methods":[],"password_enabled":true}""").approval)
    }

    @Test fun approvalIsOfferedByNoServerWhileItIsSwitchedOff() =
        assertFalse(offer(147, """{"methods":[],"password_enabled":true}""", offersApproval = APPROVAL_FROM_ANOTHER_DEVICE).approval)

    @Test fun aMethodThatIsNotAvailableOrNeedsNoBrowserIsLeftOut() = assertEquals(
        emptyList(),
        offer(
            147,
            """{"methods":[
                {"provider_id":"a","provider_type":"oidc","name":"A","requires_redirect":true,"available":false},
                {"provider_id":"passkey","provider_type":"passkey","name":"Passkey","requires_redirect":false}
            ],"password_enabled":true}""",
        ).inBrowser,
    )

    @Test fun whatCannotBeReadIsAsBefore() {
        listOf("null", "\"no\"", "{}", "[1,null,{}]").forEach { assertEquals(SignInOffer(), offer(133, it), it) }
    }

    @Test fun withoutABrowserNothingMayBeLeft() {
        val offer = SignInOffer(password = false, inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant")))
        assertFalse(offer.without(browser = true).isEmpty)
        assertTrue(offer.without(browser = false).isEmpty)
        assertFalse(offer.copy(approval = true).without(browser = false).isEmpty)
    }
}
