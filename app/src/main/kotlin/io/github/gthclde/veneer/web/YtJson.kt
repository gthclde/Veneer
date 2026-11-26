package io.github.gthclde.veneer.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Small, forgiving helpers for YouTube's page data. Every lookup returns null instead of
 * throwing, so one renamed field costs one detail, not the whole page.
 */
internal object YtJson {
    val parser = Json { ignoreUnknownKeys = true; isLenient = true }

    /** The JSON object assigned to `var <name> = {…};` (or `window["<name>"] = {…};`) in a page. */
    fun assignedObject(html: String, name: String): JsonObject? {
        val markers = listOf("var $name = ", "window[\"$name\"] = ", "$name = ")
        for (marker in markers) {
            var from = 0
            while (true) {
                val at = html.indexOf(marker, from)
                if (at < 0) break
                val start = at + marker.length
                if (start < html.length && html[start] == '{') {
                    val end = matchingBrace(html, start)
                    if (end > start) {
                        val parsed = runCatching { parser.parseToJsonElement(html.substring(start, end + 1)) }.getOrNull()
                        if (parsed is JsonObject) return parsed
                    }
                }
                from = start
            }
        }
        return null
    }

    /** The JSON object that follows the first occurrence of [marker] (for example `"KEY":`). */
    fun objectAfter(text: String, marker: String): JsonObject? {
        val at = text.indexOf(marker)
        if (at < 0) return null
        val start = text.indexOf('{', at + marker.length).takeIf { it >= 0 && text.substring(at + marker.length, it).isBlank() } ?: return null
        val end = matchingBrace(text, start)
        if (end < 0) return null
        return runCatching { parser.parseToJsonElement(text.substring(start, end + 1)) }.getOrNull() as? JsonObject
    }

    /** Index of the brace closing the object that opens at [start], aware of JSON strings. */
    private fun matchingBrace(text: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
        }
        return -1
    }
}

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

internal operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

internal fun JsonElement?.at(vararg path: String): JsonElement? = path.fold(this) { node, key -> node[key] }

internal val JsonElement?.array: List<JsonElement> get() = (this as? JsonArray).orEmpty()

internal val JsonElement?.string: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal val JsonElement?.boolean: Boolean? get() = (this as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

internal val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.content?.toLongOrNull()

/** Visible text in any of YouTube's text shapes: simpleText, runs, or content. */
internal val JsonElement?.text: String?
    get() {
        if (this == null) return null
        this["simpleText"].string?.let { return it }
        this["content"].string?.let { return it }
        val runs = this["runs"].array
        if (runs.isNotEmpty()) return runs.joinToString("") { it["text"].string.orEmpty() }
        return null
    }

/** The accessibility label of a text node, often the long form ("8.7 million views"). */
internal val JsonElement?.accessibilityLabel: String?
    get() = this.at("accessibility", "accessibilityData", "label").string

/** Every value stored under [key], depth first in document order, not descending into matches. */
internal fun JsonElement?.findAll(key: String, limit: Int = Int.MAX_VALUE): List<JsonElement> {
    val out = ArrayList<JsonElement>()
    fun walk(node: JsonElement?, depth: Int) {
        if (node == null || depth > 64 || out.size >= limit) return
        when (node) {
            is JsonObject -> for ((k, v) in node) {
                if (k == key) out += v else walk(v, depth + 1)
                if (out.size >= limit) return
            }
            is JsonArray -> for (v in node) walk(v, depth + 1)
            else -> Unit
        }
    }
    walk(this, 0)
    return out
}

internal fun JsonElement?.findFirst(key: String): JsonElement? = findAll(key, limit = 1).firstOrNull()

/** The largest image URL among YouTube's `thumbnails` / `sources` lists, made absolute. */
internal fun JsonElement?.bestImageUrl(): String? {
    val images = (this["thumbnails"] ?: this["sources"]).array
    val best = images.maxByOrNull { it["width"].long ?: 0 } ?: return null
    val url = best["url"].string ?: return null
    return if (url.startsWith("//")) "https:$url" else url
}
