package com.phonedoctor.plus.ui.test

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.phonedoctor.plus.data.CheckupStore
import java.util.concurrent.Executor
import kotlin.math.abs

/**
 * CameraX-based camera and flash test, replacing the legacy Camera1 code.
 * Photo mode: captures, then asks the user to confirm the photo is normal.
 * Flash mode: captures with flash on and off and compares brightness.
 */
class CameraTestActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FRONT = "front"
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_CHECK_ID = "check_id"
        const val EXTRA_MODE = "mode"
    }

    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var executor: Executor? = null
    private var front = false
    private var flashMode = false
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
        executor = ContextCompat.getMainExecutor(this)

        val root = FrameLayout(this)
        previewView = PreviewView(this).apply { layoutParams = FrameLayout.LayoutParams(-1, -1) }
        root.addView(previewView)

        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(40, 48, 40, 48)
            text = if (flashMode) "Flash test: keep the lens 20-30 cm from a surface" else "Hold still - capturing automatically"
        }
        root.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)

        startCamera()
        window.decorView.postDelayed({
            if (!isFinishing) finishWith(false, "Camera timed out - no photo")
        }, 12000)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                p.unbindAll()
                p.bindToLifecycle(this, selector, preview)
                Log.d("PDCAM", "bound camera, mode flash=" + flashMode)
                if (flashMode) {
                    shootFlashStep(flashOn = true)
                } else {
                    capturePhoto()
                }
            } catch (t: Throwable) {
                finishWith(false, t.message ?: "Camera unavailable")
            }
        }, executor ?: ContextCompat.getMainExecutor(this))
    }

    private fun attachCapture(flashOn: Boolean): ImageCapture {
        val p = provider ?: throw IllegalStateException("Camera not ready")
        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val preview = Preview.Builder().build().apply { setSurfaceProvider(previewView.surfaceProvider) }
        val cap = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setFlashMode(
                if (flashOn && !front) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            )
            .build()
        p.unbindAll()
        p.bindToLifecycle(this, selector, preview, cap)
        capture = cap
        return cap
    }

    private fun capturePhoto() {
        try {
            val cap = attachCapture(false)
            status.postDelayed({
                cap.takePicture(executor ?: ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bmp = try { image.toBitmap() } catch (t: Throwable) { null } finally { image.close() }
                        if (bmp == null) { finishWith(false, "Could not decode photo"); return }
                        status.post { askPhotoConfirmation(bmp) }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.e("PDCAM", "photo error", exception)
                        finishWith(false, exception.message ?: "Capture failed")
                    }
                })
            }, 1300)
        } catch (t: Throwable) {
            finishWith(false, t.message ?: "Camera error")
        }
    }

    private fun askPhotoConfirmation(bmp: Bitmap) {
        status.text = "Is this photo correct and normal?"
        val img = ImageView(this).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val overlay = FrameLayout(this)
        overlay.setBackgroundColor(Color.argb(235, 255, 255, 255))
        val lp = FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        lp.setMargins(60, 60, 60, 60)
        overlay.addView(img, lp)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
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
        row.addView(no, LinearLayout.LayoutParams(0, 132, 1f).apply { setMargins(24, 0, 24, 0) })
        row.addView(yes, LinearLayout.LayoutParams(0, 132, 2f).apply { setMargins(24, 0, 24, 0) })
        overlay.addView(row, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(40, 0, 40, 90) })
        addContentView(overlay, FrameLayout.LayoutParams(-1, -1))
    }

    private fun shootFlashStep(flashOn: Boolean) {
        status.text = if (flashOn) "Capturing with flash..." else "Capturing without flash..."
        try {
            val cap = attachCapture(flashOn)
            status.postDelayed({
                cap.takePicture(executor ?: ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bmp = try { image.toBitmap() } catch (t: Throwable) { null } finally { image.close() }
                        if (bmp == null) { finishWith(false, "Could not decode photo"); return }
                        val brightness = averageBrightness(bmp)
                        bmp.recycle()
                        if (flashOn) {
                            brightOn = brightness
                            status.postDelayed({ shootFlashStep(false) }, 700)
                        } else {
                            brightOff = brightness
                            val pass = brightOn > brightOff
                            val detail = "Flash %.0f vs off %.0f".format(brightOn, brightOff)
                            finishWith(pass, detail)
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        finishWith(false, exception.message ?: "Capture failed")
                    }
                })
            }, 1200)
        } catch (t: Throwable) {
            finishWith(false, t.message ?: "Flash error")
        }
    }

    private fun averageBrightness(bmp: Bitmap): Double {
        val w = 96
        val h = 96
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
        intent.getIntExtra(EXTRA_CHECK_ID, -1).takeIf { it >= 0 }?.let {
            CheckupStore.set(this, it, if (ok) 1 else 0, detail)
        }
        setResult(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_DETAIL, detail))
        finish()
    }

    override fun onDestroy() {
        try { provider?.unbindAll() } catch (_: Throwable) {}
        super.onDestroy()
    }
}
