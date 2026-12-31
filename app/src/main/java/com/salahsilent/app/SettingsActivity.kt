package com.salahsilent.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.salahsilent.app.Ui.card
import com.salahsilent.app.Ui.chip
import com.salahsilent.app.Ui.dp
import com.salahsilent.app.Ui.fitSystemBars
import com.salahsilent.app.Ui.label
import com.salahsilent.app.Ui.rounded
import com.salahsilent.app.Ui.section
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class SettingsActivity : Activity() {

    private lateinit var store: Store
    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        body = Ui.vertical(this).apply { setPadding(dp(16), dp(8), dp(16), dp(32)) }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(body)
        }
        setContentView(scroll)
        fitSystemBars(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun changed() {
        Engine.refresh(this)
        render()
    }

    private fun render() {
        body.removeAllViews()
        val header = Ui.horizontal(this).apply { setPadding(0, dp(8), 0, dp(4)) }
        header.addView(label("←", 24f, Ui.TEXT).apply {
            setPadding(dp(4), dp(6), dp(16), dp(6))
            contentDescription = "Back"
            setOnClickListener { finish() }
        })
        header.addView(label("Settings", 22f, Ui.TEXT, bold = true))
        body.addView(header)

        locationSection()
        prayerMethodSection()
        behaviourSection()
        reliabilitySection()
    }

    // ---------- location ----------

    private fun locationSection() {
        body.addView(section("Location for prayer times"))
        val card = card().apply { background = rounded(Ui.CARD, 22) }
        card.addView(label(store.locationName, 17f, Ui.TEXT, bold = true))
        card.addView(label(String.format(Locale.US, "%.4f, %.4f", store.latitude, store.longitude), 13f, Ui.DIM))

        val zone = ZoneId.systemDefault()
        val times = Prayer.times(LocalDate.now(), zone, store.latitude, store.longitude, store.method, store.hanafiAsr)
        val today = Prayer.ALL.joinToString("\n") { "${Prayer.NAMES[it].padEnd(8)}  ${Engine.time(this, times[it])}" }
        card.addView(label("Today's adhan times\n$today", 14f, Ui.TEXT).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(0, dp(12), 0, 0)
        })
        card.addView(label("Compare with your local mosque. If they differ, adjust each prayer's start offset.",
            12f, Ui.DIM), Ui.matchWrap(dp(8)))

        val row = Ui.horizontal(this)
        row.addView(chip("📍 Use my location", selected = true) { useMyLocation() })
        row.addView(chip("Enter manually") { manualLocation() }, Ui.wrap(dp(8)))
        card.addView(row, Ui.matchWrap(dp(14)))
        body.addView(card)
    }

    private fun useMyLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
            return
        }
        fetchLocation()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQ_LOCATION && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            fetchLocation()
        } else if (requestCode == REQ_LOCATION) {
            Toast.makeText(this, "No location permission — enter it manually instead.", Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        val lm = getSystemService(LocationManager::class.java)
        val last = lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) { setLocation(last); return }

        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> {
                Toast.makeText(this, "Turn on Location in your phone settings and try again.", Toast.LENGTH_LONG).show()
                return
            }
        }
        Toast.makeText(this, "Finding your location…", Toast.LENGTH_SHORT).show()
        if (Build.VERSION.SDK_INT >= 30) {
            lm.getCurrentLocation(provider, null, mainExecutor) { loc ->
                if (loc != null) setLocation(loc)
                else Toast.makeText(this, "Couldn't get a location fix — enter it manually.", Toast.LENGTH_LONG).show()
            }
        } else {
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(provider, { loc -> setLocation(loc) }, mainLooper)
        }
    }

    private fun setLocation(loc: Location) {
        store.latitude = loc.latitude
        store.longitude = loc.longitude
        store.locationName = "My location"
        Toast.makeText(this, "Location updated", Toast.LENGTH_SHORT).show()
        changed()
    }

    private fun manualLocation() {
        fun field(hint: String, value: Double) = EditText(this).apply {
            this.hint = hint
            setText(String.format(Locale.US, "%.4f", value))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        val name = EditText(this).apply { hint = "Place name (e.g. Office)"; setText(store.locationName) }
        val lat = field("Latitude (e.g. 23.8103)", store.latitude)
        val lng = field("Longitude (e.g. 90.4125)", store.longitude)
        val box = Ui.vertical(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(name); addView(lat); addView(lng)
            addView(label("Tip: long-press a spot in Google Maps to copy its coordinates.", 12f, Ui.DIM))
        }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Location")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val la = lat.text.toString().toDoubleOrNull()
                val lo = lng.text.toString().toDoubleOrNull()
                if (la == null || lo == null || la !in -90.0..90.0 || lo !in -180.0..180.0) {
                    Toast.makeText(this, "Those coordinates don't look right.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                store.latitude = la
                store.longitude = lo
                store.locationName = name.text.toString().trim().ifEmpty { "Custom location" }
                changed()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- calculation ----------

    private fun prayerMethodSection() {
        body.addView(section("Calculation method"))
        Prayer.METHODS.forEachIndexed { i, m ->
            body.addView(chip(m.name, store.method == i) { store.method = i; changed() }.apply {
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            }, Ui.matchWrap(if (i == 0) 0 else dp(6)))
        }

        body.addView(section("Asr time"))
        val asr = Ui.horizontal(this)
        asr.addView(chip("Hanafi (later)", store.hanafiAsr) { store.hanafiAsr = true; changed() }, Ui.weighted())
        asr.addView(chip("Shafi'i, Maliki, Hanbali", !store.hanafiAsr) { store.hanafiAsr = false; changed() },
            Ui.weighted(1.4f, dp(8)))
        body.addView(asr)
    }

    // ---------- behaviour ----------

    private fun behaviourSection() {
        body.addView(section("When quiet time ends"))
        body.addView(chip("Go back to the mode it was in before", !store.alwaysRing) {
            store.alwaysRing = false; changed()
        }.apply { gravity = android.view.Gravity.START }, Ui.matchWrap())
        body.addView(chip("Always switch to Ring", store.alwaysRing) {
            store.alwaysRing = true; changed()
        }.apply { gravity = android.view.Gravity.START }, Ui.matchWrap(dp(6)))
        body.addView(label(
            "If you change the ringer yourself during a quiet time, the app leaves your choice alone " +
                "(unless “Always switch to Ring” is on).", 12f, Ui.DIM,
        ).apply { setPadding(dp(4), dp(8), dp(4), 0) })

        body.addView(section("Week starts on"))
        val week = Ui.horizontal(this)
        listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY).forEachIndexed { i, d ->
            val name = d.name.lowercase().replaceFirstChar { it.uppercase() }
            week.addView(chip(name, store.weekStart == d) { store.weekStart = d; render() }, Ui.weighted(1f, if (i == 0) 0 else dp(6)))
        }
        body.addView(week)
    }

    // ---------- reliability ----------

    private fun reliabilitySection() {
        body.addView(section("Make it reliable"))
        val nm = getSystemService(NotificationManager::class.java)
        val dnd = nm.isNotificationPolicyAccessGranted
        body.addView(chip(if (dnd) "✓ Do Not Disturb access allowed" else "Allow Do Not Disturb access", !dnd) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }.apply { gravity = android.view.Gravity.START }, Ui.matchWrap())

        val pm = getSystemService(PowerManager::class.java)
        val unrestricted = pm.isIgnoringBatteryOptimizations(packageName)
        body.addView(chip(if (unrestricted) "✓ Battery: unrestricted" else "Turn off battery optimisation", !unrestricted) {
            @SuppressLint("BatteryLife")
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            startActivity(i)
        }.apply { gravity = android.view.Gravity.START }, Ui.matchWrap(dp(6)))

        body.addView(chip("App info (Autostart on Xiaomi, Oppo, Vivo…)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }.apply { gravity = android.view.Gravity.START }, Ui.matchWrap(dp(6)))

        body.addView(label(
            "Some phones (Xiaomi, Oppo, Vivo, Realme, Samsung) stop background apps. Set this app's battery " +
                "usage to “Unrestricted” and allow Autostart so schedules still run after a restart.",
            12f, Ui.DIM,
        ).apply { setPadding(dp(4), dp(8), dp(4), 0) })
    }

    companion object {
        private const val REQ_LOCATION = 7
    }
}
