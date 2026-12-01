package com.example.khata.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.draw.clip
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
import com.example.khata.data.GoogleAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    var nameField by remember { mutableStateOf("") }
    var confirmLogout by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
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

    if (viewing) {
        Account.photoUrl?.takeIf { it.isNotBlank() }?.let { url ->
            PhotoViewer(url, Account.shownName()) { viewing = false }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("প্রোফাইল") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "আরও অপশন")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("নাম পরিবর্তন") },
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                enabled = !busy,
                                onClick = { menuOpen = false; nameField = Account.name ?: Account.shownName(); editingName = true }
                            )
                            DropdownMenuItem(
                                text = { Text("ছবি পরিবর্তন") },
                                leadingIcon = { Icon(Icons.Default.CameraAlt, null) },
                                enabled = !busy,
                                onClick = { menuOpen = false; pick() }
                            )
                            if (!Account.photoUrl.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text("ছবি সরান", color = Red) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = Red) },
                                    enabled = !busy,
                                    onClick = { menuOpen = false; run("ছবি সরানো হয়েছে") { Account.updatePhoto(null) } }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("লগআউট", color = Red) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null, tint = Red) },
                                onClick = { menuOpen = false; confirmLogout = true }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                // ছবি থাকলে ট্যাপে বড় করে দেখায়; না থাকলে ছবি বাছাই খোলে
                Box(
                    Modifier.clip(CircleShape).clickable(enabled = !busy) {
                        if (Account.photoUrl.isNullOrBlank()) pick() else viewing = true
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Avatar(Account.shownName(), 112.dp, Account.photoUrl)
                }
                if (busy) CircularProgressIndicator(Modifier.size(112.dp), strokeWidth = 3.dp)
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .clickable(enabled = !busy) { pick() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.CameraAlt, "ছবি বদলান", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary) }
            }
            if (!Account.photoUrl.isNullOrBlank()) {
                Text("ছবি বড় করে দেখতে ট্যাপ করুন", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!Cloudinary.configured) {
                Text("ছবি আপলোড এখনো সেটআপ করা হয়নি (README দেখুন)।",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center)
            }

            Text(Account.shownName(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Account.email?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }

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

    if (editingName) {
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text("নাম পরিবর্তন") },
            text = {
                OutlinedTextField(
                    value = nameField, onValueChange = { nameField = it },
                    label = { Text("নাম") }, singleLine = true,
                    shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameField.isNotBlank() && nameField.trim() != Account.name,
                    onClick = {
                        editingName = false
                        val n = nameField
                        run("নাম হালনাগাদ হয়েছে") { Account.updateName(n) }
                    }
                ) { Text("সংরক্ষণ") }
            },
            dismissButton = { TextButton(onClick = { editingName = false }) { Text("বাতিল") } }
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("লগআউট করবেন?") },
            text = { Text("আবার লগইন না করা পর্যন্ত অ্যাপ ব্যবহার করা যাবে না। এই ফোনের হিসাব মুছবে না।") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    scope.launch { runCatching { GoogleAuth.signOut(ctx) } }
                }) { Text("লগআউট", color = Red) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("বাতিল") } }
        )
    }
}
