package io.github.gthclde.veneer.data.backup

import androidx.room3.withReadTransaction
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLITE_DATA_TEXT
import androidx.sqlite.SQLiteStatement
import io.github.gthclde.veneer.data.db.VeneerDatabase
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Writes everything the database holds as one JSON object (issue #28): a header, the settings
 * it is given, and every table with every row and column under its name in the schema.
 *
 * The columns are read from the database, not listed here, so a new one cannot be forgotten; a
 * test compares [TABLES] with the schema. The JSON goes straight to the output, row by row:
 * years of history need not fit in memory. One read transaction, so the tables fit together.
 */
class BackupWriter(private val db: VeneerDatabase) {

    /** Returns the number of rows per table, and of videos watched to the end as [WATCHED]. [settings] values: Boolean, number, String or null. */
    suspend fun write(out: Appendable, appVersion: String, createdAt: Long, settings: Map<String, Any?>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        db.withReadTransaction {
            val schema = usePrepared("PRAGMA user_version") { row -> row.step(); row.getLong(0) }
            out.append("{\"format\":").append(json(FORMAT))
            out.append(",\"version\":").append(json(VERSION))
            out.append(",\"app_version\":").append(json(appVersion))
            out.append(",\"db_schema\":").append(json(schema))
            out.append(",\"created_at\":").append(json(createdAt))
            out.append(",\n\"settings\":{")
            settings.entries.sortedBy { it.key }.forEachIndexed { i, (key, value) ->
                if (i > 0) out.append(',')
                out.append(json(key)).append(':').append(json(value))
            }
            out.append("},\n\"tables\":{")
            TABLES.forEachIndexed { i, table ->
                if (i > 0) out.append(',')
                out.append('\n').append(json(table)).append(":[")
                counts[table] = usePrepared("SELECT * FROM $table ORDER BY rowid") { rows -> writeRows(out, rows) }
                out.append(']')
            }
            out.append("}}\n")
            counts[WATCHED] = usePrepared("SELECT COUNT(*) FROM watch_history WHERE finished_at IS NOT NULL") { row ->
                row.step()
                row.getLong(0).toInt()
            }
        }
        return counts
    }

    private fun writeRows(out: Appendable, rows: SQLiteStatement): Int {
        val names = (0 until rows.getColumnCount()).map { json(rows.getColumnName(it)) }
        var count = 0
        while (rows.step()) {
            out.append(if (count++ > 0) ",\n{" else "\n{")
            names.forEachIndexed { i, name ->
                if (i > 0) out.append(',')
                out.append(name).append(':').append(json(rows.value(i)))
            }
            out.append('}')
        }
        return count
    }

    private fun SQLiteStatement.value(column: Int): Any? = when (val type = getColumnType(column)) {
        SQLITE_DATA_NULL -> null
        SQLITE_DATA_INTEGER -> getLong(column)
        SQLITE_DATA_FLOAT -> getDouble(column)
        SQLITE_DATA_TEXT -> getText(column)
        else -> error("column ${getColumnName(column)} holds a value of type $type")
    }

    private fun json(value: Any?): String = when (value) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        else -> error("no JSON for ${value::class}")
    }.toString()

    companion object {
        const val FORMAT = "veneer-backup"

        /** Raised only when an older reader could no longer make sense of the file. */
        const val VERSION = 1

        /** Beside the tables in the counts [write] returns: part of watch_history. */
        const val WATCHED = "watched"

        /** Every table, in an order in which rows only refer to tables before them. */
        val TABLES = listOf(
            "videos", "subscriptions", "feed_entries", "feed_hidden", "watch_history", "playback_positions",
            "playlists", "playlist_items", "saved_playlists", "search_history",
        )
    }
}
