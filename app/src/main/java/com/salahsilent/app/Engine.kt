package com.salahsilent.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/** One concrete stretch of time during which the phone should be quiet. */
data class Window(val start: Long, val end: Long, val mode: Mode, val key: String, val title: String)

/**
 * Stateless "reconcile" loop: look at the clock, work out which windows are active, put the ringer
 * in the right mode (or restore it), then set one exact alarm for the next start/end boundary.
 * Called from the alarm, at boot, on time-zone changes and whenever the user edits anything.
 */
object Engine {
    private const val CHANNEL = "status"
    private const val NOTIF_ACTIVE = 1
    private const val NOTIF_INFO = 2
    /** Alarms can fire a moment early; treat boundaries this close as already reached. */
    private const val SLACK_MS = 2_000L
    const val QUICK_KEY = "quick"

    fun refresh(context: Context) {
        val ctx = context.applicationContext
        val store = Store(ctx)
        val now = System.currentTimeMillis()
        val windows = windows(ctx, store, now)

        expireOneTimeSchedules(store, windows, now)
        if (store.quickUntil in 1..now + SLACK_MS) store.quickUntil = 0
        store.skipped = store.skipped.filterTo(mutableSetOf()) { k -> windows.any { it.key == k && it.end > now } }

        val active = active(windows, store, now)
        if (active.isNotEmpty()) enter(ctx, store, active) else leave(ctx, store)
        scheduleNext(ctx, windows, now)
    }

    /** Every window that touches yesterday … next week, already filtered to enabled schedules. */
    fun windows(context: Context, store: Store, now: Long): List<Window> {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val out = mutableListOf<Window>()
        val prayerCache = HashMap<LocalDate, LongArray>()
        fun prayerTimes(d: LocalDate) = prayerCache.getOrPut(d) {
            Prayer.times(d, zone, store.latitude, store.longitude, store.method, store.hanafiAsr)
        }

        for (s in store.schedules) {
            if (!s.enabled) continue
            for (offset in -1L..8L) {
                val date = today.plusDays(offset)
                val applies = if (s.repeating) s.repeatsOn(date.dayOfWeek) else s.onceDate == date.toEpochDay()
                if (!applies) continue
                val w = windowOn(s, date, zone, ::prayerTimes)
                if (w != null) out += w
            }
        }
        if (store.quickUntil > now) {
            out += Window(store.quickStart, store.quickUntil, store.quickMode, QUICK_KEY, "Quick silence")
        }
        return out.sortedBy { it.start }
    }

    fun windowOn(s: Schedule, date: LocalDate, zone: ZoneId, prayerTimes: (LocalDate) -> LongArray): Window? {
        val (start, end) = when (s.kind) {
            Kind.CUSTOM -> {
                val start = date.atStartOfDay(zone).plusMinutes(s.startMin.toLong())
                var end = date.atStartOfDay(zone).plusMinutes(s.endMin.toLong())
                if (s.endMin <= s.startMin) end = end.plusDays(1)
                start.toInstant().toEpochMilli() to end.toInstant().toEpochMilli()
            }
            Kind.PRAYER -> {
                val start = prayerTimes(date)[s.prayer] + s.offsetMin * 60_000L
                start to start + s.durationMin * 60_000L
            }
        }
        if (end <= start) return null
        return Window(start, end, s.mode, "${s.id}@$start", s.title())
    }

    fun active(windows: List<Window>, store: Store, now: Long): List<Window> {
        val t = now + SLACK_MS
        val skipped = store.skipped
        return windows.filter { it.start <= t && it.end > t && it.key !in skipped }
    }

    /** One-time schedules switch themselves off once their window is over, like a one-off alarm. */
    private fun expireOneTimeSchedules(store: Store, windows: List<Window>, now: Long) {
        val list = store.schedules
        var changed = false
        val updated = list.map { s ->
            if (s.enabled && !s.repeating) {
                val pending = windows.any { it.key.startsWith("${s.id}@") && it.end > now + SLACK_MS }
                if (!pending) { changed = true; return@map s.copy(enabled = false) }
            }
            s
        }
        if (changed) store.schedules = updated
    }

