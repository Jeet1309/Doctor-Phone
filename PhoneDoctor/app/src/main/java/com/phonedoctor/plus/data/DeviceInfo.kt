package com.phonedoctor.plus.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

data class SensorInfo(val name: String, val type: Int, val vendor: String)

object VariantDetector {
    private val ramOptions = listOf(2, 3, 4, 6, 8, 12, 16, 24, 32)
    private val storageOptions = listOf(8, 16, 32, 64, 128, 256, 512, 1024, 2048)

    private fun roundedCapacity(observedGb: Double, options: List<Int>, tolerance: Double): Int {
        if (!observedGb.isFinite() || observedGb <= 0) return options.first()
        val target = observedGb * tolerance
        return options.firstOrNull { it >= target } ?: options.last()
    }

    fun ramLabel(totalRamMb: Long): String {
        val observedGb = totalRamMb / 1024.0
        return "${roundedCapacity(observedGb, ramOptions, 0.95)} GB"
    }

    fun storageLabel(totalStorageGb: Double): String {
        val gb = roundedCapacity(totalStorageGb, storageOptions, 0.85)
        return if (gb >= 1024) "${gb / 1024} TB" else "$gb GB"
    }
}

data class DeviceInfo(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val marketingName: String,
    val device: String,
    val product: String,
    val board: String,
    val hardware: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String,
    val buildId: String,
    val abis: String,
    val cpuModel: String,
    val cpuCores: Int,
    val cpuMaxMhz: Int,
    val ramTotalMb: Long,
    val ramAvailableMb: Long,
    val storageTotalGb: Double,
    val storageFreeGb: Double,
    val screenWidth: Int,
    val screenHeight: Int,
    val densityDpi: Int,
    val screenInches: Double,
    val batteryLevel: Int,
    val batteryStatus: String,
    val batteryHealth: String,
    val batteryTempC: Float,
    val batteryVoltageMv: Int,
    val batteryTech: String,
    val sensors: List<SensorInfo>,
    val backCameras: Int,
    val frontCameras: Int,
    val hasFlash: Boolean,
    val hasNfc: Boolean,
    val hasTelephony: Boolean,
    val hasBluetooth: Boolean,
    val hasFingerprint: Boolean,
    val hasGps: Boolean,
    val wifiEnabled: Boolean,
    val wifiSsid: String?,
    val ipAddress: String?,
    val carrierName: String?,
    val networkType: String,
    val uptimeMinutes: Long,
    val deviceScore: Int,
    val totalRamLabel: String,
) {
    val displayModel: String get() = marketingName
    val oneLine: String get() = "$manufacturer $marketingName".replace("  ", " ").trim()
    val detectedRam: String get() = VariantDetector.ramLabel(ramTotalMb)
    val detectedStorage: String get() = VariantDetector.storageLabel(storageTotalGb)
}

object DeviceInfoReader {

    fun read(context: Context): DeviceInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensors = sm.getSensorList(Sensor.TYPE_ALL).map {
            SensorInfo(it.name ?: "Sensor", it.type, it.vendor ?: "")
        }

        val dm = DisplayMetrics()
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val widthPx = dm.widthPixels
        val heightPx = dm.heightPixels
        val xdpi = if (dm.xdpi > 1f) dm.xdpi else dm.densityDpi.toFloat()
        val ydpi = if (dm.ydpi > 1f) dm.ydpi else dm.densityDpi.toFloat()
        val inches = if (xdpi > 1f && ydpi > 1f) {
            val w = widthPx / xdpi
            val h = heightPx / ydpi
            Math.sqrt((w * w + h * h).toDouble())
        } else 0.0

