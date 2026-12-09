package io.github.gthclde.veneer.screenshots

/**
 * Layout findings that already have an issue, so the check stays green until they are fixed
 * and only new ones fail it (issue #73). Each entry: a pattern for "screen | check | subject"
 * (screen is "<en|de>/<name>") and the issue that tracks it. Remove an entry once its issue
 * is fixed; the report then shows if it comes back.
 */
object KnownLayoutFindings {
    private val known: List<Pair<Regex, Int>> = listOf(
        // The home tab row does not fit: Playlists is hidden (English) or cut to "Play"
        // (German), and on the right-hand tabs Feed is cut or scrolled away.
        Regex(".* \\| text (cut|hidden) at the side \\| (Playlists|Feed)") to 51,
        // With the incognito marker in the top row, even fewer tabs fit.
        Regex(".*/48_history_incognito \\| text (cut|hidden) at the side \\| .*") to 51,
        // Links inside a text (LinkAnnotation, issue #95) are clickable nodes that carry no
        // text of their own in Compose's semantics tree; screen reader check pending in #63.
        Regex(".*/4[12]_player_description_.* \\| clickable without a label \\| .*") to 63,
    )

    fun covers(finding: LayoutFinding): Boolean = known.any { (pattern, _) -> pattern.matches(finding.key) }
}
