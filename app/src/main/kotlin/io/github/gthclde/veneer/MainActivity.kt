package io.github.gthclde.veneer

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.diagnostics.ScreenWatch
import io.github.gthclde.veneer.playback.PlaybackService
import io.github.gthclde.veneer.feed.LinkTarget
import io.github.gthclde.veneer.feed.LinkTargets
import io.github.gthclde.veneer.feed.ChannelRef
import io.github.gthclde.veneer.player.Phase
import androidx.compose.runtime.CompositionLocalProvider
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.ui.ExportDialog
import io.github.gthclde.veneer.ui.ImportDialog
import java.time.LocalDate
import io.github.gthclde.veneer.ui.LocalPlaylistPicker
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.PlaylistPicker
import io.github.gthclde.veneer.ui.PlaylistPickerDialog
import io.github.gthclde.veneer.ui.Route
import io.github.gthclde.veneer.ui.DiagnosticsScreen
import io.github.gthclde.veneer.ui.FullscreenController
import io.github.gthclde.veneer.ui.ScreenMode
import io.github.gthclde.veneer.ui.AppScreen
import io.github.gthclde.veneer.ui.VeneerTheme
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as VeneerApp
    private var inPictureInPicture by mutableStateOf(false)
    private var showDiagnostics by mutableStateOf(false)
    private var playerBounds: Rect? = null
    private var autoEnterPip = false
    private var verticalVideo = false
    private var controller: ListenableFuture<MediaController>? = null
    private val fullscreenController by lazy { FullscreenController(this) }
    private val screenWatch by lazy { ScreenWatch(this) }
    private val navigator = Navigator()
    private val playlistPicker = PlaylistPicker()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Import: the system file picker, then the importer recognises the file by its content. */
    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.importer.read(uri)
    }

    /** Export: the system's "save as" dialog, then everything is written there. */
    private val exportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) app.exporter.write(uri)
    }

    /** "Save log…": the system file picker (Downloads or anywhere), then the full log is written there. */
    private val saveLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@registerForActivityResult
        val saved = runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(DebugLog.fullText().toByteArray()) } ?: error("no stream")
        }.isSuccess
        Toast.makeText(this, if (saved) R.string.diagnostics_log_saved else R.string.diagnostics_log_save_failed, Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // System-bar icons follow the system's dark/light setting, like the app's colours.
        enableEdgeToEdge()
        val player = app.player
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Connecting a controller starts the playback service, which owns the MediaSession.
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java)))
            .buildAsync()

        addOnPictureInPictureModeChangedListener { info ->
            inPictureInPicture = info.isInPictureInPictureMode
            player.onPictureInPictureChanged(info.isInPictureInPictureMode)
        }
        lifecycleScope.launch {
            player.state.map { it.isPlaying }.distinctUntilChanged().collectLatest { playing ->
                autoEnterPip = playing
                setPictureInPictureParams(pipParams())
            }
        }
        lifecycleScope.launch {
            // End of the queue leaves full screen.
            player.state.map { it.phase == Phase.Ended }.distinctUntilChanged().collect { ended ->
                if (ended) fullscreenController.dispatch(ScreenMode.Event.PlaybackEnded)
            }
        }
        lifecycleScope.launch {
            // Vertical videos: full screen upright, and a tall picture-in-picture window.
            player.state.map { it.verticalVideo }.distinctUntilChanged().collect { vertical ->
                verticalVideo = vertical
                fullscreenController.dispatch(ScreenMode.Event.VideoShape(vertical))
                setPictureInPictureParams(pipParams())
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                player.state.map { it.isPlaying }.distinctUntilChanged().collectLatest { playing -> if (!playing) screenWatch.watch() }
            }
        }
        if (savedInstanceState == null) handleLink(intent)

        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            VeneerTheme {
                CompositionLocalProvider(LocalPlaylistPicker provides playlistPicker) {
                    if (showDiagnostics && !inPictureInPicture) {
                        DiagnosticsScreen(
                            app.gecko, player, versionName,
                            onShareLog = ::shareLog,
                            onCopyLog = ::copyLog,
                            onSaveLog = { saveLog.launch("veneer-log-${java.time.LocalDate.now()}.txt") },
                            onBack = { showDiagnostics = false },
                        )
                    } else {
                        AppScreen(
                            player = player,
                            settings = app.settings,
                            subscriptions = app.subscriptions,
                            searchHistory = app.searchHistory,
                            watchHistory = app.history,
                            playlists = app.playlists,
                            refresher = app.feedRefresher,
                            adapterUpdates = app.adapterUpdates,
                            http = app.youTubeHttp,
                            navigator = navigator,
                            pictureInPicture = inPictureInPicture,
                            landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
                            fullscreen = fullscreenController.mode.fullscreen,
                            onToggleFullscreen = { fullscreenController.dispatch(ScreenMode.Event.ButtonPressed) },
                            onPlayerExpandedChange = { fullscreenController.dispatch(ScreenMode.Event.PlayerExpanded(it)) },
                            onReorderingChange = { fullscreenController.dispatch(ScreenMode.Event.Reordering(it)) },
                            onPlayerBounds = { bounds ->
                                if (bounds != playerBounds && !inPictureInPicture) {
                                    playerBounds = bounds
                                    setPictureInPictureParams(pipParams())
                                }
                            },
                            onOpenDiagnostics = { showDiagnostics = true },
                        onImport = { importFile.launch(arrayOf("application/zip", "application/json", "text/csv", "text/comma-separated-values", "application/octet-stream", "text/plain")) },
                            onExport = { exportFile.launch(ExportController.fileName(LocalDate.now())) },
                        )
                    }
                    PlaylistPickerDialog(playlistPicker, app.playlists)
                    ImportDialog(app.importer)
                    ExportDialog(app.exporter)
                }
            }
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        screenWatch.onTouch()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Light/dark switched (system or the app's setting): system-bar icons follow.
        enableEdgeToEdge()
    }

    // Whether the app is in sight is counted over all its screens in VeneerApp (ScreenVisibility).
    override fun onStart() {
        super.onStart()
        fullscreenController.onStart()
    }

    override fun onStop() {
        fullscreenController.onStop()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /**
     * A YouTube link opened with, or shared to, Veneer: a video plays right away, a playlist or
     * channel opens its page.
     */
    private fun handleLink(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        when (val target = LinkTargets.parse(text)) {
            is LinkTarget.Video -> {
                DebugLog.add("opened link ${target.link.videoId}")
                showDiagnostics = false
                app.player.playNow(listOf(app.player.newItem(target.link.videoId, startSeconds = target.link.startSeconds)))
            }
            is LinkTarget.Playlist -> {
                DebugLog.add("opened playlist link ${target.playlistId}")
                showDiagnostics = false
                navigator.open(Route.RemotePlaylist(target.playlistId, null))
            }
            is LinkTarget.Channel -> when (val channel = target.ref) {
                is ChannelRef.Id -> openChannel(channel.channelId)
                is ChannelRef.Path -> lifecycleScope.launch {
                    val id = runCatching { app.youTubeHttp.resolveChannelId(channel.path) }.getOrNull()
                    if (id != null) openChannel(id) else Toast.makeText(this@MainActivity, R.string.subscriptions_resolve_failed, Toast.LENGTH_LONG).show()
                }
            }
            null -> Toast.makeText(this, R.string.link_invalid, Toast.LENGTH_LONG).show()
        }
    }

    private fun openChannel(channelId: String) {
        DebugLog.add("opened channel link $channelId")
        showDiagnostics = false
        navigator.open(Route.Channel(channelId, null))
    }

    override fun onDestroy() {
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }

    private fun pipParams(): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAspectRatio(if (verticalVideo) Rational(9, 16) else Rational(16, 9))
            .setAutoEnterEnabled(autoEnterPip)
            .setSourceRectHint(playerBounds)
            .setSeamlessResizeEnabled(true)
            .build()

    /** Shares the log as a file: as plain text it is far too large for an intent. */
    /** "Copy log": this app start's log as text, ready to paste into a chat. */
    private fun copyLog() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.diagnostics_log_subject), DebugLog.currentSessionText()))
    }

    private fun shareLog() {
        val file = DebugLog.exportFile(this)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.diagnostics_log_subject))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }
}
