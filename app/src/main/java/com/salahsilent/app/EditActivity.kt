package com.salahsilent.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.salahsilent.app.Ui.chip
import com.salahsilent.app.Ui.dp
import com.salahsilent.app.Ui.fitSystemBars
import com.salahsilent.app.Ui.label
import com.salahsilent.app.Ui.primaryButton
import com.salahsilent.app.Ui.ripple
import com.salahsilent.app.Ui.rounded
import com.salahsilent.app.Ui.section
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class EditActivity : Activity() {

    private lateinit var store: Store
    private lateinit var s: Schedule
    private var isNew = true
    /** The user chose the one-time date themselves (otherwise we pick the next occurrence). */
    private var datePicked = false
    private lateinit var body: LinearLayout
    private lateinit var labelInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val existing = store.schedules.firstOrNull { it.id == id }
        isNew = existing == null
        s = existing ?: run {
            val start = (LocalTime.now().hour * 60 + LocalTime.now().minute + 29) / 30 * 30 % (24 * 60)
            Schedule(startMin = start, endMin = (start + 30) % (24 * 60))
        }
        datePicked = !isNew && !s.repeating

        labelInput = EditText(this).apply {
            setText(s.label)
            hint = "e.g. Team meeting, Jumu'ah, Class"
            setHintTextColor(Ui.FAINT)
            setTextColor(Ui.TEXT)
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = rounded(Ui.CARD, 14, Ui.LINE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        body = Ui.vertical(this).apply { setPadding(dp(16), dp(8), dp(16), dp(32)) }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(body)
        }
        setContentView(scroll)
        fitSystemBars(scroll)
        render()
    }

    private fun update(change: Schedule.() -> Schedule) {
        s = s.change()
        render()
    }

    private fun render() {
        body.removeAllViews()
        (labelInput.parent as? ViewGroup)?.removeView(labelInput)

        val header = Ui.horizontal(this).apply { setPadding(0, dp(8), 0, dp(4)) }
        header.addView(label("←", 24f, Ui.TEXT).apply {
            setPadding(dp(4), dp(6), dp(16), dp(6))
            contentDescription = "Back"
            setOnClickListener { finish() }
        })
        header.addView(label(if (isNew) "New quiet time" else "Edit quiet time", 22f, Ui.TEXT, bold = true), Ui.weighted())
        if (!isNew && s.kind == Kind.CUSTOM) {
            header.addView(label("Delete", 15f, Ui.WARN).apply {
                setPadding(dp(12), dp(6), dp(4), dp(6))
                setOnClickListener { confirmDelete() }
            })
        }
        body.addView(header)

        if (isNew) {
            body.addView(section("Type"))
            val types = Ui.horizontal(this)
            types.addView(chip("🕒 Fixed time", s.kind == Kind.CUSTOM) { update { copy(kind = Kind.CUSTOM) } }, Ui.weighted())
            types.addView(chip("🕌 Prayer time", s.kind == Kind.PRAYER) {
                update { copy(kind = Kind.PRAYER, days = if (days == 0) Schedule.EVERY_DAY else days) }
            }, Ui.weighted(1f, dp(8)))
            body.addView(types)
        }

        if (s.kind == Kind.CUSTOM) customSection() else prayerSection()

        body.addView(section("Phone should be"))
        val modes = Ui.horizontal(this)
        modes.addView(chip("🔕 Silent", s.mode == Mode.SILENT) { update { copy(mode = Mode.SILENT) } }, Ui.weighted())
        modes.addView(chip("📳 Vibrate", s.mode == Mode.VIBRATE) { update { copy(mode = Mode.VIBRATE) } }, Ui.weighted(1f, dp(8)))
        body.addView(modes)

        repeatSection()

        body.addView(section("Name (optional)"))
        body.addView(labelInput)

        body.addView(primaryButton("Save") { save() }, Ui.matchWrap(dp(28)))
    }

    // ---------- fixed time ----------

    private fun customSection() {
        body.addView(section("Time"))
        val row = Ui.horizontal(this)
        row.addView(timeTile("Starts", s.startMin) { m -> update { copy(startMin = m) } }, Ui.weighted())
        row.addView(timeTile("Ends", s.endMin) { m -> update { copy(endMin = m) } }, Ui.weighted(1f, dp(10)))
        body.addView(row)

        val length = ((s.endMin - s.startMin) + 24 * 60) % (24 * 60)
        val lengthText = if (length == 0) "24 h" else listOfNotNull(
            (length / 60).takeIf { it > 0 }?.let { "$it h" },
            (length % 60).takeIf { it > 0 }?.let { "$it min" },
        ).joinToString(" ")
        val overnight = s.endMin <= s.startMin
        body.addView(label("Lasts $lengthText" + if (overnight) " (ends the next day)" else "", 13f, Ui.DIM)
            .apply { setPadding(dp(4), dp(8), 0, 0) })

        val quick = Ui.horizontal(this)
        listOf(15, 30, 45, 60, 90).forEachIndexed { i, min ->
            quick.addView(chip(if (min < 60 || min == 90) "$min m" else "1 h", length == min) {
                update { copy(endMin = (startMin + min) % (24 * 60)) }
            }, Ui.weighted(1f, if (i == 0) 0 else dp(6)))
        }
        body.addView(quick, Ui.matchWrap(dp(10)))
    }

    private fun timeTile(caption: String, minutes: Int, onPick: (Int) -> Unit) = Ui.vertical(this).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        background = ripple(rounded(Ui.CARD, 18))
        setPadding(dp(8), dp(14), dp(8), dp(14))
        addView(label(caption.uppercase(), 12f, Ui.DIM, bold = true))
        addView(label(formatMinutes(this@EditActivity, minutes), 30f, Ui.TEXT).apply {
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        })
        setOnClickListener {
            TimePickerDialog(this@EditActivity, android.R.style.Theme_Material_Dialog_Alert, { _, h, m ->
                onPick(h * 60 + m)
            }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(this@EditActivity)).show()
        }
    }

    // ---------- prayer ----------

    private fun prayerSection() {
        body.addView(section("Prayer"))
        val row = Ui.horizontal(this)
        Prayer.ALL.forEachIndexed { i, p ->
            row.addView(chip(Prayer.NAMES[p], s.prayer == p) { update { copy(prayer = p) } }.apply {
                setPadding(dp(4), dp(10), dp(4), dp(10))
                textSize = 13f
            }, Ui.weighted(1f, if (i == 0) 0 else dp(4)))
        }
        body.addView(row)

        body.addView(section("Start"))
        body.addView(stepper(MainActivity.offsetText(s.offsetMin).replaceFirstChar { it.uppercase() } +
            if (s.offsetMin != 0) " adhan" else "") { delta ->
            update { copy(offsetMin = (offsetMin + delta).coerceIn(-60, 120)) }
        })
        body.addView(section("Stay quiet for"))
        body.addView(stepper("${s.durationMin} min") { delta ->
            update { copy(durationMin = (durationMin + delta).coerceIn(5, 180)) }
        })

        val zone = ZoneId.systemDefault()
        val times = Prayer.times(LocalDate.now(), zone, store.latitude, store.longitude, store.method, store.hanafiAsr)
        val adhan = times[s.prayer]
        val start = adhan + s.offsetMin * 60_000L
        body.addView(label(
            "Today: adhan ${Engine.time(this, adhan)} → quiet ${Engine.time(this, start)} – " +
                Engine.time(this, start + s.durationMin * 60_000L) + "\nTimes for ${store.locationName}. Change in Settings.",
            13f, Ui.DIM,
        ).apply { setPadding(dp(4), dp(12), 0, 0) })
    }

    private fun stepper(text: String, onStep: (Int) -> Unit) = Ui.horizontal(this).apply {
        background = rounded(Ui.CARD, 18)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        addView(chip("−5") { onStep(-5) })
        addView(label(text, 16f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }, Ui.weighted())
        addView(chip("+5") { onStep(5) })
    }

    // ---------- repeat ----------

    private fun repeatSection() {
        body.addView(section("Repeat"))
        val row = Ui.horizontal(this)
        val order = (0 until 7).map { store.weekStart.plus(it.toLong()) }
        order.forEachIndexed { i, day ->
            val bit = 1 shl (day.value - 1)
            val on = s.days and bit != 0
            row.addView(label(day.name.take(1), 15f, if (on) Ui.ON_ACCENT else Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                background = ripple(rounded(if (on) Ui.ACCENT else Ui.CARD, 50, if (on) 0 else Ui.LINE))
                contentDescription = day.name
                setOnClickListener { update { copy(days = days xor bit) } }
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = if (i == 0) 0 else dp(6) })
        }
        body.addView(row)

        val quick = Ui.horizontal(this)
        quick.addView(chip("Every day", s.days == Schedule.EVERY_DAY) { update { copy(days = Schedule.EVERY_DAY) } })
        quick.addView(chip("Once", s.days == 0) { update { copy(days = 0) } }, Ui.wrap(dp(8)))
        body.addView(quick, Ui.matchWrap(dp(10)))

        if (!s.repeating) {
            val date = LocalDate.ofEpochDay(if (datePicked && s.onceDate >= 0) s.onceDate else nextOnceDate(this, s))
            val text = "One time only, on " + date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) + "  ✎"
            body.addView(label(text, 14f, Ui.ACCENT).apply {
                setPadding(dp(4), dp(12), 0, dp(4))
                setOnClickListener {
                    DatePickerDialog(this@EditActivity, android.R.style.Theme_Material_Dialog_Alert, { _, y, m, d ->
                        datePicked = true
                        update { copy(onceDate = LocalDate.of(y, m + 1, d).toEpochDay()) }
                    }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                        datePicker.minDate = System.currentTimeMillis() - 1000
                    }.show()
                }
            })
        }
    }

    // ---------- save / delete ----------

    private fun save() {
        var out = s.copy(label = labelInput.text.toString().trim(), enabled = true)
        if (!out.repeating && !datePicked) out = out.copy(onceDate = nextOnceDate(this, out))
        store.upsert(out)
        Engine.refresh(this)
        finish()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Delete this quiet time?")
            .setPositiveButton("Delete") { _, _ ->
                store.delete(s.id)
                Engine.refresh(this)
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        const val EXTRA_ID = "id"

        fun formatMinutes(ctx: Context, minutes: Int): String {
            val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a"
            return LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern(pattern))
        }

        /** Today if today's window hasn't finished yet, otherwise tomorrow — like a one-off alarm. */
        fun nextOnceDate(ctx: Context, s: Schedule): Long {
            val store = Store(ctx)
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val w = Engine.windowOn(s, today, zone) {
                Prayer.times(it, zone, store.latitude, store.longitude, store.method, store.hanafiAsr)
            }
            val usable = w != null && w.end > System.currentTimeMillis()
            return (if (usable) today else today.plusDays(1)).toEpochDay()
        }
    }
}
