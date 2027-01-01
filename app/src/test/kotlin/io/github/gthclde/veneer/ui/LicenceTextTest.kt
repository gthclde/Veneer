package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenceTextTest {
    /** The repository's root; tests run in the module's folder. */
    private val root = File("..").canonicalFile

    @Test fun fullLinesAreJoinedAndShortOnesStay() {
        val text = """
            |            GNU GENERAL PUBLIC LICENSE
            |              Version 3, 29 June 2007
            |
            |  The GNU General Public License is a free, copyleft license for
            |software and other kinds of works.
            |
            |
            |- One
            |- Two
        """.trimMargin()
        assertEquals(
            listOf(
                "GNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007",
                "The GNU General Public License is a free, copyleft license for software and other kinds of works.",
                "- One\n- Two",
            ),
            licenceParagraphs(text),
        )
    }

    /** `NOTICE` links the exact source of what the app contains: a version bump has to update it. */
    @Test fun noticeNamesTheVersionsInUse() {
        val versions = root.resolve("gradle/libs.versions.toml").readText()
        val notice = root.resolve("NOTICE").readText()
        fun version(name: String) = Regex("(?m)^$name = \"([^\"]+)\"").find(versions)!!.groupValues[1]
        assertTrue("- GeckoView ${version("geckoview")}," in notice)
        assertTrue("- uBlock Origin ${version("ublock")}," in notice)
        assertTrue("https://github.com/gorhill/uBlock/tree/${version("ublock")}\n" in notice)
    }
}
