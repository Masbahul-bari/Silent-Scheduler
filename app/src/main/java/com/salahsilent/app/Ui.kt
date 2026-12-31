package com.salahsilent.app

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.TextView

/** Colours and small view builders shared by every screen (no XML layouts, no libraries). */
object Ui {
    const val BG = 0xFF0E1116.toInt()
    const val CARD = 0xFF1A1F27.toInt()
    const val CARD_OFF = 0xFF14181E.toInt()
    const val LINE = 0xFF2A313B.toInt()
    const val TEXT = 0xFFE8EAED.toInt()
    const val DIM = 0xFF9AA0A6.toInt()
    const val FAINT = 0xFF5F6670.toInt()
    const val ACCENT = 0xFF2BC4A0.toInt()
    const val ON_ACCENT = 0xFF04241D.toInt()
    const val GOLD = 0xFFFFD54F.toInt()
    const val WARN = 0xFFFFB74D.toInt()

    fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun Context.dpf(v: Float) = v * resources.displayMetrics.density

    fun Context.label(text: CharSequence, sizeSp: Float = 15f, color: Int = TEXT, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    fun Context.rounded(color: Int, radiusDp: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dpf(radiusDp.toFloat())
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    fun Context.ripple(bg: GradientDrawable) =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null)

    fun Context.card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = ripple(rounded(CARD, 22))
        setPadding(dp(18), dp(16), dp(18), dp(16))
    }

    /** Rounded "chip" button; [selected] fills it with the accent colour. */
    fun Context.chip(text: String, selected: Boolean = false, onClick: (View) -> Unit) =
        label(text, 14f, if (selected) ON_ACCENT else TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = ripple(rounded(if (selected) ACCENT else CARD, 50, if (selected) 0 else LINE))
            isClickable = true
            setOnClickListener(onClick)
        }

    fun Context.primaryButton(text: String, onClick: (View) -> Unit) =
        label(text, 16f, ON_ACCENT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = ripple(rounded(ACCENT, 50))
            isClickable = true
            setOnClickListener(onClick)
        }

    fun Context.section(text: String) = label(text.uppercase(), 12f, ACCENT, bold = true).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), dp(22), 0, dp(10))
    }

    fun vertical(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun horizontal(ctx: Context) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = top }

    fun weighted(weight: Float = 1f, start: Int = 0) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply { marginStart = start }

    fun wrap(start: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { marginStart = start }

    /** targetSdk 35+ draws edge-to-edge; keep content clear of the status and navigation bars. */
    fun Activity.fitSystemBars(root: View) {
        val base = intArrayOf(root.paddingLeft, root.paddingTop, root.paddingRight, root.paddingBottom)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(base[0] + bars.left, base[1] + bars.top, base[2] + bars.right, base[3] + bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    base[0] + insets.systemWindowInsetLeft, base[1] + insets.systemWindowInsetTop,
                    base[2] + insets.systemWindowInsetRight, base[3] + insets.systemWindowInsetBottom,
                )
            }
            insets
        }
    }
}
