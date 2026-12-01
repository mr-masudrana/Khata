package com.example.khata.ui

import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.khata.data.Account
import com.example.khata.data.GoogleAuth
import kotlinx.coroutines.launch

@Composable
fun MoreScreen(onProfile: () -> Unit, onBackup: () -> Unit, onSecurity: () -> Unit, onData: () -> Unit = {}, onHistory: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    val version = remember {
        try {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) { "" }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("আরও")

        // অ্যাপ পরিচিতি কার্ড
        KCard(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) { Text("খ", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 24.sp) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("খাতা", style = MaterialTheme.typography.titleLarge)
                    Text("আপনার বাকির হিসাব, নিরাপদে", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("অ্যাকাউন্ট", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 24.dp, bottom = 8.dp))
        KCard(Modifier.padding(horizontal = 16.dp), onClick = onProfile) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(Account.shownName(), 52.dp, Account.photoUrl)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(Account.shownName(), fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(Account.email ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("প্রোফাইল দেখুন/বদলান", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = { confirmLogout = true }) {
                    BtnIcon(Icons.AutoMirrored.Filled.Logout, Red)
                    Text("লগআউট", color = Red)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("ডাটা ও নিরাপত্তা", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 24.dp, bottom = 8.dp))
        KCard(Modifier.padding(horizontal = 16.dp)) {
            MoreRow(Icons.Default.Backup, "রিপোর্ট ও ব্যাকআপ", "PDF রিপোর্ট, ক্লাউড ব্যাকআপ ও রিস্টোর", onBackup)
            RowDivider()
            MoreRow(Icons.Default.TableChart, "Excel / CSV", "এক্সপোর্ট ও ইমপোর্ট", onData)
            RowDivider()
            MoreRow(Icons.Default.History, "পরিবর্তনের ইতিহাস", "কোন লেনদেন কখন বদলেছে বা মুছেছে", onHistory)
            RowDivider()
            MoreRow(Icons.Default.Lock, "নিরাপত্তা", "পিন ও ফিঙ্গারপ্রিন্ট লক", onSecurity)
        }

        Spacer(Modifier.height(24.dp))
        if (version.isNotEmpty()) {
            Text(
                "সংস্করণ $version", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
        Spacer(Modifier.height(24.dp))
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

@Composable
private fun MoreRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
