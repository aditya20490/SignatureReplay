package com.signaturereplay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** iOS dark-mode palette */
object C {
    val BG = Color.parseColor("#000000")
    val CARD = Color.parseColor("#1C1C1E")
    val CARD2 = Color.parseColor("#2C2C2E")
    val GRAY = Color.parseColor("#3A3A3C")
    val SEP = Color.parseColor("#38383A")
    val LABEL = Color.WHITE
    val SECOND = Color.parseColor("#8E8E93")
    val CHEV = Color.parseColor("#636366")
    val BLUE = Color.parseColor("#0A84FF")
    val GREEN = Color.parseColor("#30D158")
    val RED = Color.parseColor("#FF453A")
    val ORANGE = Color.parseColor("#FF9F0A")
}

fun rounded(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

/** style: 0 regular, 1 medium, 2 bold */
fun Context.label(text: String, sp: Float, color: Int = C.LABEL, style: Int = 0): TextView =
    TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        typeface = when (style) {
            1 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            2 -> Typeface.create("sans-serif", Typeface.BOLD)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
    }

/** iOS style press feedback: fades while held */
@SuppressLint("ClickableViewAccessibility")
fun View.pressable(onClick: () -> Unit) {
    isClickable = true
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.alpha = 0.55f
            MotionEvent.ACTION_UP -> {
                v.alpha = 1f
                if (e.x >= 0 && e.x <= v.width && e.y >= 0 && e.y <= v.height) onClick()
            }
            MotionEvent.ACTION_CANCEL -> v.alpha = 1f
        }
        true
    }
}

fun Context.bigButton(text: String, bg: Int, fg: Int = Color.WHITE, onClick: () -> Unit): TextView =
    label(text, 17f, fg, 1).apply {
        gravity = Gravity.CENTER
        background = rounded(bg, dp(14).toFloat())
        layoutParams = LinearLayout.LayoutParams(MATCH, dp(50)).apply { topMargin = dp(10) }
        pressable(onClick)
    }

/** Small hand-drawn icons so we don't need any drawable files */
class IconView(ctx: Context, private val kind: Int, var tint: Int = Color.WHITE) : View(ctx) {

    companion object {
        const val CAMERA = 0
        const val PHOTO = 1
        const val TOUCH = 2
        const val CHEVRON = 3
        const val PLAY = 4
        const val CLOSE = 5
        const val WAVE = 6
        const val RESET = 7
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.color = tint
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = w * 0.09f
        val path = Path()
        when (kind) {
            CAMERA -> {
                c.drawRoundRect(RectF(w * 0.08f, h * 0.28f, w * 0.92f, h * 0.8f), w * 0.12f, w * 0.12f, p)
                c.drawCircle(w * 0.5f, h * 0.54f, w * 0.17f, p)
                path.moveTo(w * 0.34f, h * 0.28f)
                path.lineTo(w * 0.4f, h * 0.17f)
                path.lineTo(w * 0.6f, h * 0.17f)
                path.lineTo(w * 0.66f, h * 0.28f)
                c.drawPath(path, p)
            }
            PHOTO -> {
                c.drawRoundRect(RectF(w * 0.1f, h * 0.15f, w * 0.9f, h * 0.85f), w * 0.12f, w * 0.12f, p)
                c.drawCircle(w * 0.34f, h * 0.38f, w * 0.07f, p)
                path.moveTo(w * 0.1f, h * 0.7f)
                path.lineTo(w * 0.38f, h * 0.5f)
                path.lineTo(w * 0.6f, h * 0.68f)
                path.lineTo(w * 0.72f, h * 0.58f)
                path.lineTo(w * 0.9f, h * 0.72f)
                c.drawPath(path, p)
            }
            TOUCH -> {
                c.drawCircle(w / 2f, h / 2f, w * 0.4f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(w / 2f, h / 2f, w * 0.12f, p)
            }
            CHEVRON -> {
                p.strokeWidth = w * 0.16f
                path.moveTo(w * 0.3f, h * 0.15f)
                path.lineTo(w * 0.7f, h * 0.5f)
                path.lineTo(w * 0.3f, h * 0.85f)
                c.drawPath(path, p)
            }
            PLAY -> {
                p.style = Paint.Style.FILL
                path.moveTo(w * 0.3f, h * 0.18f)
                path.lineTo(w * 0.82f, h * 0.5f)
                path.lineTo(w * 0.3f, h * 0.82f)
                path.close()
                c.drawPath(path, p)
            }
            CLOSE -> {
                p.strokeWidth = w * 0.11f
                c.drawLine(w * 0.24f, h * 0.24f, w * 0.76f, h * 0.76f, p)
                c.drawLine(w * 0.76f, h * 0.24f, w * 0.24f, h * 0.76f, p)
            }
            WAVE -> {
                p.strokeWidth = w * 0.1f
                path.moveTo(w * 0.08f, h * 0.55f)
                path.cubicTo(w * 0.22f, h * 0.1f, w * 0.38f, h * 0.1f, w * 0.5f, h * 0.5f)
                path.cubicTo(w * 0.62f, h * 0.9f, w * 0.78f, h * 0.9f, w * 0.92f, h * 0.45f)
                c.drawPath(path, p)
            }
            RESET -> {
                c.drawArc(RectF(w * 0.18f, h * 0.2f, w * 0.82f, h * 0.84f), -50f, 270f, false, p)
                p.style = Paint.Style.FILL
                path.moveTo(w * 0.62f, h * 0.06f)
                path.lineTo(w * 0.88f, h * 0.26f)
                path.lineTo(w * 0.58f, h * 0.34f)
                path.close()
                c.drawPath(path, p)
            }
        }
    }
}

/** iOS style segmented control */
class Segmented(
    private val ctx: Context,
    labels: List<String>,
    private var sel: Int,
    private val onChange: (Int) -> Unit
) : LinearLayout(ctx) {

    private val items = ArrayList<TextView>()

    init {
        orientation = HORIZONTAL
        background = rounded(C.CARD2, ctx.dp(10).toFloat())
        setPadding(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2))
        labels.forEachIndexed { i, l ->
            val t = ctx.label(l, 14f, Color.WHITE, 1)
            t.gravity = Gravity.CENTER
            t.setPadding(0, ctx.dp(8), 0, ctx.dp(8))
            t.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            t.setOnClickListener {
                sel = i
                paint()
                onChange(i)
            }
            items.add(t)
            addView(t)
        }
        paint()
    }

    private fun paint() {
        items.forEachIndexed { i, t ->
            if (i == sel) {
                t.background = rounded(C.CHEV, ctx.dp(8).toFloat())
                t.setTextColor(Color.WHITE)
            } else {
                t.background = null
                t.setTextColor(C.SECOND)
            }
        }
    }
}
