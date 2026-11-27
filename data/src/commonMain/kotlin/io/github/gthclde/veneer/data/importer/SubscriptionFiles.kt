package io.github.gthclde.veneer.data.importer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Subscription lists as text: NewPipe's JSON export and Google Takeout's CSV. */
object SubscriptionFiles {
    private const val YOUTUBE_SERVICE = 0

    /**
     * NewPipe's "Export subscriptions" file:
     * `{"app_version": …, "subscriptions": [{"service_id": 0, "url": "…/channel/UC…", "name": "…"}]}`.
     * Null when the text is not such a file.
     */
    fun newPipeJson(text: String): ImportData? {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val list = runCatching { root.getValue("subscriptions").jsonArray }.getOrNull() ?: return null
        val channels = ArrayList<ImportedChannel>()
        val skipped = HashMap<String, Int>()
        for (entry in list) {
            val obj = runCatching { entry.jsonObject }.getOrNull() ?: continue
            val service = obj["service_id"]?.jsonPrimitive?.intOrNull ?: YOUTUBE_SERVICE
            val url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val id = YouTubeIds.channel(url)
            if (service != YOUTUBE_SERVICE || id == null) {
                skipped.count(if (service != YOUTUBE_SERVICE) "other service" else "not a channel")
                continue
            }
            channels += ImportedChannel(id, obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: id)
        }
        return ImportData(subscriptions = channels.distinctBy { it.channelId }, skipped = skipped)
    }

    /**
     * Google Takeout's `subscriptions.csv`: a header ("Channel Id,Channel Url,Channel Title",
     * column names translated in other languages) and one channel per line. The channel ID is
     * found by its shape, so the column order and header language do not matter.
     */
    fun takeoutCsv(text: String): ImportData? {
        val rows = parseCsv(text).filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return null
        val channels = rows.mapNotNull { row ->
            val idIndex = row.indexOfFirst { YouTubeIds.channel(it) != null }
            if (idIndex < 0) return@mapNotNull null
            val id = YouTubeIds.channel(row[idIndex])!!
            // The title is the cell that is neither the ID nor a URL.
            val title = row.withIndex().firstOrNull { (i, cell) -> i != idIndex && cell.isNotBlank() && !cell.startsWith("http") && YouTubeIds.channel(cell) == null }?.value
            ImportedChannel(id, title ?: id)
        }
        if (channels.isEmpty()) return null
        return ImportData(subscriptions = channels.distinctBy { it.channelId })
    }

    /** Minimal RFC 4180 reader: commas, quoted cells with "" escapes, CRLF or LF. */
    internal fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val body = text.removePrefix("﻿")
        while (i < body.length) {
            val c = body[i]
            when {
                quoted && c == '"' && i + 1 < body.length && body[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row += cell.toString(); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < body.length && body[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear()
                    rows += row; row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}

internal fun MutableMap<String, Int>.count(reason: String, n: Int = 1) {
    this[reason] = (this[reason] ?: 0) + n
}
