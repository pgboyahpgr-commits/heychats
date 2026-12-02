package com.heychats.data

import org.json.JSONObject

/**
 * One lasting fact the user asked HeyChats to keep. Stored on this device in
 * `store/memories.json`, never uploaded anywhere.
 */
data class MemoryFact(
    val id: Long = nextId(),
    val text: String,
    val ts: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("ts", ts)
    }

    companion object {
        fun fromJson(o: JSONObject) = MemoryFact(
            id = o.optLong("id", nextId()),
            text = o.optString("text").trim(),
            ts = o.optLong("ts", System.currentTimeMillis()),
        )
    }
}
