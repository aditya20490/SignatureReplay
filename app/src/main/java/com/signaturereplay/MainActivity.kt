package com.signaturereplay

import android.app.Activity
import android.app.Dialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.ColorDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val REQ_CAMERA = 11
    private val REQ_PICK = 12

    private lateinit var col: LinearLayout
    private var cameraUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraUri = savedInstanceState?.getString("camUri")?.let { Uri.parse(it) }

        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG

        val scroll = ScrollView(this).apply {
            setBackgroundColor(C.BG)
            fitsSystemWindows = true
            isVerticalScrollBarEnabled = false
        }
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(48))
        }
        scroll.addView(col)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        cameraUri?.let { outState.putString("camUri", it.toString()) }
    }

    // ---------- iOS style building blocks ----------

    private fun group(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(C.CARD, dp(14).toFloat())
    }

    private fun addRow(g: LinearLayout, r: View) {
        if (g.childCount > 0) {
            val line = View(this).apply { setBackgroundColor(C.SEP) }
            g.addView(line, LinearLayout.LayoutParams(MATCH, 1).apply { marginStart = dp(62) })
        }
        g.addView(r)
    }

    private fun section(title: String): TextView =
        label(title.uppercase(), 13f, C.SECOND).apply { setPadding(dp(16), dp(26), dp(16), dp(8)) }

    private fun footer(text: String): TextView =
        label(text, 13f, C.SECOND).apply { setPadding(dp(16), dp(8), dp(16), 0) }

    private fun tile(kind: Int, color: Int): FrameLayout = FrameLayout(this).apply {
        background = rounded(color, dp(8).toFloat())
        addView(IconView(this@MainActivity, kind), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
    }

    private fun row(
        leading: View?,
        title: String,
        detail: String?,
        detailColor: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(16), dp(8), dp(14), dp(8))
        }
        if (leading != null) r.addView(leading)
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(title, 17f))
        if (detail != null) {
            texts.addView(label(detail, 13f, detailColor).apply { setPadding(0, dp(2), 0, 0) })
        }
        r.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            if (leading != null) marginStart = dp(14)
        })
        r.addView(IconView(this, IconView.CHEVRON, C.CHEV), LinearLayout.LayoutParams(dp(12), dp(18)))
        r.pressable(onClick)
        return r
    }

    // ---------- main screen ----------

    private fun render() {
        col.removeAllViews()

        col.addView(label("Signatures", 34f, Color.WHITE, 2).apply {
            setPadding(dp(4), dp(18), 0, dp(14))
        })

        val add = group()
        addRow(add, row(tile(IconView.CAMERA, C.BLUE), "Scan with Camera",
            "Signature on plain white paper", C.SECOND) { openCamera() })
        addRow(add, row(tile(IconView.PHOTO, C.GREEN), "Choose from Photos",
            null, C.SECOND) { openGallery() })
        col.addView(add)

        col.addView(section("Access"))
        val on = ReplayAccessibilityService.instance != null
        val acc = group()
        addRow(acc, row(
            tile(IconView.TOUCH, if (on) C.GREEN else C.ORANGE),
            "Overlay & Touch Access",
            if (on) "On" else "Off · tap to turn on",
            if (on) C.GREEN else C.RED
        ) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        col.addView(acc)
        if (!on) {
            col.addView(footer(
                "Greyed out? Open Settings › Apps › Signature Replay › ⋮ › Allow restricted settings, then try again."
            ))
        }

        col.addView(section("My Signatures"))
        val all = SignatureStore.loadAll(this)
        val g = group()
        if (all.isEmpty()) {
            g.addView(label("No signatures yet.\nScan one to get started.", 15f, C.SECOND).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(28), dp(16), dp(28))
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            for (s in all) {
                val pv = SigView(this).apply {
                    sig = s
                    inkWidth = 3f
                }
                val thumb = FrameLayout(this).apply {
                    background = rounded(C.CARD2, dp(8).toFloat())
                    addView(pv, FrameLayout.LayoutParams(MATCH, MATCH))
                    layoutParams = LinearLayout.LayoutParams(dp(84), dp(44))
                }
                addRow(g, row(thumb, s.name,
                    "Smoothing: ${ReplayAccessibilityService.LEVELS[s.smooth]}", C.SECOND) {
                    editSheet(s, false)
                })
            }
        }
        col.addView(g)
    }

    // ---------- bottom sheet ----------

    private fun bottomDialog(content: View): Dialog {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(content)
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(MATCH, WRAP)
            w.setGravity(Gravity.BOTTOM)
            val a = w.attributes
            a.windowAnimations = android.R.style.Animation_InputMethod
            w.attributes = a
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        return d
    }

    private fun editSheet(s: Sig, isNew: Boolean) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(C.CARD, dp(24).toFloat())
            setPadding(dp(18), dp(18), dp(18), dp(14))
        }
        outer.addView(card)
        val dialog = bottomDialog(outer)

        card.addView(label(if (isNew) "New Signature" else "Edit Signature", 17f, Color.WHITE, 1).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH, WRAP))

        val et = EditText(this).apply {
            setText(s.name)
            setTextColor(Color.WHITE)
            setHintTextColor(C.SECOND)
            hint = "Name"
            textSize = 17f
            setSingleLine(true)
            background = rounded(C.CARD2, dp(12).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setSelectAllOnFocus(isNew)
        }
        card.addView(et, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14) })

        val pv = SigView(this).apply {
            sig = s
            inkWidth = 4f
        }
        val pvBox = FrameLayout(this).apply { background = rounded(C.CARD2, dp(14).toFloat()) }
        pvBox.addView(pv, FrameLayout.LayoutParams(MATCH, MATCH))
        card.addView(pvBox, LinearLayout.LayoutParams(MATCH, dp(150)).apply { topMargin = dp(12) })

        card.addView(label("SMOOTHING", 12f, C.SECOND).apply { setPadding(dp(4), dp(16), 0, dp(6)) })
        card.addView(Segmented(this, ReplayAccessibilityService.LEVELS.toList(), s.smooth) { lvl ->
            s.smooth = lvl
            pv.invalidate()
        }, LinearLayout.LayoutParams(MATCH, WRAP))
        card.addView(label(
            "Turns shaky, jagged lines into flowing handwriting.", 12f, C.SECOND
        ).apply { setPadding(dp(4), dp(8), 0, 0) })

        var saveOnDismiss = !isNew
        fun saveNow() {
            s.name = et.text.toString().trim().ifEmpty { "Signature" }
            SignatureStore.save(this, s)
        }

        if (isNew) {
            card.addView(bigButton("Save Signature", C.BLUE) {
                saveNow()
                saveOnDismiss = false
                dialog.dismiss()
                render()
            })
            card.addView(bigButton("Discard", C.CARD2, C.BLUE) {
                saveOnDismiss = false
                dialog.dismiss()
            })
        } else {
            card.addView(bigButton("Show Overlay", C.BLUE) {
                saveNow()
                dialog.dismiss()
                startOverlay(s)
            })
            card.addView(bigButton("Done", C.CARD2, C.BLUE) {
                saveNow()
                dialog.dismiss()
            })
            var armed = false
            val del = bigButton("Delete Signature", C.CARD2, C.RED) { }
            del.pressable {
                if (!armed) {
                    armed = true
                    del.text = "Tap again to delete"
                } else {
                    saveOnDismiss = false
                    SignatureStore.delete(this, s.id)
                    dialog.dismiss()
                    render()
                }
            }
            card.addView(del)
        }

        dialog.setOnDismissListener {
            if (saveOnDismiss) saveNow()
            render()
        }
        dialog.show()
    }

    private fun startOverlay(s: Sig) {
        val svc = ReplayAccessibilityService.instance
        if (svc == null) {
            Toast.makeText(this, "Turn on Signature Replay in Accessibility first", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        svc.showOverlay(s)
        moveTaskToBack(true)
    }

    // ---------- capture ----------

    private fun openCamera() {
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "sig_${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            }
            cameraUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, cameraUri)
            startActivityForResult(i, REQ_CAMERA)
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open the camera", Toast.LENGTH_LONG).show()
        }
    }

    private fun openGallery() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(Intent.createChooser(i, "Pick signature photo"), REQ_PICK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAMERA) {
            val uri = cameraUri
            if (resultCode == RESULT_OK && uri != null) {
                process(uri, true)
            } else if (uri != null) {
                try {
                    contentResolver.delete(uri, null, null)
                } catch (e: Exception) {
                }
            }
        } else if (requestCode == REQ_PICK && resultCode == RESULT_OK) {
            process(data?.data, false)
        }
    }

    private fun process(uri: Uri?, deleteAfter: Boolean) {
        if (uri == null) return
        Toast.makeText(this, "Reading signature…", Toast.LENGTH_SHORT).show()
        Thread {
            val res = try {
                decode(uri)?.let { SignatureExtractor.extract(it) }
            } catch (e: Throwable) {
                null
            }
            if (deleteAfter) {
                try {
                    contentResolver.delete(uri, null, null) // photo isn't kept
                } catch (e: Exception) {
                }
            }
            runOnUiThread {
                if (res == null || res.strokes.isEmpty()) {
                    Toast.makeText(
                        this,
                        "Couldn't find a signature. Use plain white paper, good light, and fill the frame.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val n = SignatureStore.loadAll(this).size + 1
                    editSheet(Sig(SignatureStore.newId(), "Signature $n", res.aspect, res.strokes, 2), true)
                }
            }
        }.start()
    }

    private fun decode(uri: Uri): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > 2000) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, o2)
        } ?: return null

        val orient = try {
            contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val deg = when (orient) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg != 0f) {
            val m = Matrix()
            m.postRotate(deg)
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return bmp
    }
}
