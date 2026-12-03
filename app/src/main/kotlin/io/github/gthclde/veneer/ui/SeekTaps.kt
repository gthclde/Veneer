package io.github.gthclde.veneer.ui

/**
 * Double-tap seeking that adds up (owner's request, like YouTube's web player): a double tap
 * on the left or right half starts it with one step, and every further tap while it runs adds
 * a step in its own direction. Six quick taps on the left are 5 steps back. The caller skips
 * the sum once the taps stop ([finish]). Times are in milliseconds, from any clock.
 */
class SeekTaps(private val stepSeconds: Double, private val doubleTapMs: Long) {
    /** Taps count as steps (a double tap came first). */
    var seeking = false
        private set

    /** The seconds to skip so far; negative is back. */
    var seconds = 0.0
        private set

    private var lastSingleTapAt: Long? = null

    /**
     * A tap on the right half ([forward]) or the left. True when it counts as a step; false
     * for an ordinary tap, which the caller acts on only if no second tap follows in time.
     */
    fun tap(forward: Boolean, nowMs: Long): Boolean {
        val step = if (forward) stepSeconds else -stepSeconds
        if (seeking) {
            seconds += step
            return true
        }
        val previous = lastSingleTapAt
        if (previous != null && nowMs - previous <= doubleTapMs) {
            lastSingleTapAt = null
            seeking = true
            seconds = step
            return true
        }
        lastSingleTapAt = nowMs
        return false
    }

    /** The taps stopped: returns the seconds to skip and starts over. */
    fun finish(): Double {
        val sum = seconds
        seeking = false
        seconds = 0.0
        lastSingleTapAt = null
        return sum
    }
}
