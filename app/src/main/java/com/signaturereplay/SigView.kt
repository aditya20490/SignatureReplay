package com.signaturereplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Draws a signature's strokes. Also used by the overlay so drawing and replay use the same mapping. */
class SigView(ctx: Context) : View(ctx) {

    var sig: Sig? = null
        set(value) {
            field = value
            invalidate()
        }
    var showFrame = false
    var inkColor = Color.WHITE
    var inkWidth = 4f

    private val pad = 8f

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(79, 195, 247)
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val fill = Paint().apply { color = Color.argb(80, 255, 255, 255) }

    /** returns [offsetX, offsetY, drawWidth, drawHeight] */
    private fun box(): FloatArray {
        val aw = width - 2 * pad
        val ah = height - 2 * pad
        val aspect = sig?.aspect ?: 1f
        val dw: Float
        val dh: Float
        if (aw / ah > aspect) {
            dh = ah
            dw = ah * aspect
        } else {
            dw = aw
            dh = aw / aspect
        }
        return floatArrayOf((width - dw) / 2f, (height - dh) / 2f, dw, dh)
    }

    fun mapX(x: Float): Float {
        val b = box()
        return b[0] + x * b[2]
    }

    fun mapY(y: Float): Float {
        val b = box()
        return b[1] + y * b[3]
    }

    override fun onDraw(c: Canvas) {
        if (showFrame) {
            c.drawRoundRect(2f, 2f, width - 2f, height - 2f, 16f, 16f, fill)
            c.drawRoundRect(2f, 2f, width - 2f, height - 2f, 16f, 16f, frame)
        }
        val s = sig ?: return
        ink.color = inkColor
        ink.strokeWidth = inkWidth
        val b = box()
        for (st in s.strokes) {
            if (st.size < 2) continue
            val p = Path()
            p.moveTo(b[0] + st[0].first * b[2], b[1] + st[0].second * b[3])
            for (i in 1 until st.size) {
                p.lineTo(b[0] + st[i].first * b[2], b[1] + st[i].second * b[3])
            }
            c.drawPath(p, ink)
        }
    }
}
