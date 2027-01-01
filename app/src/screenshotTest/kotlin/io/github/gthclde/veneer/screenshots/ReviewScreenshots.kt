package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.longClick
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.VideoQuality
import io.github.gthclde.veneer.ui.toEntity
import kotlinx.coroutines.runBlocking
import io.github.gthclde.veneer.adapter.AdapterUpdates
import io.github.gthclde.veneer.data.backup.BackupMerger
import io.github.gthclde.veneer.data.backup.BackupWriter
import io.github.gthclde.veneer.data.importer.ImportWriter
import io.github.gthclde.veneer.importer.ImportController
import io.github.gthclde.veneer.importer.ImportState
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.exporter.ExportState
import androidx.compose.ui.test.performScrollTo
import io.github.gthclde.veneer.player.Phase
import io.github.gthclde.veneer.player.PlayQueue
import io.github.gthclde.veneer.player.QueueItem
import io.github.gthclde.veneer.player.RepeatMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onLast
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch

/**
 * Every screen of the app, in each language, for reviewing the design (not for the stores:
 * the search, channel, playlist and comment pages show saved real YouTube pages). Run with
 * -Pveneer.screenshots=true --tests '*Review*'; the pictures go to app/build/review-screenshots.
 */
abstract class ReviewScreenshots(private val language: String) : ScreenshotBase() {
    private val dir get() = File(System.getProperty("veneer.reviewDir")!!, language)

    private fun home(dark: Boolean = true, fixtures: Boolean = false) = world(fixtures = fixtures).also { show(it, dark) }

    @Test fun feed() {
        val world = world()
        play(world)
        show(world)
        back()
        capture(dir, "01_feed_mini_player")
    }

    @Test fun feedLight() { home(dark = false); capture(dir, "02_feed_light") }

    @Test fun feedStreams() {
        home()
        compose.onNodeWithText(text(R.string.feed_streams_tab), substring = true).performClick()
        capture(dir, "03_feed_streams")
    }

    @Test fun feedMenu() {
        home()
        compose.onAllNodesWithContentDescription(text(R.string.video_more))[0].performClick()
        capture(dir, "04_feed_menu")
    }

