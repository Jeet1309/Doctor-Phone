package com.phonedoctor.plus.ui.test

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.usb.UsbManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import android.os.Looper
import android.os.Handler
import android.database.ContentObserver
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.CardBox
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Red
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.Surface2
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.data.CheckItem
import com.phonedoctor.plus.data.DeviceInfoReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun TestContent(item: CheckItem, onAutoResult: (Int, String) -> Unit) {
    when (item.id) {
        0 -> MultiTouchTest(onAutoResult)
        1 -> DeadZoneTest(onAutoResult)
        2 -> DisplayTest(onAutoResult)
        3 -> AudioAutoTest("Earphones", true, onAutoResult)
        4 -> AudioAutoTest("Speaker", false, onAutoResult)
        5 -> CallTest(onAutoResult)
        6 -> HeadsetJackTest(onAutoResult)
        7 -> AccelerometerGameTest(onAutoResult)
        8 -> GyroShakeTest(onAutoResult)
        9 -> ProximityTest(onAutoResult)
        10 -> CompassTest(onAutoResult)
        11 -> StorageTest(onAutoResult)
        12 -> MemoryTest(onAutoResult)
        13 -> SpecTest(onAutoResult)
        14 -> CpuTest(onAutoResult)
        15 -> CameraLauncher(true, item.id, onAutoResult)
        16 -> CameraLauncher(false, item.id, onAutoResult)
        17 -> VibratorTest(onAutoResult)
        18 -> FlashTest(item.id, onAutoResult)
        19 -> GpsMapTest(onAutoResult)
        20 -> CellularTest(onAutoResult)
        22 -> WifiTest(onAutoResult)
        24 -> BluetoothTest(onAutoResult)
        27 -> HomeButtonTest(onAutoResult)
        29 -> VolumeButtonTest(onAutoResult)
        30 -> PowerButtonTest(onAutoResult)
        31 -> AudioAutoTest("Receiver", false, onAutoResult, receiver = true)
        36, 37 -> LoopbackMicTest(onAutoResult)
        38 -> UsbTest(onAutoResult)
        45 -> SensorValueTest(Sensor.TYPE_LIGHT, "Light", onAutoResult)
        48 -> RootTest(onAutoResult)
        49 -> NfcTest(onAutoResult)
        52 -> FingerprintTest(onAutoResult)
        72 -> KnoxTest(onAutoResult)
        else -> UnsupportedTest(item)
    }
}

@Composable
private fun TestBody(instruction: String, padded: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = if (padded) 20.dp else 0.dp, vertical = if (padded) 12.dp else 0.dp),
    ) {
        if (padded) {
            Text(instruction, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Spacer(Modifier.height(14.dp))
        }
        content()
    }
}

@Composable
private fun Status(text: String, color: Color = TextPrimary) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Medium)
}

@Composable
private fun UnsupportedTest(item: CheckItem) {
    TestBody("This test is not available on this Android version.") {
        Status("${item.title}: not supported", TextSecondary)
    }
}

/* ---------------- Touch ---------------- */

@Composable
private fun MultiTouchTest(onAutoResult: (Int, String) -> Unit) {
    // Phase 0: 2 random points. Phase 1: 4 random points.
    var phase by remember { mutableIntStateOf(0) }
    val cleared = remember { mutableStateMapOf<Int, Boolean>() }
    var maxPointers by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var secondsRemaining by remember { mutableIntStateOf(25) }

    val dots = remember(phase) {
        val random = Random(phase * 7919L + System.currentTimeMillis() / 3000)
        val count = if (phase == 0) 2 else 4
        val list = mutableListOf<Offset>()
        var guard = 0
        while (list.size < count && guard++ < 500) {
            val x = 0.12f + random.nextFloat() * 0.76f
            val y = 0.12f + random.nextFloat() * 0.76f
            if (list.none { abs(it.x - x) < 0.2f && abs(it.y - y) < 0.2f }) list += Offset(x, y)
        }
        list
    }

    LaunchedEffect(phase, cleared.size, maxPointers) {
        if (!done && cleared.size == dots.size) {
            if (phase == 0 && maxPointers >= 2) {
                delay(500)
                phase = 1
                cleared.clear()
                maxPointers = 0
            } else if (phase == 1 && maxPointers >= 4) {
                done = true
                onAutoResult(1, "4 simultaneous touch points detected")
            }
        }
    }

    LaunchedEffect(Unit) {
        while (secondsRemaining > 0 && !done) {
            delay(1000)
            secondsRemaining--
        }
        if (!done) {
            done = true
            onAutoResult(0, "Four simultaneous touches required; maximum detected was $maxPointers")
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F8))
            .pointerInput(phase, done) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (done) continue
                        val pressed = event.changes.count { it.pressed }
                        if (pressed > maxPointers) maxPointers = pressed
                        event.changes.filter { it.pressed }.forEach { change ->
                            val nx = change.position.x / size.width
                            val ny = change.position.y / size.height
                            dots.forEachIndexed { index, dot ->
                                if (abs(nx - dot.x) < 0.12f && abs(ny - dot.y) < 0.12f) cleared[index] = true
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            dots.forEachIndexed { index, dot ->
                val on = cleared[index] == true
                drawCircle(
                    color = if (on) Green.copy(alpha = 0.35f) else Color(0xFFB8D4E8),
                    radius = (if (on) 16f else 40f) * density,
                    center = Offset(dot.x * size.width, dot.y * size.height),
                )
                drawCircle(
                    color = if (on) Color.White else Color(0xFF8FB8D4),
                    radius = (if (on) 10f else 16f) * density,
                    center = Offset(dot.x * size.width, dot.y * size.height),
                )
            }
        }
        Text(
            if (phase == 0) "Touch 2 circles together" else "Touch all 4 circles together",
            color = Color(0xFF446D8C),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        )
        Text(
            "${secondsRemaining}s · ${dots.size - cleared.size} left",
            color = Color(0xFF4F829F),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp),
        )
    }
}

