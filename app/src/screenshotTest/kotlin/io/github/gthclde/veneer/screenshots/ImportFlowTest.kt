package io.github.gthclde.veneer.screenshots

import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.importer.ImportWriter
import io.github.gthclde.veneer.data.repo.WallClock
import io.github.gthclde.veneer.importer.ImportController
import io.github.gthclde.veneer.importer.ImportState
import io.github.gthclde.veneer.ui.ImportDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * The import through its machine (ImportState): a Takeout file is read, shows what was found,
 * Import writes it and shows the report; a file of another kind says nothing was found; a
 * failed write says so.
 * Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class ImportFlowTest : ScreenshotBase() {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun file(name: String, text: String): Uri = Uri.fromFile(File(context.cacheDir, name).apply { writeText(text) })

    /** Lets the main looper run the importer's answers until [done]. */
    private fun until(done: () -> Boolean) {
        repeat(40) {
            if (done()) return settle()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        settle()
        assertTrue("importer still at ${importer?.state}", done())
    }

    private var importer: ImportController? = null

    private fun shown(id: Int) = compose.onAllNodes(hasText(text(id), substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun aTakeoutFileIsFoundConfirmedAndWritten() {
        val world = world(fill = false)
        val importer = ImportController(context, ImportWriter(world.database, WallClock { 1L }), world.refresher).also { importer = it }
        compose.setContent { ImportDialog(importer) }
        importer.read(file("subscriptions.csv", "Channel Id,Channel Url,Channel Title\nUCimportOne0000000000000,http://www.youtube.com/channel/UCimportOne0000000000000,Import One\n"))
        until { importer.state !is ImportState.Reading }
        assertTrue("what was found: ${importer.state}", shown(R.string.import_found_takeout))

        compose.onNodeWithText(text(R.string.import_do)).performClick()
        until { importer.state is ImportState.Done }
        assertTrue(shown(R.string.import_done))
        assertEquals(1, runBlocking { world.subscriptions.observeSubscriptions().first() }.size)

        compose.onNodeWithText(text(R.string.import_close)).performClick()
        settle()
        assertEquals(ImportState.Idle, importer.state)
    }

    @Test fun anotherKindOfFileFindsNothing() {
        val world = world(fill = false)
        val importer = ImportController(context, ImportWriter(world.database, WallClock { 1L }), world.refresher).also { importer = it }
        compose.setContent { ImportDialog(importer) }
        importer.read(file("notes.txt", "just some notes\n"))
        until { importer.state !is ImportState.Reading }
        assertTrue(shown(R.string.import_nothing))
        assertEquals(0, runBlocking { world.subscriptions.observeSubscriptions().first() }.size)
    }

    @Test fun aFailedWriteSaysNothingWasChanged() {
        val world = world(fill = false)
        val importer = ImportController(context, ImportWriter(world.database, WallClock { 1L }), world.refresher).also { importer = it }
        compose.setContent { ImportDialog(importer) }
        importer.read(file("subscriptions.csv", "Channel Id,Channel Url,Channel Title\nUCimportOne0000000000000,http://www.youtube.com/channel/UCimportOne0000000000000,Import One\n"))
        until { importer.state !is ImportState.Reading }
        world.database.close()
        compose.onNodeWithText(text(R.string.import_do)).performClick()
        until { importer.state !is ImportState.Writing }
        assertEquals(ImportState.Failed(ImportState.Reason.WriteFailed), importer.state)
        assertTrue(shown(R.string.import_write_failed))
    }
}
