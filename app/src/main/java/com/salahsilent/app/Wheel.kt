package com.salahsilent.app

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Scroller
import com.salahsilent.app.Ui.dp
import com.salahsilent.app.Ui.label
import com.salahsilent.app.Ui.primaryButton
import com.salahsilent.app.Ui.ripple
import com.salahsilent.app.Ui.rounded
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.DateFormatSymbols
import kotlin.math.exp
import kotlin.random.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * iOS-style wheel: rows sit on a rotating drum, fade towards the edges and snap to the centre row.
 * [cyclic] wheels wrap around (hours, minutes); others stop at the ends (AM/PM).
 */
class WheelView(
    ctx: Context,
    private val items: List<String>,
    private val cyclic: Boolean,
    initial: Int,
) : View(ctx) {
    var onChange: ((Int) -> Unit)? = null

    private val itemH = ctx.dp(ITEM_DP).toFloat()
    private val radius = itemH * 3 * 2 / PI.toFloat() // three rows visible either side of the centre
    private var offset = initial * itemH
    private var lastIndex = initial
    private val scroller = Scroller(ctx, DecelerateInterpolator(1.5f))
    private var velocity: VelocityTracker? = null
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 23f, ctx.resources.displayMetrics)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    val index: Int get() = wrap((offset / itemH).roundToInt())

    private fun wrap(i: Int) = if (cyclic) Math.floorMod(i, items.size) else i.coerceIn(0, items.size - 1)

    private val minOffset get() = if (cyclic) -LOOPS * items.size * itemH else 0f
    private val maxOffset get() = if (cyclic) LOOPS * items.size * itemH else (items.size - 1) * itemH

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(
            resolveSize(context.dp(76), widthSpec),
            resolveSize((2 * radius).toInt(), heightSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val textMid = -(paint.descent() + paint.ascent()) / 2
        val reach = radius * PI.toFloat() / 2
        for (i in floor((offset - reach) / itemH).toInt()..ceil((offset + reach) / itemH).toInt()) {
            if (!cyclic && i !in items.indices) continue
            val arc = i * itemH - offset
            val angle = arc / radius
            if (abs(angle) >= PI / 2) continue
            val c = cos(angle)
            paint.color = if (abs(arc) < itemH / 2) Ui.TEXT else Ui.DIM
            paint.alpha = (255 * (0.15f + 0.85f * c)).toInt()
            canvas.save()
            canvas.translate(cx, cy + radius * sin(angle))
            canvas.scale(0.9f + 0.1f * c, c)
            canvas.drawText(items[wrap(i)], 0f, textMid, paint)
            canvas.restore()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (velocity == null) velocity = VelocityTracker.obtain()
        velocity!!.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                downY = e.y
                lastY = e.y
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.y - downY) > touchSlop) {
                    dragging = true
                    lastY = e.y
                }
                if (dragging) {
                    offset = (offset - (e.y - lastY)).coerceIn(minOffset, maxOffset)
                    lastY = e.y
                    notifyIfChanged()
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    velocity!!.computeCurrentVelocity(1000)
                    scroller.fling(
                        0, offset.toInt(), 0, -velocity!!.yVelocity.toInt(),
                        0, 0, minOffset.toInt(), maxOffset.toInt(),
                    )
                    scroller.finalY = snap(scroller.finalY.toFloat()).toInt()
                } else {
                    // Tap on a row above or below the centre scrolls it into place.
                    val dy = ((e.y - height / 2f) / radius).coerceIn(-1f, 1f)
                    val rows = (asin(dy) * radius / itemH).roundToInt()
                    scrollBy(snap(offset) + rows * itemH)
                }
                endTouch()
            }
            MotionEvent.ACTION_CANCEL -> {
                scrollBy(snap(offset))
                endTouch()
            }
        }
        postInvalidateOnAnimation()
        return true
    }

    private fun snap(y: Float) = ((y / itemH).roundToInt() * itemH).coerceIn(minOffset, maxOffset)

    private fun scrollBy(target: Float) {
        scroller.startScroll(0, offset.toInt(), 0, (target - offset).toInt(), 250)
    }

    private fun endTouch() {
        velocity?.recycle()
        velocity = null
        dragging = false
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            offset = scroller.currY.toFloat()
            notifyIfChanged()
            postInvalidateOnAnimation()
        }
    }

    private fun notifyIfChanged() {
        val i = index
        if (i != lastIndex) {
            lastIndex = i
            Ticker.tick(context)
            onChange?.invoke(i)
        }
    }

    companion object {
        const val ITEM_DP = 40
        private const val LOOPS = 1000
    }
}