@Composable
private fun DeadZoneTest(onAutoResult: (Int, String) -> Unit) {
    val cols = 8
    val rows = 14
    val cleared = remember { mutableStateMapOf<Int, Boolean>() }
    var seconds by remember { mutableIntStateOf(10) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (seconds > 0 && !done) { delay(1000); seconds-- }
        if (!done) {
            done = true
            if (cleared.size == cols * rows) onAutoResult(1, "Whole touch panel responded")
            else onAutoResult(0, "Touch screen timed out with ${cols * rows - cleared.size} tiles uncleared")
        }
    }
    LaunchedEffect(cleared.size) {
        if (seconds == 0 && !done && cleared.size == cols * rows) { done = true; onAutoResult(1, "Whole touch panel responded") }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Surface1)
            .pointerInput(Unit) {
                var lastX = -1f
                var lastY = -1f
                fun mark(x: Float, y: Float) {
                    val c = (x / size.width * cols).toInt().coerceIn(0, cols - 1)
                    val r = (y / size.height * rows).toInt().coerceIn(0, rows - 1)
                    cleared[r * cols + c] = true
                }
                detectDragGestures(
                    onDragStart = { offset -> lastX = offset.x; lastY = offset.y; mark(offset.x, offset.y) },
                    onDrag = { change, _ ->
                        val x = change.position.x
                        val y = change.position.y
                        if (lastX >= 0f) {
                            val steps = (kotlin.math.hypot((x - lastX).toDouble(), (y - lastY).toDouble()) / 12.0).toInt().coerceIn(1, 200)
                            for (i in 1..steps) {
                                val t = i / steps.toFloat()
                                mark(lastX + (x - lastX) * t, lastY + (y - lastY) * t)
                            }
                        }
                        mark(x, y)
                        lastX = x; lastY = y
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cw = size.width / cols
            val ch = size.height / rows
            for (r in 0 until rows) for (c in 0 until cols) {
                val index = r * cols + c
                if (cleared[index] != true) {
                    drawRect(
                        color = Blue.copy(alpha = 0.38f),
                        topLeft = Offset(c * cw + 2f, r * ch + 2f),
                        size = androidx.compose.ui.geometry.Size(cw - 4f, ch - 4f),
                    )
                }
            }
        }
        Text(
            "Swipe over every tile",
            color = Color(0xFF446D8C),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        )
        Text(
            "${seconds}s",
            color = Color(0xFF4F829F),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        )
    }
}

@Composable
private fun DisplayTest(onAutoResult: (Int, String) -> Unit) {
    val colors = listOf(Color.White, Color.Red, Color.Green, Color.Blue, Color.Black)
    var index by remember { mutableIntStateOf(0) }
    var confirmed by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }

    LaunchedEffect(index, confirmed) {
        if (index > colors.lastIndex && !confirmed) {
            delay(15_000)
            if (!confirmed && !completed) {
                completed = true
                onAutoResult(0, "Display confirmation timed out")
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (index <= colors.lastIndex) colors[index] else Surface1)
            .pointerInput(index, completed) {
                if (index <= colors.lastIndex && !completed) {
                    detectTapGestures { index = (index + 1).coerceAtMost(colors.size) }
                }
            },
    ) {
        if (index <= colors.lastIndex) {
            Text(
                "Tap to change colour • ${index + 1}/${colors.size}",
                color = if (index == 0 || index == 4) Color.Gray else Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Could you see all colours clearly?", color = TextPrimary, style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        if (!completed) { completed = true; confirmed = true; onAutoResult(0, "User reported a display issue") }
                    }, colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("No") }
                    Button(onClick = {
                        if (!completed) { completed = true; confirmed = true; onAutoResult(1, "User confirmed all display colours") }
                    }, colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("Yes") }
                }
                Text("Choose within 15 seconds", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/* ---------------- Audio ---------------- */

private fun goertzel(samples: ShortArray, sampleRate: Int, freq: Double): Double {
    val k = (0.5 + samples.size * freq / sampleRate).toInt()
    val w = 2.0 * Math.PI * k / samples.size
    val cosine = Math.cos(w)
    val coeff = 2.0 * cosine
    var s0 = 0.0
    var s1 = 0.0
    var s2 = 0.0
    for (s in samples) {
        s0 = s.toDouble() + coeff * s1 - s2
        s2 = s1
        s1 = s0
    }
    return Math.sqrt(s1 * s1 + s2 * s2 - coeff * s1 * s2) / samples.size
}

private data class LoopResult(val ok: Boolean, val detail: String)

private suspend fun playAndListen(
    context: Context,
    freqHz: Int = 1000,
    receiver: Boolean = false,
    headset: Boolean = false,
): LoopResult = withContext(Dispatchers.IO) {
    val sampleRate = 44100
    val durationMs = 1400
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val oldMode = am.mode
    val oldSpeaker = am.isSpeakerphoneOn
    var record: AudioRecord? = null
    var track: AudioTrack? = null
    try {
        am.mode = if (receiver) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
        am.isSpeakerphoneOn = !receiver && !headset

        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return@withContext LoopResult(false, "Microphone permission missing")
        }
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            (minBuf.coerceAtLeast(4096)) * 2,
        )
        record = rec
        rec.startRecording()

        val total = sampleRate * durationMs / 1000
        val pcm = ShortArray(total)
        val amplitude = if (headset) 0.9 else 0.85
        for (i in 0 until total) {
            val env = when {
                i < 2000 -> i / 2000.0
                i > total - 2000 -> (total - i) / 2000.0
                else -> 1.0
            }
            pcm[i] = (sin(2.0 * Math.PI * freqHz * i / sampleRate) * Short.MAX_VALUE * amplitude * env).toInt().toShort()
        }
        val at = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (receiver) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        track = at
        at.write(pcm, 0, pcm.size)
        at.play()

        // Capture while playing.
        val capture = ShortArray(total)
        var off = 0
        val started = System.currentTimeMillis()
        while (off < capture.size && System.currentTimeMillis() - started < durationMs + 800) {
            val n = rec.read(capture, off, capture.size - off)
            if (n > 0) off += n
        }

        if (off < capture.size / 2) {
            return@withContext LoopResult(false, "Could not record audio ($off samples)")
        }
        val chunk = capture.copyOf(off)
        val energy = goertzel(chunk, sampleRate, freqHz.toDouble())
        val totalRms = Math.sqrt(chunk.sumOf { it.toDouble() * it } / chunk.size) / Short.MAX_VALUE
        val detected = energy > 0.004 || (energy > 0.0015 && energy / (totalRms + 1e-6) > 2.0)
        LoopResult(detected, "tone ${if (detected) "detected" else "not detected"} (energy=%.4f)".format(energy))
    } catch (e: Exception) {
        LoopResult(false, e.message ?: "Audio test failed")
    } finally {
        runCatching { track?.stop() }
        runCatching { track?.release() }
        runCatching { record?.stop() }
        runCatching { record?.release() }
        am.mode = oldMode
        am.isSpeakerphoneOn = oldSpeaker
    }
}

@Composable
private fun AudioAutoTest(
    title: String,
    headset: Boolean,
    onAutoResult: (Int, String) -> Unit,
    receiver: Boolean = false,
) {
    val context = LocalContext.current
    val freqs = listOf(300, 2000, 8000, 12000)
    var states by remember { mutableStateOf(List(freqs.size) { 0 }) }
    var running by remember { mutableStateOf(true) }
    var detail by remember { mutableStateOf("Preparing...") }
    val scope = rememberCoroutineScope()

    fun start() {
        running = true
        states = List(freqs.size) { 0 }
        scope.launch {
            var passes = 0
            freqs.forEachIndexed { i, f ->
                states = states.toMutableList().also { it[i] = 3 }
                detail = "Checking ${f}Hz..."
                val r = playAndListen(context, freqHz = f, receiver = receiver, headset = headset)
                states = states.toMutableList().also { it[i] = if (r.ok) 1 else 2 }
                if (r.ok) passes++
            }
            running = false
            val ok = passes >= 3
            detail = "$passes/${freqs.size} frequencies detected" +
                if (!ok) " - check volume / remove earphones" else ""
            onAutoResult(if (ok) 1 else 0, detail)
        }
    }

    LaunchedEffect(Unit) { start() }

    val instructions = when {
        receiver -> "1. Remove earphones.  2. Turn the volume up to maximum.  3. Noise may affect results."
        else -> "1. Remove earphones.  2. Turn the volume up to maximum.  3. Noise may affect results."
    }
    TestBody("$title. $instructions") {
        CardBox {
            freqs.forEachIndexed { i, f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${if (f >= 8000) "High" else if (f >= 2000) "Mid" else "Low"} ${f}Hz",
                        color = TextPrimary, modifier = Modifier.weight(1f))
                    Text(
                        when (states[i]) { 1 -> "\u2713"; 2 -> "\u2717"; 3 -> "..." ; else -> "\u25CB" },
                        color = when (states[i]) { 1 -> Green; 2 -> Red; else -> TextSecondary },
                        fontSize = 18.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth()) else {
                Status(detail, if (detail.contains("3/") || detail.contains("4/")) Green else Red)
                Spacer(Modifier.height(8.dp))
                Button(onClick = ::start, shape = RoundedCornerShape(12.dp)) { Text("Retry") }
            }
        }
    }
}

@Composable
private fun LoopbackMicTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var detail by remember { mutableStateOf("Preparing…") }
    var ok by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        detail = "Playing tone and listening…"
        val res = playAndListen(context, receiver = false, headset = false)
        ok = res.ok
        detail = "Microphone ${if (res.ok) "captured the speaker tone" else "did not capture audio"}"
        onAutoResult(if (res.ok) 1 else 0, detail)
    }

    TestBody("Speaker plays a tone while the microphone records it.") {
        CardBox {
            Status(detail, if (ok == true) Green else if (ok == false) Red else TextSecondary)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    scope.launch {
                        detail = "Retrying…"
                        val res = playAndListen(context)
                        ok = res.ok
                        detail = res.detail
                        onAutoResult(if (res.ok) 1 else 0, detail)
                    }
                },
                shape = RoundedCornerShape(12.dp),
            ) { Text("Retry") }
        }
    }
}