    @Test fun videoMenu() {
        home()
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription(text(R.string.video_more)).fetchSemanticsNodes().size > 1 }
        compose.onAllNodesWithContentDescription(text(R.string.video_more))[1].performClick()
        capture(dir, "05_video_menu")
    }

    @Test fun player() {
        val world = world()
        play(world, withComments = true)
        show(world)
        revealControls()
        capture(dir, "06_player")
    }

    /** A finger on the seek bar: the time (and the frame, where a video has them) above it. */
    @Test fun playerSeeking() {
        val world = world()
        play(world)
        show(world)
        revealControls()
        val y = compose.onNodeWithContentDescription(text(R.string.player_seek_bar)).fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { down(Offset(width * 0.3f, y)); moveTo(Offset(width * 0.6f, y)) }
        compose.mainClock.advanceTimeBy(500)
        capture(dir, "51_player_seeking")
        compose.onRoot().performTouchInput { up() }
    }

    /** Issue #95: links and timestamps in the description, shown in full. */
    @Test fun playerDescriptionLinks() {
        val world = world()
        play(world, description = SAMPLE_DESCRIPTION_WITH_LINKS)
        show(world)
        settle()
        compose.onAllNodes(hasText(text(R.string.details_show_more))).onFirst().performClick()
        settle()
        compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipe(Offset(centerX, bottom * 0.8f), Offset(centerX, bottom * 0.45f), durationMillis = 600) }
        settle()
        capture(dir, "41_player_description_links")
    }

    /** A long press selects a word, with Android's handles and copy menu. */
    @Test fun playerDescriptionSelected() {
        val world = world()
        play(world, description = SAMPLE_DESCRIPTION_WITH_LINKS)
        show(world)
        settle()
        compose.onNodeWithText("How the backyard", substring = true).performTouchInput { longClick(Offset(60f, 10f)) }
        settle()
        capture(dir, "42_player_description_selected")
    }

    /** The quality menu with Auto: YouTube chooses, up to the highest quality picked. */
    @Test fun playerQualityAuto() {
        val world = world()
        openQualityMenu(world, playing = VideoQuality.P720)
        capture(dir, "43_player_quality_auto")
    }

    /** Auto off on mobile data: the mobile maximum is what plays. */
    @Test fun playerQualityFixedOnMobileData() {
        val world = world()
        world.metered.value = true
        world.player.setQualityAuto(false)
        world.player.setQualityMax(VideoQuality.P480)
        openQualityMenu(world, playing = VideoQuality.P480)
        capture(dir, "44_player_quality_fixed_mobile")
    }

    private fun openQualityMenu(world: SampleWorld, playing: VideoQuality) {
        play(world)
        val state = world.player.state.value
        world.player.showForScreenshot(
            state.copy(
                qualityAuto = world.settings.qualityAuto,
                qualityMax = if (world.metered.value) world.settings.maxQualityMobile else world.settings.maxQuality,
                qualityOnMobile = world.metered.value,
                playingQuality = playing.label,
                playingLevel = playing,
                availableQualities = VideoQuality.entries.filter { it.height <= 1080 },
            ),
        )
        show(world)
        settle()
        revealControls()
        compose.onNodeWithText(playing.label, substring = true).performClick()
        compose.mainClock.advanceTimeBy(500)
    }

    @Test fun playerScrolled() {
        val world = world()
        play(world, withComments = true)
        show(world)
        compose.onNodeWithText(text(R.string.details_show_more)).performClick()
        compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }
        capture(dir, "07_player_scrolled")
    }

    @Test fun playerLight() {
        val world = world()
        play(world, withComments = true)
        show(world, dark = false)
        revealControls()
        capture(dir, "08_player_light")
    }

    @Test fun comments() {
        val world = world(fixtures = true)
        play(world, withComments = true)
        show(world)
        compose.onNodeWithText(text(R.string.comments_title)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("@SanDiegoZoo")).fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(1_000)
        capture(dir, "09_comments")
    }

    /** GIFs below and instead of a comment's text, and one shown large (issue #174). */
    @Test fun commentGifs() {
        SampleAnswers.gifComments = true
        try {
            val world = world(fixtures = true)
            play(world, withComments = true)
            show(world)
            compose.onNodeWithText(text(R.string.comments_title)).performClick()
            val gif = hasContentDescription(text(R.string.comments_gif), substring = true)
            compose.waitUntil(5_000) { compose.onAllNodes(gif, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.mainClock.advanceTimeBy(1_000)
            capture(dir, "72_comment_gifs")
            compose.onAllNodes(gif).onFirst().performClick()
            compose.mainClock.advanceTimeBy(1_000)
            capture(dir, "73_comment_gif_large")
        } finally {
            SampleAnswers.gifComments = false
        }
    }

    @Test @Config(qualifiers = "+land") fun landscape() {
        val world = world()
        play(world)
        show(world, landscape = true)
        revealControls()
        capture(dir, "10_player_fullscreen_controls")
    }

    @Test fun subscriptions() {
        home()
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        capture(dir, "11_subscriptions")
    }

    @Test fun history() {
        home()
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        settle()
        capture(dir, "12_history")
    }

    @Test fun playlists() {
        home()
        compose.onNodeWithText(text(R.string.tab_playlists)).performClick()
        settle()
        capture(dir, "13_playlists")
    }

    @Test fun playlist() {
        home()
        compose.onNodeWithText(text(R.string.tab_playlists)).performClick()
        compose.onNodeWithText("Weekend projects").performClick()
        settle()
        capture(dir, "14_playlist")
    }

    @Test fun newPlaylist() {
        home()
        compose.onNodeWithText(text(R.string.tab_playlists)).performClick()
        compose.onNodeWithText(text(R.string.playlist_new)).performClick()
        capture(dir, "15_new_playlist_dialog")
    }

    @Test fun addToPlaylist() {
        val world = world()
        play(world)
        show(world)
        compose.onNodeWithContentDescription(text(R.string.playlist_add_to)).performClick()
        capture(dir, "16_add_to_playlist")
    }

    /** More playlists than fit: the list shows that it goes on, at the top and in the middle. */
    @Test fun addToPlaylistMany() {
        val world = world()
        runBlocking { (1..12).forEach { world.playlists.createWith("Playlist $it", listOf(world.playing)) } }
        play(world)
        show(world)
        compose.onNodeWithContentDescription(text(R.string.playlist_add_to)).performClick()
        settle()
        capture(dir, "69_add_to_playlist_many")
        compose.onNodeWithText("Playlist 11").performTouchInput { swipeUp(startY = 0f, endY = -400f) }
        settle()
        capture(dir, "70_add_to_playlist_scrolled")
    }

    /** A choice in the settings with more options than fit. */
    @Test fun settingsLanguages() {
        home()
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.settings_audio_language)).performScrollTo().performClick()
        settle()
        capture(dir, "71_settings_languages")
    }

    @Test fun remotePlaylist() {
        home(fixtures = true)
        compose.onNodeWithText(text(R.string.tab_playlists)).performClick()
        compose.onNodeWithText("Space basics, start here").performClick()
        settle()
        capture(dir, "17_youtube_playlist")
    }

    @Test fun channel() {
        home(fixtures = true)
        openSampleChannel()
        capture(dir, "18_channel")
    }

    /** The header's counts behind icons, as YouTube sends them to some channels. */
    @Test fun channelIconCounts() {
        SampleAnswers.iconCounts = true
        try {
            home(fixtures = true)
            openSampleChannel()
            compose.onNodeWithContentDescription("25.8 million subscribers").assertIsDisplayed()
            capture(dir, "60_channel_icon_counts")
        } finally {
            SampleAnswers.iconCounts = false
        }
    }

    /** Issue #93: a video hidden from the feed stays on its channel page, dimmed. */
    @Test fun channelHidden() {
        val world = home(fixtures = true)
        val videos = sampleChannelVideos()
        runBlocking {
            world.subscriptions.hideFromFeed(videos[1].id)
            world.history.markWatched(videos[2].toEntity())
        }
        openSampleChannel()
        capture(dir, "38_channel_hidden")
    }

    /** The feed's swipes on a channel page: left on a hidden video shows it in the feed again. */
    @Test fun channelSwipeUnhide() {
        val world = home(fixtures = true)
        val videos = sampleChannelVideos()
        runBlocking { world.subscriptions.hideFromFeed(videos[1].id) }
        openSampleChannel()
        swipeRow(videos[1].title, -0.4f, release = false)
        capture(dir, "39_channel_swipe_unhide")
    }

    @Test fun channelSwipeWatched() {
        home(fixtures = true)
        val videos = sampleChannelVideos()
        openSampleChannel()
        swipeRow(videos[0].title, 0.4f, release = false)
        capture(dir, "40_channel_swipe_watched")
    }

    @Test fun search() {
        home()
        compose.onNodeWithText(text(R.string.search_hint)).performClick()
        capture(dir, "19_search")
    }

    @Test fun searchResults() {
        home(fixtures = true)
        compose.onNodeWithText(text(R.string.search_hint)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("kurzgesagt")
        compose.onNode(hasSetTextAction()).performImeAction()
        settle()
        capture(dir, "20_search_results")
        compose.onNodeWithText(text(R.string.search_hide_shorts)).performClick()
        settle()
        capture(dir, "67_search_without_shorts")
    }

    @Test fun settingsTop() {
        home()
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        capture(dir, "21_settings_1")
    }

    @Test fun settingsMiddle() = settingsPage(1, "22_settings_2")
    @Test fun settingsLower() = settingsPage(2, "23_settings_3")
    @Test fun settingsBottom() = settingsPage(3, "24_settings_4") { world ->
        // Updates on, with the last check's result (issue #41: in the app's language).
        world.settings.remoteAdapterUpdates = true
        world.adapterUpdates.showForScreenshot(System.currentTimeMillis() - 2 * 3_600_000, AdapterUpdates.CheckResult.UpToDate(2901))
    }

    /** The settings page moved up by [pages] times half a screen. */
    private fun settingsPage(pages: Int, name: String, setUp: (SampleWorld) -> Unit = {}) {
        val world = world()
        setUp(world)
        show(world)
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        repeat(pages) {
            compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput {
                swipe(Offset(centerX, bottom * 0.85f), Offset(centerX, bottom * 0.35f), durationMillis = 1_000)
            }
            compose.mainClock.advanceTimeBy(1_000)
        }
        capture(dir, name)
    }

    @Test fun settingsLight() {
        home(dark = false)
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        capture(dir, "25_settings_light")
    }

    @Test fun firstStart() {
        show(world(fill = false))
        capture(dir, "26_first_start_empty_feed")
    }

    @Test fun firstStartPlaylists() {
        show(world(fill = false))
        compose.onNodeWithText(text(R.string.tab_playlists)).performClick()
        settle()
        capture(dir, "27_first_start_playlists")
    }

    // Issue #57: the empty states, one design, with the way forward where there is one.
    @Test fun firstStartSubscriptions() {
        show(world(fill = false))
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        capture(dir, "45_first_start_subscriptions")
    }

    @Test fun firstStartHistory() {
        show(world(fill = false))
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        settle()
        capture(dir, "46_first_start_history")
    }

    @Test fun historyOffAndEmpty() {
        val world = world(fill = false)
        world.settings.watchHistoryEnabled = false
        show(world)
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        settle()
        capture(dir, "47_history_off_empty")
    }

    @Test fun historyIncognitoWithVideos() {
        val world = world()
        show(world)
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        // After opening the tab: the incognito marker pushes it out of the tab row (issue #51).
        world.settings.incognito = true
        settle()
        capture(dir, "48_history_incognito")
    }

    // Issue #51: the row above the tabs.
    @Test fun homeSearchRowSlidAway() {
        home()
        compose.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.8f), Offset(centerX, height * 0.5f), durationMillis = 600) }
        settle()
        capture(dir, "49_home_search_row_slid_away")
    }

    @Test fun homeTabsLargeFont() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f)
        home()
        capture(dir, "50_home_tabs_large_font")
    }

    /** A swipe that has not reached the point where letting go carries it out (issue #66). */
    @Test fun channelSwipeStarted() {
        home(fixtures = true)
        val videos = sampleChannelVideos()
        openSampleChannel()
        swipeRow(videos[0].title, 0.2f, release = false)
        capture(dir, "52_channel_swipe_started")
    }

    /** Settings: the home tabs' order, with the start tab on top. */
    @Test fun settingsTabOrder() {
        home()
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        compose.onNodeWithText(text(R.string.settings_tab_order)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        capture(dir, "53_settings_tab_order")
    }

    /** Settings → About: the version, the source and the licences (issue #34). */
    @Test fun about() {
        show(world())
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.about_title)).performScrollTo()
        settle()
        capture(dir, "74_settings_about")
        compose.onNodeWithText(text(R.string.about_title)).performClick()
        settle()
        capture(dir, "75_about")
        compose.onNodeWithText(text(R.string.about_notice)).performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("uBlock Origin", substring = true).fetchSemanticsNodes().isNotEmpty() }
        settle()
        capture(dir, "76_about_notice")
        back()
        settle()
        compose.onNodeWithText("Apache License 2.0").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("TERMS AND CONDITIONS", substring = true).fetchSemanticsNodes().isNotEmpty() }
        settle()
        capture(dir, "77_about_licence")
    }

    /** Diagnostics, a page like the others: the mini player stays below it (issue #48). */
    @Test fun diagnostics() {
        val world = world()
        play(world)
        show(world)
        back()
        DebugLog.clear()
        listOf("app start", "feed refresh: 8 channels, 3 new videos", "play smpl0000000", "quality: hd1080").forEach(DebugLog::add)
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.about_title)).performScrollTo().performClick()
        settle()
        compose.onNodeWithText(text(R.string.open_diagnostics)).performScrollTo().performClick()
        settle()
        capture(dir, "68_diagnostics")
    }

    /** Settings → Your data, a finished export, and the same file picked for import (issue #28). */
    @Test fun export() {
        val world = world()
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val exporter = ExportController(context, BackupWriter(world.database), world.settings::stored) { 0L }
        val importer = ImportController(context, ImportWriter(world.database, { 0L }), BackupMerger(world.database), world.refresher, world.settings::restore)
        show(world, exporter = exporter, importer = importer)
        world.settings.hideWatched = false
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.settings_export)).performScrollTo()
        settle()
        capture(dir, "64_settings_your_data")
        exporter.write(android.net.Uri.fromFile(File(context.filesDir, "backup.zip")))
        repeat(100) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (exporter.state == ExportState.Writing) Thread.sleep(50)
        }
        settle()
        capture(dir, "65_export_done")
        exporter.dismiss()
        importer.read(android.net.Uri.fromFile(File(context.filesDir, "backup.zip")))
        repeat(100) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (importer.state == ImportState.Reading) Thread.sleep(50)
        }
        importer.useSettings(true)
        settle()
        capture(dir, "66_import_backup_found")
    }

    /** Twice the font size (issue #64): the feed, and the player with its mini bar. */
    @Test fun feedFontDoubled() {
        org.robolectric.RuntimeEnvironment.setFontScale(2f)
        val world = world()
        play(world)
        show(world)
        back()
        capture(dir, "54_feed_font_200")
    }

    @Test fun playerFontDoubled() {
        org.robolectric.RuntimeEnvironment.setFontScale(2f)
        val world = world()
        play(world, withComments = true)
        show(world)
        revealControls()
        capture(dir, "55_player_font_200")
    }

    /** A setting's list of choices (issue #64: its rows were under 48 dp). */
    @Test fun settingsChoiceDialog() {
        home()
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        compose.onNodeWithText(text(R.string.settings_audio_language)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        capture(dir, "56_settings_choice_dialog")
    }

    @Test fun feedLoading() {
        val world = world(fill = false).also { it.subscribeOnly() }
        val hold = CountDownLatch(1).also { world.hold = it }
        try {
            show(world)
            compose.waitUntil(5_000) { world.refresher.progress.value.running }
            settle()
            capture(dir, "28_feed_loading")
        } finally {
            hold.countDown()
            compose.waitUntil(20_000) { !world.refresher.progress.value.running }
        }
    }

    @Test fun feedRefreshFailed() {
        val world = world(fill = false).also { it.subscribeOnly() }
        show(world)
        compose.waitUntil(20_000) { world.refresher.progress.value.let { !it.running && it.failed > 0 } }
        settle()
        capture(dir, "29_feed_refresh_failed")
        compose.onNodeWithText(text(R.string.feed_refresh_failed_show)).performClick()
        settle()
        capture(dir, "30_subscriptions_failing")
    }

    /** A long queue (after "Play all"): the playing video and the next 3, then "Show all" (issue #56). */
    @Test fun playerLongQueue() {
        val world = world()
        play(world)
        val state = world.player.state.value
        val more = world.feed.mapIndexed { i, v -> QueueItem(uid = 100L + i, videoId = v.id, title = v.title, channelName = v.channelName, durationSeconds = v.durationSeconds) }
        world.player.showForScreenshot(state.copy(queue = state.queue.withAppended(more)))
        show(world)
        // The player page is the last list on screen (the feed's lies under it).
        val page = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        page.performScrollToNode(hasText(text(R.string.queue_title)))
        page.performTouchInput { swipe(Offset(centerX, bottom * 0.6f), Offset(centerX, bottom * 0.25f), durationMillis = 600) }
        settle()
        capture(dir, "33_player_queue")
        compose.onNodeWithText(compose.activity.getString(R.string.queue_show_all, world.player.state.value.queue.items.size)).performClick()
        settle()
        capture(dir, "34_player_queue_all")
        // Deep in the queue, shuffle and repeat on: the header stays under the video (#77).
        world.player.setShuffle(true)
        world.player.setRepeat(RepeatMode.All)
        page.performTouchInput { swipe(Offset(centerX, bottom * 0.8f), Offset(centerX, bottom * 0.2f), durationMillis = 600) }
        settle()
        capture(dir, "35_player_queue_pinned")
        // "Show less" from down there goes back to the queue.
        compose.onNodeWithContentDescription(text(R.string.queue_show_less)).performClick()
        settle()
        compose.onNodeWithText(compose.activity.getString(R.string.queue_show_all, world.player.state.value.queue.items.size)).assertIsDisplayed()
        capture(dir, "36_player_queue_less")
        compose.onNodeWithContentDescription(text(R.string.queue_more)).performClick()
        settle()
        capture(dir, "37_player_queue_menu")
    }

    /**
     * Issue #112: one video playing, a related video tapped. The queue shows the video it came
     * from above the playing one, where Previous goes back to.
     */
    @Test fun playerRelatedIntoQueue() {
        val world = world()
        play(world)
        val state = world.player.state.value
        world.player.showForScreenshot(state.copy(queue = PlayQueue().replaced(listOf(state.queue.items.first()))))
        world.online.value = false
        show(world)
        settle()
        val related = state.details!!.related.first()
        val page = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        page.performScrollToNode(hasText(related.title))
        compose.onNodeWithText(related.title).performClick()
        settle()
        page.performScrollToNode(hasText(text(R.string.queue_title)))
        settle()
        capture(dir, "63_player_related_in_queue")
    }

    /** Issue #59: what took one tap can be undone or asks first. */
    @Test fun destructiveActions() {
        val world = world()
        play(world)
        show(world)
        settle()
        compose.onNodeWithText(text(R.string.subscribed)).performClick()
        settle()
        capture(dir, "57_player_unsubscribe_confirm")
        compose.onNodeWithText(text(R.string.cancel)).performClick()
        settle()
        compose.onNodeWithContentDescription(text(R.string.queue_more)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.queue_clear)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        capture(dir, "58_queue_cleared_undo")
    }

    @Test fun subscriptionsMenu() {
        home()
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        compose.onAllNodesWithContentDescription(text(R.string.video_more))[0].performClick()
        settle()
        capture(dir, "59_subscriptions_menu")
    }

    @Test fun subscriptionsSelecting() {
        home()
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        compose.onNodeWithText("Field Notes").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Orbit Lab").performClick()
        settle()
        capture(dir, "61_subscriptions_selecting")
        compose.onNodeWithText(text(R.string.unsubscribe)).performClick()
        settle()
        capture(dir, "62_subscriptions_unsubscribe_many")
    }

    @Test fun playerOffline() {
        val world = world()
        play(world)
        world.player.showForScreenshot(world.player.state.value.copy(phase = Phase.Offline))
        show(world)
        settle()
        capture(dir, "31_player_offline")
        back()
        settle()
        capture(dir, "32_mini_player_offline")
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class ReviewScreenshotsEnglish : ReviewScreenshots("en")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "de-rDE-w412dp-h915dp-420dpi", application = android.app.Application::class)
class ReviewScreenshotsGerman : ReviewScreenshots("de")
