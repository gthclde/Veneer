package io.github.gthclde.veneer.feed

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.time.OffsetDateTime
import javax.xml.parsers.SAXParserFactory

/** One video from a channel's RSS feed. RSS carries no duration (filled in later). */
data class RssEntry(
    val videoId: String,
    val title: String,
    val publishedAt: Long?,
    /** From the entry's link: /shorts/ means a Short, /watch a normal video, null unknown. */
    val isShort: Boolean?,
    val views: Long?,
)

data class RssFeed(val channelId: String?, val channelName: String?, val entries: List<RssEntry>)

/**
 * Parses YouTube's channel feed (`/feeds/videos.xml?channel_id=…`, Atom with yt: and media:
 * elements, the newest ~15 videos). Uses SAX from javax.xml, available on Android and in JVM
 * tests; document type declarations are refused (no external entities).
 */
object RssParser {
    private const val ATOM = "http://www.w3.org/2005/Atom"
    private const val YT = "http://www.youtube.com/xml/schemas/2015"
    private const val MEDIA = "http://search.yahoo.com/mrss/"

    fun parse(input: InputStream): RssFeed {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        }
        val handler = Handler()
        factory.newSAXParser().parse(InputSource(input), handler)
        return RssFeed(handler.channelId, handler.channelName, handler.entries)
    }

    private class Handler : DefaultHandler() {
        var channelId: String? = null
        var channelName: String? = null
        val entries = mutableListOf<RssEntry>()

        private val text = StringBuilder()
        private var inEntry = false
        private var inAuthor = false
        private var videoId: String? = null
        private var title: String? = null
        private var published: Long? = null
        private var isShort: Boolean? = null
        private var views: Long? = null

        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            text.setLength(0)
            when {
                uri == ATOM && localName == "entry" -> {
                    inEntry = true
                    videoId = null; title = null; published = null; isShort = null; views = null
                }
                uri == ATOM && localName == "author" -> inAuthor = true
                uri == ATOM && localName == "link" && inEntry && attributes.getValue("rel") == "alternate" -> {
                    val href = attributes.getValue("href").orEmpty()
                    isShort = when {
                        "/shorts/" in href -> true
                        "/watch" in href -> false
                        else -> null
                    }
                }
                uri == MEDIA && localName == "statistics" && inEntry -> views = attributes.getValue("views")?.toLongOrNull()
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            val value = text.toString().trim()
            when {
                uri == ATOM && localName == "entry" -> {
                    val id = videoId
                    if (id != null) entries += RssEntry(id, title.orEmpty(), published, isShort, views)
                    inEntry = false
                }
                uri == ATOM && localName == "author" -> inAuthor = false
                uri == YT && localName == "videoId" && inEntry -> videoId = value
                uri == YT && localName == "channelId" && !inEntry -> channelId = value
                uri == ATOM && localName == "title" && inEntry -> title = value
                uri == ATOM && localName == "title" && !inEntry -> if (channelName == null) channelName = value
                uri == ATOM && localName == "name" && inAuthor && !inEntry -> channelName = value
                uri == ATOM && localName == "published" && inEntry -> published = parseTime(value)
            }
            text.setLength(0)
        }

        private fun parseTime(value: String): Long? =
            runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
    }
}
