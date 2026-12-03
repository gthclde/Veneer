package io.github.gthclde.veneer.web

/**
 * The number in YouTube's viewer wording, which comes only as text in the page language and
 * often rounded: "8.3K watching", "8.3 thousand watching", "8.253 aktive Zuschauer",
 * "8,2 k spectateurs", "1.8万 人が視聴中". Good enough to sort by and to write again in the
 * app's own short form; null when no number is found.
 */
object ViewerCount {
    private val number = Regex("""(\d+(?:[.,\s  ']\d+)*)\s*(\p{L}+)?""")

    /** Short number words, lower case, as YouTube writes them in the common languages. */
    private val words = mapOf(
        "k" to 1e3, "thousand" to 1e3, "tsd" to 1e3, "mille" to 1e3, "mil" to 1e3, "mila" to 1e3,
        "tys" to 1e3, "тыс" to 1e3, "bin" to 1e3,
        "m" to 1e6, "million" to 1e6, "millions" to 1e6, "mio" to 1e6, "mln" to 1e6, "mi" to 1e6,
        "млн" to 1e6, "b" to 1e9, "billion" to 1e9, "mrd" to 1e9, "md" to 1e9,
    )

    /** CJK units, written right after the number and followed by more text ("1.8万人"). */
    private val units = mapOf('万' to 1e4, '萬' to 1e4, '만' to 1e4, '천' to 1e3, '億' to 1e8, '亿' to 1e8, '억' to 1e8)

    fun parse(text: String?): Long? {
        val match = number.find(text ?: return null) ?: return null
        val digits = match.groupValues[1]
        val word = match.groupValues[2]
        val factor = words[word.lowercase()] ?: word.firstOrNull()?.let(units::get)
        return if (factor == null) {
            // A whole number; dots, commas and spaces only group its digits ("8.253", "8 253").
            digits.filter(Char::isDigit).toLongOrNull()
        } else {
            // A short number: its last dot or comma is the decimal separator ("8.3", "8,2").
            val separator = digits.indexOfLast { it == '.' || it == ',' }
            val whole = (if (separator < 0) digits else digits.substring(0, separator)).filter(Char::isDigit)
            val fraction = if (separator < 0) "" else digits.substring(separator + 1).filter(Char::isDigit)
            "$whole.${fraction.ifEmpty { "0" }}".toDoubleOrNull()?.let { (it * factor).toLong() }
        }
    }
}
