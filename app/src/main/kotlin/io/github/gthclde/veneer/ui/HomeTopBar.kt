package io.github.gthclde.veneer.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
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
    Row(modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .height(40.dp)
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
        IncognitoSwitch(settings.incognito, Modifier.padding(start = 4.dp)) { settings.incognito = it }
        IconButton(onClick = onOpenSettings) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_title), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * Incognito without words: the icon and a small switch, grey when off and green on a tinted
 * pill when on. Always there, so it can be switched on from the home page as well.
 */
@Composable
private fun IncognitoSwitch(on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.incognito_chip)
    val mark = if (on) NeonText else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(CircleShape)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_incognito), contentDescription = null, tint = mark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            val knob by animateDpAsState(if (on) 15.dp else 3.dp, label = "incognito switch")
            Box(Modifier.size(width = 30.dp, height = 17.dp).clip(CircleShape).background(if (on) mark else MaterialTheme.colorScheme.outline)) {
                Box(
                    Modifier
                        .offset { IntOffset(knob.roundToPx(), 0) }
                        .align(Alignment.CenterStart)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant),
                )
            }
        }
    }
}

/**
 * Fades a row that scrolls sideways out at the edges where more is to come, instead of cutting
 * a word in half (issue #51).
 */
fun Modifier.fadingEdges(moreBefore: Boolean, moreAfter: Boolean): Modifier =
    if (!moreBefore && !moreAfter) {
        this
    } else {
        graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            val edge = 32.dp.toPx()
            if (moreBefore) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = edge), blendMode = BlendMode.DstIn)
            }
            if (moreAfter) {
                drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - edge, endX = size.width), blendMode = BlendMode.DstIn)
            }
        }
    }

/**
 * Fades the top of a list out while there is more above it, so a row that is partly out of
 * sight, or one that is no longer the first after a refresh, looks like it: [strength] goes
 * from 0 (nothing above, no fade) to 1.
 */
fun Modifier.fadingTop(strength: () -> Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val fade = strength()
        if (fade > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - fade), Color.Black), startY = 0f, endY = 48.dp.toPx()),
                size = size.copy(height = 48.dp.toPx()),
                blendMode = BlendMode.DstIn,
            )
        }
    }
