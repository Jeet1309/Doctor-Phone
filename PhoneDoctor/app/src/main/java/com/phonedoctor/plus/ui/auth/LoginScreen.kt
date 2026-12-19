package com.phonedoctor.plus.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.phonedoctor.plus.BuildConfig
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.core.Blue
import com.phonedoctor.plus.core.Green
import com.phonedoctor.plus.core.Red
import com.phonedoctor.plus.core.Surface1
import com.phonedoctor.plus.core.Surface2
import com.phonedoctor.plus.core.TextPrimary
import com.phonedoctor.plus.core.TextSecondary
import com.phonedoctor.plus.core.Stroke
import com.phonedoctor.plus.data.Api
import com.phonedoctor.plus.data.Session
import com.phonedoctor.plus.data.SessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(
    initialServer: String,
    onSignedIn: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var server by remember { mutableStateOf(initialServer) }
    var showServerDialog by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var devOtp by remember { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableIntStateOf(0) }

    LaunchedEffect(secondsLeft) {
        if (secondsLeft > 0) {
            delay(1000)
            secondsLeft -= 1
        }
    }

    fun validEmail(value: String) = Regex("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+$").matches(value.trim())

    fun requestOtp() {
        error = null
        if (phone.length != 10) {
            error = "Enter a 10-digit mobile number"
            return
        }
        if (!validEmail(email)) {
            error = "Enter a valid email address for the OTP"
            return
        }
        busy = true
        scope.launch {
            try {
                val res = Api.requestOtp(server, phone, email.trim().lowercase())
                devOtp = res.devOtp
                step = 1
                secondsLeft = 30
                if (res.sent.not() && res.devOtp == null) error = res.message
            } catch (e: Exception) {
                error = e.message ?: "Could not send OTP"
            } finally {
                busy = false
            }
        }
    }

    fun verify() {
        error = null
        if (otp.length != 6) {
            error = "Enter the 6-digit code"
            return
        }
        busy = true
        scope.launch {
            try {
                val res = Api.verifyOtp(server, phone, email.trim().lowercase(), otp)
                val saved = Session.saveAuth(context, res.token, res.user.phone, res.user.email ?: email.trim().lowercase())
                if (!saved) {
                    error = "Could not securely save this session. Try again."
                    return@launch
                }
                Session.saveServer(context, server)
                onSignedIn()
            } catch (e: Exception) {
                error = e.message ?: "Could not verify OTP"
            } finally {
                busy = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Bg, Color.White, Bg),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (step == 1) {
                    IconButton(onClick = { step = 0; otp = ""; error = null }) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = TextSecondary)
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showServerDialog = true }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Server", tint = TextSecondary)
                }
            }

            Spacer(Modifier.height(40.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Blue, Green))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PhoneAndroid,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(38.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                if (step == 0) "Welcome" else "Verify your email",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (step == 0) "Enter your mobile number and email. We will send a one-time code to your email."
                else "Enter the 6-digit code sent to $email",
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
            )

            Spacer(Modifier.height(32.dp))

            if (step == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface1)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("+91", color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { v ->
                            phone = v.filter { it.isDigit() }.take(10)
                            error = null
                        },
                        placeholder = { Text("Mobile number", color = TextSecondary) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim().take(254); error = null },
                    placeholder = { Text("Email for OTP", color = TextSecondary) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors = fieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface1)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = ::requestOtp,
                    enabled = !busy && phone.length == 10 && validEmail(email),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Send OTP", fontWeight = FontWeight.SemiBold)
                }
            } else {
                OutlinedTextField(
                    value = otp,
                    onValueChange = { v ->
                        otp = v.filter { it.isDigit() }.take(6)
                        error = null
                    },
                    placeholder = { Text("• • • • • •", color = TextSecondary) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 10.sp),
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = ::verify,
                    enabled = !busy && otp.length == 6,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Verify & continue", fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { step = 0; otp = ""; error = null }) {
                        Text("Change details", color = TextSecondary)
                    }
                    TextButton(onClick = ::requestOtp, enabled = secondsLeft == 0 && !busy) {
                        Text(
                            if (secondsLeft > 0) "Resend in ${secondsLeft}s" else "Resend OTP",
                            color = if (secondsLeft > 0) TextSecondary else Blue,
                        )
                    }
                }
                if (BuildConfig.ALLOW_DEMO_LOGIN && devOtp != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Development code: $devOtp",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            error?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, color = Red, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(18.dp))
            if (BuildConfig.ALLOW_DEMO_LOGIN) {
                TextButton(
                    onClick = {
                        scope.launch {
                            val saved = Session.saveAuth(context, "demo-mode", "+910000000000", "demo@phonedoctor.local")
                            if (saved) {
                                Session.saveServer(context, server)
                                onSignedIn()
                            } else error = "Could not securely save this session. Try again."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Skip login — demo mode", color = Blue, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "By continuing you agree to receive a one-time verification code at your email address.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary.copy(alpha = 0.8f),
            )
        }

        if (showServerDialog) {
            var draft by remember { mutableStateOf(server) }
            AlertDialog(
                onDismissRequest = { showServerDialog = false },
                containerColor = Surface1,
                title = { Text("Server", color = TextPrimary) },
                text = {
                    Column {
                        Text(
                            "Server address (email OTP login, catalogue and IMEI lookup).",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            singleLine = true,
                            colors = fieldColors(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        server = draft.trim().trimEnd('/')
                        scope.launch { Session.saveServer(context, server) }
                        showServerDialog = false
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { showServerDialog = false }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = Blue,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
)

@Suppress("unused")
private val cardShape = RoundedCornerShape(18.dp)
