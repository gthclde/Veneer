package io.github.gthclde.veneer.screenshots

import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.backup.BackupMerger
import io.github.gthclde.veneer.data.backup.BackupWriter
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.exporter.ExportState
import io.github.gthclde.veneer.player.HomeTab
import io.github.gthclde.veneer.player.LiveOrder
import io.github.gthclde.veneer.player.RepeatMode
import io.github.gthclde.veneer.player.ThemeMode
import io.github.gthclde.veneer.player.VideoQuality
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun controller(world: SampleWorld) =
        ImportController(context, ImportWriter(world.database, WallClock { 1L }), BackupMerger(world.database), world.refresher, world.settings::restore).also { importer = it }

    /** A backup of the sample data with some settings changed, as the app writes it. */
    private fun backup(): Uri {
        val source = world()
        source.settings.hideWatched = true
        source.settings.subtitleLanguage = "de"
        source.settings.tabOrder = listOf(HomeTab.History) + (HomeTab.entries - HomeTab.History)
        source.settings.remoteAdapterUpdates = true
        val target = File(context.cacheDir, "backup.zip")
        val exporter = ExportController(context, BackupWriter(source.database), source.settings::stored, WallClock { 7L })
        exporter.write(Uri.fromFile(target))
        until { exporter.state !is ExportState.Writing }
        assertTrue("${exporter.state}", exporter.state is ExportState.Done)
        return Uri.fromFile(target)
    }

    private fun importBackup(useSettings: Boolean): SampleWorld {
        val file = backup()
        val world = world(fill = false)
        // The settings are one file for the whole test: what this phone has instead.
        world.settings.hideWatched = false
        world.settings.subtitleLanguage = null
        world.settings.tabOrder = HomeTab.entries
        world.settings.remoteAdapterUpdates = false
        world.settings.showShorts = false
        val importer = controller(world)
        compose.setContent { ImportDialog(importer) }
        importer.read(file)
        until { importer.state !is ImportState.Reading }
        assertTrue("what was found: ${importer.state}", shown(R.string.import_found_veneer))
        if (useSettings) compose.onNodeWithText(text(R.string.import_use_settings), substring = true).performClick()
        settle()
        compose.onNodeWithText(text(R.string.import_do)).performClick()
        until { importer.state !is ImportState.Writing }
        assertTrue("${importer.state}", importer.state is ImportState.Done)
        assertTrue(runBlocking { world.subscriptions.observeSubscriptions().first() }.isNotEmpty())
        return world
    }

    @Test fun aBackupComesBackAndLeavesTheSettingsAlone() {
        val settings = importBackup(useSettings = false).settings
        assertFalse(settings.hideWatched)
        assertNull(settings.subtitleLanguage)
        assertFalse(settings.showShorts)
    }

    @Test fun aBackupBringsItsSettingsWhenTicked() {
        val settings = importBackup(useSettings = true).settings
        assertTrue(settings.hideWatched)
        assertEquals("de", settings.subtitleLanguage)
        assertEquals(HomeTab.History, settings.tabOrder.first())
        assertTrue("not in the backup: the default", settings.showShorts)
        assertFalse("consent is given on the phone itself", settings.remoteAdapterUpdates)
        assertEquals(1, settings.restores)
    }

    @Test fun everyStoredSettingComesBack() {
        val settings = world(fill = false).settings
        settings.watchHistoryEnabled = false; settings.resumePlaybackEnabled = false; settings.searchHistoryEnabled = false
        settings.tabOrder = HomeTab.entries.reversed(); settings.drawInBackground = true; settings.preferOriginalAudio = false
        settings.preferredAudioLanguage = "de"; settings.remoteSuggestions = false; settings.qualityAuto = false
        settings.lowerQualityInBackground = false; settings.stayPausedAfterInterruption = false
        settings.maxQuality = VideoQuality.entries[1]; settings.maxQualityMobile = VideoQuality.entries[2]
        settings.showShorts = false; settings.hideShortsInSearch = true; settings.themeMode = ThemeMode.DARK; settings.hideWatched = true; settings.showStreams = false
        settings.liveOrder = LiveOrder.Oldest; settings.subtitleLanguage = "pt-BR"; settings.autoGeneratedSubtitles = false
        settings.repeatMode = RepeatMode.entries.last()
        val stored = settings.stored().mapValues { it.value!! }
        settings.restore(emptyMap())
        assertEquals("all back to the defaults", emptySet<String>(), settings.stored().keys - setOf("theme"))
        settings.restore(stored)
        assertEquals(stored, settings.stored())
        // Wrong kinds and odd values do no harm.
        settings.restore(stored.mapValues { 5L } + mapOf("subtitle_language" to "\"; alert(1)", "theme" to "PINK"))
        assertNull(settings.subtitleLanguage)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
    }

    @Test fun aBackupOfANewerVersionIsRefused() {
        val importer = controller(world(fill = false))
        compose.setContent { ImportDialog(importer) }
        importer.read(file("veneer-backup.json", """{"format":"veneer-backup","version":99,"tables":{}}"""))
        until { importer.state !is ImportState.Reading }
        assertTrue(shown(R.string.import_newer_version))
    }

    private fun shown(id: Int) = compose.onAllNodes(hasText(text(id), substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun aTakeoutFileIsFoundConfirmedAndWritten() {
        val world = world(fill = false)
        val importer = controller(world)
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
        val importer = controller(world)
        compose.setContent { ImportDialog(importer) }
        importer.read(file("notes.txt", "just some notes\n"))
        until { importer.state !is ImportState.Reading }
        assertTrue(shown(R.string.import_nothing))
        assertEquals(0, runBlocking { world.subscriptions.observeSubscriptions().first() }.size)
    }

    @Test fun aFailedWriteSaysNothingWasChanged() {
        val world = world(fill = false)
        val importer = controller(world)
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
