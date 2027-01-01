package io.github.gthclde.veneer.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import kotlin.math.abs

/**
 * Pictures for the screenshots, drawn from each address instead of loaded: no real videos,
 * channels or faces appear, and nothing is fetched. Thumbnails are a gradient with soft
 * shapes, avatars a coloured circle with the channel's initial.
 */
@OptIn(ExperimentalCoilApi::class)
object SampleImages {
    /** Avatar addresses end with the channel's initial and a hue: ".../avatar/O/210". */
    fun avatarUrl(initial: Char, hue: Int) = "https://sample.invalid/avatar/$initial/$hue"

    val handler = AsyncImagePreviewHandler { request ->
        val url = request.data.toString()
        val bitmap = if (url.startsWith("https://sample.invalid/avatar/")) {
            val (initial, hue) = url.removePrefix("https://sample.invalid/avatar/").split('/')
            avatar(initial.first(), hue.toFloat())
        } else {
            thumbnail(url)
        }
        bitmap.asImage()
    }

    private fun thumbnail(url: String): Bitmap {
        // Spread out: similar addresses get far-apart colours.
        val seed = abs((url.hashCode().toLong() * 2_654_435_761L).toInt() ushr 3)
        val hue = (seed % 12) * 30f + 8f
        // A GIF in a comment says its size, as it need not be 16:9.
        val (w, h) = Regex("""/(\d+)x(\d+)_""").find(url)?.destructured?.let { (w, h) -> w.toInt() to h.toInt() } ?: (640 to 360)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            hsv(hue, 0.55f, 0.85f), hsv((hue + 50) % 360, 0.75f, 0.35f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        // A low "horizon" and two soft discs, placed from the seed.
        paint.color = hsv((hue + 180) % 360, 0.35f, 0.25f, alpha = 150)
        canvas.drawRect(0f, h * (0.62f + (seed % 7) / 50f), w.toFloat(), h.toFloat(), paint)
        paint.color = hsv((hue + 30) % 360, 0.2f, 1f, alpha = 120)
        canvas.drawCircle(w * (0.2f + (seed % 11) / 20f), h * 0.38f, h * 0.22f, paint)
        paint.color = hsv((hue + 300) % 360, 0.4f, 1f, alpha = 70)
        canvas.drawCircle(w * (0.75f - (seed % 5) / 20f), h * 0.55f, h * 0.34f, paint)
        return bitmap
    }

    private fun avatar(initial: Char, hue: Float): Bitmap {
        val size = 176
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = hsv(hue, 0.5f, 0.75f)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.color = android.graphics.Color.WHITE
        paint.textSize = size * 0.5f
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        val y = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(initial.toString(), size / 2f, y, paint)
        return bitmap
    }

    private fun hsv(h: Float, s: Float, v: Float, alpha: Int = 255): Int =
        android.graphics.Color.HSVToColor(alpha, floatArrayOf(h, s, v))
}
