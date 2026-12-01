package com.example.khata.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.khata.BuildConfig
import com.example.khata.data.AppInfo
import com.example.khata.data.PromiseReminder
import com.example.khata.data.UpdateChecker
import kotlinx.coroutines.launch

/** অ্যাপ সম্পর্কে: সংস্করণ, ডেভেলপারের তথ্য ও আপডেট */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var autoOn by remember { mutableStateOf(UpdateChecker.enabled(ctx)) }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateChecker.Result?>(null) }

    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {   // অনুমতি না দিলে নোটিফিকেশন আসবে না — তাই সুইচও বন্ধ দেখাই
            autoOn = false
            UpdateChecker.setEnabled(ctx, false)
        }
    }

    fun open(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("অ্যাপ সম্পর্কে") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            // অ্যাপ পরিচিতি
            Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) { Text("খ", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 36.sp) }
                Spacer(Modifier.height(12.dp))
                Text("খাতা", style = MaterialTheme.typography.headlineMedium)
                Text(AppInfo.TAGLINE, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text("সংস্করণ ${BuildConfig.VERSION_NAME} (বিল্ড ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // ডেভেলপার
            SectionLabel("ডেভেলপার")
            KCard(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(AppInfo.DEVELOPER_NAME, 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(AppInfo.DEVELOPER_NAME, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(AppInfo.DEVELOPER_ROLE, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val contacts = buildList<Triple<ImageVector, String, () -> Unit>> {
                    if (AppInfo.DEVELOPER_EMAIL.isNotBlank()) add(Triple(Icons.Default.Email, AppInfo.DEVELOPER_EMAIL, { open("mailto:${AppInfo.DEVELOPER_EMAIL}") }))
                    if (AppInfo.DEVELOPER_PHONE.isNotBlank()) add(Triple(Icons.Default.Call, AppInfo.DEVELOPER_PHONE, { open("tel:${AppInfo.DEVELOPER_PHONE}") }))
                    if (AppInfo.DEVELOPER_WEBSITE.isNotBlank()) add(Triple(Icons.Default.Language, AppInfo.DEVELOPER_WEBSITE, { open(AppInfo.DEVELOPER_WEBSITE) }))
                }
                contacts.forEach { (icon, text, onClick) ->
                    RowDivider(16.dp)
                    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(14.dp))
                        Text(text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // আপডেট
            Spacer(Modifier.height(16.dp))
            SectionLabel("আপডেট")
            KCard(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("আপডেটের নোটিফিকেশন", fontWeight = FontWeight.SemiBold)
                        Text("নতুন সংস্করণ এলে ফোনে জানানো হবে", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = autoOn, enabled = UpdateChecker.configured, onCheckedChange = { on ->
                        autoOn = on
                        UpdateChecker.setEnabled(ctx, on)
                        if (on && !PromiseReminder.canNotify(ctx) && Build.VERSION.SDK_INT >= 33) {
                            askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    })
                }
                RowDivider(16.dp)
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                checking = true; result = null
                                result = UpdateChecker.check()
                                (result as? UpdateChecker.Result.Available)?.let { UpdateChecker.recordAvailable(ctx, it.release) }
                                checking = false
                            }
                        },
                        enabled = !checking,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("এখনই আপডেট খুঁজুন")
                    }
                    when (val r = result) {
                        null -> if (!UpdateChecker.configured) {
                            Text("আপডেট-চেক সেটআপ করা নেই (GitHub রিপোজিটরি জানা নেই)।",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp))
                        }
                        is UpdateChecker.Result.NotConfigured -> Text("আপডেট-চেক সেটআপ করা নেই।",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                        is UpdateChecker.Result.UpToDate -> Text("আপনি সর্বশেষ সংস্করণ ব্যবহার করছেন।",
                            color = Green, modifier = Modifier.padding(top = 10.dp))
                        is UpdateChecker.Result.Failed -> Text(r.message, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 10.dp))
                        is UpdateChecker.Result.Available -> {
                            Text("নতুন সংস্করণ ${r.release.version} পাওয়া গেছে", fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                            if (r.release.notes.isNotBlank()) {
                                Text(r.release.notes, style = MaterialTheme.typography.bodySmall, maxLines = 6,
                                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp))
                            }
                            Button(
                                onClick = { open(r.release.apkUrl ?: r.release.pageUrl) },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            ) { Text("ডাউনলোড করুন") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, bottom = 8.dp))
}
