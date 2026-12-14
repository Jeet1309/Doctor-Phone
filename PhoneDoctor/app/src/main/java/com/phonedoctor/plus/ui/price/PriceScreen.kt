package com.phonedoctor.plus.ui.price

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonedoctor.plus.core.Amber
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.CardBox
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.Surface2
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.data.Api
import com.phonedoctor.plus.data.CheckupStore
import com.phonedoctor.plus.data.DeviceInfoReader
import com.phonedoctor.plus.data.PhysicalAssessmentStore
import com.phonedoctor.plus.data.PriceCalculator
import com.phonedoctor.plus.data.Quote
import com.phonedoctor.plus.data.Session
import com.phonedoctor.plus.ui.AppBottomBar
import com.phonedoctor.plus.ui.Tab
import kotlinx.coroutines.launch
import java.util.Locale

private val storageOptions = listOf("64 GB", "128 GB", "256 GB", "512 GB", "1 TB")

@Composable
fun PriceScreen(
    deviceModel: String,
    onHome: () -> Unit,
    onCheckup: () -> Unit,
    onReport: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = remember { DeviceInfoReader.read(context) }

    var model by remember { mutableStateOf(deviceModel.ifBlank { info.displayModel }) }
    var storage by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var quote by remember { mutableStateOf<Quote?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load() {
        error = null
        if (model.isBlank()) {
            error = "Enter your phone model"
            return
        }
        loading = true
        scope.launch {
            try {
                val session = Session.current(context)
                CheckupStore.ensureLoaded(context)
                val base = Api.baseQuote(session.serverUrl, session.token, model.trim(), storage)
                val physical = PhysicalAssessmentStore.read(context)
                quote = PriceCalculator.apply(
                    base = base,
                    ageMonths = physical?.ageMonths,
                    failedTests = PriceCalculator.failedCount(),
                    physicalNoAnswers = physical?.answers?.count { !it } ?: 0,
                    modelMatch = physical?.modelMatch,
                )
            } catch (e: Exception) {
                error = e.message ?: "Could not fetch the price"
            } finally {
                loading = false
            }
        }
    }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            AppBottomBar(Tab.PRICE) { tab ->
                when (tab) {
                    Tab.HOME -> onHome()
                    Tab.CHECKUP -> onCheckup()
                    Tab.PRICE -> Unit
                    Tab.REPORT -> onReport()
                }
            }
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Text("Sell your phone", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text(
                "Get an instant offer for your device.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )

            Spacer(Modifier.height(20.dp))
            CardBox {
                Text("Device", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; quote = null; error = null },
                    singleLine = true,
                    placeholder = { Text("e.g. iPhone 13", color = TextSecondary) },
                    colors = priceFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            model = info.displayModel
                            quote = null
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Blue, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Use detected model: ${info.displayModel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Blue,
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text("Storage", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    storageOptions.take(3).forEach { option ->
                        StorageChip(option, storage == option) {
                            storage = if (storage == option) null else option
                            quote = null
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    storageOptions.drop(3).forEach { option ->
                        StorageChip(option, storage == option) {
                            storage = if (storage == option) null else option
                            quote = null
                        }
                    }
                }

                Button(
                    onClick = ::load,
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green),
                ) {
                    if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else {
                        Icon(Icons.Rounded.Sell, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Get my price", fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }

            error?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, color = com.phonedoctor.plus.core.Red, style = MaterialTheme.typography.bodyMedium)
            }

            quote?.let { q ->
                Spacer(Modifier.height(18.dp))
                OfferCard(q) {
                    quote = null
                    load()
                }
            }

            Spacer(Modifier.height(18.dp))
            CardBox(color = Surface1) {
                Text("How it works", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Step("1", "We detect your phone model and storage.")
                Step("2", "The catalogue base price is adjusted for age, checkup failures and physical condition.")
                Step("3", "Skipped or not-tested checks never reduce the offer. Final price is shown instantly.")
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StorageChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Blue else Surface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else TextSecondary,
        )
    }
}

@Composable
private fun OfferCard(quote: Quote, onRefresh: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFE5F2ED), Color(0xFFE7EEF2))))
            .padding(20.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your offer", style = MaterialTheme.typography.labelSmall, color = Green)
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onRefresh)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Refresh", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("₹", fontSize = 26.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Text(
                    String.format(Locale.US, "%,d", quote.offerPrice),
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                buildString {
                    quote.brand?.let { append(it).append(" ") }
                    append(quote.model)
                    quote.storage?.let { append(" • ").append(it) }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Current price ₹${String.format(Locale.US, "%,d", quote.currentPrice)}  ·  Base after 2k/5k cut ₹${String.format(Locale.US, "%,d", quote.basePrice)}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            if (quote.deductions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                quote.deductions.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(d.label, style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.weight(1f))
                        Text("- ₹${String.format(Locale.US, "%,d", d.amount)}", style = MaterialTheme.typography.bodySmall, color = com.phonedoctor.plus.core.Red)
                    }
                }
            }
            quote.ageMonths?.let {
                Text("Phone age: $it months", style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Green.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("Instant offer", style = MaterialTheme.typography.labelSmall, color = Green)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Amber.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("Valid today", style = MaterialTheme.typography.labelSmall, color = Amber)
                }
            }
        }
    }
}

@Composable
private fun Step(number: String, text: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(50))
                .background(Blue.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = MaterialTheme.typography.labelSmall, color = Blue)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
private fun priceFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Surface2,
    unfocusedContainerColor = Surface2,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = Blue,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)
