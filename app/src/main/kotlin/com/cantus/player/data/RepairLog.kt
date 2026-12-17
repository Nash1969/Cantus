package com.cantus.player.data

import com.cantus.player.CantusApplication
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One automatic or manual correction to the library (shown in the report's Repair history). */
data class RepairEntry(
    val at: Long,
    /** SONG, ALBUM, ARTIST, ARTWORK… */
    val entity: String,
    val entityId: String,
    val before: String,
    val after: String,
    val reason: String,
    val automatic: Boolean = true,
)

/** Repair history, kept in files/repair-log.json (latest 2000). Nothing is sent anywhere. */
object RepairLog {
    private const val MAX = 2000
    private val file get() = File(CantusApplication.app.filesDir, "repair-log.json")

    @Synchronized fun all(): List<RepairEntry> = runCatching {
        val a = JSONArray(file.readText())
        (0 until a.length()).map { a.getJSONObject(it).let { o ->
            RepairEntry(o.getLong("at"), o.getString("e"), o.getString("id"), o.optString("b"), o.optString("a"), o.optString("r"), o.optBoolean("auto", true))
        } }
    }.getOrDefault(emptyList())

    @Synchronized fun add(entries: List<RepairEntry>) {
        if (entries.isEmpty()) return
        val list = (entries + all()).take(MAX)
        runCatching {
            file.writeText(JSONArray().apply {
                list.forEach { put(JSONObject().put("at", it.at).put("e", it.entity).put("id", it.entityId).put("b", it.before).put("a", it.after).put("r", it.reason).put("auto", it.automatic)) }
            }.toString())
        }
    }
}
