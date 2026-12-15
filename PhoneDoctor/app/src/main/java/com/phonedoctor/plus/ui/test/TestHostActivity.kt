package com.phonedoctor.plus.ui.test

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.phonedoctor.plus.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.core.content.ContextCompat
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.PdTheme
import com.phonedoctor.plus.core.Red
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.data.CheckItem
import com.phonedoctor.plus.data.CheckupStore
import com.phonedoctor.plus.data.Checks
import com.phonedoctor.plus.ui.checkIcon

class TestHostActivity : FragmentActivity() {
    var onHomeDetected: (() -> Unit)? = null
    var onVolumeDetected: ((Boolean, Boolean) -> Unit)? = null

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_VOLUME_UP -> if (onVolumeDetected != null) { onVolumeDetected?.invoke(true, false); return true }
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> if (onVolumeDetected != null) { onVolumeDetected?.invoke(false, true); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_VOLUME_UP -> if (onVolumeDetected != null) { onVolumeDetected?.invoke(true, false); return true }
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> if (onVolumeDetected != null) { onVolumeDetected?.invoke(false, true); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        onHomeDetected?.invoke()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 4321) {
            val id = intent.getIntExtra(EXTRA_ID, -1)
            val auto = intent.getBooleanExtra(EXTRA_AUTO, false)
            if (id >= 0 && CheckupStore.result(id) == -1 && auto) {
                CheckupStore.set(this, id, 2, "User backed out - not tested")
            }
            setResult(RESULT_OK)
            finish()
        }
    }


