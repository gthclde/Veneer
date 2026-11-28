package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryboardTest {
    private val spec = "https://i.ytimg.com/sb/abcdefghijk/storyboard3_L\$L/\$N.jpg?sqp=xyz" +
        "|48#27#100#10#10#0#default#rs\$A" +
        "|80#45#300#10#10#2000#M\$M#rs\$B" +
        "|160#90#300#5#5#2000#M\$M#rs\$C"

    @Test
    fun `picks the largest level up to the wanted width`() {
        val board = Storyboard.parse(spec)!!
        assertEquals(3, board.levels.size)
        assertEquals(160, board.level(180)!!.width)
        assertEquals(80, board.level(100)!!.width)
        assertEquals(48, board.level(10)!!.width)
    }

    @Test
    fun `finds sheet and tile for a position`() {
        val board = Storyboard.parse(spec)!!
        // 160x90 level: 2 s per frame, 25 frames per sheet. 61 s is frame 30: sheet 1, tile 5.
        val frame = board.frame(positionMs = 61_000, durationMs = 600_000)!!
        assertEquals("https://i.ytimg.com/sb/abcdefghijk/storyboard3_L2/M1.jpg?sqp=xyz&sigh=rs\$C", frame.url)
        assertEquals(0, frame.column)
        assertEquals(1, frame.row)
    }

    @Test
    fun `level without interval spreads its frames over the video`() {
        val board = Storyboard.parse(spec)!!
        val level0 = board.levels.first()
        // 100 frames over 1000 s: 10 s each; 255 s is frame 25: column 5, row 2 of "default".
        val frame = board.frame(positionMs = 255_000, durationMs = 1_000_000, level = level0)!!
        assertEquals("https://i.ytimg.com/sb/abcdefghijk/storyboard3_L0/default.jpg?sqp=xyz&sigh=rs\$A", frame.url)
        assertEquals(5, frame.column)
        assertEquals(2, frame.row)
        // Past the end stays on the last frame.
        assertEquals(9, board.frame(positionMs = 5_000_000, durationMs = 1_000_000, level = level0)!!.row)
    }

    @Test
    fun `nothing usable`() {
        assertNull(Storyboard.parse(null))
        assertNull(Storyboard.parse("not a spec"))
        assertNull(Storyboard.parse("https://i.ytimg.com/sb/x/\$N.jpg|bad"))
    }
}
