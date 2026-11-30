package com.example.khata.ui

import android.app.Activity
import android.util.Patterns
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.khata.data.EmailAuth
import com.example.khata.data.GoogleAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * লগইন / নতুন অ্যাকাউন্ট। সফল হলে FirebaseAuth-এর listener (MainActivity) নিজেই এই পাতা সরিয়ে অ্যাপ দেখায়।
 */
@Composable
fun AuthScreen() {
    val activity = LocalContext.current as Activity
    val scope = rememberCoroutineScope()

    var mode by rememberSaveable { mutableIntStateOf(0) }       // 0 = লগইন, 1 = নতুন অ্যাকাউন্ট
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }                 // পাসওয়ার্ড কখনো saveable নয়
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var msgIsError by remember { mutableStateOf(true) }

    val emailOk = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val canSubmit = emailOk && pass.length >= EmailAuth.MIN_PASSWORD && (mode == 0 || name.isNotBlank()) && !busy

    fun run(block: suspend () -> Unit) {
        scope.launch {
            busy = true; msg = null; msgIsError = true
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: GetCredentialCancellationException) { msg = "লগইন বাতিল করা হয়েছে" }
            catch (e: Exception) { msg = EmailAuth.errorText(e) }
            finally { busy = false }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) { Text("খ", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 34.sp) }
            Spacer(Modifier.height(16.dp))
            Text("খাতা", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (mode == 0) "আপনার অ্যাকাউন্টে লগইন করুন" else "নতুন অ্যাকাউন্ট খুলুন",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            SegmentedTabs(listOf("লগইন", "নতুন অ্যাকাউন্ট"), mode, { mode = it; msg = null })
            Spacer(Modifier.height(20.dp))

            if (mode == 1) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("আপনার নাম") }, singleLine = true,
                    shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }
            OutlinedTextField(
                value = email, onValueChange = { email = it },
                label = { Text("ইমেইল") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = pass, onValueChange = { pass = it },
                label = { Text("পাসওয়ার্ড (কমপক্ষে ${EmailAuth.MIN_PASSWORD.toLong().bn()} অক্ষর)") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "লুকান" else "দেখান") } }
            )

            if (mode == 0) {
                TextButton(
                    enabled = !busy,
                    modifier = Modifier.align(Alignment.End),
                    onClick = {
                        if (!emailOk) {
                            msg = "আগে উপরে আপনার সঠিক ইমেইল লিখুন"; msgIsError = true
                        } else run {
                            EmailAuth.sendReset(email)
                            msg = "পাসওয়ার্ড রিসেটের লিংক ইমেইলে পাঠানো হয়েছে (স্প্যাম ফোল্ডারও দেখুন)"
                            msgIsError = false
                        }
                    }
                ) { Text("পাসওয়ার্ড ভুলে গেছেন?") }
            } else {
                Spacer(Modifier.height(8.dp))
            }

            msg?.let {
                Text(
                    it, textAlign = TextAlign.Center,
                    color = if (msgIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            Button(
                onClick = {
                    run { if (mode == 0) EmailAuth.signIn(email, pass) else EmailAuth.register(name, email, pass) }
                },
                enabled = canSubmit,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (mode == 0) "লগইন" else "অ্যাকাউন্ট খুলুন", fontWeight = FontWeight.Bold) }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                Text("  অথবা  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
            }
            Spacer(Modifier.height(16.dp))

            OutlinedButton(
                onClick = { run { GoogleAuth.signIn(activity) } },
                enabled = !busy,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text("Google দিয়ে চালিয়ে যান", fontWeight = FontWeight.SemiBold) }

            if (busy) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "লগইন একবারই লাগবে। এরপর ইন্টারনেট ছাড়াও অ্যাপ চলবে।",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