@Composable
private fun HeadsetJackTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var plugged by remember { mutableStateOf<Boolean?>(null) }
    var sawPlug by remember { mutableStateOf(false) }
    var sawUnplug by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_HEADSET_PLUG) {
                    val state = intent.getIntExtra("state", -1)
                    plugged = state == 1
                    if (state == 1) sawPlug = true
                    if (state == 0) sawUnplug = true
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_HEADSET_PLUG), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(sawPlug, sawUnplug) {
        if (sawPlug && sawUnplug) onAutoResult(1, "Plug and unplug detected")
    }

    TestBody("Insert earphones, then remove them.") {
        CardBox {
            Status("Current: " + when (plugged) { true -> "Plugged"; false -> "Unplugged"; null -> "No event yet" })
            Spacer(Modifier.height(8.dp))
            Status("Plug detected: $sawPlug", if (sawPlug) Green else TextSecondary)
            Status("Unplug detected: $sawUnplug", if (sawUnplug) Green else TextSecondary)
        }
    }
}

/* ---------------- Sensors ---------------- */

@Composable
private fun MotionSensorTest(type: Int, instruction: String, onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(type) }
    var delta by remember { mutableFloatStateOf(0f) }
    var values by remember { mutableStateOf(floatArrayOf()) }
    var missing by remember { mutableStateOf(false) }

    DisposableEffect(sensor) {
        if (sensor == null) missing = true else {
            val listener = object : SensorEventListener {
                var min = Float.MAX_VALUE
                var max = -Float.MAX_VALUE
                override fun onSensorChanged(event: SensorEvent) {
                    values = event.values.copyOf()
                    event.values.forEach { if (it < min) min = it; if (it > max) max = it }
                    delta = max - min
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            onDispose { sm.unregisterListener(listener) }
        }
        onDispose { }
    }

    LaunchedEffect(delta) {
        if (delta > 0.6f) onAutoResult(1, "Sensor responds (range %.2f)".format(delta))
    }

    TestBody(if (missing) "This sensor is not available." else instruction) {
        CardBox {
            if (missing) Status("Sensor not found", Red) else {
                Text("Live values", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Text(values.joinToString(", ") { String.format(Locale.US, "%.2f", it) }, color = TextPrimary)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (delta / 5f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                    color = Blue,
                    trackColor = Surface2,
                )
                Spacer(Modifier.height(14.dp))
                Canvas(Modifier.fillMaxWidth().height(200.dp)) {
                    val cx = size.width / 2
                    val cy = size.height / 2
                    val r = minOf(cx, cy) - 10f
                    drawCircle(Color(0xFFB8D4E8), radius = r, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
                    if (type == Sensor.TYPE_ACCELEROMETER && values.size >= 2) {
                        val bx = cx + (values[0] / 9.8f).coerceIn(-1f, 1f) * r * 0.7f
                        val by = cy - (values[1] / 9.8f).coerceIn(-1f, 1f) * r * 0.7f
                        drawCircle(Color(0xFF4F829F), radius = 26f, center = Offset(bx, by))
                    } else {
                        rotate((values.getOrNull(2) ?: 0f) * 8f, Offset(cx, cy)) {
                            drawRoundRect(
                                Color(0xFF8FB8D4),
                                topLeft = Offset(cx - 34f, cy - 70f),
                                size = androidx.compose.ui.geometry.Size(68f, 140f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccelerometerGameTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    var missing by remember { mutableStateOf(false) }
    val tilt = remember { floatArrayOf(0f, 0f) }
    var ball by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    val targets = remember {
        val random = Random(System.nanoTime())
        val points = mutableListOf<Offset>()
        fun distance(a: Offset, b: Offset): Float {
            val dx = a.x - b.x
            val dy = a.y - b.y
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
        while (points.size < 4) {
            var attempts = 0
            while (points.size < 4 && attempts++ < 200) {
                val candidate = Offset(
                    0.18f + random.nextFloat() * 0.64f,
                    0.18f + random.nextFloat() * 0.64f,
                )
                if (distance(candidate, Offset(0.5f, 0.5f)) > 0.22f &&
                    points.none { existing -> distance(existing, candidate) < 0.28f }
                ) points.add(candidate)
            }
        }
        points.toList()
    }
    val hit = remember { mutableStateListOf(false, false, false, false) }
    var done by remember { mutableStateOf(false) }
    var baselineX by remember { mutableFloatStateOf(Float.NaN) }
    var baselineY by remember { mutableFloatStateOf(Float.NaN) }
    var minX by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var maxX by remember { mutableFloatStateOf(-Float.MAX_VALUE) }
    var minY by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var maxY by remember { mutableFloatStateOf(-Float.MAX_VALUE) }

    DisposableEffect(sensor) {
        if (sensor == null) missing = true else {
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    if (baselineX.isNaN()) {
                        baselineX = e.values[0]
                        baselineY = e.values[1]
                    }
                    tilt[0] = e.values[0] - baselineX
                    tilt[1] = e.values[1] - baselineY
                    minX = minOf(minX, tilt[0]); maxX = maxOf(maxX, tilt[0])
                    minY = minOf(minY, tilt[1]); maxY = maxOf(maxY, tilt[1])
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
            onDispose { sm.unregisterListener(l) }
        }
        onDispose { }
    }

    LaunchedEffect(Unit) {
        if (missing) { onAutoResult(0, "No accelerometer"); return@LaunchedEffect }
        while (!done) {
            val ax = if (abs(tilt[0]) < 0.35f) 0f else tilt[0]
            val ay = if (abs(tilt[1]) < 0.35f) 0f else tilt[1]
            val dx = (-ax / 9.8f).coerceIn(-1f, 1f) * 0.022f
            val dy = (ay / 9.8f).coerceIn(-1f, 1f) * 0.022f
            ball = Offset((ball.x + dx).coerceIn(0.07f, 0.93f), (ball.y + dy).coerceIn(0.07f, 0.93f))
            targets.forEachIndexed { i, target ->
                if (!hit[i] && (ball - target).getDistance() < 0.2f) hit[i] = true
            }
            val sensorMoved = (maxX - minX) > 1.0f || (maxY - minY) > 1.0f
            if (hit.all { it } && sensorMoved) {
                done = true
                onAutoResult(1, "Ball reached all 4 random targets; accelerometer values changed")
            }
            delay(16)
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFFF2F4F6))) {
        if (missing) {
            Text("Accelerometer not found", color = Red, modifier = Modifier.align(Alignment.Center))
        } else {
            Canvas(Modifier.fillMaxSize()) {
                targets.forEachIndexed { i, target ->
                    drawCircle(
                        if (hit[i]) Green.copy(alpha = 0.55f) else Color(0xFFB8D4E8),
                            radius = 120f,
                        center = Offset(target.x * size.width, target.y * size.height),
                    )
                }
                drawCircle(Blue, radius = 120f, center = Offset(ball.x * size.width, ball.y * size.height))
            }
            Text(
                "Tilt the phone to roll the ball onto every dot",
                color = Color(0xFF446D8C),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
            )
            Text(
                "${hit.count { it }}/4",
                color = Color(0xFF4F829F),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            )
            Text(
                "Tilt X ${"%.1f".format(tilt[0])}  Y ${"%.1f".format(tilt[1])}",
                color = Color(0xFF5C7A8A),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
            )
        }
    }
}

@Composable
private fun GyroShakeTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) }
    var missing by remember { mutableStateOf(false) }
    var total by remember { mutableFloatStateOf(0f) }
    var displayAngle by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }

    DisposableEffect(sensor) {
        if (sensor == null) missing = true else {
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    val v = e.values
                    val mag = (abs(v[0]) + abs(v[1]) + abs(v[2])) * 57.3f * 0.02f
                    total += mag
                    displayAngle += v[2] * 57.3f * 0.02f
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
            onDispose { sm.unregisterListener(l) }
        }
        onDispose { }
    }

    LaunchedEffect(total) {
        if (!missing && !done && total > 720f) { done = true; onAutoResult(1, "Gyroscope detected rotation") }
    }

    TestBody("Shake and rotate the phone in your hand like the icon shows. Rotate it fully a couple of times.") {
        CardBox {
            if (missing) Status("Sensor not found", Red) else {
                Canvas(Modifier.fillMaxWidth().height(260.dp)) {
                    val c = center
                    val r = minOf(size.width, size.height) / 2 - 18f
                    drawCircle(Color(0xFFC9D6E0), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(5f))
                    rotate(displayAngle) {
                        drawRoundRect(
                            Color(0xFF8FB8D4),
                            topLeft = Offset(c.x - 36f, c.y - 78f),
                            size = androidx.compose.ui.geometry.Size(72f, 150f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f),
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { (total / 720f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                    color = Blue, trackColor = Surface2,
                )
                Status("Rotation: ${total.toInt()}° / 720°", TextSecondary)
            }
        }
    }
}

@Composable
private fun ProximityTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) }
    var near by remember { mutableStateOf(false) }
    var far by remember { mutableStateOf(false) }
    var value by remember { mutableFloatStateOf(-1f) }
    var missing by remember { mutableStateOf(false) }

    DisposableEffect(sensor) {
        if (sensor == null) missing = true else {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    value = event.values.firstOrNull() ?: -1f
                    if (value < sensor.maximumRange * 0.5f) near = true else far = true
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            onDispose { sm.unregisterListener(listener) }
        }
        onDispose { }
    }

    LaunchedEffect(near, far) {
        if (near && far) onAutoResult(1, "Near and far states detected")
    }

    TestBody(if (missing) "No proximity sensor." else "Cover the top of the phone, then move your hand away.") {
        CardBox {
            if (missing) Status("Sensor not found", Red) else {
                Status("Current: ${String.format(Locale.US, "%.1f", value)}")
                Status("Near: $near  •  Far: $far", if (near && far) Green else TextSecondary)
            }
        }
    }
}

@Composable
private fun CompassTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    var total by remember { mutableFloatStateOf(0f) }
    var heading by remember { mutableFloatStateOf(0f) }
    var missing by remember { mutableStateOf(false) }

    DisposableEffect(sensor) {
        if (sensor == null) missing = true else {
            val listener = object : SensorEventListener {
                private var last = Float.NaN
                override fun onSensorChanged(event: SensorEvent) {
                    val r = FloatArray(9)
                    SensorManager.getRotationMatrixFromVector(r, event.values)
                    val o = FloatArray(3)
                    SensorManager.getOrientation(r, o)
                    val deg = ((Math.toDegrees(o[0].toDouble()) + 360) % 360).toFloat()
                    heading = deg
                    if (!last.isNaN()) {
                        var d = abs(deg - last)
                        if (d > 180) d = 360 - d
                        total += d
                    }
                    last = deg
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            onDispose { sm.unregisterListener(listener) }
        }
        onDispose { }
    }

    LaunchedEffect(total) {
        if (total > 300f) onAutoResult(1, "Full rotation detected")
    }

    TestBody(if (missing) "No compass / rotation sensor." else "Rotate the phone through a full circle.") {
        CardBox {
            if (missing) Status("Sensor not found", Red) else {
                Canvas(Modifier.fillMaxWidth().height(240.dp)) {
                    val c = center
                    val r = minOf(size.width, size.height) / 2 - 14f
                    for (i in 0 until 36) {
                        drawArc(
                            Color(0xFFC9D6E0), i * 10f, 6f, false,
                            topLeft = Offset(c.x - r, c.y - r),
                            size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f),
                        )
                    }
                    rotate(heading) {
                        drawLine(Blue, c, Offset(c.x, c.y - r * 0.82f), strokeWidth = 6f)
                    }
                    drawCircle(Blue, 9f, c)
                }
                Status("Heading: ${heading.toInt()}°", TextSecondary)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (total / 360f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                    color = Blue,
                    trackColor = Surface2,
                )
            }
        }
    }
}

@Composable
private fun SensorValueTest(type: Int, label: String, onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(type) }
    var value by remember { mutableFloatStateOf(0f) }
    var min by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var max by remember { mutableFloatStateOf(-Float.MAX_VALUE) }
    var missing by remember { mutableStateOf(false) }
    var passed by remember { mutableStateOf(false) }

    DisposableEffect(sensor) {
        if (sensor == null) missing = true else {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val v = event.values.firstOrNull() ?: 0f
                    value = v
                    if (v < min) min = v
                    if (v > max) max = v
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            onDispose { sm.unregisterListener(listener) }
        }
        onDispose { }
    }

    LaunchedEffect(min, max) {
        if (!missing && !passed) {
            val range = max - min
            val enough = if (type == Sensor.TYPE_LIGHT) range > 15f else range > 0.05f || max > 0f
            if (enough) { passed = true; onAutoResult(1, "$label changed from %.1f to %.1f".format(min, max)) }
        }
    }

    TestBody("Cover the sensor, then uncover it / move toward light.") {
        CardBox {
            if (missing) Status("Sensor not found", Red) else {
                Status("$label: " + String.format(Locale.US, "%.2f", value))
                Status("Range: " + String.format(Locale.US, "%.2f", (max - min).coerceAtLeast(0f)), TextSecondary)
            }
        }
    }
}

/* ---------------- Hardware ---------------- */

@Composable
private fun StorageTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var phase by remember { mutableStateOf("Preparing") }
    var writeAvg by remember { mutableFloatStateOf(0f) }
    var readAvg by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val info = remember { DeviceInfoReader.read(context) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val size = 20 * 1024 * 1024
                val buffer = ByteArray(1024 * 1024)
                val file = File(context.filesDir, "pd_storage_test.bin")
                val writes = mutableListOf<Float>()
                val reads = mutableListOf<Float>()
                repeat(3) { run ->
                    phase = "Run ${run + 1}/3: writing"
                    var t = System.nanoTime()
                    file.outputStream().use { out ->
                        var written = 0
                        while (written < size) { out.write(buffer); written += buffer.size }
                        out.flush()
                    }
                    writes += size / 1024f / 1024f / ((System.nanoTime() - t) / 1e9f)
                    phase = "Run ${run + 1}/3: reading"
                    t = System.nanoTime()
                    var read = 0
                    file.inputStream().use { input ->
                        var n: Int
                        while (input.read(buffer).also { n = it } > 0) read += n
                    }
                    reads += read / 1024f / 1024f / ((System.nanoTime() - t) / 1e9f)
                    System.gc()
                    Thread.sleep(250)
                }
                file.delete()
                writeAvg = writes.average().toFloat()
                readAvg = reads.average().toFloat()
                phase = "Complete"
                done = true
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    LaunchedEffect(done) {
        if (done) {
            val pass = writeAvg >= 10f && readAvg >= 10f
            onAutoResult(if (pass) 1 else 0, "Write avg %.0f MB/s, read avg %.0f MB/s".format(writeAvg, readAvg))
        }
    }

    TestBody("Writes and reads a 20 MB file three times and averages the speed.") {
        CardBox {
            Status("Total: %.1f GB".format(info.storageTotalGb), TextSecondary)
            Status("Free: %.1f GB".format(info.storageFreeGb), TextSecondary)
            Spacer(Modifier.height(10.dp))
            Status(phase)
            Spacer(Modifier.height(10.dp))
            if (writeAvg > 0) Status("Write avg: %.0f MB/s".format(writeAvg))
            if (readAvg > 0) Status("Read avg: %.0f MB/s".format(readAvg))
            error?.let { Text(it, color = Red) }
        }
    }
}

@Composable
private fun MemoryTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var available by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(0L) }
    var speed by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            total = mi.totalMem
            available = mi.availMem
            val runs = mutableListOf<Float>()
            repeat(2) {
                val src = LongArray(1024 * 1024)
                val dst = LongArray(1024 * 1024)
                val start = System.nanoTime()
                System.arraycopy(src, 0, dst, 0, src.size)
                val seconds = (System.nanoTime() - start) / 1e9f
                runs += (src.size * 8L * 2L) / 1024f / 1024f / seconds
                System.gc()
            }
            speed = runs.average().toFloat()
            done = true
        }
    }

    LaunchedEffect(done) { if (done) onAutoResult(1, "Memory throughput %.0f MB/s".format(speed)) }

    TestBody("Measures memory copy throughput.") {
        CardBox {
            Status("Total RAM: %.1f GB".format(total / 1e9))
            Status("Available: %.1f GB".format(available / 1e9), TextSecondary)
            Spacer(Modifier.height(8.dp))
            if (speed > 0) Status("Throughput: %.0f MB/s".format(speed))
        }
    }
}

@Composable
private fun CpuTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val info = remember { DeviceInfoReader.read(context) }
    var score by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(true) }
    var detail by remember { mutableStateOf("Running benchmark…") }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            val asset = context.assets.open("cpu_bench.jpg")
            val bitmap = android.graphics.BitmapFactory.decodeStream(asset)
            asset.close()
            fun run(threads: Int): Int {
                val start = System.currentTimeMillis()
                val done = java.util.concurrent.atomic.AtomicInteger(0)
                val per = 48 / threads
                val list = (0 until threads).map {
                    Thread {
                        val out = java.io.ByteArrayOutputStream()
                        repeat(per) {
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 50, out)
                            out.reset()
                        }
                        out.close()
                        done.incrementAndGet()
                    }.apply { start() }
                }
                list.forEach { it.join() }
                val seconds = (System.currentTimeMillis() - start) / 1000.0
                return if (seconds > 0) (10000.0 / seconds).toInt() else 0
            }
            val one = run(1)
            System.gc()
            val three = run(3)
            score = maxOf(one, three)
            detail = "Score $score (pass ≥ 500)"
            running = false
        }
        onAutoResult(if (score >= 500) 1 else 0, detail)
    }

    TestBody("Compresses a test image 48 times across 1 and 3 threads.") {
        CardBox {
            Status("CPU: ${info.cpuModel.ifBlank { info.hardware }}")
            Status("Cores: ${info.cpuCores} • Max ${info.cpuMaxMhz} MHz", TextSecondary)
            Spacer(Modifier.height(12.dp))
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Status(detail, if (score >= 500) Green else Red)
        }
    }
}

