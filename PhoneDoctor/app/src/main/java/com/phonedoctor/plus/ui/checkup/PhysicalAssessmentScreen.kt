package com.phonedoctor.plus.ui.checkup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Red
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.data.DeviceInfoReader
import com.phonedoctor.plus.data.ImeiLookup
import com.phonedoctor.plus.data.PhysicalAssessmentStore
import com.phonedoctor.plus.data.Session
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PhysicalAssessmentScreen(
    onBack: () -> Unit,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    var imei by remember { mutableStateOf("") }
    val answers = remember { mutableStateListOf<Boolean?>().apply {
        repeat(PhysicalAssessmentStore.questions.size) { add(null) }
    } }
    val imeiValid = PhysicalAssessmentStore.isValidImei(imei)
    val allAnswered = answers.all { it != null }
    var ageMonths by remember { mutableStateOf<Int?>(null) }
    val detected = remember { DeviceInfoReader.read(context) }
    val scope = rememberCoroutineScope()
    var lookupBusy by remember { mutableStateOf(false) }
    var lookupText by remember { mutableStateOf<String?>(null) }
    var lookupError by remember { mutableStateOf<String?>(null) }
    var lookupMatch by remember { mutableStateOf<Boolean?>(null) }
    var lookupRequestId by remember { mutableStateOf(0L) }
    fun runLookup() {
        val requestedImei = imei
        lookupRequestId++
        val requestId = lookupRequestId
        lookupBusy = true; lookupError = null; lookupText = null; lookupMatch = null
        scope.launch {
            val session = Session.current(context)
            ImeiLookup.lookup(session.serverUrl, session.token, requestedImei, detected.displayModel, detected.manufacturer)
                .onSuccess { r ->
                    if (requestId != lookupRequestId || requestedImei != imei) return@onSuccess
                    val match = when (r.modelMatch) {
                        "match" -> true
                        "mismatch" -> false
                        else -> null
                    }
                    lookupMatch = match
                    lookupText = when (match) {
                        true -> "Model matches detected phone: Yes"
                        false -> "Model matches detected phone: No"
                        null -> "Model match could not be verified"
                    }
                }
                .onFailure {
                    if (requestId == lookupRequestId && requestedImei == imei) {
                        lookupError = "Lookup failed; check connection, API key or provider quota."
                    }
                }
            if (requestId == lookupRequestId) lookupBusy = false
        }
    }

    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                title = { Text("Physical condition", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    androidx.compose.material3.TextButton(onClick = onComplete) {
                        Text("Skip", color = Blue)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(Bg).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Button(
                    onClick = {
                        PhysicalAssessmentStore.save(context, imei, answers.map { it == true }, ageMonths, lookupMatch)
                        onComplete()
                    },
                    enabled = imeiValid && allAnswered && ageMonths != null,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue),
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Continue to report", fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Surface1), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Device identity", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text("Enter the 15-digit IMEI printed on the box or shown by dialing *#06#.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = imei,
                            onValueChange = {
                                val value = it.filter(Char::isDigit).take(15)
                                if (value != imei) {
                                    imei = value
                                    lookupRequestId++
                                    lookupBusy = false
                                    lookupMatch = null
                                    lookupText = null
                                    lookupError = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("IMEI") },
                            placeholder = { Text("15 digits") },
                            isError = imei.isNotEmpty() && imei.length == 15 && !imeiValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                imei.isEmpty() -> "Checksum validation only; this does not check blacklist, ownership or authenticity."
                                imei.length < 15 -> "${15 - imei.length} digits remaining"
                                imeiValid -> "IMEI checksum is valid"
                                else -> "IMEI checksum is invalid; recheck the digits"
                            },
                            color = when { imeiValid -> Green; imei.length == 15 -> Red; else -> TextSecondary },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (imeiValid) {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = ::runLookup,
                                    enabled = !lookupBusy,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Blue.copy(alpha = 0.12f), contentColor = Blue),
                                ) {
                                    if (lookupBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Blue)
                                    else Text("Check model match", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            lookupText?.let {
                                Spacer(Modifier.height(6.dp))
                                val color = when {
                                    it.endsWith("Yes") -> Green
                                    it.endsWith("No") -> Red
                                    else -> TextSecondary
                                }
                                Text(it, color = color, style = MaterialTheme.typography.bodySmall)
                            }
                            lookupError?.let {
                                Spacer(Modifier.height(6.dp))
                                Text(it, color = Red, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }


            item {
                Text("PHYSICAL", style = MaterialTheme.typography.labelLarge, color = TextSecondary, modifier = Modifier.padding(top = 4.dp))
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = Surface1), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text("How old is your phone?", color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(9.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PhysicalAssessmentStore.ageOptions.chunked(2).forEach { rowOptions ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rowOptions.forEach { option ->
                                        AnswerButton(option.label, ageMonths == option.months, Modifier.weight(1f)) {
                                            ageMonths = option.months
                                        }
                                    }
                                    if (rowOptions.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            itemsIndexed(PhysicalAssessmentStore.questions) { index, question ->
                Card(colors = CardDefaults.cardColors(containerColor = Surface1), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(question, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AnswerButton("Yes", answers[index] == true, Modifier.weight(1f)) { answers[index] = true }
                            AnswerButton("No", answers[index] == false, Modifier.weight(1f)) { answers[index] = false }
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun AnswerButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier.height(42.dp),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue.copy(alpha = 0.14f), contentColor = Blue),
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
            Text(label, maxLines = 1)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(42.dp),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = RoundedCornerShape(10.dp),
        ) { Text(label, color = TextSecondary, maxLines = 1) }
    }
}
