package io.github.gthclde.veneer

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.gthclde.veneer.engine.PlaybackEngine
import io.github.gthclde.veneer.engine.SpikeLog
import io.github.gthclde.veneer.playback.PlaybackService
import io.github.gthclde.veneer.ui.SpikeScreen
import io.github.gthclde.veneer.ui.VeneerTheme
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private var inPictureInPicture by mutableStateOf(false)
    private var playerBounds: Rect? = null
    private var autoEnterPip = false
    private var controller: ListenableFuture<MediaController>? = null
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        SpikeLog.add("notification permission granted=$it")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val engine = PlaybackEngine.get(this)
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Connecting a controller starts the playback service, which owns the MediaSession.
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java)))
            .buildAsync()

        addOnPictureInPictureModeChangedListener { info ->
            inPictureInPicture = info.isInPictureInPictureMode
            SpikeLog.add("picture-in-picture=${info.isInPictureInPictureMode}")
        }
        lifecycleScope.launch {
            engine.state.map { it.playing }.distinctUntilChanged().collectLatest { playing ->
                autoEnterPip = playing
                setPictureInPictureParams(pipParams(autoEnter = playing))
            }
        }

        setContent {
            VeneerTheme {
                SpikeScreen(
                    engine = engine,
                    versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                    playerOnly = inPictureInPicture,
                    onPlayerBounds = { bounds ->
                        if (bounds != playerBounds && !inPictureInPicture) {
                            playerBounds = bounds
                            setPictureInPictureParams(pipParams(autoEnter = autoEnterPip))
                        }
                    },
                    onEnterPip = { enterPictureInPictureMode(pipParams(autoEnter = true)) },
                    onShareLog = ::shareLog,
                )
            }
        }
    }

    override fun onDestroy() {
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }

    private fun pipParams(autoEnter: Boolean): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setAutoEnterEnabled(autoEnter)
            .setSourceRectHint(playerBounds)
            .setSeamlessResizeEnabled(true)
            .build()

    /** Shares the log as a file: as plain text it is far too large for an intent. */
    private fun shareLog() {
        val file = SpikeLog.exportFile(this)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        SpikeLog.add("sharing log: ${file.length() / 1024} KB")
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Veneer spike log")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }
}
