package com.phonedoctor.plus.ui.test

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.hardware.Camera
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.phonedoctor.plus.data.CheckupStore
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class CameraTestActivity : ComponentActivity(), SurfaceHolder.Callback {

    companion object {
        const val EXTRA_FRONT = "front"
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_CHECK_ID = "check_id"
    }

    private var camera: Camera? = null
    private var surfaceView: SurfaceView? = null
    private var statusView: TextView? = null
    private var capturing = false
    private var front = false
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        front = intent.getBooleanExtra(EXTRA_FRONT, false)

        val root = FrameLayout(this)
        val surface = SurfaceView(this)
        surfaceView = surface
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))

        val status = TextView(this).apply {
            text = "Starting camera…"
            setTextColor(Color.WHITE)
            textSize = 16f
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(32, 32, 32, 32)
        }
        statusView = status
        root.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        setContentView(root)
        surface.holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        openCamera(holder)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseCamera()
    }

    private fun openCamera(holder: SurfaceHolder) {
        try {
            val id = findCameraId()
            if (id < 0) {
                finishWith(false, if (front) "No front camera detected" else "No rear camera detected")
                return
            }
            val cam = Camera.open(id)
            camera = cam
            cam.setPreviewDisplay(holder)
            cam.setDisplayOrientation(90)
            cam.startPreview()
            statusView?.text = "Checking preview…"
            cam.autoFocus { success, _ ->
                if (!capturing) {
                    capturing = true
                    statusView?.text = "Capturing…"
                    try {
                        cam.takePicture(null, null) { data, _ ->
                            val ok = data != null && data.size > 3000
                            finishWith(ok, if (ok) "Photo captured (${data.size} bytes)" else "Captured image invalid")
                        }
                    } catch (e: Exception) {
                        finishWith(false, e.message ?: "Capture failed")
                    }
                }
            }
            // Fallback if autofocus never fires.
            android.os.Handler(mainLooper).postDelayed({
                if (!capturing && camera != null) {
                    capturing = true
                    runCatching {
                        cam.takePicture(null, null) { data, _ ->
                            val ok = data != null && data.size > 3000
                            finishWith(ok, if (ok) "Photo captured (${data.size} bytes)" else "Captured image invalid")
                        }
                    }.onFailure { finishWith(false, it.message ?: "Capture failed") }
                }
            }, 2200)
        } catch (e: Exception) {
            finishWith(false, e.message ?: "Camera error")
        }
    }

    private fun findCameraId(): Int {
        val wanted = if (front) Camera.CameraInfo.CAMERA_FACING_FRONT else Camera.CameraInfo.CAMERA_FACING_BACK
        val info = Camera.CameraInfo()
        for (i in 0 until Camera.getNumberOfCameras()) {
            Camera.getCameraInfo(i, info)
            if (info.facing == wanted) return i
        }
        return -1
    }

    private fun finishWith(ok: Boolean, detail: String) {
        intent.getIntExtra(EXTRA_CHECK_ID, -1).takeIf { it >= 0 }?.let {
            CheckupStore.set(this, it, if (ok) 1 else 0, detail)
        }
        if (done) return
        done = true
        releaseCamera()
        setResult(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_DETAIL, detail))
        finish()
    }

    private fun releaseCamera() {
        val cam = camera ?: return
        camera = null
        runCatching { cam.stopPreview() }
        runCatching { cam.release() }
    }

    override fun onDestroy() {
        releaseCamera()
        super.onDestroy()
    }
}
