package com.signaturereplay

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Handwriting smoothing engine.
 * 1. joins strokes whose ends nearly touch (a real pen doesn't lift there)
 * 2. resamples each stroke at an even spacing
 * 3. gaussian-smooths it (endpoints stay locked)
 * 4. fits a Catmull-Rom spline through it for a flowing, dense curve
 */
object Smoother {

    fun apply(
        strokes: List<List<Pair<Float, Float>>>,
        aspect: Float,
        level: Int
    ): List<List<Pair<Float, Float>>> {
        if (level <= 0) return strokes
        val sigma = when (level) {
            1 -> 1.6f
            2 -> 3.0f
            else -> 5.0f
        }
        // work in a space where x and y have the same scale
        val iso = strokes.map { s -> s.map { Pair(it.first * aspect, it.second) } }
        val joined = join(iso, 0.045f)
        val out = ArrayList<List<Pair<Float, Float>>>()
        for (s in joined) {
            val sm = smoothStroke(s, sigma)
            if (sm.size >= 2) out.add(sm.map { Pair(it.first / aspect, it.second) })
        }
        return out
    }

    private fun dist(a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
        hypot(a.first - b.first, a.second - b.second)

    private fun join(
        strokes: List<List<Pair<Float, Float>>>,
        thr: Float
    ): List<List<Pair<Float, Float>>> {
        val rem = ArrayList<List<Pair<Float, Float>>>(strokes.filter { it.size >= 2 })
        val res = ArrayList<List<Pair<Float, Float>>>()
        while (rem.isNotEmpty()) {
            val chain = ArrayList<Pair<Float, Float>>(rem.removeAt(0))
            while (true) {
                val end = chain[chain.size - 1]
                var bi = -1
                var bd = thr
                var rev = false
                for (i in rem.indices) {
                    val s = rem[i]
                    val d0 = dist(end, s.first())
                    if (d0 < bd) {
                        bd = d0
                        bi = i
                        rev = false
                    }
                    val d1 = dist(end, s.last())
                    if (d1 < bd) {
                        bd = d1
                        bi = i
                        rev = true
                    }
                }
                if (bi < 0) break
                val nxt = rem.removeAt(bi)
                chain.addAll(if (rev) nxt.reversed() else nxt)
            }
            res.add(chain)
        }
        return res
    }

    private fun smoothStroke(p: List<Pair<Float, Float>>, sigma: Float): List<Pair<Float, Float>> {
        val r = resample(p, 0.006f)
        if (r.size < 4) return r
        var cur = r
        repeat(2) { cur = gaussian(cur, sigma) }
        val k = max(1, sigma.toInt())
        val knots = ArrayList<Pair<Float, Float>>()
        var i = 0
        var lastIdx = 0
        while (i < cur.size) {
            knots.add(cur[i])
            lastIdx = i
            i += k
        }
        if (lastIdx != cur.size - 1) knots.add(cur[cur.size - 1])
        return catmull(knots, 4)
    }

    private fun resample(p: List<Pair<Float, Float>>, step: Float): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        out.add(p[0])
        var carry = 0f
        var prev = p[0]
        for (i in 1 until p.size) {
            var a = prev
            val b = p[i]
            var segLen = dist(a, b)
            while (carry + segLen >= step) {
                val t = (step - carry) / segLen
                val np = Pair(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t)
                out.add(np)
                a = np
                segLen = dist(a, b)
                carry = 0f
            }
            carry += segLen
            prev = b
        }
        if (dist(out[out.size - 1], p[p.size - 1]) > step * 0.3f) out.add(p[p.size - 1])
        return out
    }

    private fun gaussian(p: List<Pair<Float, Float>>, sigma: Float): List<Pair<Float, Float>> {
        val n = p.size
        val rad = max(1, (sigma * 2.5f).toInt())
        val wts = FloatArray(rad * 2 + 1)
        var sum = 0f
        for (k in -rad..rad) {
            val w = exp(-(k * k).toFloat() / (2f * sigma * sigma))
            wts[k + rad] = w
            sum += w
        }

        // mirror points around the endpoints so the ends don't shrink inward
        fun at(i: Int): Pair<Float, Float> {
            return when {
                i < 0 -> {
                    val j = min(-i, n - 1)
                    Pair(2f * p[0].first - p[j].first, 2f * p[0].second - p[j].second)
                }
                i >= n -> {
                    val j = max(0, 2 * (n - 1) - i)
                    Pair(2f * p[n - 1].first - p[j].first, 2f * p[n - 1].second - p[j].second)
                }
                else -> p[i]
            }
        }

        val out = ArrayList<Pair<Float, Float>>(n)
        for (i in 0 until n) {
            var sx = 0f
            var sy = 0f
            for (k in -rad..rad) {
                val q = at(i + k)
                val w = wts[k + rad]
                sx += q.first * w
                sy += q.second * w
            }
            out.add(Pair(sx / sum, sy / sum))
        }
        return out
    }

    private fun catmull(k: List<Pair<Float, Float>>, sub: Int): List<Pair<Float, Float>> {
        if (k.size < 3) return k
        val out = ArrayList<Pair<Float, Float>>()
        for (i in 0 until k.size - 1) {
            val p0 = k[max(0, i - 1)]
            val p1 = k[i]
            val p2 = k[i + 1]
            val p3 = k[min(k.size - 1, i + 2)]
            for (s in 0 until sub) {
                val t = s / sub.toFloat()
                val t2 = t * t
                val t3 = t2 * t
                val x = 0.5f * ((2f * p1.first) +
                        (-p0.first + p2.first) * t +
                        (2f * p0.first - 5f * p1.first + 4f * p2.first - p3.first) * t2 +
                        (-p0.first + 3f * p1.first - 3f * p2.first + p3.first) * t3)
                val y = 0.5f * ((2f * p1.second) +
                        (-p0.second + p2.second) * t +
                        (2f * p0.second - 5f * p1.second + 4f * p2.second - p3.second) * t2 +
                        (-p0.second + 3f * p1.second - 3f * p2.second + p3.second) * t3)
                out.add(Pair(x, y))
            }
        }
        out.add(k[k.size - 1])
        return out
    }
}
