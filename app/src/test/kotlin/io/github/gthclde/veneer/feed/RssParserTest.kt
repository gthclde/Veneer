package io.github.gthclde.veneer.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RssParserTest {
    private val channel = "UCuAXFkgsw1L7xaCfnd5JJOw"

    // Shape of YouTube's channel feed (namespaces, elements and attributes as served).
    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
         <link rel="self" href="http://www.youtube.com/feeds/videos.xml?channel_id=$channel"/>
         <id>yt:channel:uAXFkgsw1L7xaCfnd5JJOw</id>
         <yt:channelId>$channel</yt:channelId>
         <title>Rick Astley</title>
         <link rel="alternate" href="https://www.youtube.com/channel/$channel"/>
         <author>
          <name>Rick Astley</name>
          <uri>https://www.youtube.com/channel/$channel</uri>
         </author>
         <published>2015-02-01T18:28:06+00:00</published>
         <entry>
          <id>yt:video:dQw4w9WgXcQ</id>
          <yt:videoId>dQw4w9WgXcQ</yt:videoId>
          <yt:channelId>$channel</yt:channelId>
          <title>Never Gonna Give You Up &amp; more</title>
          <link rel="alternate" href="https://www.youtube.com/watch?v=dQw4w9WgXcQ"/>
          <author><name>Rick Astley</name><uri>https://www.youtube.com/channel/$channel</uri></author>
          <published>2026-11-20T15:00:06+00:00</published>
          <updated>2026-11-21T01:12:03+00:00</updated>
          <media:group>
           <media:title>Never Gonna Give You Up &amp; more</media:title>
           <media:content url="https://www.youtube.com/v/dQw4w9WgXcQ?version=3" type="application/x-shockwave-flash" width="640" height="390"/>
           <media:thumbnail url="https://i2.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" width="480" height="360"/>
           <media:description>A description with &lt;tags&gt;</media:description>
           <media:community>
            <media:starRating count="18000000" average="5.00" min="1" max="5"/>
            <media:statistics views="1600000000"/>
           </media:community>
          </media:group>
         </entry>
         <entry>
          <id>yt:video:abcdefghijk</id>
          <yt:videoId>abcdefghijk</yt:videoId>
          <yt:channelId>$channel</yt:channelId>
          <title>A Short</title>
          <link rel="alternate" href="https://www.youtube.com/shorts/abcdefghijk"/>
          <published>2026-11-22T08:30:00+00:00</published>
          <media:group><media:community><media:statistics views="12"/></media:community></media:group>
         </entry>
        </feed>
    """.trimIndent()

    private fun parse(xml: String) = RssParser.parse(xml.byteInputStream())

    @Test
    fun channelAndEntries() {
        val feed = parse(sample)
        assertEquals(channel, feed.channelId)
        assertEquals("Rick Astley", feed.channelName)
        assertEquals(listOf("dQw4w9WgXcQ", "abcdefghijk"), feed.entries.map { it.videoId })
        val first = feed.entries[0]
        assertEquals("Never Gonna Give You Up & more", first.title)
        assertEquals(1795186806000L, first.publishedAt)
        assertEquals(false, first.isShort)
        assertEquals(1_600_000_000L, first.views)
    }

    @Test
    fun shortsAreRecognisedByTheirLink() {
        assertEquals(true, parse(sample).entries[1].isShort)
    }

    @Test
    fun emptyFeed() {
        val feed = parse("""<feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015"><yt:channelId>$channel</yt:channelId><title>Quiet</title></feed>""")
        assertEquals("Quiet", feed.channelName)
        assertTrue(feed.entries.isEmpty())
    }

    @Test
    fun brokenDatesAndMissingIdsAreTolerated() {
        val feed = parse(
            """<feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015">
              <entry><yt:videoId>xyzxyzxyzxy</yt:videoId><title>T</title><published>not a date</published></entry>
              <entry><title>No id</title></entry>
            </feed>""",
        )
        assertEquals(1, feed.entries.size)
        assertNull(feed.entries[0].publishedAt)
        assertNull(feed.entries[0].isShort)
    }

    @Test(expected = Exception::class)
    fun doctypeIsRefused() {
        parse("""<?xml version="1.0"?><!DOCTYPE feed [<!ENTITY x SYSTEM "file:///etc/passwd">]><feed xmlns="http://www.w3.org/2005/Atom"><title>&x;</title></feed>""")
    }
}