@Composable
private fun SpecTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val info = remember { DeviceInfoReader.read(context) }
    LaunchedEffect(Unit) { onAutoResult(1, "Specifications read") }

    TestBody("Detected hardware specifications.") {
        CardBox {
            Status("Detected model: ${info.model}")
            Status("Storage: %.0f GB".format(info.storageTotalGb), TextSecondary)
            Status("RAM: ${info.totalRamLabel}", TextSecondary)
            Status("Android: ${info.androidRelease} (API ${info.sdkInt})", TextSecondary)
            Status("Board: ${info.board}", TextSecondary)
        }
    }
}

@Composable
private fun VibratorTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val vibrator = remember {
        if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }
    var detail by remember { mutableStateOf("Checking vibrator...") }
    var ok by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()

    fun run() {
        scope.launch {
            ok = null
            detail = "Checking vibrator..."
            if (!vibrator.hasVibrator()) {
                ok = false; detail = "No vibrator"; onAutoResult(0, detail); return@launch
            }
            val rmsJob = async(Dispatchers.IO) { recordRms(context, 2200) }
            delay(250)
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 600), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 400, 200, 400, 200, 600), -1)
            }
            val rms = rmsJob.await()
            val heard = rms > 0.015
            ok = heard
            detail = if (heard) "Vibration heard (%.3f)".format(rms)
            else "Not heard (%.3f) - place the phone on a flat hard surface".format(rms)
            onAutoResult(if (heard) 1 else 0, detail)
        }
    }

    LaunchedEffect(Unit) { run() }

    TestBody("Now we are going to test the vibration. Put the phone on a flat, hard surface (table) and keep it still so the vibration is audible.") {
        CardBox {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Checking vibrator", color = TextPrimary, modifier = Modifier.weight(1f))
                Text(if (ok == true) "\u2713" else if (ok == false) "\u2717" else "...",
                    color = if (ok == true) Green else if (ok == false) Red else TextSecondary, fontSize = 18.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(detail, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            if (ok == false) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = ::run, shape = RoundedCornerShape(12.dp)) { Text("Retry") }
            }
        }
    }
}

