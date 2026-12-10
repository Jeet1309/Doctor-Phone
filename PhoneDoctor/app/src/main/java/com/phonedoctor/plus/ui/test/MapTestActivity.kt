package com.phonedoctor.plus.ui.test

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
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
import org.osmdroid.views.overlay.Marker

/**
 * Fullscreen street map with the device pin, mirroring the original GPS screen.
 */
class MapTestActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_CHECK_ID = "check_id"
    }

    private var map: MapView? = null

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

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            centerOnLocation()
        }

        val panel = FrameLayout(this)
        panel.setBackgroundColor(Color.argb(215, 255, 255, 255))
        val lp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        lp.setMargins(24, 0, 24, 40)
        root.addView(panel, lp)

        val tv = TextView(this).apply {
            text = "Is the pin at your location?"
            setTextColor(Color.parseColor("#111417"))
            textSize = 16f
            setPadding(36, 30, 36, 6)
        }
        panel.addView(tv, FrameLayout.LayoutParams(-1, -2))

        val pass = Button(this).apply {
            text = "Location looks correct"
            setBackgroundColor(Color.parseColor("#2E9E6B"))
            setTextColor(Color.WHITE)
            textSize = 16f
        }
        val bp = FrameLayout.LayoutParams(-1, 132)
        bp.setMargins(36, 0, 36, 28)
        panel.addView(pass, bp)
        pass.setOnClickListener {
            finishWith(true, "Location confirmed")
        }

        setContentView(root)
    }

    @SuppressLint("MissingPermission")
    private fun centerOnLocation() {
        val mv = map ?: return
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        val loc = runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
            ?: runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
            ?: runCatching { lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull()
            ?: return
        val point = GeoPoint(loc.latitude, loc.longitude)
        mv.controller.setCenter(point)
        val marker = Marker(mv).apply {
            position = point
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "You are here"
        }
        mv.overlays.add(marker)
        mv.invalidate()
    }

    private fun finishWith(ok: Boolean, detail: String) {
        intent.getIntExtra(EXTRA_CHECK_ID, -1).takeIf { it >= 0 }?.let {
            com.phonedoctor.plus.data.CheckupStore.set(this, it, if (ok) 1 else 0, detail)
        }
        setResult(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_DETAIL, detail))
        finish()
    }

    override fun onResume() { super.onResume(); map?.onResume() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onDestroy() { map?.onDetach(); map = null; super.onDestroy() }
}
