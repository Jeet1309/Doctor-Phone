package com.phonedoctor.plus.ui.test

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.hardware.Camera
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.phonedoctor.plus.data.CheckupStore

/**
 * Camera test with a live preview, automatic capture and a photo confirmation.
 * Flash mode compares a flash shot against a non-flash shot.
 * Uses the legacy Camera API with full Throwable guards, which works on the
 * widest range of devices and emulators.
 */
class CameraTestActivity : ComponentActivity(), SurfaceHolder.Callback {

    companion object {
        const val EXTRA_FRONT = "front"
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_CHECK_ID = "check_id"
        const val EXTRA_MODE = "mode"
    }

    private var camera: Camera? = null
    private var surface: SurfaceView? = null
    private var status: TextView? = null
    private var front = false
    private var flashMode = false
    private var finished = false
    private var brightOn = 0.0
    private var brightOff = 0.0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        front = intent.getBooleanExtra(EXTRA_FRONT, false)
        flashMode = intent.getStringExtra(EXTRA_MODE) == "flash"

        val root = FrameLayout(this)
        val sv = SurfaceView(this)
        surface = sv
        root.addView(sv, FrameLayout.LayoutParams(-1, -1))
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(40, 48, 40, 48)
            text = "Hold still - capturing automatically"
        }
        status = tv
        root.addView(tv, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        sv.holder.addCallback(this)

        Handler(Looper.getMainLooper()).postDelayed({
            if (!finished) finishWith(false, "Camera timed out")
        }, 15000)
    }

    override fun surfaceCreated(holder: SurfaceHolder) { open(holder) }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) { release() }

    private fun open(holder: SurfaceHolder) {
        try {
            val count = Camera.getNumberOfCameras()
            if (count == 0) { finishWith(false, "No camera found"); return }
            var wanted = if (front) Camera.CameraInfo.CAMERA_FACING_FRONT else Camera.CameraInfo.CAMERA_FACING_BACK
            val available = (0 until count).map {
                val info = Camera.CameraInfo(); Camera.getCameraInfo(it, info); it to info.facing
            }
            if (available.none { it.second == wanted }) {
                wanted = available.first().second
                front = wanted == Camera.CameraInfo.CAMERA_FACING_FRONT
            }
            val id = available.first { it.second == wanted }.first
            val cam = Camera.open(id)
            camera = cam
            cam.setPreviewDisplay(holder)
            cam.setDisplayOrientation(if (front) 270 else 90)
            cam.startPreview()
            if (flashMode) shootFlash(true) else shootPhoto()
        } catch (t: Throwable) {
            finishWith(false, t.message ?: "Camera unavailable")
        }
    }

    private fun shootPhoto() {
        val cam = camera ?: return
        status?.text = "Capturing..."
        try {
            cam.autoFocus { _, _ ->
                try {
                    cam.takePicture(null, null) { data, _ ->
                        val bmp = runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
                        if (bmp == null) { finishWith(false, "Could not decode photo"); return@takePicture }
                        runOnUiThread { askConfirmation(bmp) }
                    }
                } catch (t: Throwable) { finishWith(false, t.message ?: "Capture failed") }
            }
        } catch (t: Throwable) { finishWith(false, t.message ?: "Capture failed") }
    }

    private fun shootFlash(flashOnState: Boolean) {
        val cam = camera ?: return
        try {
            val p = cam.parameters
            val modes = p.supportedFlashModes
            if (flashOnState && (modes == null || !modes.contains(Camera.Parameters.FLASH_MODE_ON))) {
                finishWith(false, "No flash on this camera"); return
            }
            p.flashMode = if (flashOnState) Camera.Parameters.FLASH_MODE_ON else Camera.Parameters.FLASH_MODE_OFF
            runCatching { p.focusMode = Camera.Parameters.FOCUS_MODE_AUTO }
            runCatching { cam.parameters = p }
            status?.text = if (flashOnState) "Focusing, then flash..." else "Focusing, then no flash..."
            val settle = if (flashOnState) 1400L else 900L
            var fired = false
            fun shootNow() {
                if (fired) return
                fired = true
                status?.text = if (flashOnState) "Capturing with flash..." else "Capturing without flash..."
                try {
                    cam.takePicture(null, null) { data, _ ->
                        val bmp = runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
                        if (bmp == null) { finishWith(false, "Could not decode photo"); return@takePicture }
                        val b = centerBrightness(bmp); bmp.recycle()
                        if (flashOnState) {
                            brightOn = b
                            runOnUiThread {
                                runCatching { cam.startPreview() }
                                Handler(Looper.getMainLooper()).postDelayed({ shootFlash(false) }, 900)
                            }
                        } else {
                            brightOff = b
                            finishWith(brightOn > brightOff, "Flash %.0f vs off %.0f".format(brightOn, brightOff))
                        }
                    }
                } catch (t: Throwable) { finishWith(false, t.message ?: "Capture failed") }
            }
            cam.autoFocus { _, _ -> Handler(Looper.getMainLooper()).postDelayed({ shootNow() }, settle) }
            Handler(Looper.getMainLooper()).postDelayed({ shootNow() }, settle + 1800)
        } catch (t: Throwable) { finishWith(false, t.message ?: "Flash error") }
    }

    private fun centerBrightness(bmp: Bitmap): Double {
        val w = (bmp.width * 0.55f).toInt().coerceAtLeast(32)
        val h = (bmp.height * 0.55f).toInt().coerceAtLeast(32)
        val x0 = (bmp.width - w) / 2
        val y0 = (bmp.height - h) / 2
        val crop = Bitmap.createBitmap(bmp, x0, y0, w, h)
        val scaled = Bitmap.createScaledBitmap(crop, 90, 90, true)
        var sum = 0.0
        for (yy in 0 until 90) for (xx in 0 until 90) {
            val p = scaled.getPixel(xx, yy)
            sum += (Color.red(p) + Color.green(p) + Color.blue(p)) / 3.0
        }
        if (scaled !== crop) scaled.recycle()
        if (crop !== bmp) crop.recycle()
        return sum / (90 * 90)
    }

    private fun unusedOldShootFlash(flashOnState: Boolean) {
        val cam = camera ?: return
        try {
            val p = cam.parameters
            val modes = p.supportedFlashModes
            if (flashOnState && (modes == null || !modes.contains(Camera.Parameters.FLASH_MODE_ON))) {
                finishWith(false, "No flash on this camera"); return
            }
            p.flashMode = if (flashOnState) Camera.Parameters.FLASH_MODE_ON else Camera.Parameters.FLASH_MODE_OFF
            runCatching { cam.parameters = p }
            status?.text = if (flashOnState) "Capturing with flash..." else "Capturing without flash..."
            cam.autoFocus { _, _ ->
                try {
                    cam.takePicture(null, null) { data, _ ->
                        val bmp = runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
                        if (bmp == null) { finishWith(false, "Could not decode photo"); return@takePicture }
                        val b = averageBrightness(bmp); bmp.recycle()
                        if (flashOnState) {
                            brightOn = b
                            runOnUiThread {
                                runCatching { cam.startPreview() }
                                Handler(Looper.getMainLooper()).postDelayed({ shootFlash(false) }, 600)
                            }
                        } else {
                            brightOff = b
                            finishWith(brightOn > brightOff, "Flash %.0f vs off %.0f".format(brightOn, brightOff))
                        }
                    }
                } catch (t: Throwable) { finishWith(false, t.message ?: "Capture failed") }
            }
        } catch (t: Throwable) { finishWith(false, t.message ?: "Flash error") }
    }

    private fun askConfirmation(bmp: Bitmap) {
        status?.text = "Is this photo correct and normal?"
        val overlay = FrameLayout(this)
        overlay.setBackgroundColor(Color.WHITE)
        val img = ImageView(this).apply { setImageBitmap(bmp); scaleType = ImageView.ScaleType.FIT_CENTER }
        overlay.addView(img, FrameLayout.LayoutParams(-1, -1).apply { setMargins(40, 40, 40, 220) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val no = Button(this).apply {
            text = "No"
            setBackgroundColor(Color.parseColor("#E5484D"))
            setTextColor(Color.WHITE)
        }
        no.setOnClickListener { finishWith(false, "Photo rejected by user") }
        val yes = Button(this).apply {
            text = "Yes, looks good"
            setBackgroundColor(Color.parseColor("#2E9E6B"))
            setTextColor(Color.WHITE)
        }
        yes.setOnClickListener { finishWith(true, "Photo confirmed") }
        row.addView(no, LinearLayout.LayoutParams(0, 150, 1f).apply { setMargins(20, 0, 20, 0) })
        row.addView(yes, LinearLayout.LayoutParams(0, 150, 2f).apply { setMargins(20, 0, 20, 0) })
        overlay.addView(row, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(40, 0, 40, 70) })
        addContentView(overlay, FrameLayout.LayoutParams(-1, -1))
    }

    private fun averageBrightness(bmp: Bitmap): Double {
        val w = 96; val h = 96
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        var sum = 0.0
        for (y in 0 until h) for (x in 0 until w) {
            val p = scaled.getPixel(x, y)
            sum += (Color.red(p) + Color.green(p) + Color.blue(p)) / 3.0
        }
        if (scaled !== bmp) scaled.recycle()
        return sum / (w * h)
    }

    private fun finishWith(ok: Boolean, detail: String) {
        if (finished) return
        finished = true
        release()
        intent.getIntExtra(EXTRA_CHECK_ID, -1).takeIf { it >= 0 }?.let {
            CheckupStore.set(this, it, if (ok) 1 else 0, detail)
        }
        setResult(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_DETAIL, detail))
        finish()
    }

    private fun release() {
        val cam = camera ?: return
        camera = null
        runCatching { cam.stopPreview() }
        runCatching { cam.release() }
    }

    override fun onDestroy() { release(); super.onDestroy() }
}
