package com.skullpluggery.casaamp.core.session

enum class SignInStep { SERVER, OTHER_DEVICE, PASSWORD }

/** The screens to sign in on once the server is known, the one to offer first before the other. `here` is what can be signed in
 *  with on this device itself, and `otherDevice` whether the page for another one can be reached. A television has no keyboard at
 *  hand, so it asks for another device first; everywhere else that comes second. */
fun signInWays(television: Boolean, here: SignInOffer, otherDevice: Boolean): List<SignInStep> {
    val ways = listOfNotNull(
        SignInStep.OTHER_DEVICE.takeIf { otherDevice },
        SignInStep.PASSWORD.takeUnless { here.isEmpty && otherDevice },
    )
    return if (television) ways else ways.reversed()
}

/** The screens walked through to the one shown, which is the last. */
data class SignInPath(val steps: List<SignInStep> = listOf(SignInStep.SERVER)) {
    val step: SignInStep get() = steps.last()

    fun at(ways: List<SignInStep>) = SignInPath(listOf(SignInStep.SERVER, ways.first()))

    fun to(way: SignInStep) = SignInPath(steps.takeWhile { it != way } + way)

    /** Null where there is nothing to go back to. */
    fun back(): SignInPath? = steps.dropLast(1).ifEmpty { null }?.let(::SignInPath)

    /** With the ways that no longer work left out. */
    fun within(ways: List<SignInStep>): SignInPath {
        val kept = steps.filter { it == SignInStep.SERVER || it in ways }
        return if (step in kept) SignInPath(kept) else at(ways)
    }

    /** How far in a screen is: one that is not on the path lies past its end. */
    fun depthOf(step: SignInStep): Int = steps.indexOf(step).takeIf { it >= 0 } ?: steps.size
}
