package io.github.gthclde.veneer.player

/** Whether YouTube lets the current visitor play a video, from the page's `playabilityStatus`. */
sealed interface Playability {
    data object Playable : Playability

    /** Needs a signed-in, age-verified account; Veneer has no sign-in (brainstorm Q4). */
    data object AgeRestricted : Playability

    /** "Sign in to confirm you're not a bot": a fresh session may pass. */
    data object BotCheck : Playability

    /** Needs sign-in for another reason (members-only, private video, ...). */
    data class SignInRequired(val reason: String?) : Playability

    /** Removed, blocked in this country, premiere not started, live stream offline, ... */
    data class Unavailable(val reason: String?) : Playability

    /** A status the adapter does not know: the app shows the page itself. */
    data class Unknown(val status: String?, val reason: String?) : Playability

    companion object {
        // YouTube words these in the page language; English and German are what Veneer
        // ships with. Unmatched texts still end up in a sensible group, just less specific.
        private val ageWords = Regex("""\bage\b|alter|altersbeschränk""", RegexOption.IGNORE_CASE)
        private val botWords = Regex("""\bbot\b""", RegexOption.IGNORE_CASE)

        fun classify(status: String?, reason: String?): Playability = when (status?.uppercase()) {
            "OK" -> Playable
            "LOGIN_REQUIRED" -> when {
                reason != null && botWords.containsMatchIn(reason) -> BotCheck
                reason != null && ageWords.containsMatchIn(reason) -> AgeRestricted
                else -> SignInRequired(reason)
            }
            "AGE_CHECK_REQUIRED", "AGE_VERIFICATION_REQUIRED" -> AgeRestricted
            "UNPLAYABLE", "ERROR", "LIVE_STREAM_OFFLINE" -> Unavailable(reason)
            else -> Unknown(status, reason)
        }
    }
}
