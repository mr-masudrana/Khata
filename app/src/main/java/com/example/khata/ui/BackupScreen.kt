package com.example.khata.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
fun BackupScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }          // এই অ্যাকাউন্টের নিজস্ব ডাটাবেস
    val email = remember { FirebaseAuth.getInstance().currentUser?.email }
    val uid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var autoOn by remember { mutableStateOf(AutoBackup.isEnabled(ctx, uid)) }
    var wifiOnly by remember { mutableStateOf(AutoBackup.wifiOnly(ctx, uid)) }
    var hours by remember { mutableStateOf(AutoBackup.intervalHours(ctx, uid)) }
    var notifyOn by remember { mutableStateOf(AutoBackup.notifyEnabled(ctx, uid)) }
    val askNotif = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    var autoAt by remember { mutableStateOf(AutoBackup.lastAutoAt(ctx, uid)) }
    var autoProblem by remember { mutableStateOf(AutoBackup.lastProblem(ctx, uid)) }

    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Long?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmBackup by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { last = BackupManager.lastBackupOrNull() }

    // কাজ চালায়; বাতিল (CancellationException) গিলে ফেলে না, busy সবসময় শেষে false হয়
    fun launchOp(ok: String, block: suspend () -> Unit) = scope.launch {
        busy = true; msg = ""
        try { block(); msg = ok }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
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
                val head = BackupManager.head()
                val cloud = head?.updatedAt != null
                when {
                    head?.legacyEncrypted == true -> "ক্লাউডে আগের পাসফ্রেজ-দেওয়া পুরনো ব্যাকআপ আছে, যা আর ফেরানো যায় না। এখন ব্যাকআপ নিলে সেটি নতুন ব্যাকআপ দিয়ে বদলে যাবে। নিশ্চিত?"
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
                title = { Text("ব্যাকআপ") },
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

                }
            }

            KCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("অটো ব্যাকআপ", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("অটো ব্যাকআপ", fontWeight = FontWeight.SemiBold)
                            Text("নিজে নিজে, কোনো পরিবর্তন থাকলে", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoOn, onCheckedChange = { autoOn = it; AutoBackup.setEnabled(ctx, uid, it) })
                    }
                    Text("কত ঘণ্টা পর পর ব্যাকআপ", fontWeight = FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutoBackup.INTERVALS.forEach { h ->
                            FilterChip(
                                selected = hours == h, enabled = autoOn,
                                onClick = { hours = h; AutoBackup.setIntervalHours(ctx, uid, h) },
                                label = { Text("${h.toLong().bn()} ঘণ্টা") }
                            )
                        }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ব্যাকআপের নোটিফিকেশন", fontWeight = FontWeight.SemiBold)
                            Text("অটো ব্যাকআপ হলে বা না হলে জানাবে", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = notifyOn, enabled = autoOn, onCheckedChange = { on ->
                            notifyOn = on; AutoBackup.setNotify(ctx, uid, on)
                            if (on && !PromiseReminder.canNotify(ctx) && android.os.Build.VERSION.SDK_INT >= 33) {
                                askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        })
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
                            "প্রতি ${hours.toLong().bn()} ঘণ্টা পর, ব্যাটারি ঠিক থাকলে ও ${if (wifiOnly) "Wi-Fi" else "ইন্টারনেট"} পেলে ব্যাকআপ হয়। কোনো পরিবর্তন না থাকলে আপলোড হয় না। " +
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
                        BackupManager.download(db)
                        AutoBackup.markBaseline(ctx, uid)
                    }
                }) { Text("হ্যাঁ, ফিরিয়ে আনুন") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("বাতিল") } }
        )
    }
}
