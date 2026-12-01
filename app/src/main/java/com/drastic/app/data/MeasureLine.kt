package com.drastic.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * A measurement line in image coordinate space (pixels of the source bitmap).
 * [lengthCm] is null until the user enters a length on the midpoint label.
 */
data class MeasureLine(
    val id: Long,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val lengthCm: Double? = null
) {
    fun toJson() = JSONObject().apply {
        put("id", id)
        put("x1", x1)
        put("y1", y1)
        put("x2", x2)
        put("y2", y2)
        if (lengthCm != null) put("lengthCm", lengthCm)
    }

    companion object {
        fun fromJson(o: JSONObject) = MeasureLine(
            id = o.getLong("id"),
            x1 = o.getDouble("x1").toFloat(),
            y1 = o.getDouble("y1").toFloat(),
            x2 = o.getDouble("x2").toFloat(),
            y2 = o.getDouble("y2").toFloat(),
            lengthCm = if (o.has("lengthCm")) o.getDouble("lengthCm") else null
        )

        fun listToJson(lines: List<MeasureLine>): String {
            val arr = JSONArray()
            lines.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(json: String?): List<MeasureLine> {
            if (json.isNullOrBlank()) return emptyList()
            val arr = JSONArray(json)
            return (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }
    }
}
