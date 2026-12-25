package io.github.gthclde.veneer.screenshots

import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.backup.BackupWriter
import io.github.gthclde.veneer.data.repo.WallClock
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.exporter.ExportState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

/** The export in the app (issue #28): the file really holds the data and the settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class ExportFlowTest : ScreenshotBase() {
    private val context get() = RuntimeEnvironment.getApplication()
    private val target get() = File(context.filesDir, "backup.zip")
    private lateinit var exporter: ExportController

    private fun start(): SampleWorld {
        val world = world()
        exporter = ExportController(context, BackupWriter(world.database), world.settings::stored, WallClock { 7L })
        show(world, exporter = exporter)
        return world
    }

    private fun export() {
        exporter.write(Uri.fromFile(target))
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idle()
            if (exporter.state == ExportState.Writing) Thread.sleep(50)
        }
        settle()
    }

    private fun shown(id: Int) = compose.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isNotEmpty()

    @Test fun theFileHoldsTheDataAndTheSettings() {
        val world = start()
        world.settings.hideWatched = true
        world.settings.adapterLastCheck = 123
        export()
        assertTrue("${exporter.state}", shown(R.string.export_done))
        val root = ZipFile(target).use { zip ->
            assertEquals(listOf(ExportController.ENTRY), zip.entries().asSequence().map { it.name }.toList())
            Json.parseToJsonElement(zip.getInputStream(zip.getEntry(ExportController.ENTRY)).readBytes().decodeToString()).jsonObject
        }
        assertEquals(JsonPrimitive(7), root["created_at"])
        val tables = root.getValue("tables").jsonObject
        assertEquals(world.channels.map { JsonPrimitive(it.id) }.toSet(), tables.getValue("subscriptions").jsonArray.map { it.jsonObject["channel_id"] }.toSet())
        assertTrue(tables.getValue("watch_history").jsonArray.isNotEmpty())
        val settings = root.getValue("settings").jsonObject
        assertEquals(JsonPrimitive(true), settings["hide_watched"])
        assertFalse("a note about this phone", "adapter_last_check" in settings)
        assertFalse("nothing stays behind in the app", File(context.cacheDir, "export/backup.zip").exists())

        compose.onNodeWithText(text(R.string.import_close)).performClick()
        settle()
        assertEquals(ExportState.Idle, exporter.state)
    }

    @Test fun aPlaceThatCannotBeWrittenSaysSo() {
        start()
        target.mkdirs()
        export()
        assertEquals(ExportState.Failed, exporter.state)
        assertTrue(shown(R.string.export_failed))
    }

    @Test fun aFailureBeforeWritingLeavesAnOlderBackupAlone() {
        val world = start()
        target.writeText("older backup")
        world.database.close()
        export()
        assertEquals(ExportState.Failed, exporter.state)
        assertEquals("older backup", target.readText())
    }
}
