package io.github.gthclde.veneer.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.AppSettings

/**
 * The row above the home tabs (issue #51, owner's design): the search as a field that opens
 * the search page, incognito as an icon with a small switch, and the settings. The tabs below
 * have the full width for themselves.
 */
@Composable
fun HomeTopBar(settings: AppSettings, onOpenSearch: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = LIST_MARGIN, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .height(HOME_FIELD_HEIGHT)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(role = Role.Button, onClick = onOpenSearch)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            // With large fonts the sentence does not fit: then the one word, not a cut sentence.
            var short by remember(LocalDensity.current.fontScale, LocalWindowInfo.current.containerSize.width) { mutableStateOf(false) }
            Text(
                stringResource(if (short) R.string.search_open else R.string.search_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow) short = true },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        IncognitoSwitch(settings.incognito, Modifier.padding(start = 8.dp)) { settings.incognito = it }
        IconButton(onClick = onOpenSettings) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_title), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * Incognito without words: the icon and a small switch in a pill as high as the search field
 * next to it, grey when off and tinted green when on. Always there, so it can be switched on
 * from the home page as well. The touch area is the pill (Compose widens it to 48 dp for the
 * finger without drawing more).
 */
@Composable
private fun IncognitoSwitch(on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.incognito_chip)
    val mark = if (on) NeonText else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .height(HOME_FIELD_HEIGHT)
            .clip(CircleShape)
            .background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_incognito), contentDescription = null, tint = mark, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        val knob by animateDpAsState(if (on) 17.dp else 3.dp, label = "incognito switch")
        Box(Modifier.size(width = 34.dp, height = 20.dp).clip(CircleShape).background(if (on) mark else MaterialTheme.colorScheme.outline)) {
            Box(
                Modifier
                    .offset { IntOffset(knob.roundToPx(), 0) }
                    .align(Alignment.CenterStart)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
    }
}

private val HOME_FIELD_HEIGHT = 40.dp
