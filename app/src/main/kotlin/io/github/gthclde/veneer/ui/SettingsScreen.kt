package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.offset
import io.github.gthclde.veneer.player.HomeTab
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.key
import java.util.Locale
import io.github.gthclde.veneer.player.VideoQuality
import io.github.gthclde.veneer.player.PlayerController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings
import android.net.Uri
import android.content.Intent
import android.content.Context
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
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
import io.github.gthclde.veneer.adapter.AdapterUpdates
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.ThemeMode
import androidx.compose.runtime.collectAsState

/** The app's settings. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    player: PlayerController,
    refresher: FeedRefresher,
    adapterUpdates: AdapterUpdates,
    watchHistory: HistoryRepository,
    searchHistory: SearchHistoryRepository,
    onOpenDiagnostics: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var theme by remember(settings.restores) { mutableStateOf(settings.themeMode) }
    var showShorts by remember(settings.restores) { mutableStateOf(settings.showShorts) }
    var hideWatched by remember(settings.restores) { mutableStateOf(settings.hideWatched) }
    var showStreams by remember(settings.restores) { mutableStateOf(settings.showStreams) }
    var recordWatches by remember(settings.restores) { mutableStateOf(settings.watchHistoryEnabled) }
    var resume by remember(settings.restores) { mutableStateOf(settings.resumePlaybackEnabled) }
    var recordSearches by remember(settings.restores) { mutableStateOf(settings.searchHistoryEnabled) }
    var preferOriginal by remember(settings.restores) { mutableStateOf(settings.preferOriginalAudio) }
    var audioLanguage by remember(settings.restores) { mutableStateOf(settings.preferredAudioLanguage) }
    var qualityAuto by remember(settings.restores) { mutableStateOf(settings.qualityAuto) }
    var lowerInBackground by remember(settings.restores) { mutableStateOf(settings.lowerQualityInBackground) }
    var stayPaused by remember(settings.restores) { mutableStateOf(settings.stayPausedAfterInterruption) }
    var maxQuality by remember(settings.restores) { mutableStateOf(settings.maxQuality) }
    var subtitles by remember(settings.restores) { mutableStateOf(settings.subtitleLanguage) }
    var autoSubtitles by remember(settings.restores) { mutableStateOf(settings.autoGeneratedSubtitles) }
    var maxQualityMobile by remember(settings.restores) { mutableStateOf(settings.maxQualityMobile) }
    var remoteSuggestions by remember(settings.restores) { mutableStateOf(settings.remoteSuggestions) }
    val context = LocalContext.current
    val adapterStatus by adapterUpdates.status.collectAsState()
    // Dialogs and the adapter update switch with its check (SettingsMachine).
    var page by remember { mutableStateOf(SettingsPage(adapterUpdatesOn = settings.remoteAdapterUpdates)) }
    // The app's current language, observed so the page follows a language change.
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    fun on(event: SettingsPage.Event) {
        val (next, effect) = page.on(event)
        page = next
        fun check() = scope.launch {
            adapterUpdates.check()
            on(SettingsPage.Event.CheckDone)
        }
        when (effect) {
            is SettingsPage.Effect.SetAdapterUpdates -> {
                adapterUpdates.setEnabled(effect.on)
                if (effect.checkNow) check()
            }
            SettingsPage.Effect.Check -> check()
            is SettingsPage.Effect.Delete -> scope.launch {
                when (effect.action) {
                    ClearAction.WatchHistory -> watchHistory.clearWatchHistory()
                    ClearAction.Positions -> watchHistory.clearPlaybackPositions()
                    ClearAction.Searches -> searchHistory.clear()
                }
            }
            null -> Unit
        }
    }
    val adapterUpdatesOn = page.adapterUpdatesOn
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
                // A phone without that page must not crash the app.
                runCatching { context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
            }
            TabOrderRow(settings)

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
            val off = stringResource(R.string.player_subtitles_off)
            ChoiceRow(
                label = stringResource(R.string.settings_subtitles),
                hint = stringResource(R.string.settings_subtitles_hint),
                options = listOf<String?>(null) + AUDIO_LANGUAGES,
                selected = subtitles,
                optionLabel = { code -> code?.let { Locale.forLanguageTag(it).getDisplayLanguage(locale).replaceFirstChar { c -> c.titlecase(locale) } } ?: off },
            ) {
                subtitles = it
                settings.subtitleLanguage = it
            }
            if (subtitles != null) {
                SwitchRow(stringResource(R.string.settings_subtitles_auto), autoSubtitles, stringResource(R.string.settings_subtitles_auto_hint)) {
                    autoSubtitles = it
                    settings.autoGeneratedSubtitles = it
                }
            }
            SwitchRow(stringResource(R.string.settings_quality_auto), qualityAuto, stringResource(R.string.settings_quality_auto_hint)) {
                qualityAuto = it
                player.setQualityAuto(it)
            }
            ChoiceRow(
                label = stringResource(R.string.settings_video_quality),
                hint = stringResource(R.string.settings_video_quality_hint),
                options = VideoQuality.entries,
                selected = maxQuality,
                optionLabel = { it.label },
            ) {
                maxQuality = it
                player.setQualityMax(it, onMobile = false)
            }
            ChoiceRow(
                label = stringResource(R.string.settings_mobile_quality),
                hint = stringResource(R.string.settings_mobile_quality_hint),
                options = VideoQuality.entries,
                selected = maxQualityMobile,
                optionLabel = { it.label },
            ) {
                maxQualityMobile = it
                player.setQualityMax(it, onMobile = true)
            }
            SwitchRow(stringResource(R.string.settings_quality_background), lowerInBackground, stringResource(R.string.settings_quality_background_hint)) {
                lowerInBackground = it
                player.setLowerQualityInBackground(it)
            }
            SwitchRow(stringResource(R.string.settings_stay_paused), stayPaused, stringResource(R.string.settings_stay_paused_hint)) {
                stayPaused = it
                settings.stayPausedAfterInterruption = it
            }

            SectionTitle(R.string.settings_feed)
            SwitchRow(stringResource(R.string.feed_show_shorts), showShorts) {
                showShorts = it
                settings.showShorts = it
                // Fetch the channels' Shorts lists now rather than at the next refresh.
                if (it) refresher.start()
            }
            SwitchRow(stringResource(R.string.feed_hide_watched), hideWatched) {
                hideWatched = it
                settings.hideWatched = it
            }
            SwitchRow(stringResource(R.string.feed_show_streams), showStreams) {
                showStreams = it
                settings.showStreams = it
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
                    modifier = Modifier.fillMaxWidth().clickable { on(SettingsPage.Event.ClearTapped(action)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }

            SectionTitle(R.string.settings_your_data)
            ClickRow(stringResource(R.string.settings_import), stringResource(R.string.settings_import_hint), onClick = onImport)
            ClickRow(stringResource(R.string.settings_export), stringResource(R.string.settings_export_hint), onClick = onExport)

            SectionTitle(R.string.settings_links)
            OpenLinksRow()

            SectionTitle(R.string.settings_search)
            SwitchRow(stringResource(R.string.settings_remote_suggestions), remoteSuggestions, stringResource(R.string.settings_remote_suggestions_hint)) {
                remoteSuggestions = it
                settings.remoteSuggestions = it
            }

            SectionTitle(R.string.settings_updates)
            SwitchRow(stringResource(R.string.settings_adapter_updates), adapterUpdatesOn, stringResource(R.string.settings_adapter_updates_hint)) {
                on(SettingsPage.Event.AdapterSwitch(it))
            }
            val inUse = adapterStatus.inUse
            Text(
                stringResource(if (inUse.downloaded) R.string.settings_adapter_downloaded else R.string.settings_adapter_built_in, inUse.versionName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (adapterUpdatesOn) {
                val last = adapterStatus.lastCheck
                Text(
                    if (last == 0L) {
                        stringResource(R.string.settings_adapter_never_checked)
                    } else {
                        adapterStatus.lastResult
                            ?.let { stringResource(R.string.settings_adapter_last_check, relativeAge(last), stringResource(it.label)) }
                            ?: stringResource(R.string.settings_adapter_last_check_only, relativeAge(last))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                TextButton(
                    onClick = { on(SettingsPage.Event.CheckNow) },
                    enabled = !page.checking,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text(stringResource(R.string.settings_adapter_check_now)) }
            }

            SectionTitle(R.string.settings_about)
            Text(
                stringResource(R.string.open_diagnostics),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDiagnostics).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
    if (page.dialog == SettingsDialog.AdapterConsent) {
        // Explicit consent (F-Droid policy): what is downloaded, from where, and that it is not
        // checked by F-Droid or an app store. Declining is as easy as accepting.
        AlertDialog(
            onDismissRequest = { on(SettingsPage.Event.Dismissed) },
            title = { Text(stringResource(R.string.settings_adapter_confirm_title)) },
            text = { Text(stringResource(R.string.settings_adapter_confirm_text)) },
            confirmButton = {
                TextButton(onClick = { on(SettingsPage.Event.Agreed) }) { Text(stringResource(R.string.settings_adapter_confirm_on)) }
            },
            dismissButton = { TextButton(onClick = { on(SettingsPage.Event.Dismissed) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    (page.dialog as? SettingsDialog.Clear)?.let { clear ->
        AlertDialog(
            onDismissRequest = { on(SettingsPage.Event.Dismissed) },
            text = { Text(stringResource(clear.action.question)) },
            confirmButton = {
                TextButton(onClick = { on(SettingsPage.Event.Agreed) }) { Text(stringResource(R.string.history_clear_do)) }
            },
            dismissButton = { TextButton(onClick = { on(SettingsPage.Event.Dismissed) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** What the last update check found, in the app's language (issue #41); the log keeps English. */
