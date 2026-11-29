package com.example.khata.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.khata.data.*
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(customers: List<PartyWithBalance>, suppliers: List<PartyWithBalance>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }          // এই অ্যাকাউন্টের নিজস্ব ডাটাবেস
    val email = remember { FirebaseAuth.getInstance().currentUser?.email }

    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Long?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var showOld by remember { mutableStateOf(false) }
    var oldPass by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { last = BackupManager.lastBackupOrNull() }

    // কাজ চালায়; বাতিল (CancellationException) গিলে ফেলে না, busy সবসময় শেষে false হয়
    fun launchOp(ok: String, block: suspend () -> Unit) = scope.launch {
        busy = true; msg = ""
        try { block(); msg = ok }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (e is BackupManager.NeedsPassphrase) showOld = true
            msg = "ব্যর্থ: ${e.message}"
        }
        finally { busy = false }
        last = BackupManager.lastBackupOrNull()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("রিপোর্ট ও ব্যাকআপ") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PDF রিপোর্ট", style = MaterialTheme.typography.titleMedium)
                    Button(enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = MaterialTheme.shapes.medium, onClick = {
                            launchOp("") {
                                // PDF তৈরি মেইন থ্রেডের বাইরে
                                val f = withContext(Dispatchers.IO) { PdfReport.summary(ctx, customers, suppliers) }
                                PdfReport.share(ctx, f)
                            }
                        }) { Text("সব হিসাবের PDF") }
                    Text("একজনের আলাদা বিবরণ পেতে তার পাতায় গিয়ে উপরের শেয়ার আইকন চাপুন।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            KCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ক্লাউড ব্যাকআপ", style = MaterialTheme.typography.titleMedium)
                    Text("অ্যাকাউন্ট: ${email ?: "—"}", fontWeight = FontWeight.SemiBold)
                    Text(
                        last?.let { "সর্বশেষ ব্যাকআপ: " + SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("bn")).format(Date(it)) }
                            ?: "এখনো ব্যাকআপ নেই",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "ব্যাকআপ এই অ্যাকাউন্টের সাথে জমা থাকে — আলাদা কোনো কী বা পাসফ্রেজ লাগে না। " +
                            "নতুন ফোনে একই অ্যাকাউন্টে লগইন করে \"ফিরিয়ে আনুন\" চাপলেই হিসাব ফিরে আসবে।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = MaterialTheme.shapes.medium,
                        onClick = { launchOp("ব্যাকআপ সম্পন্ন") { BackupManager.upload(db) } }) {
                        Text("এখনই ব্যাকআপ নিন")
                    }
                    OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = MaterialTheme.shapes.medium,
                        onClick = { confirmRestore = true }) { Text("ব্যাকআপ থেকে ফিরিয়ে আনুন") }

                    if (!showOld) {
                        TextButton(onClick = { showOld = true }) { Text("আগে পাসফ্রেজ দিয়ে ব্যাকআপ নিয়েছিলেন?") }
                    } else {
                        OutlinedTextField(
                            value = oldPass, onValueChange = { oldPass = it },
                            label = { Text("আগের ব্যাকআপের পাসফ্রেজ") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                        Text("শুধু পুরনো পাসফ্রেজ-দিয়ে-নেওয়া ব্যাকআপ ফেরাতে লাগবে। নতুন ব্যাকআপে লাগে না।",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (msg.isNotEmpty()) {
                Text(msg, color = if (msg.startsWith("ব্যর্থ")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("নিশ্চিত?") },
            text = { Text("এই অ্যাকাউন্টের বর্তমান সব হিসাব মুছে ক্লাউড ব্যাকআপের ডাটা বসানো হবে।") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    launchOp("রিস্টোর সম্পন্ন") {
                        BackupManager.download(db, oldPass.takeIf { it.isNotEmpty() }?.toCharArray())
                    }
                }) { Text("হ্যাঁ, ফিরিয়ে আনুন") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("বাতিল") } }
        )
    }
}