private suspend fun recordRms(context: Context, ms: Int): Double = withContext(Dispatchers.IO) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return@withContext 0.0
    val sr = 44100
    var rec: AudioRecord? = null
    try {
        val min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        rec = AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min.coerceAtLeast(4096) * 2)
        rec.startRecording()
        val buf = ShortArray(sr * ms / 1000)
        var off = 0
        while (off < buf.size) {
            val n = rec.read(buf, off, buf.size - off)
            if (n <= 0) break
            off += n
        }
        if (off == 0) return@withContext 0.0
        Math.sqrt(buf.take(off).sumOf { it.toDouble() * it } / off) / Short.MAX_VALUE
    } catch (t: Throwable) { 0.0 } finally {
        runCatching { rec?.stop() }; runCatching { rec?.release() }
    }
}

@Composable
private fun VolumeButtonTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    var up by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    var lastVol by remember { mutableIntStateOf(-1) }
    var stream by remember { mutableIntStateOf(-1) }

    DisposableEffect(view) {
        view.isFocusableInTouchMode = true
        view.requestFocus()
        val listener = View.OnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP -> { up = true; true }
                    KeyEvent.KEYCODE_VOLUME_DOWN -> { down = true; true }
                    else -> false
                }
            } else false
        }
        view.setOnKeyListener(listener)
        onDispose { view.setOnKeyListener(null) }
    }

    // Fallback: watch the actual volume stream, catches devices where the
    // activity never receives the hardware key event.
    DisposableEffect(Unit) {
        fun current(): Int = runCatching {
            (context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager)
                .getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        }.getOrDefault(-1)
        lastVol = current(); stream = lastVol
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val v = current()
                stream = v
                if (lastVol >= 0 && v != lastVol) {
                    if (v > lastVol) up = true else down = true
                }
                lastVol = v
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor("volume_music"), false, observer,
        )
        onDispose { runCatching { context.contentResolver.unregisterContentObserver(observer) } }
    }

    LaunchedEffect(up, down) { if (up && down) onAutoResult(1, "Both volume keys detected") }

    TestBody("Press Volume Up, then Volume Down. Both must be detected.") {
        CardBox {
            Status("Volume up: ${if (up) "detected" else "waiting"}", if (up) Green else TextSecondary)
            Status("Volume down: ${if (down) "detected" else "waiting"}", if (down) Green else TextSecondary)
            Spacer(Modifier.height(6.dp))
            Status("Volume level: $stream", TextSecondary)
        }
    }
}