private val AdapterUpdates.CheckResult.label: Int
    get() = when (this) {
        is AdapterUpdates.CheckResult.UpToDate -> R.string.settings_adapter_result_up_to_date
        is AdapterUpdates.CheckResult.Installed -> R.string.settings_adapter_result_installed
        is AdapterUpdates.CheckResult.NotPublished -> R.string.settings_adapter_result_none
        is AdapterUpdates.CheckResult.Rejected -> R.string.settings_adapter_result_rejected
        is AdapterUpdates.CheckResult.Failed -> R.string.settings_adapter_result_failed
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
        // Quieter than the neon, which stays for the switches (issue #61).
        color = SectionText,
        // A heading, so a screen reader can jump from section to section (issue #63).
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A setting that is on or off; the whole row switches it, and TalkBack hears its state (issue #62). */
@Composable
private fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The gap keeps long (German) labels off the switch (issue #55).
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = veneerSwitchColors(),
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
        Text(optionLabel(selected), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                val scroll = rememberScrollState()
                Column(Modifier.selectableGroup().scrollHints(scroll).verticalScroll(scroll)) {
                    options.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = option == selected, role = Role.RadioButton) {
                                    open = false
                                    onSelect(option)
                                }
                                // A full-size touch target (issue #64: these were about 40 dp).
                                .heightIn(min = 48.dp),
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

/**
 * The home tabs in their order; the first is the start tab. A visible way to what holding
 * and dragging a tab does (issue #66), with the handles the playlists have (owner's choice
 * over arrows). Stored when the finger lets go. A screen reader gets "move up / down".
 */
@Composable
private fun TabOrderRow(settings: AppSettings) {
    var open by remember { mutableStateOf(false) }
    var order by remember(settings.restores) { mutableStateOf(settings.tabOrder) }
    val title = stringResource(R.string.settings_tab_order)
    val names = order.associateWith { stringResource(it.label) }
    ClickRow(title, order.joinToString(stringResource(R.string.settings_tab_order_separator)) { names.getValue(it) }) { open = true }
    if (!open) return
    var dragging by remember { mutableStateOf<HomeTab?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { TAB_ORDER_ROW.toPx() }
    val haptics = LocalHapticFeedback.current
    fun move(tab: HomeTab, by: Int) {
        val from = order.indexOf(tab)
        order = order.toMutableList().apply { add(from + by, removeAt(from)) }
        settings.tabOrder = order
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column {
                Text(stringResource(R.string.settings_tab_order_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                order.forEachIndexed { index, tab ->
                    // Keyed, so a row keeps its drag gesture while it changes places.
                    key(tab) {
                        val isDragged = dragging == tab
                        val endDrag = {
                            dragging = null
                            dragOffset = 0f
                            settings.tabOrder = order
                        }
                        val up = CustomAccessibilityAction(stringResource(R.string.playlist_move_up)) { move(tab, -1); true }.takeIf { index > 0 }
                        val down = CustomAccessibilityAction(stringResource(R.string.playlist_move_down)) { move(tab, 1); true }.takeIf { index < order.lastIndex }
                        Row(
                            Modifier.fillMaxWidth().height(TAB_ORDER_ROW)
                                .zIndex(if (isDragged) 1f else 0f)
                                .graphicsLayer { translationY = if (isDragged) dragOffset else 0f }
                                .background(if (isDragged) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent, RoundedCornerShape(8.dp))
                                .semantics(mergeDescendants = true) { customActions = listOfNotNull(up, down) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                // The handle's lines start where the dialog's texts do.
                                Modifier.offset(x = (-12).dp).size(48.dp).pointerInput(tab) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragging = tab
                                            dragOffset = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            val drag = DragOrder(order, dragOffset).moved(tab, amount.y) { rowPx }
                                            order = drag.order
                                            dragOffset = drag.offset
                                        },
                                        onDragEnd = endDrag,
                                        onDragCancel = endDrag,
                                    )
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_drag_handle),
                                    contentDescription = stringResource(R.string.playlist_drag),
                                    tint = if (isDragged) NeonText else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(names.getValue(tab), color = MaterialTheme.colorScheme.onSurface)
                                if (index == 0) Text(stringResource(R.string.settings_start_tab), style = MaterialTheme.typography.bodySmall, color = NeonText)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.done)) } },
    )
}

private val TAB_ORDER_ROW = 56.dp

/**
 * Whether Android sends YouTube links to Veneer, and a shortcut to the system page that
 * changes it. Veneer cannot own youtube.com, so Android leaves the choice to the user:
 * "Open by default", then "Add link". Read again whenever the page comes back into view.
 */
@Composable
private fun OpenLinksRow() {
    val context = LocalContext.current
    var status by remember { mutableStateOf(linkStatus(context)) }
    LifecycleResumeEffect(Unit) {
        status = linkStatus(context)
        onPauseOrDispose { }
    }
    val (on, all) = status
    val hint = when {
        all > 0 && on == all -> stringResource(R.string.settings_open_links_all)
        on > 0 -> stringResource(R.string.settings_open_links_some, on, all)
        else -> stringResource(R.string.settings_open_links_off)
    }
    ClickRow(stringResource(R.string.settings_open_links), hint) {
        val intent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.fromParts("package", context.packageName, null))
        runCatching { context.startActivity(intent) }
    }
}

/** How many of Veneer's YouTube addresses the user allowed, out of all of them. */
private fun linkStatus(context: Context): Pair<Int, Int> {
    val manager = context.getSystemService(DomainVerificationManager::class.java) ?: return 0 to 0
    val state = runCatching { manager.getDomainVerificationUserState(context.packageName) }.getOrNull() ?: return 0 to 0
    if (!state.isLinkHandlingAllowed) return 0 to state.hostToStateMap.size
    val hosts = state.hostToStateMap
    return hosts.values.count { it != DomainVerificationUserState.DOMAIN_STATE_NONE } to hosts.size
}
