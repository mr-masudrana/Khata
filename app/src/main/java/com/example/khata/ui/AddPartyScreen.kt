package com.example.khata.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * কন্টাক্টের ছবি অ্যাপের ক্যাশে কপি করে ফাইল-Uri ফেরত দেয় (কন্টাক্টের Uri স্থায়ী নয়)।
 * ছবি না থাকলে null। পড়ার অনুমতি না থাকলে SecurityException ছোড়ে — ডাকনেওয়ালা তখন অনুমতি চেয়ে আবার চেষ্টা করে।
 */
private fun copyContactPhoto(ctx: Context, photoUri: String?): Uri? {
    if (photoUri.isNullOrBlank()) return null
    return try {
        ctx.contentResolver.openInputStream(Uri.parse(photoUri))?.use { input ->
            val dir = File(ctx.cacheDir, "contact_photos").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
            dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }   // পুরনো কপি জমে না থাকুক
            val f = File(dir, "c_${System.currentTimeMillis()}.img")
            f.outputStream().use { input.copyTo(it) }
            if (f.length() == 0L) { f.delete(); null } else Uri.fromFile(f)
        }
    } catch (e: SecurityException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPartyScreen(isSupplier: Boolean, onSave: (String, String?, Uri?) -> Unit, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<Uri?>(null) }          // বাছা/কন্টাক্টের ছবি (সংরক্ষণের সময় আপলোড হয়)
    var photoFromContact by remember { mutableStateOf(false) }
    var pendingPhotoUri by remember { mutableStateOf<String?>(null) }   // অনুমতির অপেক্ষায় থাকা কন্টাক্ট-ছবি
    val ctx = LocalContext.current

    fun applyContactPhoto(uriStr: String?) {
        val copied = try { copyContactPhoto(ctx, uriStr) } catch (e: SecurityException) {
            pendingPhotoUri = uriStr; return
        }
        when {
            copied != null -> { photo = copied; photoFromContact = true }
            photoFromContact -> { photo = null; photoFromContact = false }   // নতুন কন্টাক্টের ছবি নেই — আগের কন্টাক্টের ছবি সরাই
        }
    }

    // কন্টাক্ট-ছবি সরাসরি না পড়া গেলে (কিছু ফোনে) একবার অনুমতি চাই
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val u = pendingPhotoUri; pendingPhotoUri = null
        if (granted && u != null) applyContactPhoto(u)
    }

    val pickPhoto = rememberPhotoPicker { uri -> photo = uri; photoFromContact = false }

    // কন্টাক্ট বাছাই: সিস্টেমের পিকার খোলে, তাই নাম/নম্বরের জন্য পুরো কন্টাক্টের অনুমতি লাগে না
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode != Activity.RESULT_OK || uri == null) return@rememberLauncherForActivityResult
        try {
            var photoStr: String? = null
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)?.trim().orEmpty()
                    phone = c.getString(1).orEmpty().filter { it.isDigit() || it == '+' }
                    photoStr = c.getString(2) ?: c.getString(3)
                }
            }
            applyContactPhoto(photoStr)       // কন্টাক্টে ছবি থাকলে নিজে থেকেই যুক্ত হয়
        } catch (e: Exception) {
            Toast.makeText(ctx, "কন্টাক্ট পড়া যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    // সরাসরি পড়া না গেলে অনুমতি চাওয়া (ডায়ালগ ছাড়াই সিস্টেম প্রম্পট)
    LaunchedEffect(pendingPhotoUri) {
        if (pendingPhotoUri != null) askContacts.launch(Manifest.permission.READ_CONTACTS)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (isSupplier) "নতুন সাপ্লায়ার" else "নতুন কাস্টমার") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(Modifier.align(Alignment.CenterHorizontally), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clickable { pickPhoto() }) { Avatar(name.ifBlank { "?" }, 84.dp, photo?.toString()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pickPhoto() }) {
                        Icon(Icons.Default.PhotoCamera, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (photo == null) "ছবি যোগ করুন" else "ছবি বদলান")
                    }
                    if (photo != null) {
                        TextButton(onClick = { photo = null; photoFromContact = false }) { Text("সরান") }
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    try {
                        pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                    } catch (e: Exception) {
                        Toast.makeText(ctx, "কন্টাক্ট অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Contacts, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("কন্টাক্ট থেকে নিন")
            }
            OutlinedTextField(name, { name = it }, label = { Text("নাম") },
                singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it }, label = { Text("ফোন নম্বর (ঐচ্ছিক)") },
                singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            Button(
                onClick = { onSave(name, phone, photo) },
                enabled = name.isNotBlank(),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text("সংরক্ষণ করুন", fontWeight = FontWeight.Bold) }
        }
    }
}
