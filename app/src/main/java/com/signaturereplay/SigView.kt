package com.signaturereplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Draws a signature (with its smoothing level applied) fitted inside the view. */
class SigView(ctx: Context) : View(ctx) {

    var sig: Sig? = null
        set(value) {
            field = value
            invalidate()
        }
    var inkColor = Color.WHITE
    var inkWidth = 4f

    private val pad = 10f

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(c: Canvas) {
        val s = sig ?: return
        val aw = width - 2 * pad
        val ah = height - 2 * pad
        if (aw <= 0f || ah <= 0f) return
        val dw: Float
        val dh: Float
        if (aw / ah > s.aspect) {
            dh = ah
            dw = ah * s.aspect
        } else {
            dw = aw
            dh = aw / s.aspect
        }
        val ox = (width - dw) / 2f
        val oy = (height - dh) / 2f

        ink.color = inkColor
        ink.strokeWidth = inkWidth
        for (st in s.playable()) {
            if (st.size < 2) continue
            val p = Path()
            p.moveTo(ox + st[0].first * dw, oy + st[0].second * dh)
            for (i in 1 until st.size) {
                p.lineTo(ox + st[i].first * dw, oy + st[i].second * dh)
            }
            c.drawPath(p, ink)
        }
    }
}
