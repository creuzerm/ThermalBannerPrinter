package com.creuzerm.thermalbanner.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class PrintJobKind {
    TEXT_BANNER,
    LABEL_MAKER,
    MEDIA_JOB
}

data class PrintHistoryEntry(
    val id: String,
    val timestampMs: Long,
    val title: String,
    val summary: String,
    val kind: PrintJobKind,
    val payloadJson: String
)

class PrintHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("thermal_print_history", Context.MODE_PRIVATE)

    fun load(): List<PrintHistoryEntry> {
        val raw = prefs.getString("entries_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        PrintHistoryEntry(
                            id = o.getString("id"),
                            timestampMs = o.getLong("timestampMs"),
                            title = o.getString("title"),
                            summary = o.getString("summary"),
                            kind = PrintJobKind.valueOf(o.getString("kind")),
                            payloadJson = o.getString("payloadJson")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun record(entry: PrintHistoryEntry): List<PrintHistoryEntry> {
        val updated = (listOf(entry) + load().filterNot { it.id == entry.id }).take(10)
        save(updated)
        return updated
    }

    fun clear() {
        prefs.edit().remove("entries_json").apply()
    }

    private fun save(entries: List<PrintHistoryEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("timestampMs", e.timestampMs)
                    put("title", e.title)
                    put("summary", e.summary)
                    put("kind", e.kind.name)
                    put("payloadJson", e.payloadJson)
                }
            )
        }
        prefs.edit().putString("entries_json", arr.toString()).apply()
    }
}
