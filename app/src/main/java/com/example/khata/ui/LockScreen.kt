package com.example.khata.ui

import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.khata.data.*
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val PIN_LENGTH = 6   // নতুন পিনের দৈর্ঘ্য (পুরনো ৪ সংখ্যার পিনও চলবে)

/** পিন প্যাড। length সংখ্যা দেওয়া হলে onComplete চলে এবং ঘর খালি হয়। */
@Composable
fun PinPad(
    title: String,
    message: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    length: Int = PIN_LENGTH,
    onBiometric: (() -> Unit)? = null,
    onComplete: suspend (String) -> Unit
) {
    var pin by remember(length) { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val active = enabled && !verifying

    LaunchedEffect(pin) {
        if (pin.length == length) {
            val p = pin; pin = ""; verifying = true
            // pin বদলালে এই effect বাতিল হয়, তাই কাজটা আলাদা scope-এ চলে
            scope.launch { try { onComplete(p) } finally { verifying = false } }
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            message ?: " ",
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(length) { i ->
                Surface(
                    shape = CircleShape, modifier = Modifier.size(16.dp),
                    color = if (i < pin.length) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                ) {}
            }
        }
        Spacer(Modifier.height(8.dp))

        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                r.forEach { d -> Key(d.toLong().bn(), active) { if (pin.length < length) pin += d } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if (onBiometric != null) Key("☝", active, onBiometric) else Spacer(Modifier.size(72.dp))
            Key(0L.bn(), active) { if (pin.length < length) pin += "0" }
            Key("⌫", active) { pin = pin.dropLast(1) }
        }
    }
}

@Composable
private fun Key(label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, shape = CircleShape,
        modifier = Modifier.size(72.dp), contentPadding = PaddingValues(0.dp)
    ) { Text(label, style = MaterialTheme.typography.headlineSmall) }
}

@Composable
fun LockScreen(store: PinStore, activity: FragmentActivity, onUnlocked: () -> Unit) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var lockedSecs by remember { mutableStateOf(store.lockedSecs()) }
    var forgot by remember { mutableStateOf(false) }
    val bioOk = remember { store.biometric && BiometricHelper.available(activity) }

    LaunchedEffect(Unit) { if (bioOk) BiometricHelper.prompt(activity, onUnlocked) }
    LaunchedEffect(lockedSecs) {
        if (lockedSecs > 0) { delay(1000); lockedSecs = store.lockedSecs() }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            val msg = if (lockedSecs > 0) "অনেকবার ভুল হয়েছে। ${lockedSecs.bn()} সেকেন্ড পরে চেষ্টা করুন" else error
            PinPad(
                title = "পিন দিন",
                message = msg,
                isError = msg != null,
                enabled = lockedSecs == 0L,
                length = store.pinLength,
                onBiometric = if (bioOk) ({ BiometricHelper.prompt(activity, onUnlocked) }) else null
            ) { pin ->
                when (val r = store.verify(pin)) {
                    is PinStore.Result.Ok -> onUnlocked()
                    is PinStore.Result.Wrong -> error = "ভুল পিন (আর ${r.left.toLong().bn()} বার চেষ্টা করা যাবে)"
                    is PinStore.Result.Locked -> { error = null; lockedSecs = r.secs }
                }
            }
            TextButton(onClick = { forgot = true }) { Text("পিন ভুলে গেছি") }
        }
    }

    if (forgot) {
        AlertDialog(
            onDismissRequest = { forgot = false },
            title = { Text("পিন ভুলে গেছেন?") },
            text = { Text("পিন ফেরত আনার উপায় নেই। এই ফোনের সব অ্যাকাউন্টের লোকাল হিসাব মুছে ফেলে লক বন্ধ করা যাবে। তারপর আবার লগইন করে ক্লাউড ব্যাকআপ থেকে হিসাব ফিরিয়ে আনতে পারবেন (ব্যাকআপ নেওয়া থাকলে)।") },
            confirmButton = {
                TextButton(onClick = {
                    forgot = false
                    scope.launch {
                        withContext(Dispatchers.IO) { AppDatabase.deleteAllLocal(activity) }
                        runCatching { GoogleAuth.signOut(activity) }   // অন্যে যেন ক্লাউড ব্যাকআপে ঢুকতে না পারে
                        store.disable()
                        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        onUnlocked()
                    }
                }) { Text("সব মুছে লক বন্ধ করুন") }
            },
            dismissButton = { TextButton(onClick = { forgot = false }) { Text("বাতিল") } }
        )
    }
}
