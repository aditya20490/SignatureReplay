package com.signaturereplay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class ReplayAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ReplayAccessibilityService? = null
        private const val SPEED_PX_PER_MS = 0.9f
    }

    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val handler = Handler(Looper.getMainLooper())

    private var root: LinearLayout? = null
    private var ghost: SigView? = null
    private var params: WindowManager.LayoutParams? = null
    private var current: Sig? = null
    private var attached = false
    private var playing = false
    private var widthPx = 0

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

    // ---------- overlay ----------

    fun showOverlay(s: Sig) {
        removeOverlay()
        current = s
        val dm = resources.displayMetrics
        widthPx = max(dp(240), (dm.widthPixels * 0.6f).toInt())

        val g = SigView(this).apply {
            sig = s
            showFrame = true
            inkColor = Color.rgb(13, 71, 161)
            inkWidth = 5f
        }
        ghost = g

        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(210, 20, 20, 20))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        val drag = DragTouch()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val dragChip = chip("✥", null)
        dragChip.setOnTouchListener(drag)
        val playChip = chip("▶", { play() })
        playChip.setBackgroundColor(Color.rgb(46, 125, 50))
        val smaller = chip("−", {
            widthPx = max(dp(240), (widthPx * 0.85f).toInt())
            applySize()
        })
        val bigger = chip("+", {
            widthPx = min(resources.displayMetrics.widthPixels - dp(16), (widthPx * 1.18f).toInt())
            applySize()
        })
        val close = chip("✕", { removeOverlay() })
        close.setBackgroundColor(Color.rgb(183, 28, 28))

        row.addView(dragChip)
        row.addView(playChip)
        row.addView(smaller)
        row.addView(bigger)
        row.addView(close)

        g.setOnTouchListener(drag)

        r.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(g)
        root = r

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - widthPx) / 2
            y = dm.heightPixels / 3
        }
        params = lp

        applySize()
        wm.addView(r, lp)
        attached = true
    }

    fun removeOverlay() {
        val r = root
        if (r != null && attached) {
            try {
                wm.removeView(r)
            } catch (e: Exception) {
            }
        }
        attached = false
        root = null
        ghost = null
        current = null
    }

    private fun applySize() {
        val g = ghost ?: return
        val s = current ?: return
        val h = (widthPx / s.aspect).toInt().coerceIn(dp(60), resources.displayMetrics.heightPixels / 2)
        g.layoutParams = LinearLayout.LayoutParams(widthPx, h)
        val r = root
        val p = params
        if (r != null && p != null && attached) wm.updateViewLayout(r, p)
    }

    private fun chip(label: String, onClick: (() -> Unit)?): TextView = TextView(this).apply {
        text = label
        textSize = 20f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setBackgroundColor(Color.rgb(50, 50, 50))
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(2), dp(2), dp(2), dp(2))
        }
        if (onClick != null) setOnClickListener { onClick() }
    }

    private inner class DragTouch : View.OnTouchListener {
        private var sx = 0f
        private var sy = 0f
        private var ox = 0
        private var oy = 0

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val p = params ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    ox = p.x
                    oy = p.y
                }
                MotionEvent.ACTION_MOVE -> {
                    p.x = ox + (e.rawX - sx).toInt()
                    p.y = oy + (e.rawY - sy).toInt()
                    val r = root
                    if (r != null && attached) wm.updateViewLayout(r, p)
                }
            }
            return true
        }
    }

    // ---------- replay ----------

    private fun play() {
        val s = current ?: return
        val g = ghost ?: return
        val r = root ?: return
        if (playing || !attached) return

        val loc = IntArray(2)
        g.getLocationOnScreen(loc)
        val dm = resources.displayMetrics
        val strokes = s.strokes.map { st ->
            st.map { p ->
                PointF(
                    (loc[0] + g.mapX(p.first)).coerceIn(1f, dm.widthPixels - 2f),
                    (loc[1] + g.mapY(p.second)).coerceIn(1f, dm.heightPixels - 2f)
                )
            }
        }

        playing = true
        try {
            wm.removeView(r) // hide the box so it doesn't block the touches
        } catch (e: Exception) {
        }
        attached = false
        handler.postDelayed({ drawStroke(strokes, 0) }, 300)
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
        val dur = (len / SPEED_PX_PER_MS).toLong().coerceIn(60L, 5000L)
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
        val r = root
        val p = params
        if (r != null && p != null && !attached) {
            try {
                wm.addView(r, p)
                attached = true
            } catch (e: Exception) {
            }
        }
    }
}
