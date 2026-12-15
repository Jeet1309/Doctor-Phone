package com.phonedoctor.plus.ui.checkup

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonedoctor.plus.core.Amber
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.CardBox
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Red
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.Surface2
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.core.resultColor
import com.phonedoctor.plus.core.resultLabel
import com.phonedoctor.plus.data.CheckGroup
import com.phonedoctor.plus.data.CheckItem
import com.phonedoctor.plus.data.CheckupStore
import com.phonedoctor.plus.data.Checks
import com.phonedoctor.plus.ui.checkup.PhysicalAssessmentScreen
import com.phonedoctor.plus.ui.AppBottomBar
import com.phonedoctor.plus.ui.ScoreRing
import com.phonedoctor.plus.ui.Tab
import com.phonedoctor.plus.ui.checkIcon
import com.phonedoctor.plus.ui.test.TestHostActivity

@Composable
fun CheckupScreen(
    onHome: () -> Unit,
    onPrice: () -> Unit,
    onReport: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val grouped = remember { Checks.items.groupBy { it.group } }

    var seq by remember { mutableStateOf<List<Int>>(emptyList()) }
    var awaiting by remember { mutableStateOf(false) }
    var currentId by remember { mutableStateOf(-1) }
    var showPhysical by remember { mutableStateOf(false) }
    var runAllResumed by remember { mutableStateOf(true) }

    fun intentFor(id: Int, auto: Boolean) = Intent(context, TestHostActivity::class.java)
        .putExtra(TestHostActivity.EXTRA_ID, id)
        .putExtra(TestHostActivity.EXTRA_TITLE, Checks.byId(id)?.title ?: "Test")
        .putExtra(TestHostActivity.EXTRA_AUTO, auto)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        awaiting = false
        if (seq.isEmpty()) showPhysical = true
    }

    androidx.compose.runtime.LaunchedEffect(awaiting, seq) {
        if (!awaiting && seq.isNotEmpty()) {
            delay(300)
            val id = seq.first()
            seq = seq.drop(1)
            currentId = id
            awaiting = true
            CheckupStore.clear(context, id)
            launcher.launch(intentFor(id, true))
        }
    }

    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> runAllResumed = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> runAllResumed = false
                else -> Unit
            }
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && SingleRun.id != -1) {
                val result = CheckupStore.result(SingleRun.id)
                SingleRun.id = -1
                if (result != -1) onReport()
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    androidx.compose.runtime.LaunchedEffect(awaiting) {
        if (awaiting) {
            var elapsed = 0L
            while (awaiting && elapsed < 180_000L) {
                delay(1_000)
                if (runAllResumed) elapsed += 1_000
            }
            if (awaiting && elapsed >= 180_000L) {
                CheckupStore.set(context, currentId, 0, "Test host timed out")
                awaiting = false
                if (seq.isEmpty()) showPhysical = true
            }
        }
    }
    val score = CheckupStore.score()
    val tested = CheckupStore.testedCount()
    val failed = CheckupStore.failedCount()

    if (showPhysical) {
        PhysicalAssessmentScreen(
            onBack = { showPhysical = false },
            onComplete = { showPhysical = false; onReport() },
        )
        return
    }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            AppBottomBar(Tab.CHECKUP) { tab ->
                when (tab) {
                    Tab.HOME -> onHome()
                    Tab.CHECKUP -> Unit
                    Tab.PRICE -> onPrice()
                    Tab.REPORT -> onReport()
                }
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Checkup", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        Text(
                            "$tested of ${com.phonedoctor.plus.data.Checks.items.count { it.implemented }} tests completed",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    IconButton(onClick = {
                        CheckupStore.reset(context)
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset", tint = TextSecondary)
                    }
                }
            }

            item {
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ScoreRing(score, 96)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    when {
                                        tested == 0 -> "Ready to test"
                                        failed > 0 -> "$failed issue${if (failed == 1) "" else "s"} found"
                                        else -> "All good so far"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "${CheckupStore.passedCount()} passed • $failed failed • ${CheckupStore.skippedCount()} skipped",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                        Column(
                            Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { seq = Checks.items.filter { it.implemented }.map { it.id }; awaiting = false },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                            ) {
                                Text("Run all tests", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                            Button(
                                onClick = onReport,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Blue.copy(alpha = 0.12f),
                                    contentColor = Blue,
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("View certificate", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = { showPhysical = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Text("Physical condition", style = MaterialTheme.typography.labelLarge, color = Blue)
                            }
                        }
                    }
                }
            }

            CheckGroup.entries.sortedBy { it.order }.forEach { group ->
                val groupItems = grouped[group].orEmpty()
                if (groupItems.isNotEmpty()) {
                    item { GroupHeader(group.label) }
                    groupItems.forEach { item ->
                        item { CheckRow(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun CheckRow(item: CheckItem) {
    val context = LocalContext.current
    val result = CheckupStore.result(item.id)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface1)
            .clickable(enabled = item.implemented) {
                CheckupStore.clear(context, item.id)
                SingleRun.id = item.id
                context.startActivity(
                    Intent(context, TestHostActivity::class.java)
                        .putExtra(TestHostActivity.EXTRA_ID, item.id)
                        .putExtra(TestHostActivity.EXTRA_TITLE, item.title)
                        .putExtra(TestHostActivity.EXTRA_AUTO, false)
                )
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(checkIcon(item.id), contentDescription = null, tint = if (item.implemented) TextPrimary else TextSecondary, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, color = if (item.implemented) TextPrimary else TextSecondary)
            if (!item.implemented) {
                Text("Not available on this device", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(resultColor(result).copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                resultLabel(result),
                style = MaterialTheme.typography.labelSmall,
                color = resultColor(result),
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private object SingleRun { var id: Int = -1 }
