package com.signaturereplay

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Strokes are normalized: x and y both 0..1 inside the signature's bounding box. */
class Sig(
    val id: String,
    var name: String,
    val aspect: Float, // width / height of the bounding box
    val strokes: List<List<Pair<Float, Float>>>,
    smooth: Int = 2
) {
    /** 0 = raw, 1 = low, 2 = medium, 3 = high */
    var smooth: Int = smooth
        set(value) {
            field = value
            cache = null
        }

    private var cache: List<List<Pair<Float, Float>>>? = null
    private var cacheLevel = -1

    /** The strokes actually drawn and replayed (smoothing applied). */
    fun playable(): List<List<Pair<Float, Float>>> {
        val c = cache
        if (c != null && cacheLevel == smooth) return c
        val r = Smoother.apply(strokes, aspect, smooth)
        cache = r
        cacheLevel = smooth
        return r
    }
}

object SignatureStore {

    private fun dir(ctx: Context): File =
        File(ctx.filesDir, "signatures").apply { mkdirs() }

    fun newId(): String = UUID.randomUUID().toString()

    fun save(ctx: Context, sig: Sig) {
        val o = JSONObject()
        o.put("id", sig.id)
        o.put("name", sig.name)
        o.put("aspect", sig.aspect.toDouble())
        o.put("smooth", sig.smooth)
        val strokes = JSONArray()
        for (s in sig.strokes) {
            val arr = JSONArray()
            for (p in s) {
                arr.put(p.first.toDouble())
                arr.put(p.second.toDouble())
            }
            strokes.put(arr)
        }
        o.put("strokes", strokes)
        File(dir(ctx), sig.id + ".json").writeText(o.toString())
    }

    fun loadAll(ctx: Context): List<Sig> {
        val files = dir(ctx).listFiles { f -> f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { f ->
            try {
                parse(JSONObject(f.readText()))
            } catch (e: Exception) {
                null
            }
        }.sortedBy { it.name.lowercase() }
    }

    fun delete(ctx: Context, id: String) {
        File(dir(ctx), "$id.json").delete()
    }

    private fun parse(o: JSONObject): Sig {
        val strokes = ArrayList<List<Pair<Float, Float>>>()
        val arr = o.getJSONArray("strokes")
        for (i in 0 until arr.length()) {
            val a = arr.getJSONArray(i)
            val pts = ArrayList<Pair<Float, Float>>()
            var k = 0
            while (k + 1 < a.length()) {
                pts.add(Pair(a.getDouble(k).toFloat(), a.getDouble(k + 1).toFloat()))
                k += 2
            }
            strokes.add(pts)
        }
        return Sig(
            o.getString("id"),
            o.getString("name"),
            o.getDouble("aspect").toFloat(),
            strokes,
            o.optInt("smooth", 2)
        )
    }
}
