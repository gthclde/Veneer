package io.github.gthclde.veneer

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.playback.PlaybackService
import io.github.gthclde.veneer.player.YouTubeLinks
import io.github.gthclde.veneer.ui.DiagnosticsScreen
import io.github.gthclde.veneer.ui.OrientationLock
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
    private var controller: ListenableFuture<MediaController>? = null
    private val orientationLock by lazy { OrientationLock(this) }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val player = app.player
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Connecting a controller starts the playback service, which owns the MediaSession.
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java)))
            .buildAsync()

        addOnPictureInPictureModeChangedListener { info -> inPictureInPicture = info.isInPictureInPictureMode }
        lifecycleScope.launch {
            player.state.map { it.isPlaying }.distinctUntilChanged().collectLatest { playing ->
                autoEnterPip = playing
                setPictureInPictureParams(pipParams())
            }
        }
        if (savedInstanceState == null) handleLink(intent)

        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            VeneerTheme {
                if (showDiagnostics && !inPictureInPicture) {
                    DiagnosticsScreen(app.gecko, player, versionName, onShareLog = ::shareLog, onBack = { showDiagnostics = false })
                } else {
                    AppScreen(
                        player = player,
                        pictureInPicture = inPictureInPicture,
                        landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
                        onToggleFullscreen = ::toggleFullscreen,
                        onFullscreenChange = { fullscreen -> showSystemBars(!fullscreen) },
                        onPlayerBounds = { bounds ->
                            if (bounds != playerBounds && !inPictureInPicture) {
                                playerBounds = bounds
                                setPictureInPictureParams(pipParams())
                            }
                        },
                        onOpenDiagnostics = { showDiagnostics = true },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.player.onAppVisibilityChanged(true)
    }

    override fun onStop() {
        // Not called in picture-in-picture, where the video is still visible.
        app.player.onAppVisibilityChanged(false)
        super.onStop()
    }

    /** The full-screen button: forces the other orientation until the phone is held that way. */
    private fun toggleFullscreen() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        orientationLock.force(landscape = !landscape)
    }

    private fun showSystemBars(show: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (show) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** A YouTube link opened with, or shared to, Veneer plays right away. */
    private fun handleLink(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val link = YouTubeLinks.parse(text)
        if (link == null) {
            Toast.makeText(this, R.string.link_invalid, Toast.LENGTH_LONG).show()
            return
        }
        DebugLog.add("opened link ${link.videoId}")
        showDiagnostics = false
        app.player.playNow(listOf(app.player.newItem(link.videoId, startSeconds = link.startSeconds)))
    }

    override fun onDestroy() {
        orientationLock.release()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }

    private fun pipParams(): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setAutoEnterEnabled(autoEnterPip)
            .setSourceRectHint(playerBounds)
            .setSeamlessResizeEnabled(true)
            .build()

    /** Shares the log as a file: as plain text it is far too large for an intent. */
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
