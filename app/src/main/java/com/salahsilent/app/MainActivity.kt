package com.salahsilent.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.salahsilent.app.Ui.card
import com.salahsilent.app.Ui.chip
import com.salahsilent.app.Ui.dp
import com.salahsilent.app.Ui.fitSystemBars
import com.salahsilent.app.Ui.label
import com.salahsilent.app.Ui.ripple
import com.salahsilent.app.Ui.rounded
import com.salahsilent.app.Ui.section
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var content: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 30_000) }
    }
    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = render()
    }
    private var quickMode = Mode.SILENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)

        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        content = Ui.vertical(this).apply { setPadding(dp(16), dp(8), dp(16), dp(110)) }
        root.addView(ScrollView(this).apply { addView(content) })

        val fab = label("+", 32f, Ui.ON_ACCENT).apply {
            gravity = Gravity.CENTER
            background = ripple(rounded(Ui.ACCENT, 22))
            elevation = dp(6).toFloat()
            contentDescription = "Add schedule"
            setOnClickListener { startActivity(Intent(this@MainActivity, EditActivity::class.java)) }
        }
        root.addView(fab, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(22), dp(26))
        })
        setContentView(root)
        fitSystemBars(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        Engine.refresh(this)
        val filter = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(ringerReceiver, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(ringerReceiver, filter)
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(ringerReceiver)
        handler.removeCallbacks(tick)
    }

    private fun render() {
        content.removeAllViews()

        val header = Ui.horizontal(this).apply { setPadding(dp(4), dp(12), 0, dp(4)) }
        header.addView(label("Silent Scheduler", 26f, Ui.TEXT, bold = true), Ui.weighted())
        header.addView(label("⚙", 24f, Ui.DIM).apply {
            setPadding(dp(14), dp(6), dp(10), dp(6))
            contentDescription = "Settings"
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        })
        content.addView(header)

        permissionCards()
        statusCard()
        quickSilence()

        val all = store.schedules
        val prayers = all.filter { it.kind == Kind.PRAYER }.sortedBy { it.prayer }
        val custom = all.filter { it.kind == Kind.CUSTOM }.sortedBy { it.startMin }

        if (prayers.none { it.enabled } && !store.hintDismissed) prayerHint()
        content.addView(section("Salat"))
        prayers.forEach { content.addView(scheduleCard(it), Ui.matchWrap(dp(10))) }

        content.addView(section("Meetings & other times"))
        if (custom.isEmpty()) {
            content.addView(label("Tap + to add a meeting, class or any time you want your phone quiet.", 14f, Ui.DIM)
                .apply { setPadding(dp(4), 0, dp(4), 0) })
        }
        custom.forEach { content.addView(scheduleCard(it), Ui.matchWrap(dp(10))) }
    }

    // ---------- status ----------

    private fun statusCard() {
        val audio = getSystemService(AudioManager::class.java)
        val ringer = audio.ringerMode
        val icon = when (ringer) {
            AudioManager.RINGER_MODE_SILENT -> "🔕"
            AudioManager.RINGER_MODE_VIBRATE -> "📳"
            else -> "🔔"
        }
        val card = card().apply { background = rounded(0xFF173A33.toInt(), 22) }
        card.addView(label("PHONE IS NOW", 12f, Ui.ACCENT, bold = true).apply { letterSpacing = 0.08f })
        card.addView(label("$icon  ${Engine.modeName(ringer)}", 30f, Ui.TEXT, bold = true), Ui.matchWrap(dp(4)))

        val active = Engine.currentActive(this)
        if (active.isNotEmpty()) {
            val until = active.maxOf { it.end }
            card.addView(label("${active.joinToString(" + ") { it.title }} · until ${Engine.time(this, until)}",
                15f, Ui.TEXT), Ui.matchWrap(dp(6)))
            card.addView(chip("End now & restore ringer") { Engine.endNow(this); render() }, Ui.wrap().apply {
                topMargin = dp(12)
            })
        } else {
            val next = Engine.upcoming(this)
            val text = if (next == null) "No quiet time scheduled"
            else "Next: ${modeWord(next.mode)} at ${Engine.time(this, next.start)} · ${next.title}  (${dayHint(next.start)}${inTime(next.start)})"
            card.addView(label(text, 15f, Ui.DIM), Ui.matchWrap(dp(6)))
        }
        content.addView(card, Ui.matchWrap(dp(10)))
    }

    private fun quickSilence() {
        content.addView(section("Quick silence — starts now"))
        val modes = Ui.horizontal(this)
        modes.addView(chip("🔕 Silent", quickMode == Mode.SILENT) { quickMode = Mode.SILENT; render() })
        modes.addView(chip("📳 Vibrate", quickMode == Mode.VIBRATE) { quickMode = Mode.VIBRATE; render() }, Ui.wrap(dp(8)))
        content.addView(modes)

        val row = Ui.horizontal(this)
        listOf(15, 30, 60, 120).forEachIndexed { i, min ->
            val text = if (min < 60) "$min min" else "${min / 60} h"
            row.addView(chip(text) { quick(System.currentTimeMillis() + min * 60_000L) }, Ui.weighted(1f, if (i == 0) 0 else dp(6)))
        }
        row.addView(chip("Until…") { pickUntil() }, Ui.weighted(1.3f, dp(6)))
        content.addView(row, Ui.matchWrap(dp(10)))
    }

    private fun quick(until: Long) {
        Engine.quickSilence(this, until, quickMode)
        render()
    }

    private fun pickUntil() {
        val now = LocalTime.now()
        TimePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert, { _, h, m ->
            val zone = ZoneId.systemDefault()
            var at = LocalDate.now().atTime(h, m).atZone(zone)
            if (!at.toInstant().isAfter(Instant.now())) at = at.plusDays(1)
            quick(at.toInstant().toEpochMilli())
        }, now.hour, now.minute, DateFormat.is24HourFormat(this)).show()
    }

    // ---------- cards ----------

    private fun scheduleCard(s: Schedule): View {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val card = card()
        if (!s.enabled) card.background = ripple(rounded(Ui.CARD_OFF, 22, Ui.LINE))
        val main = if (s.enabled) Ui.TEXT else Ui.FAINT
        val sub = if (s.enabled) Ui.DIM else Ui.FAINT

        val row = Ui.horizontal(this)
        val left = Ui.vertical(this)

        val w = Engine.windowOn(s, today, zone) {
            Prayer.times(it, zone, store.latitude, store.longitude, store.method, store.hanafiAsr)
        }
        val (startText, endText) = if (w != null) Engine.time(this, w.start) to Engine.time(this, w.end) else "--" to "--"

        val times = Ui.horizontal(this).apply { gravity = Gravity.BOTTOM }
        times.addView(label(startText, 34f, main).apply {
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        })
        times.addView(label("  –  $endText", 16f, sub).apply { setPadding(0, 0, 0, dp(6)) })
        left.addView(times)

        val repeat = when {
            s.repeating -> Schedule.describeDays(s.days, store.weekStart)
            s.onceDate >= 0 -> "Once · " + LocalDate.ofEpochDay(s.onceDate).format(DateTimeFormatter.ofPattern("EEE d MMM"))
            else -> "Once"
        }
        val titleColor = if (s.enabled && s.kind == Kind.PRAYER) Ui.GOLD else main
        left.addView(label(s.title(), 16f, titleColor, bold = true), Ui.matchWrap(dp(2)))
        left.addView(label("${modeIcon(s.mode)} ${modeWord(s.mode)} · $repeat", 13f, sub), Ui.matchWrap(dp(2)))
        if (s.kind == Kind.PRAYER && w != null) {
            val adhan = w.start - s.offsetMin * 60_000L
            left.addView(label("Adhan ${Engine.time(this, adhan)} today · ${offsetText(s.offsetMin)}, ${s.durationMin} min",
                13f, sub), Ui.matchWrap(dp(2)))
        }
        row.addView(left, Ui.weighted())

        val toggle = Switch(this).apply {
            isChecked = s.enabled
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Ui.ACCENT, 0xFFB0B4BA.toInt()),
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x882BC4A0.toInt(), 0x55FFFFFF),
            )
            setOnCheckedChangeListener { _, on -> toggleSchedule(s, on) }
        }
        row.addView(toggle)
        card.addView(row)

        card.setOnClickListener {
            startActivity(Intent(this, EditActivity::class.java).putExtra(EditActivity.EXTRA_ID, s.id))
        }
        card.setOnLongClickListener {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Delete “${s.title()}”?")
                .setPositiveButton("Delete") { _, _ -> store.delete(s.id); Engine.refresh(this); render() }
                .setNegativeButton("Cancel", null)
                .show()
            true
        }
        return card
    }

    private fun toggleSchedule(s: Schedule, on: Boolean) {
        var updated = s.copy(enabled = on)
        // Re-arming a finished one-time schedule: point it at its next occurrence.
        if (on && !s.repeating) {
            updated = updated.copy(onceDate = maxOf(s.onceDate, EditActivity.nextOnceDate(this, updated)))
        }
        store.upsert(updated)
        Engine.refresh(this)
        handler.post { render() }
    }

    private fun prayerHint() {
        val card = card().apply { background = rounded(0xFF2A2412.toInt(), 22) }
        card.addView(label("Set up salat silencing", 16f, Ui.GOLD, bold = true))
        card.addView(label(
            "Prayer times are worked out for ${store.locationName}. Check your location in Settings, " +
                "then switch on the prayers below. Tap a prayer to change when it starts and how long it lasts.",
            14f, Ui.TEXT,
        ), Ui.matchWrap(dp(6)))
        val row = Ui.horizontal(this)
        row.addView(chip("Open Settings") { startActivity(Intent(this, SettingsActivity::class.java)) })
        row.addView(chip("Got it") { store.hintDismissed = true; render() }, Ui.wrap(dp(8)))
        card.addView(row, Ui.matchWrap(dp(12)))
        content.addView(card, Ui.matchWrap(dp(10)))
    }

    private fun permissionCards() {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            warning(
                "Allow Do Not Disturb access",
                "Android only lets an app switch your phone to Silent after you allow this. " +
                    "Find “Silent Scheduler” in the list and turn it on.",
                "Allow",
            ) { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        }
        val am = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            warning(
                "Allow alarms & reminders",
                "Needed so your phone goes quiet at the exact minute, not a few minutes late.",
                "Allow",
            ) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun warning(title: String, text: String, button: String, onClick: () -> Unit) {
        val card = card().apply { background = rounded(0xFF3A2A12.toInt(), 22) }
        card.addView(label("⚠  $title", 16f, Ui.WARN, bold = true))
        card.addView(label(text, 14f, Ui.TEXT), Ui.matchWrap(dp(6)))
        card.addView(chip(button, selected = true) { onClick() }, Ui.wrap().apply { topMargin = dp(12) })
        content.addView(card, Ui.matchWrap(dp(10)))
    }

    // ---------- text helpers ----------

    private fun modeWord(m: Mode) = if (m == Mode.SILENT) "Silent" else "Vibrate"
    private fun modeIcon(m: Mode) = if (m == Mode.SILENT) "🔕" else "📳"

    private fun dayHint(at: Long): String {
        val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        val today = LocalDate.now()
        return when (d) {
            today -> ""
            today.plusDays(1) -> "tomorrow, "
            else -> d.format(DateTimeFormatter.ofPattern("EEE")) + ", "
        }
    }

    private fun inTime(at: Long): String {
        val mins = ((at - System.currentTimeMillis()) / 60_000).coerceAtLeast(0)
        return when {
            mins < 1 -> "in under a minute"
            mins < 60 -> "in $mins min"
            mins < 24 * 60 -> "in ${mins / 60} h ${mins % 60} min"
            else -> "in ${mins / (24 * 60)} days"
        }
    }

    companion object {
        fun offsetText(min: Int) = when {
            min == 0 -> "starts at adhan"
            min > 0 -> "starts $min min after"
            else -> "starts ${-min} min before"
        }
    }
}