    private fun enter(ctx: Context, store: Store, active: List<Window>) {
        val audio = ctx.getSystemService(AudioManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val target = if (active.any { it.mode == Mode.SILENT }) AudioManager.RINGER_MODE_SILENT
        else AudioManager.RINGER_MODE_VIBRATE

        if (store.savedRinger == -1) {
            store.savedRinger = audio.ringerMode
            store.savedFilter = nm.currentInterruptionFilter
        }
        // Only push the mode when it differs from what we set last time, so a user who changes
        // it by hand mid-meeting isn't fought every time the alarm fires.
        if (store.appliedRinger != target) {
            if (!setRinger(ctx, target)) return
            store.appliedRinger = target
        }
        val until = active.maxOf { it.end }
        val title = active.joinToString(" + ") { it.title }
        val modeText = if (target == AudioManager.RINGER_MODE_SILENT) "Silent" else "Vibrate"
        notify(ctx, NOTIF_ACTIVE, "$modeText until ${time(ctx, until)}", title, ongoing = true, endAction = true)
    }

    private fun leave(ctx: Context, store: Store) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancel(NOTIF_ACTIVE)
        if (store.savedRinger == -1) return

        val audio = ctx.getSystemService(AudioManager::class.java)
        val restoreTo = if (store.alwaysRing) AudioManager.RINGER_MODE_NORMAL else store.savedRinger
        // If the user already changed the mode themselves, leave their choice alone.
        val untouched = audio.ringerMode == store.appliedRinger
        if (untouched || store.alwaysRing) {
            if (setRinger(ctx, restoreTo)) {
                val filter = if (store.alwaysRing) NotificationManager.INTERRUPTION_FILTER_ALL else store.savedFilter
                if (filter > 0 && nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter != filter) {
                    nm.setInterruptionFilter(filter)
                }
                notify(ctx, NOTIF_INFO, "Back to ${modeName(restoreTo)}", "Your scheduled quiet time is over",
                    ongoing = false, endAction = false, timeoutMs = 10 * 60_000L)
            }
        }
        store.savedRinger = -1
        store.savedFilter = -1
        store.appliedRinger = -1
    }

    private fun setRinger(ctx: Context, mode: Int): Boolean = try {
        ctx.getSystemService(AudioManager::class.java).ringerMode = mode
        true
    } catch (e: SecurityException) {
        notify(ctx, NOTIF_INFO, "Couldn't change ringer mode",
            "Open Silent Scheduler and allow Do Not Disturb access.", ongoing = false, endAction = false)
        false
    }

    private fun scheduleNext(ctx: Context, windows: List<Window>, now: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val next = windows.flatMap { listOf(it.start, it.end) }.filter { it > now + SLACK_MS }.minOrNull()
        if (next == null) { am.cancel(pi); return }
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        }
    }

    /** The next window that hasn't started yet, for the status card. */
    fun upcoming(context: Context): Window? {
        val store = Store(context)
        val now = System.currentTimeMillis()
        return windows(context, store, now).firstOrNull { it.start > now + SLACK_MS }
    }

    fun currentActive(context: Context): List<Window> {
        val store = Store(context)
        val now = System.currentTimeMillis()
        return active(windows(context, store, now), store, now)
    }

    /** "End now": skip whatever is active and restore the ringer immediately. */
    fun endNow(context: Context) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        val active = active(windows(context, store, now), store, now)
        store.skipped = store.skipped + active.map { it.key }.filter { it != QUICK_KEY }
        store.quickUntil = 0
        refresh(context)
    }

    fun quickSilence(context: Context, until: Long, mode: Mode) {
        val store = Store(context)
        store.quickStart = System.currentTimeMillis()
        store.quickUntil = until
        store.quickMode = mode
        store.skipped = store.skipped - QUICK_KEY
        refresh(context)
    }

    fun modeName(ringer: Int) = when (ringer) {
        AudioManager.RINGER_MODE_SILENT -> "Silent"
        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
        else -> "Ring"
    }

    fun time(ctx: Context, millis: Long): String = DateFormat.getTimeFormat(ctx).format(Date(millis))

    private fun notify(
        ctx: Context, id: Int, title: String, text: String,
        ongoing: Boolean, endAction: Boolean, timeoutMs: Long = 0,
    ) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Silent status", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_silent)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setColor(0xFF2BC4A0.toInt())
        if (timeoutMs > 0) b.setTimeoutAfter(timeoutMs)
        if (endAction) {
            val end = PendingIntent.getBroadcast(
                ctx, 1, Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.END_NOW),
                PendingIntent.FLAG_IMMUTABLE,
            )
            b.addAction(Notification.Action.Builder(null, "End now", end).build())
        }
        try {
            nm.notify(id, b.build())
        } catch (_: SecurityException) {
            // Notifications not allowed — the mode switch itself still works.
        }
    }
}
