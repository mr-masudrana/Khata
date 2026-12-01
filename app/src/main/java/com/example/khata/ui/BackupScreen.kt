package com.example.khata.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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
    val uid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var autoOn by remember { mutableStateOf(AutoBackup.isEnabled(ctx, uid)) }
    var wifiOnly by remember { mutableStateOf(AutoBackup.wifiOnly(ctx, uid)) }
    var autoAt by remember { mutableStateOf(AutoBackup.lastAutoAt(ctx, uid)) }
    var autoProblem by remember { mutableStateOf(AutoBackup.lastProblem(ctx, uid)) }

    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Long?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var showOld by remember { mutableStateOf(false) }
    var confirmBackup by remember { mutableStateOf<String?>(null) }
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
        autoAt = AutoBackup.lastAutoAt(ctx, uid); autoProblem = AutoBackup.lastProblem(ctx, uid)
    }

    fun doBackup() = launchOp("ব্যাকআপ সম্পন্ন") { AutoBackup.markDone(ctx, uid, BackupManager.upload(db)) }

    // ক্লাউডে আগের ব্যাকআপ আছে অথচ এই ফোন ফাঁকা/ক্লাউডের সাথে মেলানো নয় — ওভাররাইটের আগে সতর্ক করি
    fun tryBackup() {
        scope.launch {
            busy = true; msg = ""
            val warn: String? = try {
                val d = db.dao()
                val empty = d.allParties().isEmpty() && d.allCash().isEmpty()
                val cloud = BackupManager.head()?.updatedAt != null
                when {
                    cloud && empty -> "এই ফোনে এখন কোনো হিসাব নেই, কিন্তু ক্লাউডে আগের ব্যাকআপ আছে। এখন ব্যাকআপ নিলে ক্লাউডের পুরনো হিসাব মুছে ফাঁকা ডাটা বসে যাবে। আগে \"ব্যাকআপ থেকে ফিরিয়ে আনুন\" চাপুন।"
                    cloud && !AutoBackup.hasBaseline(ctx, uid) -> "এই ফোন ক্লাউডের ব্যাকআপের সাথে মেলানো হয়নি। এখন ব্যাকআপ নিলে ক্লাউডের পুরনো ব্যাকআপ এই ফোনের ডাটা দিয়ে বদলে যাবে। নিশ্চিত?"
                    else -> null
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { null }       // নেটওয়ার্ক ত্রুটি — আপলোড নিজেই ব্যর্থ হয়ে জানাবে
            finally { busy = false }
            if (warn != null) confirmBackup = warn else doBackup()
        }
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
                        onClick = { tryBackup() }) {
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

            KCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("অটো ব্যাকআপ", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("প্রতিদিন অটো ব্যাকআপ", fontWeight = FontWeight.SemiBold)
                            Text("রোজ রাতে (প্রায় ২টায়) নিজে নিজে", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoOn, onCheckedChange = { autoOn = it; AutoBackup.setEnabled(ctx, uid, it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("শুধু Wi-Fi-তে", fontWeight = FontWeight.SemiBold)
                            Text("মোবাইল ডাটা খরচ হবে না", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = wifiOnly, enabled = autoOn,
                            onCheckedChange = { wifiOnly = it; AutoBackup.setWifiOnly(ctx, uid, it) })
                    }
                    if (autoOn) {
                        Text(
                            if (autoAt > 0) "সর্বশেষ অটো ব্যাকআপ: " + SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("bn")).format(Date(autoAt))
                            else "এখনো অটো ব্যাকআপ চলেনি",
                            style = MaterialTheme.typography.bodySmall
                        )
                        autoProblem?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Text(
                            "ব্যাটারি ঠিক থাকলে ও ${if (wifiOnly) "Wi-Fi" else "ইন্টারনেট"} পেলে ব্যাকআপ হয়। কোনো পরিবর্তন না থাকলে আপলোড হয় না। " +
                                "কিছু ফোনে ব্যাটারি-সেভার অ্যাপ বন্ধ করে দিলে ব্যাকআপ দেরি হতে পারে।",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (msg.isNotEmpty()) {
                Text(msg, color = if (msg.startsWith("ব্যর্থ")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        }
    }

    confirmBackup?.let { warn ->
        AlertDialog(
            onDismissRequest = { confirmBackup = null },
            title = { Text("ব্যাকআপ নেওয়ার আগে সতর্কতা") },
            text = { Text(warn) },
            confirmButton = { TextButton(onClick = { confirmBackup = null; doBackup() }) { Text("তবুও ব্যাকআপ নিন") } },
            dismissButton = { TextButton(onClick = { confirmBackup = null }) { Text("বাতিল") } }
        )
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
                        AutoBackup.markBaseline(ctx, uid)
                    }
                }) { Text("হ্যাঁ, ফিরিয়ে আনুন") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("বাতিল") } }
        )
    }
}
