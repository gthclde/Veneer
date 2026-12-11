package io.github.gthclde.veneer.screenshots

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.gthclde.veneer.R

/** One problem found on a screen; [key] is what the allow list matches. */
data class LayoutFinding(val screen: String, val check: String, val subject: String) {
    val key get() = "$screen | $check | $subject"
}

/**
 * Checks a screen for problems that a picture shows but nobody may look at (issue #73):
 * - app text (from the app's strings) cut off: by its own box ("…", lines left out), or at
 *   the side by the screen or a row too narrow for it, or hidden there altogether;
 * - a word broken in the middle at a line end, without a hyphen;
 * - a touch target smaller than 48 × 48 dp;
 * - something clickable without a text or label for TalkBack.
 *
 * Text that comes from YouTube (titles, names) may be shortened with "…" on purpose, so the
 * cut-off check only looks at text that matches one of the app's own strings.
 */
class LayoutChecks(context: Context, private val density: Density) {
    private val appTexts: List<Regex> = R.string::class.java.fields.mapNotNull { field ->
        val text = runCatching { context.resources.getString(field.getInt(null)) }.getOrNull()
        // A string that is little more than a placeholder would match any text.
        text?.takeIf { it.replace(PLACEHOLDER, "").count(Char::isLetter) >= 2 }?.let(::pattern)
    }

    private fun isAppText(text: String) = appTexts.any { it.matches(text) }

    /**
     * [roots]: the unmerged trees of the screen and of any open menu or dialog, the first being
     * the screen (its bounds are the window). [merged]: the clickable nodes as TalkBack sees them.
     */
    fun check(screen: String, roots: List<SemanticsNode>, merged: List<SemanticsNode>): List<LayoutFinding> {
        val screenBounds = roots.first().boundsInRoot
        val found = mutableListOf<LayoutFinding>()
        // [area]: what is visible of the nearest enclosing node, which is what clips this one.
        fun walk(node: SemanticsNode, area: Rect) {
            checkText(screen, node, area, found)
            checkTouchTarget(screen, node, screenBounds, found)
            // What a node clears for the screen reader is not on show either (the page under
            // the open player): the unmerged tree still lists it.
            if (node.config.isClearingSemantics) return
            val inner = node.boundsInRoot.takeUnless { it.isEmpty } ?: area
            node.children.forEach { walk(it, inner) }
        }
        roots.forEach { walk(it, screenBounds) }
        merged.forEach { checkLabel(screen, it, screenBounds, found) }
        return found.distinct()
    }

    private fun checkText(screen: String, node: SemanticsNode, area: Rect, found: MutableList<LayoutFinding>) {
        if (node.config.contains(SemanticsProperties.HideFromAccessibility)) return
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: return
        if (text.isBlank()) return
        val app = isAppText(text)
        val full = Rect(node.positionInRoot, node.size.toSize())
        val shown = node.boundsInRoot
        // Cut at the side: by the screen's edge or by a row too narrow for it (a tab row that
        // does not fit). Only where the text is within the visible height of what encloses it:
        // cut at the top or bottom is normal for lists that scroll.
        if (app && full.top >= area.top - 1 && full.bottom <= area.bottom + 1) {
            when {
                shown.isEmpty -> found += LayoutFinding(screen, "text hidden at the side", text)
                shown.width < full.width - 1 -> found += LayoutFinding(screen, "text cut at the side", text)
            }
        }
        if (shown.isEmpty) return
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.firstOrNull() ?: return
        if (app && isCut(layout)) found += LayoutFinding(screen, "text cut off", text)
        val laidOut = layout.layoutInput.text.text
        for (line in 0 until layout.lineCount - 1) {
            if (layout.isLineEllipsized(line)) break
            // The line's end including the space it was broken at: a letter on both sides of
            // the break means the word itself was split.
            val end = layout.getLineEnd(line)
            if (end <= 0 || end >= laidOut.length) continue
            if (laidOut[end - 1].isLetter() && laidOut[end].isLetter()) {
                found += LayoutFinding(screen, "word broken", laidOut.substring(0, end).takeLastWhile { it.isLetter() } + "/" + laidOut.substring(end).takeWhile { it.isLetter() })
            }
        }
    }

    /**
     * Shortened with "…", more lines than allowed, or a line wider (or the text taller) than
     * its box by more than rounding.
     */
    private fun isCut(layout: TextLayoutResult): Boolean {
        val lines = 0 until layout.lineCount
        return lines.any { layout.isLineEllipsized(it) } ||
            layout.multiParagraph.didExceedMaxLines ||
            // Without a width limit nothing can stick out sideways (and the line positions,
            // far out at half of "infinity", are too coarse to compare).
            (layout.layoutInput.constraints.hasBoundedWidth && lines.any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 2f }) ||
            layout.multiParagraph.height - layout.size.height > 2f
    }

    private fun checkTouchTarget(screen: String, node: SemanticsNode, screen0: Rect, found: MutableList<LayoutFinding>) {
        if (node.isHidden() || !node.config.contains(SemanticsActions.OnClick)) return
        if (!node.isWhollyOn(screen0)) return
        val touch = node.touchBoundsInRoot
        val minPx = with(density) { MIN_TOUCH_DP.dp.toPx() } - 1
        if (touch.width < minPx || touch.height < minPx) {
            val w = with(density) { touch.width.toDp().value.toInt() }
            val h = with(density) { touch.height.toDp().value.toInt() }
            found += LayoutFinding(screen, "touch target ${w}x$h dp", describe(node))
        }
    }

    private fun checkLabel(screen: String, node: SemanticsNode, screen0: Rect, found: MutableList<LayoutFinding>) {
        if (node.isHidden() || !node.config.contains(SemanticsActions.OnClick) || !node.isWhollyOn(screen0)) return
        val config = node.config
        val labelled = config.getOrNull(SemanticsProperties.Text)?.any { it.text.isNotBlank() } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.isNotBlank() } == true ||
            config.getOrNull(SemanticsProperties.EditableText)?.text?.isNotBlank() == true ||
            config.getOrNull(SemanticsActions.OnClick)?.label?.isNotBlank() == true
        if (!labelled) found += LayoutFinding(screen, "clickable without a label", "at ${position(node)}")
    }

    private fun SemanticsNode.isHidden() =
        config.contains(SemanticsProperties.HideFromAccessibility) ||
            boundsInRoot.isEmpty

    /** Partly scrolled out of view: its size there says nothing. */
    private fun SemanticsNode.isWhollyOn(screen0: Rect): Boolean {
        val b = boundsInRoot
        return b.width >= size.width - 1 && b.height >= size.height - 1 && b.top >= screen0.top && b.bottom <= screen0.bottom
    }

    private fun describe(node: SemanticsNode): String {
        val c = node.config
        val label = c.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
            ?: c.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            ?: node.children.firstNotNullOfOrNull { child ->
                child.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                    ?: child.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            }
        return label ?: "unlabelled at ${position(node)}"
    }

    private fun position(node: SemanticsNode): String = with(density) {
        val b = node.boundsInRoot
        "${b.left.toDp().value.toInt()},${b.top.toDp().value.toInt()} dp"
    }

    private companion object {
        const val MIN_TOUCH_DP = 48
        val PLACEHOLDER = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[sdfx]")

        /** A string resource as a pattern: its placeholders (%1$s, %d) match anything. */
        fun pattern(text: String): Regex {
            val parts = text.split(PLACEHOLDER)
            return Regex(parts.joinToString(".*") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL)
        }
    }
}
