package io.github.gthclde.veneer.player

/** Video quality steps of YouTube's web player, highest first. Audio is never affected. */
enum class VideoQuality(val youtubeName: String, val height: Int) {
    P2160("hd2160", 2160),
    P1440("hd1440", 1440),
    P1080("hd1080", 1080),
    P720("hd720", 720),
    P480("large", 480),
    P360("medium", 360),
    P240("small", 240),
    P144("tiny", 144),
    ;

    val label get() = "${height}p"

    companion object {
        /** Offered in the player's quality menu (besides "Auto"). */
        val menu = listOf(P1080, P720, P480, P360, P240, P144)

        fun fromName(name: String?): VideoQuality? = entries.firstOrNull { it.name == name }

        /** The step for YouTube's name ("hd720"); null for "auto" and unknown names. */
        fun fromYoutubeName(name: String?): VideoQuality? = entries.firstOrNull { it.youtubeName == name }

        /** "720p" for YouTube's "hd720", or null when unknown. */
        fun labelOf(youtubeName: String?): String? = entries.firstOrNull { it.youtubeName == youtubeName }?.label

        /**
         * The quality to ask YouTube for, or null for YouTube's automatic choice:
         * - in the background only the lowest (video is not visible, audio stays the same, Q9),
         * - otherwise the lower of the user's choice and the mobile-data cap (data saver).
         */
        fun effective(userChoice: VideoQuality?, background: Boolean, meteredCap: VideoQuality?): VideoQuality? = when {
            background -> P144
            userChoice == null -> meteredCap
            meteredCap == null -> userChoice
            else -> if (userChoice.height <= meteredCap.height) userChoice else meteredCap
        }
    }
}
