package com.signaturereplay

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val REQ_CAMERA = 11
    private val REQ_PICK = 12

    private lateinit var listBox: LinearLayout
    private lateinit var status: TextView
    private var cameraUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraUri = savedInstanceState?.getString("camUri")?.let { Uri.parse(it) }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = true
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(40))
        }
        scroll.addView(col)

        col.addView(TextView(this).apply {
            text = "Signature Replay"
            textSize = 26f
            setTextColor(Color.WHITE)
        })

        status = TextView(this).apply {
            textSize = 15f
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        col.addView(status)

        col.addView(button("📷  Scan signature (camera)") { openCamera() })
        col.addView(button("🖼  Pick photo from gallery") { openGallery() })

        col.addView(TextView(this).apply {
            text = "Saved signatures"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(0, dp(22), 0, dp(8))
        })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshList()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        cameraUri?.let { outState.putString("camUri", it.toString()) }
    }

    private fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private fun refreshStatus() {
        if (ReplayAccessibilityService.instance != null) {
            status.text = "Accessibility: ON ✅"
            status.setTextColor(Color.rgb(129, 199, 132))
        } else {
            status.text = "Accessibility: OFF ❌  (tap here to turn on Signature Replay)"
            status.setTextColor(Color.rgb(239, 154, 154))
        }
    }

    // ---------- list ----------

    private fun refreshList() {
        listBox.removeAllViews()
        val all = SignatureStore.loadAll(this)
        if (all.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "Nothing saved yet. Scan your signature first."
                setTextColor(Color.GRAY)
            })
            return
        }
        for (s in all) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.rgb(26, 26, 26))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener { options(s) }
            }
            val pv = SigView(this).apply { sig = s }
            row.addView(pv, LinearLayout.LayoutParams(dp(120), dp(60)))
            row.addView(TextView(this).apply {
                text = s.name
                textSize = 17f
                setTextColor(Color.WHITE)
                setPadding(dp(14), 0, 0, 0)
            })
            listBox.addView(row)
        }
    }

    private fun options(s: Sig) {
        AlertDialog.Builder(this)
            .setTitle(s.name)
            .setItems(arrayOf("Use as overlay", "Rename", "Delete")) { _, which ->
                when (which) {
                    0 -> startOverlay(s)
                    1 -> rename(s)
                    2 -> {
                        SignatureStore.delete(this, s.id)
                        refreshList()
                    }
                }
            }
            .show()
    }

    private fun rename(s: Sig) {
        val et = EditText(this).apply {
            setText(s.name)
            setSelectAllOnFocus(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) {
                    s.name = n
                    SignatureStore.save(this, s)
                    refreshList()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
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
                    askSave(res)
                }
            }
        }.start()
    }

    private fun askSave(res: SignatureExtractor.Result) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val pv = SigView(this).apply {
            sig = Sig("", "", res.aspect, res.strokes)
        }
        box.addView(pv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)))
        val et = EditText(this).apply {
            setText("Signature ${SignatureStore.loadAll(this@MainActivity).size + 1}")
            setSelectAllOnFocus(true)
        }
        box.addView(et)

        AlertDialog.Builder(this)
            .setTitle("Signature found")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val n = et.text.toString().trim().ifEmpty { "Signature" }
                SignatureStore.save(this, Sig(SignatureStore.newId(), n, res.aspect, res.strokes))
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
