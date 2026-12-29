package io.github.gthclde.veneer.screenshots

import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.ui.CommentsModel
import io.github.gthclde.veneer.ui.CommentsState
import io.github.gthclde.veneer.web.CommentsEntry
import io.github.gthclde.veneer.web.WebClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Comments end with their video (issue #44). Here because the app's log needs Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = android.app.Application::class)
class CommentsModelTest {
    /** A model that has asked for its comments; the answer (a failure) waits for [answer]. */
    private class Asked {
        val answer = CountDownLatch(1)
        private val asked = CountDownLatch(1)
        val screen = CoroutineScope(Job() + Dispatchers.Unconfined)
        val model = CommentsModel(
            YouTubeHttp(OkHttpClient.Builder().addInterceptor { asked.countDown(); answer.await(); throw IOException("no network") }.build()),
            screen,
            CommentsEntry(countText = null, top = "top", newest = null, message = null),
            WebClient("WEB", "1", "2.0", null, null, null),
            "en",
        )

        init {
            model.on(CommentsState.Event.Opened)
            assertTrue("asked", asked.await(5, TimeUnit.SECONDS))
        }

        val request: Job get() = screen.coroutineContext[Job]!!.children.single().children.single()
        fun finish(request: Job) {
            answer.countDown()
            val done = CountDownLatch(1)
            request.invokeOnCompletion { done.countDown() }
            assertTrue("finished", done.await(5, TimeUnit.SECONDS))
        }
    }

    @Test fun anAnswerArrivesWhileTheVideoIsThere() = with(Asked()) {
        val before = model.state
        finish(request)
        assertTrue("failed", model.state != before)
    }

    @Test fun closedWithItsVideoItTakesNoAnswerAndLeavesTheScreenAlone() = with(Asked()) {
        val before = model.state
        val running = request
        model.close()
        finish(running)
        assertEquals(before, model.state)
        assertTrue(screen.isActive)
    }
}
