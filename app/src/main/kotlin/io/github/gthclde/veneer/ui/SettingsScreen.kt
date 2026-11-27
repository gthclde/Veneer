package io.github.gthclde.veneer.ui

import androidx.compose.foundation.clickable
import io.github.gthclde.veneer.data.repo.SearchHistoryRepository
import io.github.gthclde.veneer.data.repo.HistoryRepository
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.ThemeMode

/** The app's settings. Starts with appearance and feed; Phase 2 step 6 adds the rest. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    refresher: FeedRefresher,
    watchHistory: HistoryRepository,
    searchHistory: SearchHistoryRepository,
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var theme by remember { mutableStateOf(settings.themeMode) }
    var showShorts by remember { mutableStateOf(settings.showShorts) }
    var hideWatched by remember { mutableStateOf(settings.hideWatched) }
    var recordWatches by remember { mutableStateOf(settings.watchHistoryEnabled) }
    var resume by remember { mutableStateOf(settings.resumePlaybackEnabled) }
    var recordSearches by remember { mutableStateOf(settings.searchHistoryEnabled) }
    var confirm by remember { mutableStateOf<ClearAction?>(null) }
    val scope = rememberCoroutineScope()
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SectionTitle(R.string.settings_appearance)
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = theme == mode, role = Role.RadioButton) {
                                theme = mode
                                settings.themeMode = mode
                            }
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = theme == mode, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Neon))
                        Text(stringResource(mode.label), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
            SectionTitle(R.string.settings_feed)
            Row(
                Modifier.fillMaxWidth()
                    .clickable {
                        showShorts = !showShorts
                        settings.showShorts = showShorts
                        if (showShorts) refresher.start()
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.feed_show_shorts), modifier = Modifier.weight(1f))
                Switch(
                    checked = showShorts,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedTrackColor = Neon, checkedThumbColor = MaterialTheme.colorScheme.background),
                )
            }
            SwitchRow(stringResource(R.string.feed_hide_watched), hideWatched) {
                hideWatched = it
                settings.hideWatched = it
            }
            SectionTitle(R.string.settings_privacy)
            SwitchRow(stringResource(R.string.settings_incognito), settings.incognito, stringResource(R.string.settings_incognito_hint)) {
                settings.incognito = it
            }
            SwitchRow(stringResource(R.string.settings_watch_history), recordWatches) {
                recordWatches = it
                settings.watchHistoryEnabled = it
            }
            SwitchRow(stringResource(R.string.settings_resume), resume) {
                resume = it
                settings.resumePlaybackEnabled = it
            }
            SwitchRow(stringResource(R.string.settings_search_history), recordSearches) {
                recordSearches = it
                settings.searchHistoryEnabled = it
            }
            ClearAction.entries.forEach { action ->
                Text(
                    stringResource(action.label),
                    modifier = Modifier.fillMaxWidth().clickable { confirm = action }.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            SectionTitle(R.string.settings_about)
            Text(
                stringResource(R.string.open_diagnostics),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDiagnostics).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(stringResource(action.question)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch {
                        when (action) {
                            ClearAction.WatchHistory -> watchHistory.clearWatchHistory()
                            ClearAction.Positions -> watchHistory.clearPlaybackPositions()
                            ClearAction.Searches -> searchHistory.clear()
                        }
                    }
                }) { Text(stringResource(R.string.history_clear_do)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private enum class ClearAction(val label: Int, val question: Int) {
    WatchHistory(R.string.history_clear, R.string.history_clear_confirm),
    Positions(R.string.settings_clear_positions, R.string.settings_clear_positions_confirm),
    Searches(R.string.settings_clear_searches, R.string.settings_clear_searches_confirm),
}

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

@Composable
private fun SectionTitle(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = NeonText,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = Neon, checkedThumbColor = MaterialTheme.colorScheme.background),
        )
    }
}
