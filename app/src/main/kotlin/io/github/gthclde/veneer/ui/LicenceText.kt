package io.github.gthclde.veneer.ui

/** The licence texts inside the app. Each is a plain text file among its assets. */
enum class LicenceText(val asset: String) {
    VENEER("licences/LICENSE"),
    NOTICE("licences/NOTICE"),
    UBLOCK("extensions/ublock/LICENSE.txt"),
}

/** Lines at least this long were wrapped by hand, so the next line continues the sentence. */
private const val WRAPPED_FROM = 55

/**
 * The paragraphs of a text that was wrapped by hand for a wide screen: full lines are joined,
 * so they wrap at the phone's width instead. A line after a short one (titles) or
 * after a web address, and an entry of a list start their own line.
 */
fun licenceParagraphs(text: String): List<String> =
    text.replace("\r\n", "\n").replace('\u000c', '\n').split(Regex("\n[ \t]*\n")).mapNotNull { block ->
        val out = StringBuilder()
        var ended = false
        for (line in block.lines()) {
            val words = line.trim()
            if (words.isEmpty()) continue
            if (out.isNotEmpty()) out.append(if (ended || words.startsWith("- ")) '\n' else ' ')
            out.append(words)
            ended = line.trimEnd().length < WRAPPED_FROM || words.substringAfterLast(' ').startsWith("https://")
        }
        out.toString().ifEmpty { null }
    }
