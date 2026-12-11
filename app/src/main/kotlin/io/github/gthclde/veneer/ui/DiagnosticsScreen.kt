package io.github.gthclde.veneer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.GeckoHost
import io.github.gthclde.veneer.player.PlayerController
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import io.github.gthclde.veneer.VeneerApp

/** Local diagnostics: the log (shareable as a file), player stats and uBO's filter lists. */
@Composable
fun DiagnosticsScreen(
    host: GeckoHost,
    player: PlayerController,
    versionName: String,
    onShareLog: () -> Unit,
    onCopyLog: () -> Unit,
    onSaveLog: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val log by DebugLog.lines.collectAsState()
    val ublockVersion by host.ublockVersion.collectAsState()
    var showUblock by remember { mutableStateOf(false) }
    val settings = (LocalContext.current.applicationContext as VeneerApp).settings
    var drawInBackground by remember { mutableStateOf(settings.drawInBackground) }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.diagnostics_back)) }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.diagnostics_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.diagnostics_versions, versionName, ublockVersion ?: "–"), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCopyLog) { Text(stringResource(R.string.diagnostics_copy_log)) }
                    OutlinedButton(onClick = onSaveLog) { Text(stringResource(R.string.diagnostics_save_log)) }
                    OutlinedButton(onClick = onShareLog) { Text(stringResource(R.string.diagnostics_share_log)) }
                    OutlinedButton(onClick = { DebugLog.clear() }) { Text(stringResource(R.string.diagnostics_clear_log)) }
                    OutlinedButton(onClick = { player.requestStats() }) { Text(stringResource(R.string.diagnostics_stats)) }
                    OutlinedButton(onClick = { showUblock = !showUblock }, enabled = host.ublockDashboardUrl != null) {
                        Text(stringResource(R.string.diagnostics_ublock))
                    }
                }
            }
            // For comparing CPU use in the background (issue #7): the log shows it every minute.
            Row(
                Modifier.fillMaxWidth().clickable {
                    drawInBackground = !drawInBackground
                    settings.drawInBackground = drawInBackground
                }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.diagnostics_draw_in_background))
                    Text(
                        stringResource(R.string.diagnostics_draw_in_background_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = drawInBackground, onCheckedChange = null, colors = veneerSwitchColors())
            }
            if (showUblock) UblockDashboard(host, Modifier.fillMaxWidth().height(420.dp))
            Text(stringResource(R.string.diagnostics_log_header), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(16.dp))
            LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp)) {
                items(log.asReversed()) { line ->
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
        }
    }
}

/** uBO's own settings page, in a normal (non-private) session that only shows extension pages. */
@Composable
private fun UblockDashboard(host: GeckoHost, modifier: Modifier) {
    // Opened before the view gets it: GeckoView would otherwise open it with a default runtime.
    val session = remember {
        GeckoSession().apply {
            open(host.runtime)
            host.ublockDashboardUrl?.let(::loadUri)
        }
    }
    DisposableEffect(session) { onDispose { session.close() } }
    AndroidView(factory = { context -> GeckoView(context).apply { setSession(session) } }, onRelease = { it.releaseSession() }, modifier = modifier)
}
