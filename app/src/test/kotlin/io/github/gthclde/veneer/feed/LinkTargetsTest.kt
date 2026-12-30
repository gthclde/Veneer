package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.player.VideoLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkTargetsTest {
    private val list = "PLRqwX-V7Uu6ZiZxtDDRCi6uhfTH4FilpH"

    @Test
    fun playlists() {
        listOf(
            "https://www.youtube.com/playlist?list=$list",
            "https://m.youtube.com/playlist?list=$list&si=abc",
            "https://music.youtube.com/playlist/?feature=share&list=$list",
            "Watch this: https://youtube.com/playlist?list=$list",
        ).forEach { assertEquals(it, LinkTarget.Playlist(list), LinkTargets.parse(it)) }
    }

    @Test
    fun aVideoInAPlaylistIsTheVideo() {
        assertEquals(
            LinkTarget.Video(VideoLink("dQw4w9WgXcQ", 42)),
            LinkTargets.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=$list&t=42"),
        )
    }

    @Test
    fun channels() {
        assertEquals(LinkTarget.Channel(ChannelRef.Path("/@RickAstleyYT")), LinkTargets.parse("https://www.youtube.com/@RickAstleyYT"))
        assertEquals(LinkTarget.Channel(ChannelRef.Id("UCuAXFkgsw1L7xaCfnd5JJOw")), LinkTargets.parse("https://youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw"))
    }

    @Test
    fun notAPlaylist() {
        assertNull(LinkTargets.playlist("https://www.youtube.com/playlist"))
        assertNull(LinkTargets.playlist("https://example.com/playlist?list=$list"))
        assertNull(LinkTargets.playlist("https://www.youtube.com/playlist?list=a%20b"))
    }

    @Test
    fun searchTextIsOnlyALinkWhenItIsAnAddress() {
        assertNull(LinkTargets.parseAddress("dQw4w9WgXcQ"))
        assertNull(LinkTargets.parseAddress("@RickAstleyYT"))
        assertNull(LinkTargets.parseAddress("rick astley youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(LinkTargets.parseAddress("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(LinkTarget.Video(VideoLink("dQw4w9WgXcQ")), LinkTargets.parseAddress(" https://youtu.be/dQw4w9WgXcQ "))
        assertEquals(LinkTarget.Video(VideoLink("dQw4w9WgXcQ")), LinkTargets.parseAddress("youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(LinkTarget.Playlist(list), LinkTargets.parseAddress("www.youtube.com/playlist?list=$list"))
        assertEquals(LinkTarget.Channel(ChannelRef.Path("/@RickAstleyYT")), LinkTargets.parseAddress("m.youtube.com/@RickAstleyYT"))
    }

    @Test
    fun everyKindOfLinkIsFoundInSharedText() {
        assertEquals(LinkTarget.Playlist(list), LinkTargets.parse("My list (https://www.youtube.com:443/playlist?list=$list)."))
        assertEquals(LinkTarget.Channel(ChannelRef.Path("/@RickAstleyYT")), LinkTargets.parse("See https://example.com and https://youtube.com/@RickAstleyYT."))
        // A youtu.be link is a video or nothing.
        assertNull(LinkTargets.parse("https://youtu.be/@RickAstleyYT"))
        assertNull(LinkTargets.parse("https://youtu.be/playlist?list=$list"))
    }
}
