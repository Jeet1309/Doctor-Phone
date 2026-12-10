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
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.phonedoctor.plus.data.CheckupStore
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Mirrors the original flash test: capture one frame with the flash on and one
 * with it off, then compare average brightness. Pass only if flash-on is brighter.
 */
class FlashTestActivity : ComponentActivity(), SurfaceHolder.Callback {

    companion object {
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_CHECK_ID = "check_id"
    }

    private var camera: Camera? = null
    private var surface: SurfaceView? = null
    private var status: TextView? = null
    private var brightOn = 0.0
    private var brightOff = 0.0
    private var isoOn = 0
    private var isoOff = 0
    private var expOn = 0f
    private var expOff = 0f
    private var finished = false
    private var stage = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val root = FrameLayout(this)
        val sv = SurfaceView(this)
        surface = sv
        root.addView(sv, FrameLayout.LayoutParams(-1, -1))
        val tv = TextView(this).apply {
            text = "Testing flash…"
            setTextColor(Color.WHITE)
            textSize = 16f
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(32, 32, 32, 32)
        }
        status = tv
        root.addView(tv, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        sv.holder.addCallback(this)
        Handler(Looper.getMainLooper()).postDelayed({
            finishWith(false, "Flash test timed out")
        }, 15000)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        open(holder)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) { release() }

    private fun open(holder: SurfaceHolder) {
        try {
            val id = (0 until Camera.getNumberOfCameras()).firstOrNull { i ->
                val info = Camera.CameraInfo()
                Camera.getCameraInfo(i, info)
                info.facing == Camera.CameraInfo.CAMERA_FACING_BACK
            } ?: run { finishWith(false, "No rear camera"); return }

            val cam = Camera.open(id)
            camera = cam
            cam.setPreviewDisplay(holder)
            cam.setDisplayOrientation(90)
            cam.startPreview()
            shot(cam, flashOn = true)
        } catch (e: Throwable) {
            finishWith(false, e.message ?: "Camera error")
        }
    }

    private fun shot(cam: Camera, flashOn: Boolean) {
        stage++
        status?.text = if (flashOn) "Capturing with flash…" else "Capturing without flash…"
        val params = cam.parameters
        val modes = params.supportedFlashModes
        if (flashOn && (modes == null || !modes.contains(Camera.Parameters.FLASH_MODE_ON))) { finishWith(false, "No flash on this camera"); return }
        params.flashMode = if (flashOn) Camera.Parameters.FLASH_MODE_ON else Camera.Parameters.FLASH_MODE_OFF
        runCatching { cam.parameters = params }
        if (flashOn) {
            isoOn = params.getInt("iso") ?: 0
            expOn = params.exposureCompensation.toFloat()
        } else {
            isoOff = params.getInt("iso") ?: 0
            expOff = params.exposureCompensation.toFloat()
        }
        cam.autoFocus { _, _ ->
            runCatching {
                cam.takePicture(null, null) { data, _ ->
                    val brightness = runCatching {
                        val bmp = BitmapFactory.decodeByteArray(data, 0, data.size)
                        averageBrightness(bmp).also { bmp.recycle() }
                    }.getOrDefault(0.0)
                    if (flashOn) {
                        brightOn = brightness
                        Handler(Looper.getMainLooper()).postDelayed({
                            runCatching { cam.startPreview() }
                            shot(cam, flashOn = false)
                        }, 600)
                    } else {
                        brightOff = brightness
                        val pass = brightOn > brightOff
                        val detail = "Flash %.1f vs off %.1f".format(brightOn, brightOff) +
                            if (!pass && (expOn > expOff || isoOn > isoOff)) " (exposure/ISO not conclusive)" else ""
                        finishWith(pass, detail)
                    }
                }
            }.onFailure { finishWith(false, it.message ?: "Capture failed") }
        }
    }

    private fun averageBrightness(bitmap: Bitmap): Double {
        val w = 96
        val h = 96
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        var sum = 0.0
        for (y in 0 until h) for (x in 0 until w) {
            val p = scaled.getPixel(x, y)
            sum += (Color.red(p) + Color.green(p) + Color.blue(p)) / 3.0
        }
        scaled.recycle()
        return sum / (w * h)
    }

    private fun finishWith(ok: Boolean, detail: String) {
        intent.getIntExtra(EXTRA_CHECK_ID, -1).takeIf { it >= 0 }?.let {
            CheckupStore.set(this, it, if (ok) 1 else 0, detail)
        }
        if (finished) return
        finished = true
        release()
        setResult(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_DETAIL, detail))
        finish()
    }

    private fun release() {
        val cam = camera ?: return
        camera = null
        runCatching { cam.stopPreview() }
        runCatching { cam.release() }
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }
}