    companion object {
        const val EXTRA_ID = "test_id"
        const val EXTRA_TITLE = "test_title"
        const val EXTRA_AUTO = "test_auto"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(EXTRA_ID, -1)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: Checks.byId(id)?.title ?: "Test"
        val item = Checks.byId(id)
        val auto = intent.getBooleanExtra(EXTRA_AUTO, false)

        val fullscreen = fullscreenFor(title)
        if (fullscreen) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, true)
        }

        setContent {
            PdTheme {
                if (item == null) {
                    finish()
                } else {
                    TestScreen(
                        item = item,
                        title = title,
                        auto = auto,
                        onClose = { finish() },
                        onResult = { result, detail ->
                            CheckupStore.set(this, id, result, detail)
                            setResult(RESULT_OK)
                            finish()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TestScreen(
    item: CheckItem,
    title: String,
    auto: Boolean,
    onClose: () -> Unit,
    onResult: (Int, String) -> Unit,
) {
    val context = LocalContext.current
    var autoDetail by remember { mutableStateOf("") }
    var autoResult by remember { mutableStateOf<Int?>(null) }
    var bigResult by remember { mutableStateOf<Int?>(null) }
    var bigDetail by remember { mutableStateOf("") }
    val host = context as? TestHostActivity
    val requiredPermission = item.needsPermission
    val isLocationTest = item.id == 19
    val isBluetoothTest = item.id == 24
    val isModernBluetooth = isBluetoothTest && android.os.Build.VERSION.SDK_INT >= 31
    val requiredPermissions = when {
        isLocationTest -> listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        isModernBluetooth -> listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        requiredPermission != null -> listOf(requiredPermission)
        else -> emptyList()
    }
    val hasRequiredPermission = when {
        isLocationTest -> requiredPermissions.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        requiredPermissions.isNotEmpty() -> requiredPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        else -> true
    }
    var permissionResolved by remember(item.id, requiredPermissions.joinToString()) {
        mutableStateOf(hasRequiredPermission)
    }
    var externalLaunched by remember(item.id) { mutableStateOf(false) }
    var volUp by remember { mutableStateOf(false) }
    var volDown by remember { mutableStateOf(false) }
    DisposableEffect(title) {
        if (title.lowercase().contains("home")) {
            host?.onHomeDetected = { autoResult = 1; autoDetail = "Home button detected" }
        }
        if (title.lowercase().contains("volume")) {
            host?.onVolumeDetected = { up, down ->
                if (up) volUp = true
                if (down) volDown = true
                if (volUp && volDown) { autoResult = 1; autoDetail = "Both volume keys detected" }
            }
        }
        onDispose { host?.onHomeDetected = null; host?.onVolumeDetected = null }
    }

    BackHandler {
        if (autoResult == null && bigResult == null) {
            if (auto) onResult(2, "User backed out - not tested") else onClose()
        }
    }
    LaunchedEffect(bigResult) {
        val r = bigResult ?: return@LaunchedEffect
        kotlinx.coroutines.delay(if (auto) 2000 else 2600)
        if (auto) {
            onResult(r, bigDetail)
        } else {
            CheckupStore.set(context, item.id, r, bigDetail)
            onClose()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = when {
            isLocationTest -> grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            isModernBluetooth -> grants[Manifest.permission.BLUETOOTH_SCAN] == true &&
                grants[Manifest.permission.BLUETOOTH_CONNECT] == true
            requiredPermission == null -> true
            else -> grants[requiredPermission] == true
        }
        permissionResolved = true
        if (!granted) {
            autoResult = 2
            autoDetail = "Permission denied"
        }
    }

    val testTimeoutSeconds = remember(title) {
        val t = title.lowercase()
        when {
            t.contains("volume") || t.contains("nfc") -> 12
            t.contains("wi-fi") || t.contains("wifi") -> 25
            t.contains("touch screen") -> 11
            t.contains("display") -> 25
            t.contains("multitouch") -> 27
            t.contains("camera") || t.contains("flash") -> 40
            t.contains("gps") || t.contains("location") -> 60
            t.contains("storage") || t.contains("cpu") || t.contains("memory") -> 120
            t.contains("speaker") || t.contains("receiver") || t.contains("microphone") -> 35
            t.contains("accelerometer") || t.contains("gyroscope") || t.contains("proximity") -> 40
            else -> 30
        }
    }
    var secondsRemaining by remember(title) { mutableStateOf(testTimeoutSeconds) }
    val timerLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var timerResumed by remember(title) { mutableStateOf(true) }
    DisposableEffect(timerLifecycleOwner, title) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> timerResumed = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> timerResumed = false
                else -> Unit
            }
        }
        timerLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { timerLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(title) {
        while (secondsRemaining > 0 && autoResult == null && bigResult == null) {
            kotlinx.coroutines.delay(1000)
            if (timerResumed && !externalLaunched) secondsRemaining--
        }
        if (autoResult == null && bigResult == null) {
            val isLocation = title.lowercase().let { it.contains("gps") || it.contains("location") }
            autoDetail = if (isLocation) "Location was not confirmed before timeout" else "Timed out before the required test action was completed"
            if (auto) autoResult = if (isLocation) 2 else 0 else bigResult = if (isLocation) 2 else 0
        }
    }

    LaunchedEffect(requiredPermissions.joinToString(), permissionResolved, item.id) {
        if (requiredPermissions.isNotEmpty() && !permissionResolved) {
            permissionLauncher.launch(requiredPermissions.toTypedArray())
        }
    }

    LaunchedEffect(permissionResolved, item.id) {
        if (!permissionResolved || externalLaunched) return@LaunchedEffect
        val t = title.lowercase()
        val target = when {
            t.contains("gps") || t.contains("location") -> MapTestActivity::class.java
            t.contains("camera") || t.contains("flash") -> CameraTestActivity::class.java
            else -> null
        }
        if (target != null) {
            externalLaunched = true
            CheckupStore.clear(context, item.id)
            host?.startActivityForResult(
                Intent(context, target)
                    .putExtra(TestHostActivity.EXTRA_ID, item.id)
                    .putExtra("check_id", item.id)
                    .putExtra("front", t.contains("front"))
                    .putExtra("mode", if (t.contains("flash")) "flash" else "photo"),
                4321,
            )
        }
    }

    LaunchedEffect(autoResult) {
        val r = autoResult ?: return@LaunchedEffect
        bigDetail = autoDetail
        bigResult = r
    }

    Scaffold(
        containerColor = Bg,
        contentWindowInsets = if (fullscreenFor(title)) androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) else androidx.compose.foundation.layout.WindowInsets.safeDrawing,
        topBar = {
            if (false)
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Surface1),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(checkIcon(item.id), contentDescription = null, tint = Blue, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
            )
        },
        bottomBar = {
            if (!auto && !fullscreenFor(title)) Column(Modifier.background(Bg).padding(horizontal = 16.dp, vertical = 10.dp)) {
                autoResult?.let {
                    Text(
                        autoDetail.ifBlank { "Test complete" },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                if (auto) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Auto test",
                            style = MaterialTheme.typography.bodySmall,
                            color = Blue,
                            modifier = Modifier.weight(1f).padding(top = 12.dp),
                        )
                        ResultButton("Skip", Surface1, Modifier.weight(1f), contentColor = TextSecondary) {
                            onResult(2, autoDetail)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ResultButton("Fail", Red, Modifier.weight(1f)) { bigDetail = autoDetail; bigResult = 0 }
                        ResultButton("Skip", Surface1, Modifier.weight(1f), contentColor = TextSecondary) {
                            CheckupStore.set(context, item.id, 2, "User selected skip")
                            onClose()
                        }
                        ResultButton("Pass", Green, Modifier.weight(1f), contentColor = Color.White) { bigDetail = autoDetail; bigResult = 1 }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            testArt(title)?.let { art ->
                Image(
                    painter = painterResource(art),
                    contentDescription = "How to test",
                    modifier = Modifier.align(Alignment.Center).size(260.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            val externalTest = title.lowercase().let {
                it.contains("gps") || it.contains("location") || it.contains("camera") || it.contains("flash")
            }
            if (externalTest) {
                Text("Opening ${title.lowercase()} test…", color = TextSecondary, modifier = Modifier.align(Alignment.Center))
            } else {
                TestContent(
                    item = item,
                    onAutoResult = { result, detail ->
                        autoResult = result
                        autoDetail = detail
                    },
                )
            }
            if (autoResult == null && bigResult == null &&
                !title.lowercase().contains("touch screen") &&
                !title.lowercase().contains("display") &&
                !title.lowercase().contains("multitouch") &&
                !title.lowercase().contains("gps") &&
                !title.lowercase().contains("location") &&
                !title.lowercase().contains("camera") &&
                !title.lowercase().contains("flash")
            ) {
                Text(
                    "${secondsRemaining}s",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Surface1.copy(alpha = 0.88f))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
            bigResult?.let { r ->
                val ok = r == 1
                Box(
                    Modifier.fillMaxSize().background(if (ok) Color(0xFF2E9E6B) else Color(0xFFE5484D)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
                            contentDescription = null, tint = Color.White, modifier = Modifier.size(120.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(if (ok) "PASS" else "FAIL", color = Color.White, fontSize = 48.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text(bigDetail, color = Color.White.copy(alpha = 0.9f), fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultButton(
    text: String,
    color: Color,
    modifier: Modifier,
    contentColor: Color = Color.White,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(46.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = contentColor),
    ) {
        when (text) {
            "Pass" -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
            "Fail" -> Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(17.dp))
            "Skip" -> Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

private fun testArt(title: String): Int? {
    val t = title.lowercase()
    return when {
        t.contains("gps") || t.contains("location") -> R.drawable.checkup_banner_bg_for_gps
        t.contains("vibrat") -> R.drawable.ear_1
        t.contains("nfc") -> R.drawable.nfc_tap
        t.contains("fingerprint") -> R.drawable.fingerprint_touch_senson
        t.contains("volume") -> R.drawable.vol_up
        t.contains("usb") -> R.drawable.usb_plug
        t.contains("camera") || t.contains("flash") -> R.drawable.camera_btn
        t.contains("jack") || t.contains("headphone") -> R.drawable.usb_pull
        t.contains("multitouch") || t.contains("touch") -> R.drawable.checkup_touch_circle_ring
        else -> null
    }
}

private fun fullscreenFor(title: String): Boolean {
    val t = title.lowercase()
    return t.contains("touch") || t.contains("display") || t.contains("multitouch") ||
        t.contains("dead zone") || t.contains("dead pixel") || t.contains("camera") ||
        t.contains("flash") || t.contains("gps") || t.contains("location") ||
        t.contains("accelerometer") || t.contains("gyroscope")
}
