package io.github.gthclde.veneer.screenshots

/**
 * Layout findings that already have an issue, so the check stays green until they are fixed
 * and only new ones fail it (issue #73). Each entry: a pattern for "screen | check | subject"
 * (screen is "<en|de>/<name>") and the issue that tracks it. Remove an entry once its issue
 * is fixed; the report then shows if it comes back.
 */
object KnownLayoutFindings {
    private val known: List<Pair<Regex, Int>> = listOf(
        // By design (issue #51): with large fonts the home tabs do not fit, so the row scrolls
        // and fades out at the edge. The check sees the tab at the edge as cut.
        Regex(".*/50_home_tabs_large_font \\| text (cut|hidden) at the side \\| .*") to 51,
        // The same at twice the font size (issue #64).
        Regex(".*/54_feed_font_200 \\| text (cut|hidden) at the side \\| .*") to 51,
        // Links inside a text (LinkAnnotation, issue #95) are clickable nodes that carry no
        // text of their own in Compose's semantics tree; screen reader check pending in #63.
        Regex(".*/4[12]_player_description_.* \\| clickable without a label \\| .*") to 63,
        Regex(".*/7[67]_about_.* \\| clickable without a label \\| .*") to 63,
        // By design: a web address longer than the line, which ends in a revision's hash.
        Regex(".*/76_about_notice \\| word broken \\| [a-f]+/[a-f]+") to 34,
    )

    fun covers(finding: LayoutFinding): Boolean = known.any { (pattern, _) -> pattern.matches(finding.key) }
}
