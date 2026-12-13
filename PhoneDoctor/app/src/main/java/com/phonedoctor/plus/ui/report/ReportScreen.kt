package com.phonedoctor.plus.ui.report

import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.CardBox
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.core.resultColor
import com.phonedoctor.plus.core.resultLabel
import com.phonedoctor.plus.data.CheckGroup
import com.phonedoctor.plus.data.CheckupStore
import com.phonedoctor.plus.data.Checks
import com.phonedoctor.plus.data.DeviceInfoReader
import com.phonedoctor.plus.data.PhysicalAssessmentStore
import com.phonedoctor.plus.ui.AppBottomBar
import com.phonedoctor.plus.ui.ScoreRing
import com.phonedoctor.plus.ui.Tab
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportScreen(
    phone: String?,
    onHome: () -> Unit,
    onCheckup: () -> Unit,
    onPrice: () -> Unit,
) {
    val context = LocalContext.current
    val info = DeviceInfoReader.read(context)
    val score = CheckupStore.score()
    val tested = CheckupStore.testedCount()
    val passed = CheckupStore.passedCount()
    val failed = CheckupStore.failedCount()
    val skipped = CheckupStore.skippedCount()
    val physical = PhysicalAssessmentStore.read(context)
    val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date())

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            AppBottomBar(Tab.REPORT) { tab ->
                when (tab) {
                    Tab.HOME -> onHome()
                    Tab.CHECKUP -> onCheckup()
                    Tab.PRICE -> onPrice()
                    Tab.REPORT -> Unit
                }
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Certification", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "Verification report for this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Surface1)
                        .padding(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Device", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(info.displayModel, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${info.manufacturer} • Android ${info.androidRelease}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("Report date", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(date, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                phone?.let { "Account ••••${it.takeLast(4)}" } ?: "Guest",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ScoreRing(score, 100)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "$passed of $tested passed",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CountTile("Passed", passed, Green, Modifier.weight(1f))
                    CountTile("Failed", failed, com.phonedoctor.plus.core.Red, Modifier.weight(1f))
                    CountTile("Skipped", skipped, com.phonedoctor.plus.core.Amber, Modifier.weight(1f))
                }
            }

            item {
                CardBox {
                    Text("Physical condition", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    if (physical == null) {
                        Text("Not completed", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    } else {
                        Text(
                            "IMEI •••••••••••${physical.imeiLastFour} · checksum ${if (physical.imeiChecksumValid) "valid" else "invalid"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (physical.imeiChecksumValid) Green else com.phonedoctor.plus.core.Red,
                        )
                        if (physical.lookupModel.isNotBlank() || physical.lookupBrand.isNotBlank()) {
                            Text(
                                "TAC lookup: " + listOf(physical.lookupBrand, physical.lookupModel).filter { it.isNotBlank() }.joinToString(" ") +
                                    (if (physical.lookupSource.isNotBlank()) " (${physical.lookupSource})" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                            )
                        } else {
                            Text("TAC lookup: not performed", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Spacer(Modifier.height(8.dp))
                        PhysicalAssessmentStore.questions.forEachIndexed { index, question ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(question, color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text(
                                    if (physical.answers.getOrNull(index) == true) "Yes" else "No",
                                    color = if (physical.answers.getOrNull(index) == true) Green else com.phonedoctor.plus.core.Red,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Text(
                            "Condition answers are self-reported; IMEI checksum does not verify blacklist or ownership status.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }

            CheckGroup.entries.sortedBy { it.order }.forEach { group ->
                val items = Checks.items.filter { it.group == group }
                if (items.isNotEmpty()) {
                    item {
                        CardBox {
                            Text(group.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            items.forEach { item ->
                                val result = CheckupStore.result(item.id)
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        if (!item.implemented) "N/A" else resultLabel(result),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (!item.implemented) TextSecondary else resultColor(result),
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val text = buildString {
                            appendLine("Phone Doctor — Device report")
                            appendLine("Device: ${info.displayModel} (${info.model})")
                            appendLine("Android: ${info.androidRelease}")
                            appendLine("Date: $date")
                            appendLine("Score: $score/100")
                            appendLine("Passed: $passed, Failed: $failed, Skipped: $skipped")
                            appendLine()
                            Checks.items.filter { CheckupStore.result(it.id) != -1 }.forEach {
                                appendLine("${it.title}: ${resultLabel(CheckupStore.result(it.id))}")
                            }
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(send, "Share report"))
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share report", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CountTile(label: String, value: Int, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Surface1)
            .padding(14.dp),
    ) {
        Text("$value", style = MaterialTheme.typography.headlineSmall, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}
