package com.phonedoctor.plus.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonedoctor.plus.core.Amber
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.CardBox
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Purple
import com.phonedoctor.plus.core.Red
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.data.CheckupStore
import com.phonedoctor.plus.data.DeviceInfo
import com.phonedoctor.plus.data.DeviceInfoReader
import com.phonedoctor.plus.data.Session
import com.phonedoctor.plus.data.SessionState
import com.phonedoctor.plus.ui.ActionCard
import com.phonedoctor.plus.ui.AppBottomBar
import com.phonedoctor.plus.ui.MetricTile
import com.phonedoctor.plus.ui.ProgressBar
import com.phonedoctor.plus.ui.ScoreRing
import com.phonedoctor.plus.ui.Tab
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun HomeScreen(
    session: SessionState,
    onOpenCheckup: () -> Unit,
    onOpenPrice: () -> Unit,
    onOpenReport: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = remember { DeviceInfoReader.read(context) }

    val tested = CheckupStore.testedCount()
    val passed = CheckupStore.passedCount()
    val failed = CheckupStore.failedCount()
    val score = if (tested > 0) CheckupStore.score() else info.deviceScore

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            AppBottomBar(Tab.HOME) { tab ->
                when (tab) {
                    Tab.HOME -> Unit
                    Tab.CHECKUP -> onOpenCheckup()
                    Tab.PRICE -> onOpenPrice()
                    Tab.REPORT -> onOpenReport()
                }
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Blue, Green))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Phone Doctor", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(maskPhone(session.phone), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = {
                        scope.launch {
                            Session.signOut(context)
                            onSignedOut()
                        }
                    }) {
                        Icon(Icons.Rounded.Logout, contentDescription = "Sign out", tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1B2B58), Color(0xFF141C2E))))
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Your device",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                info.displayModel,
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${info.manufacturer} • Android ${info.androidRelease} (API ${info.sdkInt})",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Badge("${info.cpuCores} cores")
                                Badge(info.totalRamLabel + " RAM")
                                Badge("${info.storageTotalGb.toInt()} GB")
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ScoreRing(score)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (tested == 0) "Run a checkup" else "$passed/${tested} passed",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricTile(Icons.Rounded.BatteryChargingFull, Green, "${info.batteryLevel}%", info.batteryStatus, Modifier.weight(1f))
                    MetricTile(Icons.Rounded.Storage, Blue, String.format(Locale.US, "%.0f GB", info.storageFreeGb), "Free storage", Modifier.weight(1f))
                    MetricTile(Icons.Rounded.Memory, Purple, "${info.ramAvailableMb / 1024} GB", "Free memory", Modifier.weight(1f))
                }
            }

            item {
                CardBox {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Battery", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.weight(1f))
                        Text("${info.batteryLevel}%", style = MaterialTheme.typography.titleMedium, color = if (info.batteryLevel > 20) Green else Red)
                    }
                    Spacer(Modifier.height(10.dp))
                    ProgressBar(info.batteryLevel / 100f, if (info.batteryLevel > 20) Green else Red)
                    Spacer(Modifier.height(12.dp))
                    Row {
                        InfoCell("Status", info.batteryStatus, Modifier.weight(1f))
                        InfoCell("Health", info.batteryHealth, Modifier.weight(1f))
                        InfoCell("Temp", String.format(Locale.US, "%.1f°C", info.batteryTempC), Modifier.weight(1f))
                    }
                }
            }

            item {
                ActionCard(
                    title = "Run full checkup",
                    subtitle = if (tested == 0) "${info.sensors.size} sensors detected • ${info.backCameras + info.frontCameras} cameras"
                    else "$passed passed • $failed failed • ${CheckupStore.skippedCount()} skipped",
                    buttonText = if (tested == 0) "Start" else "Continue",
                    tint = Blue,
                    icon = Icons.Rounded.PhoneAndroid,
                ) { onOpenCheckup() }
            }

            item {
                ActionCard(
                    title = "Get resale price",
                    subtitle = "Instant offer for ${info.displayModel}",
                    buttonText = "Check",
                    tint = Green,
                    icon = Icons.Rounded.BatteryChargingFull,
                ) { onOpenPrice() }
            }

            item {
                CardBox {
                    Text("Device information", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    InfoRow("Model", info.model)
                    InfoRow("Board", info.board)
                    InfoRow("CPU", info.cpuModel.ifBlank { info.hardware })
                    InfoRow("Cores", "${info.cpuCores} @ ${info.cpuMaxMhz} MHz")
                    InfoRow("Architecture", info.abis)
                    InfoRow("Display", "${info.screenWidth}×${info.screenHeight} • ${info.densityDpi} dpi" + if (info.screenInches > 1) String.format(Locale.US, " • %.1f\"", info.screenInches) else "")
                    InfoRow("Cameras", "${info.backCameras} rear • ${info.frontCameras} front")
                    InfoRow("Sensors", "${info.sensors.size} available")
                    InfoRow("Network", "${info.networkType}${info.ipAddress?.let { " • $it" } ?: ""}")
                    InfoRow("Uptime", "${info.uptimeMinutes / 60}h ${info.uptimeMinutes % 60}m")
                }
            }

            item {
                CardBox {
                    Text("Hardware", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    FeatureRow("Flash", info.hasFlash)
                    FeatureRow("NFC", info.hasNfc)
                    FeatureRow("Fingerprint", info.hasFingerprint)
                    FeatureRow("Cellular", info.hasTelephony)
                    FeatureRow("Bluetooth", info.hasBluetooth)
                    FeatureRow("GPS", info.hasGps)
                }
            }

            item {
                Text(
                    "All tests run locally on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
    }
}

@Composable
private fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Composable
private fun FeatureRow(label: String, present: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.weight(1f))
        Text(
            if (present) "Available" else "Not detected",
            style = MaterialTheme.typography.bodySmall,
            color = if (present) Green else Amber,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun maskPhone(phone: String?): String {
    if (phone.isNullOrBlank()) return "Not signed in"
    val digits = phone.filter { it.isDigit() }
    if (digits.length < 4) return phone
    return "••••••" + digits.takeLast(4)
}