@Composable
private fun HomeButtonTest(onAutoResult: (Int, String) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var triggered by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !triggered) {
                triggered = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(triggered) {
        if (triggered) onAutoResult(1, "Home press detected")
    }

    TestBody("Press the Home button (or swipe up to home) now.") {
        CardBox {
            Status("Waiting for Home…", if (triggered) Green else TextSecondary)
            Spacer(Modifier.height(8.dp))
            Text("The test passes as soon as the app goes to the background.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PowerButtonTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var off by remember { mutableStateOf(false) }
    var on by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> off = true
                    Intent.ACTION_SCREEN_ON -> on = true
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(off, on) {
        if (off && on) onAutoResult(1, "Power key off/on detected")
    }

    TestBody("Press the power button once to turn the screen off, then again to turn it on.") {
        CardBox {
            Status("Screen off detected: $off", if (off) Green else TextSecondary)
            Status("Screen on detected: $on", if (on) Green else TextSecondary)
        }
    }
}

@Composable
private fun GpsMapTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val lm = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    var lat by remember { mutableFloatStateOf(0f) }
    var lon by remember { mutableFloatStateOf(0f) }
    var acc by remember { mutableFloatStateOf(0f) }
    var has by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    DisposableEffect(granted) {
        if (!granted) error = "Location permission not granted" else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    lat = location.latitude.toFloat()
                    lon = location.longitude.toFloat()
                    acc = location.accuracy
                    has = true
                }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            runCatching {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, listener)
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 1f, listener)
            }.onFailure { error = it.message }
            onDispose { runCatching { lm.removeUpdates(listener) } }
        }
        onDispose { }
    }

    LaunchedEffect(has) { if (has) onAutoResult(2, "Location found — confirm on map") }

    TestBody("Find your location and confirm it looks correct.", padded = true) {
        CardBox {
            if (!has) {
                Status("Locating…", TextSecondary)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF12233A)),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val grid = 40.dp.toPx()
                        var x = 0f
                        while (x < size.width) {
                            drawLine(Color(0x22FFFFFF), Offset(x, 0f), Offset(x, size.height), 1f)
                            x += grid
                        }
                        var y = 0f
                        while (y < size.height) {
                            drawLine(Color(0x22FFFFFF), Offset(0f, y), Offset(size.width, y), 1f)
                            y += grid
                        }
                        drawLine(Color(0x44FFB020), Offset(0f, size.height * 0.62f), Offset(size.width, size.height * 0.25f), 22f)
                        drawCircle(Blue.copy(alpha = 0.18f), radius = 70.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
                        drawCircle(Blue, radius = 10.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
                        drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
                    }
                    Text(
                        "Lat %.5f\nLon %.5f\nAccuracy %.0f m".format(lat, lon, acc),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onAutoResult(1, "Location confirmed") },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color(0xFF04231A)),
                ) { Text("Location looks correct") }
            }
            error?.let { Text(it, color = Red) }
        }
    }
}

