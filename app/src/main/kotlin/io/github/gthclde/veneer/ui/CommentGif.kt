package io.github.gthclde.veneer.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.decode.BitmapFactoryDecoder
import coil3.request.ImageRequest
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.web.CommentGif

private val MAX_WIDTH = 240.dp
private val MAX_HEIGHT = 160.dp

/** A comment's GIF (issue #174), small in the list; a tap shows it large. */
@Composable
fun CommentGifView(gif: CommentGif) {
    var large by rememberSaveable(gif.url) { mutableStateOf(false) }
    val ratio = gif.width.toFloat() / gif.height
    Gif(
        gif,
        Modifier
            .padding(top = 6.dp, bottom = 6.dp)
            .widthIn(max = listWidth(gif, ratio))
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClickLabel = stringResource(R.string.comments_gif_enlarge)) { large = true },
    )
    if (large) {
        Dialog(onDismissRequest = { large = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color(0xE6000000))
                    .clickable(onClickLabel = stringResource(R.string.comments_gif_close)) { large = false }
                    .safeDrawingPadding()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Gif(gif, Modifier.fillMaxSize())
            }
        }
    }
}

/** As wide as the GIF itself, unless that makes it wider or higher than a list should show. */
private fun listWidth(gif: CommentGif, ratio: Float): Dp = min(min(gif.width.dp, MAX_WIDTH), MAX_HEIGHT * ratio)

@Composable
private fun Gif(gif: CommentGif, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(gif.url) {
        ImageRequest.Builder(context).data(gif.url)
            // Android's animations are switched off: this decoder draws the first picture only.
            .apply { if (!ValueAnimator.areAnimatorsEnabled()) decoderFactory(BitmapFactoryDecoder.Factory()) }
            .build()
    }
    var failed by remember(gif.url) { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        AsyncImage(
            model = request,
            contentDescription = stringResource(R.string.comments_gif),
            contentScale = ContentScale.Fit,
            onState = { failed = it is AsyncImagePainter.State.Error },
            modifier = Modifier.fillMaxSize(),
        )
        if (failed) {
            Text(
                stringResource(R.string.comments_gif_failed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}
