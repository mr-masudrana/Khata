package com.example.khata.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.khata.data.Account
import com.example.khata.data.EmailVerify
import com.example.khata.data.GoogleAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** নতুন অ্যাকাউন্টের ইমেইলে পাঠানো কনফার্মেশন লিংকে ক্লিকের অপেক্ষার পাতা */
@Composable
fun VerifyEmailScreen(onVerified: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var msgIsError by remember { mutableStateOf(false) }
    var cooldown by rememberSaveable { mutableIntStateOf(0) }
    var started by rememberSaveable { mutableStateOf(false) }

    fun send() {
        scope.launch {
            busy = true; msg = null
            try {
                EmailVerify.send()
                cooldown = 60
                msg = "কনফার্মেশন লিংক পাঠানো হয়েছে। স্প্যাম ফোল্ডারও দেখুন"; msgIsError = false
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { msg = EmailVerify.errorText(e); msgIsError = true }
            finally { busy = false }
        }
    }

    fun check(manual: Boolean) {
        scope.launch {
            if (manual) { busy = true; msg = null }
            try {
                if (EmailVerify.check()) { onVerified(); return@launch }
                if (manual) { msg = "এখনো ভেরিফাই হয়নি। ইমেইলের লিংকে ক্লিক করে ফিরে আসুন"; msgIsError = true }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (manual) { msg = EmailVerify.errorText(e); msgIsError = true } }
            finally { if (manual) busy = false }
        }
    }

    // পাতা খুললে একবার লিংক পাঠানো
    LaunchedEffect(Unit) { if (!started) { started = true; send() } }
    LaunchedEffect(cooldown) { if (cooldown > 0) { delay(1000); cooldown -= 1 } }
    // ইউজার লিংকে ক্লিক করে অ্যাপে ফিরলে নিজে থেকেই ধরা পড়ে
    LaunchedEffect(Unit) {
        while (true) {
            delay(4000)
            try { if (EmailVerify.check()) { onVerified(); break } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(40.dp))
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Email, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp)) }
            Spacer(Modifier.height(16.dp))
            Text("ইমেইল ভেরিফাই করুন", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                "আপনার ইমেইলে একটি কনফার্মেশন লিংক পাঠানো হয়েছে। লিংকে ক্লিক করে অ্যাপে ফিরে আসুন",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(Account.email ?: "", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))

            msg?.let {
                Text(
                    it, textAlign = TextAlign.Center,
                    color = if (msgIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            Button(
                onClick = { check(manual = true) },
                enabled = !busy,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { BtnIcon(Icons.Default.Check); Text("ভেরিফাই করেছি", fontWeight = FontWeight.Bold) }

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { send() }, enabled = !busy && cooldown == 0) {
                Text(if (cooldown > 0) "আবার লিংক পাঠান (${cooldown.toLong().bn()} সেকেন্ড পর)" else "আবার লিংক পাঠান")
            }
            TextButton(
                enabled = !busy,
                onClick = { scope.launch { runCatching { GoogleAuth.signOut(ctx) } } }
            ) { Text("ভুল ইমেইল? লগআউট করুন", color = Red) }

            if (busy) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
