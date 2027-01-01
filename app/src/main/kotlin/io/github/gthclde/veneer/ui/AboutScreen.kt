package io.github.gthclde.veneer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.adapter.AdapterUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

private const val SOURCE = "https://github.com/gthclde/Veneer"

/** The app's version, its source and its licences, and the way to the diagnostics (issue #34). */
@Composable
fun AboutScreen(versionName: String, adapterUpdates: AdapterUpdates, onOpen: (Route) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val adapter by adapterUpdates.status.collectAsState()
    val uri = LocalUriHandler.current
    Column(modifier) {
        PageHeader(stringResource(R.string.about_title), onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            AboutRow(stringResource(R.string.about_version), versionName)
            AboutRow(
                stringResource(R.string.about_adapter),
                stringResource(
                    if (adapter.inUse.downloaded) R.string.settings_adapter_downloaded else R.string.settings_adapter_built_in,
                    adapter.inUse.versionName,
                ),
            )
            AboutRow(stringResource(R.string.about_source), SOURCE.removePrefix("https://")) { uri.openSafely(SOURCE) }
            AboutRow(stringResource(R.string.open_diagnostics), stringResource(R.string.about_diagnostics_hint)) { onOpen(Route.Diagnostics) }

            SectionTitle(stringResource(R.string.about_licences), Modifier.padding(start = LIST_MARGIN, top = 20.dp, bottom = 4.dp))
            AboutRow("Veneer", "Apache License 2.0") { onOpen(Route.Licence(LicenceText.VENEER)) }
            AboutRow("uBlock Origin", "GNU General Public License 3.0") { onOpen(Route.Licence(LicenceText.UBLOCK)) }
            AboutRow("GeckoView", stringResource(R.string.about_engine_hint)) { onOpen(Route.EngineLicences) }
            AboutRow(stringResource(R.string.about_notice), stringResource(R.string.about_notice_hint)) { onOpen(Route.Licence(LicenceText.NOTICE)) }
        }
    }
}

@Composable
private fun AboutRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val click = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Column(Modifier.fillMaxWidth().then(click).padding(horizontal = LIST_MARGIN, vertical = 10.dp)) {
        Text(label)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One licence text, wrapped for the phone, with its web addresses as links. */
@Composable
fun LicenceScreen(text: LicenceText, onBack: () -> Unit, modifier: Modifier) {
    val assets = LocalContext.current.assets
    val linkColor = MaterialTheme.colorScheme.primary
    val paragraphs by produceState(emptyList<AnnotatedString>(), text, linkColor) {
        val style = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        value = withContext(Dispatchers.IO) {
            licenceParagraphs(assets.open(text.asset).bufferedReader().use { it.readText() }).map { withLinks(it, style) }
        }
    }
    val title = when (text) {
        LicenceText.VENEER -> "Veneer"
        LicenceText.UBLOCK -> "uBlock Origin"
        LicenceText.NOTICE -> stringResource(R.string.about_notice)
    }
    Column(modifier) {
        PageHeader(title, onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = LIST_MARGIN, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(paragraphs) { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private val WEB_ADDRESS = Regex("""https?://[^\s<>()"]*[^\s<>()".,;:]""")

private fun withLinks(text: String, style: TextLinkStyles): AnnotatedString = buildAnnotatedString {
    var end = 0
    for (match in WEB_ADDRESS.findAll(text)) {
        append(text.substring(end, match.range.first))
        withLink(LinkAnnotation.Url(match.value, style)) { append(match.value) }
        end = match.range.last + 1
    }
    append(text.substring(end))
}

/** Opens a page in the browser; without a browser nothing happens. */
private fun UriHandler.openSafely(address: String) {
    runCatching { openUri(address) }
}

/**
 * The browser engine's own list of licences (`about:license`), which Mozilla builds into it.
 * Shown by the engine itself; links on it open in the browser, so this never becomes one.
 */
@Composable
fun EngineLicencesScreen(runtime: GeckoRuntime, onBack: () -> Unit, modifier: Modifier) {
    val uri = LocalUriHandler.current
    val session = remember {
        GeckoSession().apply {
            navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny> {
                    if (request.uri.startsWith("about:")) return GeckoResult.allow()
                    if (request.uri.startsWith("https://") || request.uri.startsWith("http://")) uri.openSafely(request.uri)
                    return GeckoResult.deny()
                }
            }
            open(runtime)
            loadUri("about:license")
        }
    }
    DisposableEffect(session) { onDispose { session.close() } }
    Column(modifier) {
        PageHeader("GeckoView", onBack)
        AndroidView(
            factory = { context -> GeckoView(context).apply { setSession(session) } },
            onRelease = { it.releaseSession() },
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
