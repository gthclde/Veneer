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

    /** The next lower step, or this one when it is the lowest. */
    fun below(): VideoQuality = entries.getOrElse(ordinal + 1) { this }

    companion object {
        val highest = P2160
        val lowest = P144

        fun fromName(name: String?): VideoQuality? = entries.firstOrNull { it.name == name }

        /** The step for YouTube's name ("hd720"); null for "auto" and unknown names. */
        fun fromYoutubeName(name: String?): VideoQuality? = entries.firstOrNull { it.youtubeName == name }

        /** "720p" for YouTube's "hd720", or null when unknown. */
        fun labelOf(youtubeName: String?): String? = entries.firstOrNull { it.youtubeName == youtubeName }?.label
    }
}
