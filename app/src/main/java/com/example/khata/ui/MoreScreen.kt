package com.example.khata.ui

import androidx.compose.material.icons.filled.Backup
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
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

@Composable
fun MoreScreen(noteCount: Int = 0, onNotes: () -> Unit = {}, onProfile: () -> Unit, onAbout: () -> Unit = {}, onBackup: () -> Unit, onSecurity: () -> Unit, onData: () -> Unit = {}, onHistory: () -> Unit = {}) {
    val ctx = LocalContext.current
    val version = remember {
        try {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) { "" }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("আরও")

        Spacer(Modifier.height(4.dp))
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
                }
            }
        }

        // কার্ড-গ্রিড: এক লাইনে দুটি
        val tiles = listOf(
            MoreTileData(Icons.Default.Lightbulb, "নোট",
                if (noteCount > 0) "${noteCount.toLong().bn()} টি নোট" else "আইডিয়া ও চেকলিস্ট", onNotes),
            MoreTileData(Icons.Default.Lock, "নিরাপত্তা", "পিন ও ফিঙ্গারপ্রিন্ট লক", onSecurity),
            MoreTileData(Icons.Default.Backup, "ব্যাকআপ", "ক্লাউড ব্যাকআপ ও রিস্টোর", onBackup),
            MoreTileData(Icons.Default.TableChart, "PDF / Excel / CSV", "রিপোর্ট, এক্সপোর্ট ও ইমপোর্ট", onData),
            MoreTileData(Icons.Default.History, "পরিবর্তনের ইতিহাস", "নতুন, বদল ও মোছার লগ", onHistory),
            MoreTileData(Icons.Default.Info, "অ্যাপ সম্পর্কে", "ডেভেলপার, সংস্করণ ও আপডেট", onAbout)
        )
        Spacer(Modifier.height(20.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            tiles.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { t -> MoreTile(t, Modifier.weight(1f).fillMaxHeight()) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))   // বেজোড় হলে ফাঁকা ঘর
                }
            }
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
}

private class MoreTileData(val icon: ImageVector, val title: String, val subtitle: String, val onClick: () -> Unit)

@Composable
private fun MoreTile(t: MoreTileData, modifier: Modifier) {
    KCard(modifier, onClick = t.onClick) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) { Icon(t.icon, null, tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(12.dp))
            Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(t.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}
