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

        /**
         * The step a picture of [width] x [height] belongs to: the lowest one whose 16:9 frame
         * holds it, in either direction (854x480 is 480p, 1920x800 is 1080p, 720x1280 is
         * 720p). Null without a picture.
         */
        fun ofPicture(width: Int, height: Int): VideoQuality? {
            if (width <= 0 || height <= 0) return null
            val long = maxOf(width, height)
            val short = minOf(width, height)
            return entries.lastOrNull { short <= it.height + SLACK && long <= it.height * 16 / 9 + SLACK } ?: highest
        }

        /** Encoders round to even sizes (854 for 853.3). */
        private const val SLACK = 8

        /** "720p" for YouTube's "hd720", or null when unknown. */
        fun labelOf(youtubeName: String?): String? = entries.firstOrNull { it.youtubeName == youtubeName }?.label
    }
}
