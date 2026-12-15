package com.phonedoctor.plus.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class CheckGroup(val label: String, val order: Int) {
    OUTER("Outer hardware", 0),
    SENSORS("Sensors", 1),
    INNER("Inner hardware", 2),
    WIRELESS("Wireless", 3),
}

data class CheckItem(
    val id: Int,
    val title: String,
    val group: CheckGroup,
    val needsPermission: String? = null,
    val implemented: Boolean = true,
)

data class TestResult(
    val result: Int = -1,
    val detail: String = "",
    val updatedAt: Long = 0,
)

object Checks {
    val items: List<CheckItem> = listOf(
        CheckItem(0, "Multitouch", CheckGroup.OUTER),
        CheckItem(1, "Touch screen", CheckGroup.OUTER),
        CheckItem(2, "Display check", CheckGroup.OUTER),
        CheckItem(3, "Earphones and mic", CheckGroup.OUTER),
        CheckItem(4, "Speaker and mic", CheckGroup.OUTER),
        CheckItem(5, "Call function", CheckGroup.WIRELESS, android.Manifest.permission.READ_PHONE_STATE),
        CheckItem(6, "Headphone jack", CheckGroup.OUTER),
        CheckItem(7, "Accelerometer", CheckGroup.SENSORS),
        CheckItem(8, "Gyroscope", CheckGroup.SENSORS),
        CheckItem(9, "Proximity sensor", CheckGroup.SENSORS),
        CheckItem(10, "Compass", CheckGroup.SENSORS),
        CheckItem(11, "Storage", CheckGroup.INNER),
        CheckItem(12, "Memory", CheckGroup.INNER),
        CheckItem(13, "Specification", CheckGroup.INNER),
        CheckItem(14, "CPU", CheckGroup.INNER),
        CheckItem(15, "Front camera", CheckGroup.OUTER, android.Manifest.permission.CAMERA),
        CheckItem(16, "Back camera", CheckGroup.OUTER, android.Manifest.permission.CAMERA),
        CheckItem(17, "Vibrator", CheckGroup.INNER),
        CheckItem(18, "Flash", CheckGroup.OUTER),
        CheckItem(19, "GPS", CheckGroup.WIRELESS, android.Manifest.permission.ACCESS_FINE_LOCATION),
        CheckItem(20, "Cellular network", CheckGroup.WIRELESS),
        CheckItem(22, "Wi-Fi connection", CheckGroup.WIRELESS),
        CheckItem(24, "Bluetooth", CheckGroup.WIRELESS),
        CheckItem(27, "Home button", CheckGroup.OUTER),
        CheckItem(29, "Volume control", CheckGroup.OUTER),
        CheckItem(30, "Sleep / wake button", CheckGroup.OUTER),
        CheckItem(31, "Receiver", CheckGroup.OUTER),
        CheckItem(36, "Front microphone", CheckGroup.OUTER, android.Manifest.permission.RECORD_AUDIO),
        CheckItem(37, "Rear microphone", CheckGroup.OUTER, android.Manifest.permission.RECORD_AUDIO),
        CheckItem(38, "Connector", CheckGroup.INNER),
        CheckItem(45, "Light sensor", CheckGroup.SENSORS),
        CheckItem(48, "Root status", CheckGroup.INNER),
        CheckItem(49, "NFC", CheckGroup.WIRELESS),
        CheckItem(52, "Fingerprint", CheckGroup.OUTER),
        CheckItem(71, "S Pen", CheckGroup.OUTER, implemented = false),
        CheckItem(72, "Knox", CheckGroup.INNER),
    )

    fun byId(id: Int): CheckItem? = items.firstOrNull { it.id == id }
}

object CheckupStore {
    private const val PREFS = "pd_checkups"
    private const val KEY = "results"
    private val gson = Gson()

    val results = mutableStateMapOf<Int, TestResult>()
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return
        runCatching {
            val type = object : TypeToken<Map<String, TestResult>>() {}.type
            val map: Map<String, TestResult> = gson.fromJson(raw, type) ?: emptyMap()
            map.forEach { (k, v) -> k.toIntOrNull()?.let { results[it] = v } }
        }
    }

    fun set(context: Context, id: Int, result: Int, detail: String = "") {
        results[id] = TestResult(result, detail, System.currentTimeMillis())
        persist(context)
    }

    fun clear(context: Context, id: Int) {
        results.remove(id)
        persist(context)
    }

    fun reset(context: Context) {
        results.clear()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    private fun persist(context: Context) {
        val map = results.mapKeys { it.key.toString() }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, gson.toJson(map)).apply()
    }

    fun result(id: Int): Int = results[id]?.result ?: -1

    fun testedCount(): Int = results.count { it.value.result == 1 || it.value.result == 0 }

    fun passedCount(): Int = results.count { it.value.result == 1 }

    fun failedCount(): Int = results.count { it.value.result == 0 }

    fun skippedCount(): Int = results.count { it.value.result == 2 }

    fun score(): Int {
        val tested = testedCount()
        if (tested == 0) return 0
        return (passedCount() * 100) / tested
    }

    fun allDone(): Boolean = Checks.items.count { it.implemented } == testedCount() + skippedCount()
}
