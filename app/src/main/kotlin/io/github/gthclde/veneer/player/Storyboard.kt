package io.github.gthclde.veneer.player

/**
 * YouTube's storyboards (issue #9): sprite sheets of small frames, for previews while dragging
 * the seek bar. Read from the player data's `storyboards.playerStoryboardSpecRenderer.spec`:
 *
 *     https://i.ytimg.com/sb/ID/storyboard3_L$L/$N.jpg?sqp=…|48#27#100#10#10#0#default#rs$…|80#45#…
 *
 * The URL template comes first, then one part per level: frame width, height, frame count,
 * columns, rows, milliseconds per frame (0: spread over the video), sheet name ($M = sheet
 * number) and signature. Level numbers ($L) count from 0 in that order.
 */
class Storyboard private constructor(private val template: String, val levels: List<Level>) {

    data class Level(
        val index: Int,
        val width: Int,
        val height: Int,
        val count: Int,
        val columns: Int,
        val rows: Int,
        val intervalMs: Long,
        val name: String,
        val signature: String?,
    )

    /** One frame: the sheet it is on and where on it. */
    data class Frame(val url: String, val column: Int, val row: Int, val level: Level)

    /** The largest level whose frames are at most [maxWidth] wide (the smallest otherwise). */
    fun level(maxWidth: Int = 180): Level? =
        levels.filter { it.width <= maxWidth }.maxByOrNull { it.width } ?: levels.minByOrNull { it.width }

    /** The frame at [positionMs] of a video [durationMs] long, or null when unknown. */
    fun frame(positionMs: Long, durationMs: Long, level: Level? = level()): Frame? {
        level ?: return null
        val interval = if (level.intervalMs > 0) level.intervalMs else if (durationMs > 0) (durationMs / level.count).coerceAtLeast(1) else return null
        val index = (positionMs.coerceAtLeast(0) / interval).toInt().coerceIn(0, level.count - 1)
        val perSheet = level.columns * level.rows
        val sheet = index / perSheet
        val cell = index % perSheet
        val url = template.replace("\$L", level.index.toString())
            .replace("\$N", level.name.replace("\$M", sheet.toString())) +
            (level.signature?.let { "&sigh=$it" } ?: "")
        return Frame(url, column = cell % level.columns, row = cell / level.columns, level = level)
    }

    companion object {
        fun parse(spec: String?): Storyboard? {
            if (spec.isNullOrBlank()) return null
            val parts = spec.split('|')
            val template = parts.first().takeIf { it.startsWith("https://") } ?: return null
            val levels = parts.drop(1).mapIndexedNotNull { i, part ->
                val f = part.split('#')
                if (f.size < 7) return@mapIndexedNotNull null
                Level(
                    index = i,
                    width = f[0].toIntOrNull() ?: return@mapIndexedNotNull null,
                    height = f[1].toIntOrNull() ?: return@mapIndexedNotNull null,
                    count = f[2].toIntOrNull()?.takeIf { it > 0 } ?: return@mapIndexedNotNull null,
                    columns = f[3].toIntOrNull()?.takeIf { it > 0 } ?: return@mapIndexedNotNull null,
                    rows = f[4].toIntOrNull()?.takeIf { it > 0 } ?: return@mapIndexedNotNull null,
                    intervalMs = f[5].toLongOrNull() ?: 0,
                    name = f[6],
                    signature = f.getOrNull(7)?.takeIf { it.isNotBlank() },
                )
            }
            return if (levels.isEmpty()) null else Storyboard(template, levels)
        }
    }
}