@Composable
private fun WifiTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var wifiOn by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf("Turn Wi-Fi ON to start the test.") }
    var checking by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val deadline = System.currentTimeMillis() + 15_000
        var reachable = false
        while (System.currentTimeMillis() < deadline) {
            val info = DeviceInfoReader.read(context)
            wifiOn = info.wifiEnabled
            connected = info.networkType == "Wi-Fi"
            detail = when {
                !wifiOn -> "Turn Wi-Fi ON (waiting 15s) - please switch it on now."
                !connected -> "Wi-Fi on, connecting to a network..."
                else -> "Checking internet..."
            }
            if (info.networkType == "Wi-Fi") {
                reachable = withContext(Dispatchers.IO) {
                    runCatching { InetAddress.getByName("1.1.1.1").isReachable(3000) }.getOrDefault(false)
                }
                if (reachable) break
            }
            delay(600)
        }
        checking = false
        if (reachable) onAutoResult(1, "Internet reachable over Wi-Fi")
        else onAutoResult(0, if (!wifiOn) "Wi-Fi was not turned on" else if (!connected) "No Wi-Fi connection" else "No internet over Wi-Fi")
    }

    TestBody("Connect to a Wi-Fi network with internet. You have 15 seconds to turn Wi-Fi on.") {
        CardBox {
            Status("Wi-Fi: ${if (wifiOn) "On" else "Off"}", if (wifiOn) Green else Red)
            Spacer(Modifier.height(8.dp))
            Status(if (checking) detail else "Test finished", TextSecondary)
            if (checking) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CallTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    val canReadPhone = ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED
    val simReady = canReadPhone && tm?.simState == TelephonyManager.SIM_STATE_READY
    val operator = if (canReadPhone) tm?.networkOperatorName.orEmpty() else ""
    val service = if (canReadPhone && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        runCatching {
            tm?.serviceState?.state == android.telephony.ServiceState.STATE_IN_SERVICE
        }.getOrDefault(false)
    } else false
    LaunchedEffect(Unit) {
        when {
            tm == null -> onAutoResult(2, "Telephony not available")
            !simReady -> onAutoResult(0, "No SIM card ready")
            else -> onAutoResult(if (service) 1 else 0, "SIM ready, network ${if (service) "in service" else "not in service"} ($operator)")
        }
    }
    TestBody("Checks that the SIM is ready and the phone is registered on a network.") {
        CardBox {
            Status("SIM: ${if (simReady) "Ready" else "Not ready"}", if (simReady) Green else Red)
            Status("Network: $operator", TextSecondary)
            Status("Service: ${if (service) "In service" else "No service"}", if (service) Green else Red)
        }
    }
}

@Composable
private fun CellularTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val tm = remember { context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager }
    val cm = remember { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    val info = remember { DeviceInfoReader.read(context) }
    var detail by remember { mutableStateOf("Checking mobile data…") }
    var result by remember { mutableStateOf<Int?>(null) }

    fun check() {
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        detail = when {
            wifi -> "Turn Wi-Fi OFF to test mobile data"
            !cellular -> "Mobile data is off"
            else -> {
                val ip = info.ipAddress
                val ok = !ip.isNullOrBlank()
                if (ok) {
                    result = 1
                    "Mobile data connected • IP $ip"
                } else {
                    result = 0
                    "No IP address on mobile data"
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        check()
        result?.let { onAutoResult(it, detail) }
    }

    TestBody("Turn off Wi-Fi so the phone uses mobile data.") {
        CardBox {
            Status("Operator: ${runCatching { tm?.networkOperatorName }.getOrNull() ?: "—"}")
            Status("SIM: ${runCatching { tm?.simOperatorName }.getOrNull() ?: "—"}", TextSecondary)
            Spacer(Modifier.height(8.dp))
            Status(detail, if (result == 1) Green else TextSecondary)
            Spacer(Modifier.height(10.dp))
            Button(onClick = ::check, shape = RoundedCornerShape(12.dp)) { Text("Recheck") }
        }
    }
}

@Composable
private fun BluetoothTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val adapter = remember { android.bluetooth.BluetoothAdapter.getDefaultAdapter() }
    val canScan = android.os.Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    val canConnect = android.os.Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    var enabled by remember { mutableStateOf(adapter?.isEnabled == true) }
    var found by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == android.bluetooth.BluetoothDevice.ACTION_FOUND) found++
            }
        }
        val filter = IntentFilter().apply {
            addAction(android.bluetooth.BluetoothDevice.ACTION_FOUND)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            if (canScan) runCatching { adapter?.cancelDiscovery() }
        }
    }

    LaunchedEffect(Unit) {
        delay(800)
        enabled = adapter?.isEnabled == true
        if (adapter != null && enabled && canScan) {
            scanning = true
            runCatching { adapter.startDiscovery() }
            delay(8000)
            scanning = false
            runCatching { adapter.cancelDiscovery() }
            val bonded = if (canConnect) runCatching { adapter.bondedDevices?.size ?: 0 }.getOrDefault(0) else 0
            val ok = found > 0 || bonded > 0
            if (!finished) {
                finished = true
                onAutoResult(if (ok) 1 else 0, "Bluetooth scan: found $found, paired $bonded")
            }
        } else if (!finished) {
            finished = true
            when {
                adapter == null -> onAutoResult(2, "Bluetooth not available")
                !enabled -> onAutoResult(0, "Bluetooth is off")
                else -> onAutoResult(2, "Bluetooth permission not granted")
            }
        }
    }

    TestBody("Turn Bluetooth ON. The test scans for nearby devices to confirm the radio works.") {
        CardBox {
            Status("Enabled: $enabled", if (enabled) Green else Red)
            Status(if (scanning) "Scanning for devices..." else "Scan finished", if (scanning) Blue else TextSecondary)
            Status("Discovered: $found", if (found > 0) Green else TextSecondary)
        }
    }
}

