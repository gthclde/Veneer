package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLinksTest {
    @Test fun plainLink() = assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", videoLink("aqz-KE-bpKQ"))

    @Test fun linkWithStartTime() = assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ&t=95s", videoLink("aqz-KE-bpKQ", 95))

    @Test fun noStartTimeAtTheBeginning() = assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", videoLink("aqz-KE-bpKQ", 0))
}
