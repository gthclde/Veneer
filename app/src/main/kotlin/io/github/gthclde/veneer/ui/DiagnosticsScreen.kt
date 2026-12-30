package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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

/** Local diagnostics: the log, player stats and uBO's filter lists. */
@Composable
fun DiagnosticsScreen(
    host: GeckoHost,
    player: PlayerController,
    versionName: String,
    onCopyLog: () -> Unit,
    onSaveLog: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val log by DebugLog.lines.collectAsState()
    val ublockVersion by host.ublockVersion.collectAsState()
    var showUblock by remember { mutableStateOf(false) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(stringResource(R.string.diagnostics_title), style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.diagnostics_versions, versionName, ublockVersion ?: "–"), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCopyLog) { Text(stringResource(R.string.diagnostics_copy_log)) }
                OutlinedButton(onClick = onSaveLog) { Text(stringResource(R.string.diagnostics_save_log)) }
                OutlinedButton(onClick = { DebugLog.clear() }) { Text(stringResource(R.string.diagnostics_clear_log)) }
                OutlinedButton(onClick = { player.requestStats() }) { Text(stringResource(R.string.diagnostics_stats)) }
                OutlinedButton(onClick = { showUblock = !showUblock }, enabled = host.ublockDashboardUrl != null) {
                    Text(stringResource(R.string.diagnostics_ublock))
                }
            }
        }
        if (showUblock) UblockDashboard(host, Modifier.fillMaxWidth().height(420.dp))
        Text(stringResource(R.string.diagnostics_log_header), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(16.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
            items(log.asReversed()) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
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
