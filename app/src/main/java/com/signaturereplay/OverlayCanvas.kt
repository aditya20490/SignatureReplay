package com.signaturereplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * The floating signature box.
 * 1 finger = move. 2 fingers = pinch to resize + twist to rotate.
 * mapPoint() uses the exact same transform as drawing, so playback lands where you see it.
 */
class OverlayCanvas(ctx: Context) : View(ctx) {

    var sig: Sig? = null
    var drawW = 400f
    var angle = 0f // degrees, clockwise

    var onDrag: ((Float, Float) -> Unit)? = null
    var onPinch: ((Float, Float) -> Unit)? = null // (scale factor, rotation delta in degrees)

    private var lastX = 0f
    private var lastY = 0f
    private var pinching = false
    private var prevDist = 0f
    private var prevAng = 0f

    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(210, 255, 255, 255)
    }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#0A60D8")
    }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#0A84FF")
        pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }
    private val fill = Paint().apply { color = Color.argb(46, 255, 255, 255) }

    private fun drawH(): Float = drawW / (sig?.aspect ?: 1f)

    fun mapPoint(nx: Float, ny: Float): PointF {
        val lx = (nx - 0.5f) * drawW
        val ly = (ny - 0.5f) * drawH()
        val a = Math.toRadians(angle.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        return PointF(width / 2f + lx * c - ly * s, height / 2f + lx * s + ly * c)
    }

    override fun onDraw(c: Canvas) {
        val s = sig ?: return
        val dh = drawH()
        c.save()
        c.translate(width / 2f, height / 2f)
        c.rotate(angle)

        val m = 14f
        val rect = RectF(-drawW / 2f - m, -dh / 2f - m, drawW / 2f + m, dh / 2f + m)
        c.drawRoundRect(rect, 24f, 24f, fill)
        c.drawRoundRect(rect, 24f, 24f, frame)

        ink.strokeWidth = max(3f, drawW / 110f)
        halo.strokeWidth = ink.strokeWidth + 4f
        for (st in s.playable()) {
            if (st.size < 2) continue
            val p = Path()
            p.moveTo((st[0].first - 0.5f) * drawW, (st[0].second - 0.5f) * dh)
            for (i in 1 until st.size) {
                p.lineTo((st[i].first - 0.5f) * drawW, (st[i].second - 0.5f) * dh)
            }
            c.drawPath(p, halo)
            c.drawPath(p, ink)
        }
        c.restore()
    }

    private fun dist(e: MotionEvent): Float =
        hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun ang(e: MotionEvent): Float =
        Math.toDegrees(atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())).toFloat()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.rawX
                lastY = e.rawY
                pinching = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.pointerCount == 2) {
                    pinching = true
                    prevDist = dist(e)
                    prevAng = ang(e)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching && e.pointerCount >= 2) {
                    val d = dist(e)
                    val a = ang(e)
                    if (prevDist > 10f) {
                        var da = a - prevAng
                        while (da > 180f) da -= 360f
                        while (da < -180f) da += 360f
                        onPinch?.invoke(d / prevDist, da)
                    }
                    prevDist = d
                    prevAng = a
                } else if (!pinching) {
                    onDrag?.invoke(e.rawX - lastX, e.rawY - lastY)
                    lastX = e.rawX
                    lastY = e.rawY
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (e.pointerCount == 2) {
                    pinching = false
                    val rem = if (e.actionIndex == 0) 1 else 0
                    lastX = e.getRawX(rem)
                    lastY = e.getRawY(rem)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pinching = false
        }
        return true
    }
}
