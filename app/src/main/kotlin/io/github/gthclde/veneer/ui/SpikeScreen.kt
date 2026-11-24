package io.github.gthclde.veneer.ui

import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.engine.AudioPref
import io.github.gthclde.veneer.engine.CodecMode
import io.github.gthclde.veneer.engine.EngineState
import io.github.gthclde.veneer.engine.IsolationMode
import io.github.gthclde.veneer.engine.PlaybackEngine
import io.github.gthclde.veneer.engine.SpikeLog
import org.mozilla.geckoview.GeckoView

private const val DEFAULT_VIDEOS = "jNQXAC9IVRw, aqz-KE-bpKQ, dQw4w9WgXcQ, 9bZkp7q19f0, kJQP7kiw5Fk"

/**
 * Phase 1 debug screen: drives the hidden-Gecko player by hand and runs the measurements
 * for the spikes. Labels come from an untranslated resource file; this screen is thrown
 * away before 1.0.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpikeScreen(
    engine: PlaybackEngine,
    versionName: String,
    playerOnly: Boolean,
    onPlayerBounds: (Rect) -> Unit,
    onEnterPip: () -> Unit,
    onShareLog: () -> Unit,
) {
    val state by engine.state.collectAsState()
    val log by SpikeLog.lines.collectAsState()
    var videos by rememberSaveable { mutableStateOf(DEFAULT_VIDEOS) }
    var mode by rememberSaveable { mutableStateOf(IsolationMode.PRIVATE) }
    var codecs by rememberSaveable { mutableStateOf(CodecMode.ANY) }
    var audio by rememberSaveable { mutableStateOf(AudioPref.ORIGINAL) }
    val videoIds = videos.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    Scaffold { padding ->
        Column(if (playerOnly) Modifier.fillMaxSize() else Modifier.fillMaxSize().padding(padding)) {
            Player(
                engine,
                Modifier.fillMaxWidth().heightIn(max = if (playerOnly) Dp.Infinity else 260.dp)
                    .wrapContentWidth().aspectRatio(16f / 9f).onGloballyPositioned {
                    val b = it.boundsInWindow()
                    onPlayerBounds(Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
                },
            )
            if (playerOnly) return@Column

            // Log buttons stay visible; everything below scrolls, the log newest first.
            FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onShareLog) { Text(stringResource(R.string.spike_share_log)) }
                OutlinedButton(onClick = { SpikeLog.clear() }) { Text(stringResource(R.string.spike_clear_log)) }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.debug_notice), style = MaterialTheme.typography.labelSmall)
                Text(statusLine(state, versionName), style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(
                    value = videos,
                    onValueChange = { videos = it },
                    label = { Text(stringResource(R.string.spike_video_ids)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IsolationMode.entries.forEach {
                        FilterChip(selected = mode == it, onClick = { mode = it }, label = { Text(it.name.lowercase()) })
                    }
                    CodecMode.entries.forEach {
                        FilterChip(selected = codecs == it, onClick = { codecs = it }, label = { Text(it.name.lowercase()) })
                    }
                    AudioPref.entries.forEach {
                        FilterChip(selected = audio == it, onClick = { audio = it }, label = { Text("audio ${it.name.lowercase()}") })
                    }
                    FilterChip(
                        selected = state.ublockEnabled,
                        onClick = { engine.setUblockEnabled(!state.ublockEnabled) },
                        label = { Text(stringResource(R.string.spike_ublock_on)) },
                    )
                    FilterChip(
                        selected = state.presetConsent,
                        onClick = { engine.setPresetConsent(!state.presetConsent) },
                        label = { Text(stringResource(R.string.spike_consent)) },
                    )
                    FilterChip(
                        selected = state.isolated,
                        onClick = { engine.setIsolated(!state.isolated) },
                        label = { Text(stringResource(R.string.spike_isolate)) },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { videoIds.firstOrNull()?.let { engine.start(it, mode, codecs, audio) } }, enabled = state.adapterReady) {
                        Text(stringResource(R.string.spike_load))
                    }
                    OutlinedButton(onClick = { engine.close() }) { Text(stringResource(R.string.spike_close)) }
                    OutlinedButton(onClick = { if (state.playing) engine.pause() else engine.play() }) {
                        Text(stringResource(if (state.playing) R.string.spike_pause else R.string.spike_play))
                    }
                    OutlinedButton(onClick = { engine.seekBy(-10) }) { Text("-10 s") }
                    OutlinedButton(onClick = { engine.seekBy(30) }) { Text("+30 s") }
                    listOf(1f, 1.5f, 2f).forEach { rate ->
                        OutlinedButton(onClick = { engine.setRate(rate) }) { Text("${rate}x") }
                    }
                    listOf("tiny", "small", "medium", "hd720", "auto").forEach { q ->
                        OutlinedButton(onClick = { engine.setQuality(q) }) { Text(q) }
                    }
                    OutlinedButton(onClick = { engine.requestStats() }) { Text(stringResource(R.string.spike_stats)) }
                    OutlinedButton(onClick = onEnterPip) { Text(stringResource(R.string.spike_pip)) }
                }
                Text(stringResource(R.string.spike_batch_hint), style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.batch == null) {
                        listOf(5, 20).forEach { n ->
                            Button(onClick = { engine.runBatch(videoIds, n, mode, codecs, audio) }, enabled = state.adapterReady) {
                                Text(stringResource(R.string.spike_batch, n))
                            }
                        }
                    } else {
                        Button(onClick = { engine.cancelBatch() }) { Text(stringResource(R.string.spike_batch_cancel, state.batch.orEmpty())) }
                    }
                    OutlinedButton(onClick = { engine.countCookies() }) { Text(stringResource(R.string.spike_cookies)) }
                    OutlinedButton(onClick = { engine.openUblockDashboard() }) { Text(stringResource(R.string.spike_ublock)) }
                }
                Text(stringResource(R.string.spike_log_header), style = MaterialTheme.typography.labelMedium)
            }
            }
            items(log.asReversed()) { line ->
                Text(
                    line,
                    modifier = Modifier.padding(horizontal = 8.dp),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                )
            }
            }
        }
    }
}

@Composable
private fun Player(engine: PlaybackEngine, modifier: Modifier) {
    Box(modifier.background(Color.Black)) {
        AndroidView(
            factory = { context -> GeckoView(context).also(engine::attachView) },
            onRelease = engine::detachView,
            modifier = Modifier.fillMaxSize(),
        )
        // Touch shield: no touch reaches the page, where YouTube would open its own
        // miniplayer or controls. The app's own player controls will live on this layer.
        var dragY by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { engine.togglePlay() }) }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { dragY = 0f },
                        onDragEnd = { SpikeLog.add("player drag ended, dy=${dragY.toInt()} px (down = minimize, Phase 2)") },
                    ) { change, amount ->
                        change.consume()
                        dragY += amount.y
                    }
                },
        )
    }
}

private fun statusLine(s: EngineState, versionName: String): String = buildString {
    append("v").append(versionName)
    append(" · uBO ").append(s.ublockVersion ?: "–")
    append(" · adapter ").append(if (s.adapterReady) "ok" else "–")
    if (s.sessionOpen) {
        append("\n").append(s.title.ifEmpty { s.videoId.orEmpty() })
        if (s.channel.isNotEmpty()) append(" — ").append(s.channel)
        append("\n").append(if (s.playing) "playing" else "paused")
        append(" %.0f / %.0f s · %.2fx".format(s.positionSec, s.durationSec, s.rate))
        if (s.adShowing) append(" · AD")
    }
}
