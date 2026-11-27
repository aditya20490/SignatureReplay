package com.signaturereplay

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Photo -> ink mask -> skeleton (1px centerline) -> traced strokes -> simplified, normalized paths.
 * The photo itself is never stored.
 */
object SignatureExtractor {

    class Result(val aspect: Float, val strokes: List<List<Pair<Float, Float>>>)

    fun extract(src: Bitmap): Result? {
        val scale = min(1f, 900f / max(src.width, src.height))
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                src,
                max(1, (src.width * scale).toInt()),
                max(1, (src.height * scale).toInt()),
                true
            )
        } else src
        val w = bmp.width
        val h = bmp.height
        if (w < 40 || h < 40) return null

        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        // min(R,G,B): paper stays bright, ink of any colour goes dark
        val gray = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            gray[i] = min(min((c shr 16) and 255, (c shr 8) and 255), c and 255)
        }

        var mask = inkMask(gray, w, h)
        mask = majority(mask, w, h)
        mask = dropSmall(mask, w, h) ?: return null

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (mask[y * w + x]) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return null

        val pad = 3
        val cw = maxX - minX + 1 + 2 * pad
        val ch = maxY - minY + 1 + 2 * pad
        if (cw < 20 || ch < 8) return null

        val sk = ByteArray(cw * ch)
        for (y in minY..maxY) for (x in minX..maxX) {
            if (mask[y * w + x]) sk[(y - minY + pad) * cw + (x - minX + pad)] = 1
        }

        thin(sk, cw, ch)
        val rawPaths = trace(sk, cw, ch)

        val cleaned = ArrayList<List<Pair<Float, Float>>>()
        for (p in rawPaths) {
            if (p.size < 8) continue
            val simple = douglasPeucker(smooth(p), 1.2f)
            if (simple.size >= 2) cleaned.add(simple)
        }
        if (cleaned.isEmpty()) return null

        var bx0 = Float.MAX_VALUE
        var by0 = Float.MAX_VALUE
        var bx1 = -Float.MAX_VALUE
        var by1 = -Float.MAX_VALUE
        for (s in cleaned) for (p in s) {
            if (p.first < bx0) bx0 = p.first
            if (p.first > bx1) bx1 = p.first
            if (p.second < by0) by0 = p.second
            if (p.second > by1) by1 = p.second
        }
        val sw = max(1f, bx1 - bx0)
        val sh = max(1f, by1 - by0)
        val norm = cleaned.map { s ->
            s.map { p -> Pair((p.first - bx0) / sw, (p.second - by0) / sh) }
        }
        return Result(sw / sh, norm)
    }

    // ---------- ink detection ----------

    private fun inkMask(gray: IntArray, w: Int, h: Int): BooleanArray {
        val iw = w + 1
        val integ = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += gray[y * w + x]
                integ[(y + 1) * iw + x + 1] = integ[y * iw + x + 1] + row
            }
        }
        val r = max(12, min(w, h) / 8)
        val margin = (min(w, h) * 0.02f).toInt()
        val mask = BooleanArray(w * h)
        for (y in margin until h - margin) {
            val y0 = max(0, y - r)
            val y1 = min(h - 1, y + r)
            for (x in margin until w - margin) {
                val x0 = max(0, x - r)
                val x1 = min(w - 1, x + r)
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integ[(y1 + 1) * iw + x1 + 1] - integ[y0 * iw + x1 + 1] -
                        integ[(y1 + 1) * iw + x0] + integ[y0 * iw + x0]
                val mean = (sum / area).toInt()
                val g = gray[y * w + x]
                if (mean - g > 40 && g < 190) mask[y * w + x] = true
            }
        }
        return mask
    }

    private fun majority(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val o = BooleanArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            var c = 0
            for (dy in -1..1) for (dx in -1..1) {
                if (m[(y + dy) * w + x + dx]) c++
            }
            o[y * w + x] = c >= 3
        }
        return o
    }

    private fun dropSmall(mask: BooleanArray, w: Int, h: Int): BooleanArray? {
        val label = IntArray(w * h)
        val sizes = ArrayList<Int>()
        sizes.add(0)
        val queue = IntArray(w * h)
        var n = 0
        for (i in 0 until w * h) {
            if (!mask[i] || label[i] != 0) continue
            n++
            var head = 0
            var tail = 0
            queue[tail++] = i
            label[i] = n
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (mask[q] && label[q] == 0) {
                        label[q] = n
                        queue[tail++] = q
                    }
                }
            }
            sizes.add(tail)
        }
        if (n == 0) return null
        var biggest = 0
        for (s in sizes) if (s > biggest) biggest = s
        val minKeep = max(25, (biggest * 0.01).toInt())
        val out = BooleanArray(w * h)
        var any = false
        for (i in 0 until w * h) {
            val l = label[i]
            if (l > 0 && sizes[l] >= minKeep) {
                out[i] = true
                any = true
            }
        }
        return if (any) out else null
    }

    // ---------- thinning (Zhang-Suen) ----------

    private fun thin(img: ByteArray, w: Int, h: Int) {
        val del = IntArray(w * h)
        var changed = true
        while (changed) {
            changed = false
            for (pass in 0..1) {
                var dn = 0
                for (y in 1 until h - 1) for (x in 1 until w - 1) {
                    val i = y * w + x
                    if (img[i].toInt() == 0) continue
                    val p2 = img[i - w].toInt()
                    val p3 = img[i - w + 1].toInt()
                    val p4 = img[i + 1].toInt()
                    val p5 = img[i + w + 1].toInt()
                    val p6 = img[i + w].toInt()
                    val p7 = img[i + w - 1].toInt()
                    val p8 = img[i - 1].toInt()
                    val p9 = img[i - w - 1].toInt()
                    val b = p2 + p3 + p4 + p5 + p6 + p7 + p8 + p9
                    if (b < 2 || b > 6) continue
                    var a = 0
                    if (p2 == 0 && p3 == 1) a++
                    if (p3 == 0 && p4 == 1) a++
                    if (p4 == 0 && p5 == 1) a++
                    if (p5 == 0 && p6 == 1) a++
                    if (p6 == 0 && p7 == 1) a++
                    if (p7 == 0 && p8 == 1) a++
                    if (p8 == 0 && p9 == 1) a++
                    if (p9 == 0 && p2 == 1) a++
                    if (a != 1) continue
                    if (pass == 0) {
                        if (p2 * p4 * p6 != 0) continue
                        if (p4 * p6 * p8 != 0) continue
                    } else {
                        if (p2 * p4 * p8 != 0) continue
                        if (p2 * p6 * p8 != 0) continue
                    }
                    del[dn++] = i
                }
                for (k in 0 until dn) img[del[k]] = 0
                if (dn > 0) changed = true
            }
        }
    }

    // ---------- tracing the skeleton into strokes ----------

    private fun trace(sk: ByteArray, w: Int, h: Int): List<List<Pair<Int, Int>>> {
        val visited = BooleanArray(w * h)
        val dx = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
        val dy = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)

        // skeleton pixels sorted left -> right
        var count = 0
        for (i in sk.indices) if (sk[i].toInt() != 0) count++
        val list = IntArray(count)
        var li = 0
        for (x in 1 until w - 1) for (y in 1 until h - 1) {
            if (sk[y * w + x].toInt() != 0) list[li++] = y * w + x
        }

        fun freeNeighbors(x: Int, y: Int): Int {
            var c = 0
            for (k in 0..7) {
                val q = (y + dy[k]) * w + (x + dx[k])
                if (sk[q].toInt() != 0 && !visited[q]) c++
            }
            return c
        }

        val paths = ArrayList<List<Pair<Int, Int>>>()
        while (true) {
            var start = -1
            var fallback = -1
            for (idx in list) {
                if (visited[idx]) continue
                if (fallback == -1) fallback = idx
                if (freeNeighbors(idx % w, idx / w) <= 1) {
                    start = idx
                    break
                }
            }
            if (start == -1) start = fallback
            if (start == -1) break

            val path = ArrayList<Pair<Int, Int>>()
            var cx = start % w
            var cy = start / w
            visited[start] = true
            path.add(Pair(cx, cy))

            while (true) {
                val ref = path[max(0, path.size - 6)]
                val rdx = (cx - ref.first).toDouble()
                val rdy = (cy - ref.second).toDouble()
                val rl = sqrt(rdx * rdx + rdy * rdy)
                var best = -1
                var bestScore = -100.0
                for (k in 0..7) {
                    val nx = cx + dx[k]
                    val ny = cy + dy[k]
                    val q = ny * w + nx
                    if (sk[q].toInt() == 0 || visited[q]) continue
                    var score = if (k % 2 == 0) 0.05 else 0.0
                    if (rl > 0.5) {
                        val dl = sqrt((dx[k] * dx[k] + dy[k] * dy[k]).toDouble())
                        score += (dx[k] * rdx + dy[k] * rdy) / (dl * rl)
                    }
                    if (score > bestScore) {
                        bestScore = score
                        best = k
                    }
                }
                if (best < 0) break
                cx += dx[best]
                cy += dy[best]
                visited[cy * w + cx] = true
                path.add(Pair(cx, cy))
            }
            paths.add(path)
        }
        return paths
    }

    // ---------- smoothing / simplifying ----------

    private fun smooth(p: List<Pair<Int, Int>>): List<Pair<Float, Float>> {
        val n = p.size
        val out = ArrayList<Pair<Float, Float>>(n)
        for (i in 0 until n) {
            val a = max(0, i - 2)
            val b = min(n - 1, i + 2)
            var sx = 0f
            var sy = 0f
            for (k in a..b) {
                sx += p[k].first
                sy += p[k].second
            }
            val c = (b - a + 1).toFloat()
            out.add(Pair(sx / c, sy / c))
        }
        out[0] = Pair(p[0].first.toFloat(), p[0].second.toFloat())
        out[n - 1] = Pair(p[n - 1].first.toFloat(), p[n - 1].second.toFloat())
        return out
    }

    private fun douglasPeucker(pts: List<Pair<Float, Float>>, eps: Float): List<Pair<Float, Float>> {
        if (pts.size < 3) return pts
        val keep = BooleanArray(pts.size)
        keep[0] = true
        keep[pts.size - 1] = true
        val stack = ArrayList<IntArray>()
        stack.add(intArrayOf(0, pts.size - 1))
        while (stack.isNotEmpty()) {
            val seg = stack.removeAt(stack.size - 1)
            val a = seg[0]
            val b = seg[1]
            var maxD = 0f
            var idx = -1
            for (i in a + 1 until b) {
                val d = distToSegment(pts[i], pts[a], pts[b])
                if (d > maxD) {
                    maxD = d
                    idx = i
                }
            }
            if (idx != -1 && maxD > eps) {
                keep[idx] = true
                stack.add(intArrayOf(a, idx))
                stack.add(intArrayOf(idx, b))
            }
        }
        val out = ArrayList<Pair<Float, Float>>()
        for (i in pts.indices) if (keep[i]) out.add(pts[i])
        return out
    }

    private fun distToSegment(p: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val vx = b.first - a.first
        val vy = b.second - a.second
        val l2 = vx * vx + vy * vy
        if (l2 == 0f) {
            val ex = p.first - a.first
            val ey = p.second - a.second
            return sqrt(ex * ex + ey * ey)
        }
        var t = ((p.first - a.first) * vx + (p.second - a.second) * vy) / l2
        t = max(0f, min(1f, t))
        val px = a.first + t * vx
        val py = a.second + t * vy
        val ex = p.first - px
        val ey = p.second - py
        return sqrt(ex * ex + ey * ey)
    }
}