/** Time picker dialog built from [WheelView]s; follows the phone's 12/24-hour setting. */
object TimeWheel {
    fun show(ctx: Context, title: String, minutes: Int, onPick: (Int) -> Unit) = with(ctx) {
        Ticker.init(this)
        val h24 = DateFormat.is24HourFormat(this)
        val hour = minutes / 60
        val hourWheel = if (h24) {
            WheelView(this, (0..23).map { "%02d".format(it) }, true, hour)
        } else {
            WheelView(this, (1..12).map { "$it" }, true, (hour + 11) % 12)
        }
        val minuteWheel = WheelView(this, (0..59).map { "%02d".format(it) }, true, minutes % 60)
        val amPm = if (h24) null else WheelView(this, DateFormatSymbols().amPmStrings.toList(), false, hour / 12)

        val band = View(this).apply { background = rounded(0xFF262D37.toInt(), 12) }
        val wheels = Ui.horizontal(this).apply {
            gravity = Gravity.CENTER
            addView(hourWheel)
            addView(label(":", 23f, Ui.TEXT), Ui.wrap())
            addView(minuteWheel)
            amPm?.let { addView(it, Ui.wrap(dp(8))) }
        }
        val drum = FrameLayout(this).apply {
            addView(band, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(WheelView.ITEM_DP), Gravity.CENTER))
            addView(wheels, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }

        val dialog = Dialog(this)
        val buttons = Ui.horizontal(this).apply {
            addView(label("Cancel", 16f, Ui.DIM, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(14), dp(20), dp(14))
                background = ripple(rounded(Ui.CARD, 50, Ui.LINE))
                setOnClickListener { dialog.dismiss() }
            }, Ui.weighted(1f))
            addView(primaryButton("Set") {
                val h = if (amPm == null) hourWheel.index else (hourWheel.index + 1) % 12 + amPm.index * 12
                onPick(h * 60 + minuteWheel.index)
                dialog.dismiss()
            }, Ui.weighted(1f, dp(10)))
        }

        val sheet = Ui.vertical(this).apply {
            background = rounded(Ui.CARD, 28)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(label(title, 18f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }, Ui.matchWrap())
            addView(drum, Ui.matchWrap(dp(12)))
            addView(buttons, Ui.matchWrap(dp(16)))
        }

        dialog.apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(FrameLayout(this@with).apply {
                setPadding(dp(20), 0, dp(20), 0)
                addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            })
            window?.setBackgroundDrawable(ColorDrawable(0))
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            show()
        }
    }
}

/** iPhone-like feedback as each row passes the centre: a short click sound and a light tick vibration. */
private object Ticker {
    private const val RATE = 44_100
    private var pool: SoundPool? = null
    private var sound = 0
    private var lastAt = 0L

    fun init(ctx: Context) {
        if (pool != null) return
        val file = File(ctx.cacheDir, "wheel_tick_v1.wav")
        if (!file.exists()) file.writeBytes(clickWav())
        pool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
            .also { sound = it.load(file.path, 1) }
    }

    fun tick(ctx: Context) {
        val now = SystemClock.uptimeMillis()
        if (now - lastAt < 30) return // fast flings would otherwise blur into a buzz
        lastAt = now
        pool?.play(sound, 0.7f, 0.7f, 1, 0, 1f)
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        }
        if (vibrator?.hasVibrator() != true) return
        vibrator.vibrate(
            if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            else VibrationEffect.createOneShot(8, 80),
        )
    }

    /** ~12 ms woody click: a fast-decaying 2.2 kHz tone mixed with a burst of noise, as a 16-bit mono WAV. */
    private fun clickWav(): ByteArray {
        val n = RATE * 12 / 1000
        val noise = Random(7)
        val pcm = ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val v = exp(-t / 0.0015) * (0.6 * sin(2 * PI * 2200 * t) + 0.4 * (noise.nextDouble() * 2 - 1))
            (v * 0.8 * Short.MAX_VALUE).toInt().toShort()
        }
        return ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + n * 2); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(n * 2)
            pcm.forEach { putShort(it) }
        }.array()
    }
}