        val dataDir = Environment.getDataDirectory()
        val stat = StatFs(dataDir.path)
        val storageTotal = stat.blockCountLong * stat.blockSizeLong
        val storageFree = stat.availableBlocksLong * stat.blockSizeLong

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }
        val health = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }
        val temp = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Unknown"

        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        var back = 0
        var front = 0
        var flash = false
        runCatching {
            for (id in cm.cameraIdList) {
                val ch = cm.getCameraCharacteristics(id)
                val facing = ch.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) back++ else front++
                if (ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) flash = true
            }
        }

        val pm = context.packageManager
        val hasNfc = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_NFC)
        val hasTelephony = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY)
        val hasBt = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH)
        val hasFingerprint = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)
        val hasGps = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LOCATION_GPS)

        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val wifiEnabled = wifi.isWifiEnabled
        var ssid: String? = null
        runCatching {
            @Suppress("DEPRECATION")
            val raw = wifi.connectionInfo?.ssid
            if (!raw.isNullOrBlank() && raw != "<unknown ssid>") ssid = raw.trim('"')
        }

        val cmNet = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cmNet.activeNetwork
        val caps = net?.let { cmNet.getNetworkCapabilities(it) }
        val networkType = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val carrier = runCatching { tm?.networkOperatorName?.takeIf { it.isNotBlank() } }.getOrNull()

        val cpuCores = Runtime.getRuntime().availableProcessors()
        val cpuMax = readMaxCpuMhz()
        val cpuModel = readCpuModel()

        val marketing = niceModelName(Build.MANUFACTURER, Build.MODEL)

        val score = computeScore(mi.totalMem / (1024 * 1024), cpuCores, storageTotal, widthPx, heightPx)

        return DeviceInfo(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            brand = Build.BRAND.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            marketingName = marketing,
            device = Build.DEVICE,
            product = Build.PRODUCT,
            board = Build.BOARD,
            hardware = Build.HARDWARE,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = if (Build.VERSION.SDK_INT >= 23) Build.VERSION.SECURITY_PATCH else "",
            buildId = Build.ID,
            abis = Build.SUPPORTED_ABIS.joinToString(", "),
            cpuModel = cpuModel,
            cpuCores = cpuCores,
            cpuMaxMhz = cpuMax,
            ramTotalMb = mi.totalMem / (1024 * 1024),
            ramAvailableMb = mi.availMem / (1024 * 1024),
            storageTotalGb = storageTotal / 1e9,
            storageFreeGb = storageFree / 1e9,
            screenWidth = widthPx,
            screenHeight = heightPx,
            densityDpi = dm.densityDpi,
            screenInches = inches,
            batteryLevel = pct.coerceIn(0, 100),
            batteryStatus = status,
            batteryHealth = health,
            batteryTempC = temp,
            batteryVoltageMv = voltage,
            batteryTech = tech,
            sensors = sensors,
            backCameras = back,
            frontCameras = front,
            hasFlash = flash,
            hasNfc = hasNfc,
            hasTelephony = hasTelephony,
            hasBluetooth = hasBt,
            hasFingerprint = hasFingerprint,
            hasGps = hasGps,
            wifiEnabled = wifiEnabled,
            wifiSsid = ssid,
            ipAddress = localIp(),
            carrierName = carrier,
            networkType = networkType,
            uptimeMinutes = SystemClock.elapsedRealtime() / 60000,
            deviceScore = score,
            totalRamLabel = String.format(Locale.US, "%.1f GB", mi.totalMem / 1e9),
        )
    }

    private fun computeScore(ramMb: Long, cores: Int, storageBytes: Long, w: Int, h: Int): Int {
        var s = 40
        s += when {
            ramMb >= 12000 -> 20
            ramMb >= 8000 -> 16
            ramMb >= 6000 -> 12
            ramMb >= 4000 -> 8
            else -> 3
        }
        s += when {
            cores >= 8 -> 18
            cores >= 6 -> 14
            cores >= 4 -> 8
            else -> 3
        }
        s += if (storageBytes / 1e9 >= 128) 10 else 5
        s += if (w >= 1080) 8 else 3
        return s.coerceIn(0, 99)
    }

    private fun readMaxCpuMhz(): Int {
        var max = 0
        runCatching {
            File("/sys/devices/system/cpu")
                .listFiles { f -> f.name.matches(Regex("cpu[0-9]+")) }
                ?.forEach { cpu ->
                    val f = File(cpu, "cpufreq/cpuinfo_max_freq")
                    if (f.exists()) {
                        val khz = f.readText().trim().toLongOrNull() ?: 0
                        if (khz > max) max = khz.toInt()
                    }
                }
        }
        return if (max > 0) max / 1000 else 0
    }

    private fun readCpuModel(): String {
        return runCatching {
            File("/proc/cpuinfo").readLines()
                .firstOrNull { it.lowercase().startsWith("hardware") }
                ?.substringAfter(":")?.trim()
                ?: File("/proc/cpuinfo").readLines()
                    .firstOrNull { it.lowercase().startsWith("model name") }
                    ?.substringAfter(":")?.trim()
                ?: ""
        }.getOrDefault("")
    }

    private fun localIp(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull()?.hostAddress
        }.getOrNull()
    }

    private fun niceModelName(manufacturer: String, model: String): String {
        val m = model.trim()
        if (m.isEmpty()) return "Android Device"
        val brand = manufacturer.lowercase(Locale.US)
        val alreadyBranded = m.lowercase(Locale.US).startsWith(brand) ||
            m.lowercase(Locale.US).startsWith("galaxy") ||
            m.lowercase(Locale.US).contains(brand)
        val pretty = m.split(" ", "_", "-").joinToString(" ") { part ->
            if (part.isEmpty()) part
            else if (part.any { it.isDigit() } || part.length <= 2) part
            else part.replaceFirstChar { it.uppercase() }
        }
        return if (alreadyBranded) pretty else pretty
    }

    fun batteryCapacitySuggestion(totalRamMb: Long): String =
        if (totalRamMb > 0) "" else ""
}
