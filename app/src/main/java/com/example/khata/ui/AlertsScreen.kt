package com.example.khata.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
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
fun AlertsScreen(alerts: List<DueAlert>, onOpenParty: (Long) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var canNotify by remember { mutableStateOf(PromiseReminder.canNotify(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canNotify = it }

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
            if (alerts.isEmpty()) {
                item {
                    EmptyState(Icons.Default.Notifications, "কোনো নোটিফিকেশন নেই",
                        "প্রতিশ্রুত তারিখ এলে বা কারো বাকি ${DueAlerts.OLD_DEBT_DAYS} দিনের বেশি হলে এখানে দেখাবে")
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
