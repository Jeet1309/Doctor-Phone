package com.phonedoctor.plus.ui.test

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
        if (requestCode == 4321) finish()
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

        val fullscreen = title.lowercase().let { t ->
            t.contains("touch") || t.contains("display") || t.contains("multitouch") ||
                t.contains("dead zone") || t.contains("dead pixel") || t.contains("camera") ||
                t.contains("flash") || t.contains("gps") || t.contains("location")
        }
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
    LaunchedEffect(bigResult) {
        if (bigResult != null) {
            kotlinx.coroutines.delay(1400)
            val r = bigResult ?: 2
            CheckupStore.set(context, item.id, r, bigDetail)
            onClose()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            autoResult = 2
            autoDetail = "Permission denied"
        }
    }

    LaunchedEffect(auto) {
        if (auto) {
            val t = title.lowercase()
            val wait = when {
                t.contains("volume") || t.contains("nfc") -> 12_000L
                t.contains("wi-fi") || t.contains("wifi") -> 20_000L
                t.contains("touch") || t.contains("display") -> 22_000L
                t.contains("camera") || t.contains("flash") -> 35_000L
                t.contains("gps") || t.contains("location") -> 45_000L
                t.contains("storage") || t.contains("cpu") || t.contains("memory") -> 90_000L
                t.contains("speaker") || t.contains("receiver") || t.contains("microphone") -> 35_000L
                else -> 30_000L
            }
            kotlinx.coroutines.delay(wait)
            if (autoResult == null) onResult(2, "Skipped - no response")
        }
    }

    LaunchedEffect(Unit) {
        if (auto) {
            val t = title.lowercase()
            val target = when {
                t.contains("gps") || t.contains("location") -> MapTestActivity::class.java
                t.contains("camera") || t.contains("flash") -> CameraTestActivity::class.java
                else -> null
            }
            if (target != null) {
                context.startActivity(
                    Intent(context, target)
                        .putExtra("check_id", item.id)
                        .putExtra("front", t.contains("front"))
                        .putExtra("mode", if (t.contains("flash")) "flash" else "photo")
                )
                onResult(2, "Started - awaiting result")
            }
        }
    }

    LaunchedEffect(autoResult) {
        val r = autoResult
        if (r == null) return@LaunchedEffect
        if (auto) {
            if (title.lowercase().contains("volume")) return@LaunchedEffect
            kotlinx.coroutines.delay(900)
            onResult(r, autoDetail)
        } else {
            bigDetail = autoDetail
            bigResult = r
        }
    }

    LaunchedEffect(Unit) {
        val perm = item.needsPermission
        if (perm != null && ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(perm)
        }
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
                        ResultButton("Fail", Red, Modifier.weight(1f)) { onResult(0, autoDetail) }
                        ResultButton("Skip", Surface1, Modifier.weight(1f), contentColor = TextSecondary) { onResult(2, autoDetail) }
                        ResultButton("Pass", Green, Modifier.weight(1f), contentColor = Color.White) { onResult(1, autoDetail) }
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
            TestContent(
                item = item,
                onAutoResult = { result, detail ->
                    autoResult = result
                    autoDetail = detail
                },
            )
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
        t.contains("flash") || t.contains("gps") || t.contains("location")
}
