package com.example.khata.ui

import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.khata.data.PinStore

private enum class Mode { IDLE, NEW, CONFIRM, VERIFY_DISABLE, VERIFY_CHANGE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(store: PinStore, activity: FragmentActivity, onBack: () -> Unit) {
    var enabled by remember { mutableStateOf(store.isEnabled) }
    var bio by remember { mutableStateOf(store.biometric) }
    var mode by remember { mutableStateOf(Mode.IDLE) }
    var first by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val bioAvail = remember { BiometricHelper.available(activity) }

    // লক চালু থাকলে স্ক্রিনশট ও "সাম্প্রতিক অ্যাপ" এর প্রিভিউ বন্ধ থাকে
    fun secure(on: Boolean) {
        if (on) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun verifyError(r: PinStore.Result) = when (r) {
        is PinStore.Result.Wrong -> "ভুল পিন (আর ${r.left.toLong().bn()} বার চেষ্টা করা যাবে)"
        is PinStore.Result.Locked -> "অনেকবার ভুল হয়েছে। ${r.secs.bn()} সেকেন্ড পরে চেষ্টা করুন"
        else -> null
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("নিরাপত্তা") },
            navigationIcon = {
                TextButton(onClick = { if (mode == Mode.IDLE) onBack() else { mode = Mode.IDLE; error = null } }) {
                    Text(if (mode == Mode.IDLE) "পিছনে" else "বাতিল")
                }
            }
        )
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (mode != Mode.IDLE) {
                val title = when (mode) {
                    Mode.NEW -> "নতুন পিন দিন"
                    Mode.CONFIRM -> "আবার একই পিন দিন"
                    Mode.VERIFY_DISABLE, Mode.VERIFY_CHANGE -> "বর্তমান পিন দিন"
                    else -> ""
                }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    val len = if (mode == Mode.VERIFY_DISABLE || mode == Mode.VERIFY_CHANGE) store.pinLength else PIN_LENGTH
                    PinPad(title = title, message = error, isError = error != null, length = len) { pin ->
                        when (mode) {
                            Mode.NEW -> { first = pin; error = null; mode = Mode.CONFIRM }
                            Mode.CONFIRM ->
                                if (pin == first) {
                                    store.setPin(pin); enabled = true; secure(true)
                                    error = null; mode = Mode.IDLE
                                } else { error = "পিন মেলেনি, আবার নতুন পিন দিন"; mode = Mode.NEW }
                            Mode.VERIFY_DISABLE -> {
                                val r = store.verify(pin)
                                if (r is PinStore.Result.Ok) {
                                    store.disable(); enabled = false; bio = false; secure(false)
                                    error = null; mode = Mode.IDLE
                                } else error = verifyError(r)
                            }
                            Mode.VERIFY_CHANGE -> {
                                val r = store.verify(pin)
                                if (r is PinStore.Result.Ok) { error = null; mode = Mode.NEW }
                                else error = verifyError(r)
                            }
                            Mode.IDLE -> {}
                        }
                    }
                }
            } else {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (enabled) "পিন লক চালু আছে" else "পিন লক বন্ধ আছে", style = MaterialTheme.typography.titleMedium)
                    Text("অ্যাপ ৩০ সেকেন্ডের বেশি ব্যাকগ্রাউন্ডে থাকলে আবার পিন চাইবে।", style = MaterialTheme.typography.bodySmall)
                    if (enabled && store.pinLength < PIN_LENGTH)
                        Text("আপনার পিন ${store.pinLength.toLong().bn()} সংখ্যার। \"পিন বদলান\" চেপে ${PIN_LENGTH.toLong().bn()} সংখ্যার পিন দিন — বেশি নিরাপদ।",
                            style = MaterialTheme.typography.bodySmall)
                    if (!enabled) {
                        Button(onClick = { mode = Mode.NEW }, modifier = Modifier.fillMaxWidth()) { Text("পিন চালু করুন") }
                    } else {
                        if (bioAvail) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("ফিঙ্গারপ্রিন্ট দিয়ে খুলুন")
                                Switch(checked = bio, onCheckedChange = { bio = it; store.biometric = it })
                            }
                        }
                        OutlinedButton(onClick = { mode = Mode.VERIFY_CHANGE }, modifier = Modifier.fillMaxWidth()) { Text("পিন বদলান") }
                        OutlinedButton(onClick = { mode = Mode.VERIFY_DISABLE }, modifier = Modifier.fillMaxWidth()) { Text("পিন লক বন্ধ করুন") }
                    }
                }
            }
        }
    }
}
