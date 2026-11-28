package io.github.gthclde.veneer.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.gthclde.veneer.MainActivity

/** The video's address on YouTube; [atSeconds] adds a start time ("&t=95s"). */
fun videoLink(videoId: String, atSeconds: Long? = null): String =
    "https://www.youtube.com/watch?v=$videoId" + (atSeconds?.takeIf { it > 0 }?.let { "&t=${it}s" } ?: "")

/**
 * Android's share sheet with the video's link (it also offers "Copy"), starting at [atSeconds]
 * if given. Veneer itself takes shared links, so it is left out of the list.
 */
fun shareVideo(context: Context, videoId: String, title: String?, atSeconds: Long? = null) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, videoLink(videoId, atSeconds))
        if (!title.isNullOrBlank()) {
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
        }
    }
    val chooser = Intent.createChooser(send, null).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
    }
    context.startActivity(chooser)
}
