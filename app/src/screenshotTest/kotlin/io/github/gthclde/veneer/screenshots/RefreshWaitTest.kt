package io.github.gthclde.veneer.screenshots

import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A refresh asked for while another runs waits for it and then runs, instead of being dropped
 * (issue #42: a pull to refresh during the 4-hourly background refresh did nothing). Runs with
 * the screenshots, which bring the database to the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = android.app.Application::class)
class RefreshWaitTest : ScreenshotBase() {
    @Test fun aSecondRefreshWaitsForTheRunningOneAndThenRuns() {
        val world = world()
        val channels = runBlocking { world.subscriptions.observeSubscriptions().first() }.size
        // Every request waits until the test lets go, then fails: the first refresh stays busy.
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor {
            release.await(10, TimeUnit.SECONDS)
            throw IOException("test: no network")
        }.build()
        val refresher = FeedRefresher(world.subscriptions, YouTubeHttp(client), includeShorts = { false })

        runBlocking(Dispatchers.Default) {
            withTimeout(30_000) {
                val first = async { refresher.refresh(maxAgeMs = 0) }
                refresher.progress.first { it.running }
                val second = async { refresher.refresh(maxAgeMs = 0) }
                release.countDown()
                assertEquals("the first refresh took every channel", channels, first.await())
                assertEquals("the second one ran after it, not dropped", channels, second.await())
            }
        }
    }
}
