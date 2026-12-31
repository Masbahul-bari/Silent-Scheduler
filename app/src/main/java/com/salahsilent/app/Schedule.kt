package com.salahsilent.app

import org.json.JSONObject
import java.time.DayOfWeek

enum class Mode { VIBRATE, SILENT }

/** A fixed clock window, or a window anchored to one of the five daily prayers. */
enum class Kind { CUSTOM, PRAYER }

data class Schedule(
    val id: Long = System.currentTimeMillis(),
    val label: String = "",
    val enabled: Boolean = true,
    val kind: Kind = Kind.CUSTOM,
    val mode: Mode = Mode.SILENT,
    /** CUSTOM: minutes after midnight. An end at or before the start means "ends next day". */
    val startMin: Int = 16 * 60,
    val endMin: Int = 16 * 60 + 30,
    /** PRAYER: index into [Prayer.ALL], minutes after the adhan to start, and length. */
    val prayer: Int = Prayer.DHUHR,
    val offsetMin: Int = 10,
    val durationMin: Int = 30,
    /** Bit (DayOfWeek.value - 1) set = repeat on that day. 0 = one-time, on [onceDate]. */
    val days: Int = 0,
    /** Epoch day for one-time schedules; ignored when [days] != 0. */
    val onceDate: Long = -1,
) {
    val repeating get() = days != 0

    fun repeatsOn(day: DayOfWeek) = days and (1 shl (day.value - 1)) != 0

    fun title(): String = label.ifBlank {
        if (kind == Kind.PRAYER) Prayer.NAMES[prayer] else "Silent time"
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("enabled", enabled)
        .put("kind", kind.name).put("mode", mode.name)
        .put("startMin", startMin).put("endMin", endMin)
        .put("prayer", prayer).put("offsetMin", offsetMin).put("durationMin", durationMin)
        .put("days", days).put("onceDate", onceDate)

    companion object {
        const val EVERY_DAY = 0b1111111

        fun fromJson(o: JSONObject) = Schedule(
            id = o.getLong("id"),
            label = o.optString("label"),
            enabled = o.optBoolean("enabled", true),
            kind = Kind.valueOf(o.optString("kind", Kind.CUSTOM.name)),
            mode = Mode.valueOf(o.optString("mode", Mode.SILENT.name)),
            startMin = o.optInt("startMin"),
            endMin = o.optInt("endMin"),
            prayer = o.optInt("prayer"),
            offsetMin = o.optInt("offsetMin"),
            durationMin = o.optInt("durationMin", 30),
            days = o.optInt("days"),
            onceDate = o.optLong("onceDate", -1),
        )

        /** "Every day", "Weekdays", "Sat–Thu", "Mon, Wed" … in alarm-app style. */
        fun describeDays(days: Int, weekStart: DayOfWeek): String {
            if (days == EVERY_DAY) return "Every day"
            val order = (0 until 7).map { weekStart.plus(it.toLong()) }
            val on = order.filter { days and (1 shl (it.value - 1)) != 0 }
            val short = { d: DayOfWeek -> d.name.take(3).lowercase().replaceFirstChar { it.uppercase() } }
            // A single contiguous run of 3+ days in the user's week reads best as a range.
            val first = order.indexOf(on.first())
            if (on.size >= 3 && on.size == order.indexOf(on.last()) - first + 1) {
                return "${short(on.first())}–${short(on.last())}"
            }
            return on.joinToString(", ") { short(it) }
        }
    }
}
