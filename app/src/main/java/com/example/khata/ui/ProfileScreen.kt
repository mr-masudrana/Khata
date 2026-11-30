package com.example.khata.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.khata.data.Account
import com.example.khata.data.Cloudinary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var nameField by remember { mutableStateOf(Account.name ?: "") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var msgIsError by remember { mutableStateOf(false) }

    fun run(ok: String, block: suspend () -> Unit) {
        scope.launch {
            busy = true; msg = null
            try { block(); msg = ok; msgIsError = false }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { msg = e.message ?: "ব্যর্থ হয়েছে"; msgIsError = true }
            finally { busy = false }
        }
    }

    val pick = rememberPhotoPicker { uri ->
        run("ছবি হালনাগাদ হয়েছে") { Account.updatePhoto(Cloudinary.upload(ctx, uri, "profile")) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("প্রোফাইল") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Avatar(Account.shownName(), 112.dp, Account.photoUrl)
                if (busy) CircularProgressIndicator(Modifier.size(112.dp), strokeWidth = 3.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = pick, enabled = !busy, shape = MaterialTheme.shapes.medium) { Text("ছবি বদলান") }
                if (Account.photoUrl != null) {
                    TextButton(enabled = !busy, onClick = { run("ছবি সরানো হয়েছে") { Account.updatePhoto(null) } }) {
                        Text("ছবি সরান", color = Red)
                    }
                }
            }
            if (!Cloudinary.configured) {
                Text("ছবি আপলোড এখনো সেটআপ করা হয়নি (README দেখুন)।",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center)
            }

            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = nameField, onValueChange = { nameField = it },
                label = { Text("নাম") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = Account.email ?: "", onValueChange = {},
                label = { Text("ইমেইল") }, singleLine = true, enabled = false,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { run("নাম হালনাগাদ হয়েছে") { Account.updateName(nameField) } },
                enabled = !busy && nameField.isNotBlank() && nameField.trim() != Account.name,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text("নাম সংরক্ষণ করুন", fontWeight = FontWeight.Bold) }

            msg?.let {
                Text(it, textAlign = TextAlign.Center,
                    color = if (msgIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            Text(
                "Google দিয়ে লগইন করলে নাম ও ছবি Google থেকে এসেছে; এখানে বদলালে শুধু খাতা অ্যাপে বদলাবে।",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
