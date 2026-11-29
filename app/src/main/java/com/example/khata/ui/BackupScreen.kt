package com.example.khata.ui

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.khata.data.*
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

private const val MIN_PASS = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(customers: List<PartyWithBalance>, suppliers: List<PartyWithBalance>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }

    var user by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Long?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    val passOk = pass.length >= MIN_PASS

    LaunchedEffect(user) {
        last = if (user != null) BackupManager.lastBackupOrNull() else null
    }

    // কাজ চালায়; বাতিল (CancellationException) গিলে ফেলে না, busy সবসময় শেষে false হয়
    fun launchOp(ok: String, block: suspend () -> Unit) = scope.launch {
        busy = true; msg = ""
        try { block(); msg = ok }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { msg = "ব্যর্থ: ${e.message}" }
        finally { busy = false }
        if (user != null) last = BackupManager.lastBackupOrNull()
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("রিপোর্ট ও ব্যাকআপ") },
            navigationIcon = { TextButton(onClick = onBack) { Text("পিছনে") } })
    }) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("PDF রিপোর্ট", style = MaterialTheme.typography.titleMedium)
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                launchOp("") {
                    // PDF তৈরি মেইন থ্রেডের বাইরে
                    val f = withContext(Dispatchers.IO) { PdfReport.summary(ctx, customers, suppliers) }
                    PdfReport.share(ctx, f)
                }
            }) { Text("সব হিসাবের PDF") }
            Text("একজনের আলাদা বিবরণ পেতে তার পাতায় গিয়ে উপরের \"PDF\" চাপুন।",
                style = MaterialTheme.typography.bodySmall)

            HorizontalDivider()
            Text("ক্লাউড ব্যাকআপ", style = MaterialTheme.typography.titleMedium)

            if (user == null) {
                Text("ব্যাকআপ নিতে Gmail দিয়ে লগইন করুন। নতুন ফোনে একই Gmail ও একই পাসফ্রেজ দিলে হিসাব ফিরিয়ে আনতে পারবেন।",
                    style = MaterialTheme.typography.bodySmall)
                Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        busy = true; msg = ""
                        try { user = GoogleAuth.signIn(activity); msg = "লগইন সফল" }
                        catch (e: GetCredentialCancellationException) { msg = "লগইন বাতিল করা হয়েছে" }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { msg = "ব্যর্থ: ${e.message}" }
                        finally { busy = false }
                    }
                }) { Text("Google দিয়ে লগইন") }
            } else {
                Text("লগইন: ${user?.email}")
                Text(last?.let { "সর্বশেষ ব্যাকআপ: " + SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("bn")).format(Date(it)) }
                    ?: "এখনো ব্যাকআপ নেই")

                OutlinedTextField(
                    value = pass, onValueChange = { pass = it },
                    label = { Text("ব্যাকআপ পাসফ্রেজ (কমপক্ষে ${MIN_PASS.toLong().bn()} অক্ষর)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                Text("ডাটা এই পাসফ্রেজ দিয়ে এনক্রিপ্ট হয়ে ক্লাউডে যায়। পাসফ্রেজ ভুলে গেলে ব্যাকআপ ফেরানো সম্ভব নয়।",
                    style = MaterialTheme.typography.bodySmall)

                Button(enabled = !busy && passOk, modifier = Modifier.fillMaxWidth(),
                    onClick = { launchOp("ব্যাকআপ সম্পন্ন") { BackupManager.upload(db, pass.toCharArray()) } }) {
                    Text("এখনই ব্যাকআপ নিন")
                }
                OutlinedButton(enabled = !busy && passOk, modifier = Modifier.fillMaxWidth(),
                    onClick = { confirmRestore = true }) { Text("ব্যাকআপ থেকে ফিরিয়ে আনুন") }
                TextButton(enabled = !busy, onClick = {
                    launchOp("লগআউট হয়েছে") { GoogleAuth.signOut(ctx); user = null; pass = "" }
                }) { Text("লগআউট") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (msg.isNotEmpty()) Text(msg)
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("নিশ্চিত?") },
            text = { Text("এই ফোনের বর্তমান সব হিসাব মুছে ব্যাকআপের ডাটা বসানো হবে।") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    launchOp("রিস্টোর সম্পন্ন") { BackupManager.download(db, pass.toCharArray()) }
                }) { Text("হ্যাঁ, ফিরিয়ে আনুন") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("বাতিল") } }
        )
    }
}
