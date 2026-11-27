package io.github.gthclde.veneer.ui

import java.util.Locale
import io.github.gthclde.veneer.player.VideoQuality
import io.github.gthclde.veneer.player.PlayerController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings
import android.net.Uri
import android.content.Intent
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

/** The app's settings (Phase 2 step 6). */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    player: PlayerController,
    refresher: FeedRefresher,
    watchHistory: HistoryRepository,
    searchHistory: SearchHistoryRepository,
    onOpenDiagnostics: () -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var theme by remember { mutableStateOf(settings.themeMode) }
    var showShorts by remember { mutableStateOf(settings.showShorts) }
    var hideWatched by remember { mutableStateOf(settings.hideWatched) }
    var showUpcoming by remember { mutableStateOf(settings.showUpcoming) }
    var recordWatches by remember { mutableStateOf(settings.watchHistoryEnabled) }
    var resume by remember { mutableStateOf(settings.resumePlaybackEnabled) }
    var recordSearches by remember { mutableStateOf(settings.searchHistoryEnabled) }
    var preferOriginal by remember { mutableStateOf(settings.preferOriginalAudio) }
    var audioLanguage by remember { mutableStateOf(settings.preferredAudioLanguage) }
    var quality by remember { mutableStateOf(settings.videoQuality) }
    var mobileCap by remember { mutableStateOf(settings.mobileDataMaxQuality) }
    var remoteSuggestions by remember { mutableStateOf(settings.remoteSuggestions) }
    val context = LocalContext.current
    // The app's current language, observed so the page follows a language change.
    val locale = LocalConfiguration.current.locales[0]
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
            // Android's own per-app language page (English or German, or as the system).
            ClickRow(stringResource(R.string.settings_app_language), locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }) {
                context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }

            SectionTitle(R.string.settings_playback)
            SwitchRow(stringResource(R.string.settings_prefer_original), preferOriginal, stringResource(R.string.settings_prefer_original_hint)) {
                preferOriginal = it
                settings.preferOriginalAudio = it
            }
            val none = stringResource(R.string.settings_none)
            ChoiceRow(
                label = stringResource(R.string.settings_audio_language),
                hint = stringResource(if (preferOriginal) R.string.settings_audio_language_hint_after_original else R.string.settings_audio_language_hint),
                options = listOf<String?>(null) + AUDIO_LANGUAGES,
                selected = audioLanguage,
                optionLabel = { code -> code?.let { Locale.forLanguageTag(it).getDisplayLanguage(locale).replaceFirstChar { c -> c.titlecase(locale) } } ?: none },
            ) {
                audioLanguage = it
                settings.preferredAudioLanguage = it
            }
            val auto = stringResource(R.string.player_quality_auto)
            ChoiceRow(
                label = stringResource(R.string.settings_video_quality),
                hint = stringResource(R.string.settings_video_quality_hint),
                options = listOf<VideoQuality?>(null) + VideoQuality.menu,
                selected = quality,
                optionLabel = { it?.label ?: auto },
            ) {
                quality = it
                player.setQuality(it)
            }
            val noLimit = stringResource(R.string.settings_no_limit)
            ChoiceRow(
                label = stringResource(R.string.settings_mobile_quality),
                hint = stringResource(R.string.settings_mobile_quality_hint),
                options = listOf<VideoQuality?>(null) + VideoQuality.menu,
                selected = mobileCap,
                optionLabel = { it?.label ?: noLimit },
            ) {
                mobileCap = it
                settings.mobileDataMaxQuality = it
                // Re-applies the effective quality to what is playing now.
                player.setQuality(settings.videoQuality)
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
            SwitchRow(stringResource(R.string.feed_show_upcoming), showUpcoming) {
                showUpcoming = it
                settings.showUpcoming = it
            }
            SectionTitle(R.string.settings_search)
            SwitchRow(stringResource(R.string.settings_remote_suggestions), remoteSuggestions, stringResource(R.string.settings_remote_suggestions_hint)) {
                remoteSuggestions = it
                settings.remoteSuggestions = it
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
            SectionTitle(R.string.settings_import)
            ClickRow(stringResource(R.string.settings_import_newpipe), stringResource(R.string.settings_import_newpipe_hint), onClick = onImport)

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

/** Audio languages offered besides "none": the most common YouTube dubbing languages. */
private val AUDIO_LANGUAGES = listOf("en", "de", "fr", "es", "it", "pt", "nl", "pl", "ru", "uk", "tr", "ar", "hi", "id", "ja", "ko", "zh")

@Composable
private fun ClickRow(label: String, value: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label)
        value?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A setting with a few choices: shows the current one, a tap opens the list. */
@Composable
private fun <T> ChoiceRow(
    label: String,
    hint: String?,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label)
        Text(optionLabel(selected), style = MaterialTheme.typography.bodySmall, color = NeonText)
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    options.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = option == selected, role = Role.RadioButton) {
                                    open = false
                                    onSelect(option)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Neon))
                            Text(optionLabel(option), modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
