package com.skullpluggery.casaamp.signin

class FakePortal : SignInPortal {
    var refuse = false
    val hosts = mutableListOf<String>()
    var open = false
    var page: DeviceSignInPage? = null
    var links: BrowserLinks? = null
    private var onOutcome: ((SignInPortal.Outcome) -> Unit)? = null
    private var codes = 0

    override suspend fun open(host: String, front: DeviceSignInPage, page: (code: String) -> DeviceSignInPage, links: BrowserLinks, onOutcome: (SignInPortal.Outcome) -> Unit): SignInPortal.Opened? {
        hosts += host
        if (refuse) return null
        val code = "CODE%04d".format(++codes)
        this.page = page(code)
        this.links = links
        this.onOutcome = onOutcome
        open = true
        return SignInPortal.Opened(40_000 + codes, code)
    }

    override fun close() {
        open = false
    }

    fun end(outcome: SignInPortal.Outcome) {
        open = false
        onOutcome?.invoke(outcome)
    }
}
