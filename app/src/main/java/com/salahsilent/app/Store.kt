package com.salahsilent.app

import android.content.Context
import org.json.JSONArray
import java.time.DayOfWeek

/** All persisted state: schedules, user settings and the engine's bookkeeping. */
class Store(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("silent_scheduler", Context.MODE_PRIVATE)

    // ---- schedules ----

    var schedules: List<Schedule>
        get() {
            val raw = sp.getString("schedules", null) ?: return defaultSchedules().also { schedules = it }
            val arr = JSONArray(raw)
            return (0 until arr.length()).map { Schedule.fromJson(arr.getJSONObject(it)) }
        }
        set(v) = sp.edit().putString("schedules", JSONArray(v.map { it.toJson() }).toString()).apply()

    fun upsert(s: Schedule) {
        val list = schedules.toMutableList()
        val i = list.indexOfFirst { it.id == s.id }
        if (i >= 0) list[i] = s else list.add(s)
        schedules = list
    }

    fun delete(id: Long) {
        schedules = schedules.filterNot { it.id == id }
    }

    /** The five prayers, ready to switch on. Off until the user has checked their location. */
    private fun defaultSchedules(): List<Schedule> = listOf(
        Triple(Prayer.FAJR, 0, 40),
        Triple(Prayer.DHUHR, 10, 30),
        Triple(Prayer.ASR, 10, 30),
        Triple(Prayer.MAGHRIB, 0, 20),
        Triple(Prayer.ISHA, 10, 35),
    ).mapIndexed { i, (p, offset, duration) ->
        Schedule(
            id = i + 1L, enabled = false, kind = Kind.PRAYER, mode = Mode.SILENT,
            prayer = p, offsetMin = offset, durationMin = duration, days = Schedule.EVERY_DAY,
        )
    }

    // ---- quick silence ("Silence for 30 min") ----

    var quickUntil: Long
        get() = sp.getLong("quick_until", 0)
        set(v) = sp.edit().putLong("quick_until", v).apply()

    var quickStart: Long
        get() = sp.getLong("quick_start", 0)
        set(v) = sp.edit().putLong("quick_start", v).apply()

    var quickMode: Mode
        get() = Mode.valueOf(sp.getString("quick_mode", Mode.SILENT.name)!!)
        set(v) = sp.edit().putString("quick_mode", v.name).apply()

    // ---- location & prayer calculation ----

    var latitude: Double
        get() = sp.getFloat("lat", 23.8103f).toDouble()          // Dhaka
        set(v) = sp.edit().putFloat("lat", v.toFloat()).apply()

    var longitude: Double
        get() = sp.getFloat("lng", 90.4125f).toDouble()
        set(v) = sp.edit().putFloat("lng", v.toFloat()).apply()

    var locationName: String
        get() = sp.getString("loc_name", "Dhaka (default)")!!
        set(v) = sp.edit().putString("loc_name", v).apply()

    var method: Int
        get() = sp.getInt("method", Prayer.METHOD_KARACHI)
        set(v) = sp.edit().putInt("method", v).apply()

    var hanafiAsr: Boolean
        get() = sp.getBoolean("hanafi", true)
        set(v) = sp.edit().putBoolean("hanafi", v).apply()

    // ---- behaviour ----

    /** true: when a schedule ends always go back to Ring; false: back to whatever it was before. */
    var alwaysRing: Boolean
        get() = sp.getBoolean("always_ring", false)
        set(v) = sp.edit().putBoolean("always_ring", v).apply()

    var weekStart: DayOfWeek
        get() = DayOfWeek.of(sp.getInt("week_start", DayOfWeek.SATURDAY.value))
        set(v) = sp.edit().putInt("week_start", v.value).apply()

    var hintDismissed: Boolean
        get() = sp.getBoolean("hint_dismissed", false)
        set(v) = sp.edit().putBoolean("hint_dismissed", v).apply()

    // ---- engine bookkeeping ----

    /** Ringer mode / DND filter from before we took over; -1 = we are not holding the phone. */
    var savedRinger: Int
        get() = sp.getInt("saved_ringer", -1)
        set(v) = sp.edit().putInt("saved_ringer", v).apply()

    var savedFilter: Int
        get() = sp.getInt("saved_filter", -1)
        set(v) = sp.edit().putInt("saved_filter", v).apply()

    /** The ringer mode we last set, so we can tell if the user changed it by hand. */
    var appliedRinger: Int
        get() = sp.getInt("applied_ringer", -1)
        set(v) = sp.edit().putInt("applied_ringer", v).apply()

    /** Windows the user ended early ("scheduleId@startMillis"). */
    var skipped: Set<String>
        get() = sp.getStringSet("skipped", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("skipped", v).apply()
}
