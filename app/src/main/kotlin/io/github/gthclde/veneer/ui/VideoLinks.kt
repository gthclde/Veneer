package io.github.gthclde.veneer.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import io.github.gthclde.veneer.MainActivity
import io.github.gthclde.veneer.R

/** The video's address on YouTube; [atSeconds] adds a start time ("&t=95s"). */
fun videoLink(videoId: String, atSeconds: Long? = null): String =
    "https://www.youtube.com/watch?v=$videoId" + (atSeconds?.takeIf { it > 0 }?.let { "&t=${it}s" } ?: "")

/**
 * Android's share sheet with the video's link (it also offers "Copy"). Veneer itself takes
 * shared links, so it is left out of the list.
 */
fun shareVideo(context: Context, videoId: String, title: String?) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, videoLink(videoId))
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

/**
 * The video in the browser, to compare with YouTube's own page. Veneer also opens YouTube
 * links, so the link is sent to a browser explicitly (the selector asks for an app of the
 * "browser" category; Android asks which one if there are several and none is the default).
 */
fun openInBrowser(context: Context, videoId: String, atSeconds: Long? = null) {
    val view = Intent(Intent.ACTION_VIEW, videoLink(videoId, atSeconds).toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        selector = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
    }
    try {
        context.startActivity(view)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.video_no_browser, Toast.LENGTH_SHORT).show()
    }
}
