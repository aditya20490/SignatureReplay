package com.signaturereplay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ReplayAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ReplayAccessibilityService? = null
        private const val SPEED_PX_PER_MS = 1.0f
        val LEVELS = arrayOf("Off", "Low", "Medium", "High")
    }

    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val handler = Handler(Looper.getMainLooper())

    private var canvasView: OverlayCanvas? = null
    private var canvasParams: WindowManager.LayoutParams? = null
    private var barView: LinearLayout? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var statusText: TextView? = null
    private var smoothBtn: FrameLayout? = null

    private var current: Sig? = null
    private var attached = false
    private var playing = false

    private var drawW = 0f
    private var angle = 0f
    private var winX = 0f
    private var winY = 0f
    private var side = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        removeOverlay()
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        removeOverlay()
        instance = null
        super.onDestroy()
    }

    // ---------- build overlay ----------

    fun showOverlay(s: Sig) {
        removeOverlay()
        current = s
        val dm = resources.displayMetrics
        drawW = clampW(dm.widthPixels * 0.55f, s.aspect)
        angle = 0f
        side = computeSide()
        winX = (dm.widthPixels - side) / 2f
        winY = (dm.heightPixels - side) / 2f - dp(60)

        val cv = OverlayCanvas(this)
        cv.sig = s
        cv.drawW = drawW
        cv.angle = angle
        cv.onDrag = { dx, dy -> dragBy(dx, dy) }
        cv.onPinch = { scale, rot -> applyTransform(scale, rot) }
        canvasView = cv

        val cl = WindowManager.LayoutParams(
            side,
            side,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        cl.gravity = Gravity.TOP or Gravity.START
        cl.x = winX.roundToInt()
        cl.y = winY.roundToInt()
        canvasParams = cl

        val bar = buildBar(s)
        barView = bar
        val bl = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        bl.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        bl.x = 0
        bl.y = dp(56)
        barParams = bl

        wm.addView(cv, cl)
        wm.addView(bar, bl)
        attached = true
    }

    private fun buildBar(s: Sig): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(Color.argb(238, 28, 28, 30), dp(32).toFloat())
            setPadding(dp(12), dp(2), dp(12), dp(12))
        }

        // grab handle: drag the toolbar by this
        val grab = FrameLayout(this).apply { setPadding(dp(34), dp(8), dp(34), dp(8)) }
        grab.addView(
            View(this).apply { background = rounded(C.CHEV, dp(3).toFloat()) },
            FrameLayout.LayoutParams(dp(38), dp(5), Gravity.CENTER)
        )
        grab.setOnTouchListener(BarDrag())
        bar.addView(grab, LinearLayout.LayoutParams(WRAP, WRAP))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(circleButton(IconView.PLAY, C.GREEN) { play() })
        val sb = circleButton(IconView.WAVE, if (s.smooth > 0) C.BLUE else C.GRAY) { cycleSmooth() }
        smoothBtn = sb
        row.addView(sb)
        row.addView(circleButton(IconView.RESET, C.GRAY) { resetTransform() })
        row.addView(circleButton(IconView.CLOSE, C.RED) { removeOverlay() })
        bar.addView(row)

        val st = label(statusLine(s), 12f, C.SECOND)
        st.setPadding(0, dp(8), 0, 0)
        statusText = st
        bar.addView(st)
        return bar
    }

    private fun statusLine(s: Sig) = "${LEVELS[s.smooth]} smoothing  ·  pinch & twist the box"

    private fun circleButton(kind: Int, bg: Int, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(this)
        f.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(bg)
        }
        f.addView(IconView(this, kind), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        f.layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            setMargins(dp(7), dp(4), dp(7), 0)
        }
        f.pressable(onClick)
        return f
    }

    // ---------- transform ----------

    private fun clampW(w: Float, aspect: Float): Float {
        val dm = resources.displayMetrics
        val lo = dp(90).toFloat()
        val hi = max(lo, min(dm.widthPixels * 1.1f, dm.heightPixels * 0.8f * aspect))
        return w.coerceIn(lo, hi)
    }

    private fun computeSide(): Int {
        val s = current ?: return dp(200)
        val h = drawW / s.aspect
        return (hypot(drawW, h) + dp(36)).toInt()
    }

    private fun applyCanvas(keepCenter: Boolean = true) {
        val cv = canvasView ?: return
        val lp = canvasParams ?: return
        val newSide = computeSide()
        if (keepCenter) {
            val cx = winX + side / 2f
            val cy = winY + side / 2f
            winX = cx - newSide / 2f
            winY = cy - newSide / 2f
        }
        side = newSide
        cv.drawW = drawW
        cv.angle = angle
        lp.width = side
        lp.height = side
        lp.x = winX.roundToInt()
        lp.y = winY.roundToInt()
        if (attached) wm.updateViewLayout(cv, lp)
        cv.invalidate()
    }

    private fun applyTransform(scale: Float, rot: Float) {
        val s = current ?: return
        drawW = clampW(drawW * scale, s.aspect)
        angle += rot
        if (angle > 180f) angle -= 360f
        if (angle < -180f) angle += 360f
        applyCanvas()
    }

    private fun dragBy(dx: Float, dy: Float) {
        winX += dx
        winY += dy
        val cv = canvasView ?: return
        val lp = canvasParams ?: return
        lp.x = winX.roundToInt()
        lp.y = winY.roundToInt()
        if (attached) wm.updateViewLayout(cv, lp)
    }

    private fun resetTransform() {
        val s = current ?: return
        val dm = resources.displayMetrics
        drawW = clampW(dm.widthPixels * 0.55f, s.aspect)
        angle = 0f
        winX = dm.widthPixels / 2f - side / 2f
        winY = dm.heightPixels / 2f - side / 2f - dp(60)
        applyCanvas(true)
    }

    private fun cycleSmooth() {
        val s = current ?: return
        s.smooth = (s.smooth + 1) % 4
        SignatureStore.save(this, s)
        canvasView?.invalidate()
        statusText?.text = statusLine(s)
        smoothBtn?.let {
            (it.background as GradientDrawable).setColor(if (s.smooth > 0) C.BLUE else C.GRAY)
        }
    }

    private inner class BarDrag : View.OnTouchListener {
        private var lx = 0f
        private var ly = 0f

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val p = barParams ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lx = e.rawX
                    ly = e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - lx).roundToInt()
                    val dy = (e.rawY - ly).roundToInt()
                    lx += dx
                    ly += dy
                    p.x += dx
                    p.y -= dy // bottom gravity: y grows upward
                    val b = barView
                    if (b != null && attached) wm.updateViewLayout(b, p)
                }
            }
            return true
        }
    }

    // ---------- attach / detach ----------

    private fun detach() {
        canvasView?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        barView?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        attached = false
    }

    private fun attach() {
        val c = canvasView
        val cp = canvasParams
        val b = barView
        val bp = barParams
        if (c != null && cp != null && b != null && bp != null && !attached) {
            try {
                wm.addView(c, cp)
                wm.addView(b, bp)
                attached = true
            } catch (e: Exception) {
            }
        }
    }

    fun removeOverlay() {
        detach()
        canvasView = null
        canvasParams = null
        barView = null
        barParams = null
        statusText = null
        smoothBtn = null
        current = null
        playing = false
    }

    // ---------- replay ----------

    private fun play() {
        val s = current ?: return
        val cv = canvasView ?: return
        if (playing || !attached) return

        val loc = IntArray(2)
        cv.getLocationOnScreen(loc)
        val dm = resources.displayMetrics
        val strokes = s.playable().map { st ->
            st.map { p ->
                val m = cv.mapPoint(p.first, p.second)
                PointF(
                    (loc[0] + m.x).coerceIn(1f, dm.widthPixels - 2f),
                    (loc[1] + m.y).coerceIn(1f, dm.heightPixels - 2f)
                )
            }
        }

        playing = true
        detach() // hide the boxes so they don't block the touches
        handler.postDelayed({ drawStroke(strokes, 0) }, 350)
    }

    private fun drawStroke(strokes: List<List<PointF>>, i: Int) {
        if (i >= strokes.size) {
            finishPlay()
            return
        }
        val pts = strokes[i]
        if (pts.size < 2) {
            drawStroke(strokes, i + 1)
            return
        }
        val path = Path()
        path.moveTo(pts[0].x, pts[0].y)
        var len = 0f
        for (k in 1 until pts.size) {
            path.lineTo(pts[k].x, pts[k].y)
            len += hypot(pts[k].x - pts[k - 1].x, pts[k].y - pts[k - 1].y)
        }
        val dur = (len / SPEED_PX_PER_MS).toLong().coerceIn(80L, 10000L)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
            .build()
        val ok = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                handler.postDelayed({ drawStroke(strokes, i + 1) }, 40)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                finishPlay()
            }
        }, null)
        if (!ok) finishPlay()
    }

    private fun finishPlay() {
        playing = false
        attach()
    }
}
