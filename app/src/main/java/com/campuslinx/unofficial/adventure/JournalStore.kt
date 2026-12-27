package com.campuslinx.unofficial.adventure

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal fun Journal.encode(): String = JSONObject().apply {
    put("species", species)
    put("dye", dye)
    put("catches", JSONArray(spirits.indices.map { catches[it] ?: 0 }))
    put("owned", JSONArray(owned.toList()))
    put("journal", JSONArray().apply {
        rewards.forEach { put(JSONArray(listOf(it.id, it.title, it.xp, it.dust))) }
    })
}.toString()

internal fun decode(raw: String): Journal {
    val json = JSONObject(raw)
    val items = json.getJSONArray("journal")
    val owned = json.getJSONArray("owned")
    return Journal(
        List(items.length()) { i ->
            val r = items.getJSONArray(i)
            Reward(r.getString(0), r.getString(1), r.getInt(2), r.getInt(3))
        },
        (0 until owned.length()).map { owned.getInt(it) }.toSet(),
        json.getInt("dye"), json.getInt("species"),
        spirits.indices.associateWith { json.optJSONArray("catches")?.optInt(it) ?: 0 }.filterValues { it > 0 }
    )
}

internal class JournalStore(context: Context) {
    private val prefs = context.getSharedPreferences("chronicles_v1", Context.MODE_PRIVATE)
    fun read() = prefs.getString("save", null)?.let { runCatching { decode(it) }.getOrNull() }
    fun write(journal: Journal) = prefs.edit().putString("save", journal.encode()).apply()
}