@Composable
private fun UsbTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var plugged by remember { mutableStateOf(false) }
    var unpluggedSeen by remember { mutableStateOf(false) }
    var pluggedSeen by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_POWER_CONNECTED -> { plugged = true; pluggedSeen = true }
                    Intent.ACTION_POWER_DISCONNECTED -> { plugged = false; unpluggedSeen = true }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> { plugged = true; pluggedSeen = true }
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> { plugged = false; unpluggedSeen = true }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, rec, filter, ContextCompat.RECEIVER_EXPORTED)
        val usb = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = sticky?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL
        plugged = charging || usb?.deviceList?.isNotEmpty() == true
        pluggedSeen = plugged
        onDispose { runCatching { context.unregisterReceiver(rec) } }
    }

    LaunchedEffect(pluggedSeen, unpluggedSeen) {
        if (pluggedSeen && unpluggedSeen) onAutoResult(1, "Plug and unplug detected on the connector")
    }

    TestBody("Plug in the USB cable (connector), then unplug it. Both actions are required.") {
        CardBox {
            Status("Current: ${if (plugged) "Connected" else "Disconnected"}", if (plugged) Green else TextSecondary)
            Spacer(Modifier.height(8.dp))
            Status("Plug detected: $pluggedSeen", if (pluggedSeen) Green else TextSecondary)
            Status("Unplug detected: $unpluggedSeen", if (unpluggedSeen) Green else TextSecondary)
        }
    }
}

@Composable
private fun RootTest(onAutoResult: (Int, String) -> Unit) {
    val rooted = remember {
        val paths = listOf(
            "/system/app/Superuser.apk", "/sbin/su", "/system/bin/su", "/system/xbin/su",
            "/data/local/xbin/su", "/data/local/bin/su", "/system/sd/xbin/su",
            "/system/bin/failsafe/su", "/data/local/su", "/su/bin/su",
        )
        paths.any { File(it).exists() } || Build.TAGS?.contains("test-keys") == true
    }

    LaunchedEffect(Unit) {
        if (rooted) onAutoResult(0, "Device appears rooted") else onAutoResult(1, "No root detected")
    }

    TestBody("Checks for root binaries and test-keys.") {
        CardBox {
            Status(if (rooted) "Root detected" else "Not rooted", if (rooted) Red else Green)
            Status("Build tags: ${Build.TAGS}", TextSecondary)
        }
    }
}

@Composable
private fun NfcTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val adapter = remember { NfcAdapter.getDefaultAdapter(context) }
    var enabled by remember { mutableStateOf(adapter?.isEnabled == true) }
    LaunchedEffect(enabled) { if (enabled) onAutoResult(1, "NFC is enabled") }

    TestBody("Enable NFC and tap a tag.") {
        CardBox {
            Status("NFC: ${if (adapter == null) "Not available" else if (enabled) "Enabled" else "Disabled"}", if (enabled) Green else TextSecondary)
            if (adapter != null) {
                Spacer(Modifier.height(10.dp))
                Button(onClick = { runCatching { enabled = adapter.isEnabled } }, shape = RoundedCornerShape(12.dp)) { Text("Refresh") }
            }
        }
    }
}

@Composable
private fun FingerprintTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("Tap below and place your finger on the sensor.") }
    var launched by remember { mutableStateOf(false) }

    fun prompt() {
        val activity = context as? FragmentActivity ?: return
        val biometric = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    message = "Fingerprint matched"
                    onAutoResult(1, "Fingerprint authentication succeeded")
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { message = errString.toString() }
                override fun onAuthenticationFailed() { message = "Finger detected"; onAutoResult(1, "Finger detected on sensor (any finger accepted)") }
            },
        )
        biometric.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Fingerprint test")
                .setSubtitle("Touch the sensor")
                .setNegativeButtonText("Cancel")
                .build(),
        )
    }

    TestBody("Verify the fingerprint sensor.") {
        CardBox {
            Status(message)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { launched = true; prompt() }, shape = RoundedCornerShape(12.dp)) {
                Text(if (launched) "Try again" else "Scan fingerprint")
            }
        }
    }
}

@Composable
private fun KnoxTest(onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    val knox = remember { runCatching { context.packageManager.hasSystemFeature("com.sec.feature.knox") }.getOrDefault(false) }
    LaunchedEffect(Unit) {
        if (!samsung) onAutoResult(2, "Knox is Samsung-only")
        else if (knox) onAutoResult(1, "Knox supported")
        else onAutoResult(1, "Samsung device (Knox status unknown)")
    }

    TestBody("Knox is only available on Samsung devices.") {
        CardBox {
            Status("Manufacturer: ${Build.MANUFACTURER}")
            Status("Knox: ${if (knox) "Available" else if (samsung) "Not reported" else "Not applicable"}")
        }
    }
}

@Composable
private fun CameraLauncher(front: Boolean, checkId: Int, onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    TestBody(if (front) "Front camera opens and captures automatically. Confirm the photo on the next screen." else "Rear camera opens and captures automatically. Confirm the photo on the next screen.") {
        CardBox {
            Button(
                onClick = {
                    activity?.startActivityForResult(
                        Intent(context, CameraTestActivity::class.java)
                            .putExtra(CameraTestActivity.EXTRA_FRONT, front)
                            .putExtra(CameraTestActivity.EXTRA_CHECK_ID, checkId)
                            .putExtra(CameraTestActivity.EXTRA_MODE, "photo"),
                        4321,
                    )
                },
                shape = RoundedCornerShape(12.dp),
            ) { Text("Open ${if (front) "front" else "rear"} camera") }
        }
    }
}

@Composable
private fun FlashTest(checkId: Int, onAutoResult: (Int, String) -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    TestBody("Captures one photo with flash and one without, then compares brightness. Keep the lens 20-30 cm from a surface.") {
        CardBox {
            Status("Flash on / off comparison")
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    activity?.startActivityForResult(
                        Intent(context, CameraTestActivity::class.java)
                            .putExtra(CameraTestActivity.EXTRA_CHECK_ID, checkId)
                            .putExtra(CameraTestActivity.EXTRA_MODE, "flash"),
                        4321,
                    )
                },
                shape = RoundedCornerShape(12.dp),
            ) { Text("Start flash test") }
        }
    }
}
