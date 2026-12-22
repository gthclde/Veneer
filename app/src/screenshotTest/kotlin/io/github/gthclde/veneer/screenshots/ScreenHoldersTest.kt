package io.github.gthclde.veneer.screenshots

import android.app.Activity
import android.widget.FrameLayout
import io.github.gthclde.veneer.diagnostics.ScreenWatch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The log line about what holds the screen on. Runs with the screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = android.app.Application::class)
class ScreenHoldersTest {
    @Test fun namesTheViewThatHoldsTheScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = FrameLayout(activity)
        activity.setContentView(view)
        val watch = ScreenWatch(activity)
        assertTrue(watch.holders(), "views=[]," in watch.holders())
        view.keepScreenOn = true
        assertTrue(watch.holders(), "views=[FrameLayout]," in watch.holders())
        // The field Gecko keeps its locks in is still there after a GeckoView update.
        assertTrue(watch.holders(), "gecko=none" in watch.holders())
    }
}
