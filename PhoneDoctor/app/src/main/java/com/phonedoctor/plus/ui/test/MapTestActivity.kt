package com.phonedoctor.plus.ui.test

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

/**
 * Fullscreen map matching the original GPS screen: pin, Signal/Speed/Altitude
 * strip and the red X / green check decision bar.
 */
class MapTestActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_CHECK_ID = "check_id"
    }

    private var map: MapView? = null
    private var finished = false
    private var hasFix = false
    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null
    private var gpsStatus: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        Configuration.getInstance().apply {
            osmdroidBasePath = java.io.File(cacheDir, "osmdroid")
            osmdroidTileCache = java.io.File(cacheDir, "osmdroid/tiles")
        }
        Configuration.getInstance().load(applicationContext, getSharedPreferences("osmdroid", 0))
        Configuration.getInstance().userAgentValue = packageName

        val root = FrameLayout(this)
        val mv = MapView(this)
        map = mv
        mv.setTileSource(TileSourceFactory.MAPNIK)
        mv.setMultiTouchControls(true)
        mv.controller.setZoom(16.0)
        mv.controller.setCenter(GeoPoint(20.5937, 78.9629))
        root.addView(mv, FrameLayout.LayoutParams(-1, -1))

        val status = TextView(this).apply {
            text = "Acquiring GPS location…"
            textSize = 14f
            setTextColor(Color.parseColor("#344B59"))
            setBackgroundColor(Color.argb(230, 255, 255, 255))
            setPadding(24, 14, 24, 14)
        }
        gpsStatus = status
        root.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(24, 28, 24, 0)
        })

        val pin = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5484D") }
            override fun onDraw(canvas: Canvas) {
                val cx = width / 2f
                val r = width * 0.28f
                val cy = r + 6f
                canvas.drawCircle(cx, cy, r, paint)
                val p = Path()
                p.moveTo(cx - r * 0.55f, cy + r * 0.55f)
                p.lineTo(cx + r * 0.55f, cy + r * 0.55f)
                p.lineTo(cx, height - 4f)
                p.close()
                canvas.drawPath(p, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(cx, cy, r * 0.38f, paint)
                paint.color = Color.parseColor("#E5484D")
            }
        }
        root.addView(pin, FrameLayout.LayoutParams(96, 132, Gravity.CENTER))

        var signal = "Searching"
        var speed = "—"
        var altitude = "—"

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(28, 18, 28, 18)
        }
        val valuesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val labelsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val valueViews = mutableListOf<TextView>()
        fun col(label: String, value: String) {
            labelsRow.addView(TextView(this).apply {
                text = label; textSize = 12f; setTextColor(Color.parseColor("#446D8C"))
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val valueView = TextView(this).apply {
                text = value; textSize = 15f; setTextColor(Color.parseColor("#111417"))
                gravity = Gravity.CENTER
            }
            valueViews += valueView
            valuesRow.addView(valueView, LinearLayout.LayoutParams(0, -2, 1f))
        }
        col("Signal", signal)
        col("Speed", speed)
        col("Altitude", altitude)
        info.addView(valuesRow)
        info.addView(labelsRow)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
            setPadding(28, 8, 28, 28)
        }
        fun action(text: String, color: String, ok: Boolean) {
            actions.addView(TextView(this).apply {
                this.text = text
                textSize = 30f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor(color))
                setOnClickListener {
                    if (ok && !hasFix) {
                        gpsStatus?.text = "Waiting for a GPS fix before confirmation"
                    } else {
                        finishWith(ok, if (ok) "Location confirmed" else "Location not confirmed")
                    }
                }
            }, LinearLayout.LayoutParams(0, 150, 1f).apply { setMargins(12, 0, 12, 0) })
        }
        action("\u2715", "#E5484D", false)
        action("\u2713", "#2E9E6B", true)
        info.addView(actions)

        root.addView(info, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        startLocationUpdates { loc ->
            hasFix = true
            signal = when {
                loc.accuracy < 15f -> "Good"
                loc.accuracy < 40f -> "Fair"
                else -> "Weak"
            }
            speed = "%.1f m/s".format(loc.speed)
            altitude = "%.1f m".format(loc.altitude)
            valueViews[0].text = signal
            valueViews[1].text = speed
            valueViews[2].text = altitude
            gpsStatus?.text = "GPS fix · ±%.0f m accuracy".format(loc.accuracy)
            mv.controller.setCenter(GeoPoint(loc.latitude, loc.longitude))
            mv.invalidate()
        }

        setContentView(root)
        root.postDelayed({
            if (!finished) finishWith(false, if (hasFix) "Location confirmation timed out" else "No GPS fix before timeout")
        }, 45_000)
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(onLocation: (Location) -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            gpsStatus?.text = "Location permission is required"
            finishWith(false, "Location permission not granted")
            return
        }
        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        locationManager = manager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = onLocation(location)
            override fun onProviderEnabled(provider: String) { gpsStatus?.text = "Acquiring GPS location…" }
            override fun onProviderDisabled(provider: String) { gpsStatus?.text = "Enable location services to continue" }
        }
        locationListener = listener

        val cached = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .firstNotNullOfOrNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
        if (cached != null) onLocation(cached)

        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
            runCatching {
                if (manager.isProviderEnabled(provider)) {
                    manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                }
            }
        }
    }

    private fun finishWith(ok: Boolean, detail: String) {
        if (finished) return
        finished = true
        intent.getIntExtra(EXTRA_CHECK_ID, -1).takeIf { it >= 0 }?.let {
            com.phonedoctor.plus.data.CheckupStore.set(this, it, if (ok) 1 else 2, detail)
        }
        setResult(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_DETAIL, detail))
        finish()
    }

    override fun onResume() { super.onResume(); map?.onResume() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onDestroy() {
        locationListener?.let { listener -> runCatching { locationManager?.removeUpdates(listener) } }
        locationListener = null
        map?.onDetach(); map = null
        super.onDestroy()
    }
}
