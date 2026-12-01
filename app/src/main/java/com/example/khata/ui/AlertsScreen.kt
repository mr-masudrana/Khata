package com.example.khata.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.text.font.FontWeight as FW
import com.example.khata.data.AppNotif
import com.example.khata.data.AppNotifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.khata.data.AlertKind
import com.example.khata.data.DueAlert
import com.example.khata.data.DueAlerts
import com.example.khata.data.PromiseReminder

/** হোমের ঘণ্টা-আইকনের পাতা: প্রতিশ্রুত তারিখ আজ/পেরিয়ে গেছে, এবং এক মাসের বেশি বাকি এমন কাস্টমার */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(
    alerts: List<DueAlert>,
    notifs: List<AppNotif> = emptyList(),
    onOpenParty: (Long) -> Unit,
    onOpenBackup: () -> Unit = {},
    onClearNotifs: () -> Unit = {},
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var canNotify by remember { mutableStateOf(PromiseReminder.canNotify(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canNotify = it }

    // পাতা খোলার মুহূর্তে কোনগুলো অপঠিত ছিল তা মনে রাখি (নীল ফোঁটার জন্য); তারপর সব পড়া-হিসেবে চিহ্নিত
    val unreadAtOpen = remember { notifs.filter { !it.read }.map { it.id }.toSet() }
    LaunchedEffect(Unit) { AppNotifications.markAllRead(ctx) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("নোটিফিকেশন") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!canNotify && Build.VERSION.SDK_INT >= 33) {
                item {
                    KCard {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("ফোনে নোটিফিকেশন পেতে অনুমতি দিন", fontWeight = FontWeight.SemiBold)
                            Text("অ্যাপ বন্ধ থাকলেও সকালে প্রতিশ্রুত তারিখ ও পুরনো বাকির খবর পাবেন।",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp))
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }, shape = MaterialTheme.shapes.medium) {
                                Text("অনুমতি দিন")
                            }
                        }
                    }
                }
            }
            if (notifs.isNotEmpty()) {
                item(key = "sys_header") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("অ্যাপের খবর", style = MaterialTheme.typography.titleSmall, fontWeight = FW.SemiBold,
                            modifier = Modifier.weight(1f).padding(start = 4.dp))
                        TextButton(onClick = onClearNotifs) { Text("সব মুছুন") }
                    }
                }
                items(notifs, key = { "n_${it.id}" }) { n ->
                    val (icon, tint) = when (n.kind) {
                        AppNotifications.BACKUP_OK -> Icons.Default.Backup to Green
                        AppNotifications.BACKUP_PROBLEM -> Icons.Default.CloudOff to Red
                        AppNotifications.UPDATE_AVAILABLE -> Icons.Default.SystemUpdate to MaterialTheme.colorScheme.primary
                        else -> Icons.Default.CheckCircle to Green
                    }
                    val link = n.url?.takeIf { n.kind == AppNotifications.UPDATE_AVAILABLE && it.startsWith("https://") }
                    val action: (() -> Unit)? = when {
                        link != null -> fun() { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
                        n.kind == AppNotifications.BACKUP_OK || n.kind == AppNotifications.BACKUP_PROBLEM -> onOpenBackup
                        else -> null
                    }
                    val row: @Composable ColumnScope.() -> Unit = {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(n.title, fontWeight = FW.SemiBold, modifier = Modifier.weight(1f, fill = false))
                                    if (n.id in unreadAtOpen) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                    }
                                }
                                Text(n.body, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                Text("${dayLabel(n.ts)}, ${timeLabel(n.ts)}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    if (action != null) KCard(onClick = action, content = row) else KCard(content = row)
                }
                if (alerts.isNotEmpty()) item(key = "due_header") {
                    Text("বাকি ও প্রতিশ্রুতি", style = MaterialTheme.typography.titleSmall, fontWeight = FW.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                }
            }
            if (alerts.isEmpty() && notifs.isEmpty()) {
                item {
                    EmptyState(Icons.Default.Notifications, "কোনো নোটিফিকেশন নেই",
                        "প্রতিশ্রুত তারিখ, পুরনো বাকি, অটো ব্যাকআপ ও অ্যাপ আপডেটের খবর এখানে দেখাবে")
                }
            }
            items(alerts, key = { "${it.kind}_${it.partyId}" }) { a ->
                val (msg, tint) = when (a.kind) {
                    AlertKind.PROMISE_TODAY -> "আজ পরিশোধের কথা ছিল" to MaterialTheme.colorScheme.primary
                    AlertKind.PROMISE_OVERDUE -> "প্রতিশ্রুত তারিখ ${a.days.toLong().bn()} দিন আগে পেরিয়ে গেছে" to Red
                    AlertKind.OLD_DEBT -> "${a.days.toLong().bn()} দিন ধরে বাকি আছে (এক মাসের বেশি)" to Red
                }
                KCard(onClick = { onOpenParty(a.partyId) }) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(a.name, 46.dp, a.photoUrl)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = tint)
                        }
                        Text(a.balance.taka(), color = Green, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
