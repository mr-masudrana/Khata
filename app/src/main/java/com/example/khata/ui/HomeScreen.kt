package com.example.khata.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.khata.data.Account
import com.example.khata.data.CashEntry
import com.example.khata.data.PartyWithBalance
import com.example.khata.data.TxnWithParty
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..11 -> "শুভ সকাল"
    in 12..15 -> "শুভ দুপুর"
    in 16..17 -> "শুভ বিকাল"
    in 18..19 -> "শুভ সন্ধ্যা"
    else -> "শুভ রাত্রি"
}

@Composable
fun HomeScreen(
    customers: List<PartyWithBalance>,
    suppliers: List<PartyWithBalance>,
    cash: List<CashEntry>,
    recent: List<TxnWithParty>,
    onOpenParty: (Long) -> Unit,
    onAddParty: (Boolean) -> Unit,
    onAddCash: (Boolean, Long, String?) -> Unit,
    onSeeTxns: () -> Unit,
    onSeeParties: () -> Unit,
    onOpenProfile: () -> Unit,
    alertCount: Int = 0,
    onOpenAlerts: () -> Unit = {}
) {
    val all = remember(customers, suppliers) { customers + suppliers }
    val toReceive = all.filter { it.balance > 0 }.sumOf { it.balance }
    val toPay = all.filter { it.balance < 0 }.sumOf { -it.balance }
    val sales = cash.filter { it.isSale }.sumOf { it.amount }
    val expenses = cash.filter { !it.isSale }.sumOf { it.amount }
    val net = sales - expenses
    val topReceivable = remember(all) { all.filter { it.balance > 0 }.sortedByDescending { it.balance }.take(3) }
    var dialogSale by remember { mutableStateOf<Boolean?>(null) }
    val netShown = animatedLong(toReceive - toPay)
    val receiveShown = animatedLong(toReceive)
    val payShown = animatedLong(toPay)
    val dateText = remember { SimpleDateFormat("EEEE, d MMMM", Locale("bn")).format(Date()) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            ScreenHeader(
                title = "${greeting()}, ${Account.shownName().substringBefore(' ')}",
                subtitle = dateText
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenAlerts) {
                        BadgedBox(badge = {
                            if (alertCount > 0) Badge { Text(if (alertCount > 99) "৯৯+" else alertCount.toLong().bn()) }
                        }) { Icon(Icons.Default.Notifications, contentDescription = "নোটিফিকেশন") }
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.clip(CircleShape).clickable(onClick = onOpenProfile)) {
                        Avatar(Account.shownName(), 46.dp, Account.photoUrl)
                    }
                }
            }
        }

        // মূল সারসংক্ষেপ কার্ড
        item {
            Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1B7F4B), Color(0xFF0D5A33))))
                    .drawBehind {
                        drawCircle(Color.White.copy(alpha = 0.07f), radius = size.height * 0.75f,
                            center = Offset(size.width * 0.95f, -size.height * 0.1f))
                        drawCircle(Color.White.copy(alpha = 0.05f), radius = size.height * 0.45f,
                            center = Offset(size.width * 0.08f, size.height * 1.05f))
                    }
                    .padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("মোট নিট হিসাব", color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.AccountBalanceWallet, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                    }
                    Text(netShown.takaSigned(), color = Color.White, style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroStat("আমি পাব", receiveShown, Icons.Default.ArrowDownward, Modifier.weight(1f))
                        HeroStat("আমি দেব", payShown, Icons.Default.ArrowUpward, Modifier.weight(1f))
                    }
                }
            }
        }

        // দ্রুত কাজ
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)) {
                QuickAction("বিক্রি", Green, Modifier.weight(1f), { dialogSale = true }) {
                    Icon(Icons.Default.TrendingUp, null, tint = Green)
                }
                QuickAction("খরচ", Red, Modifier.weight(1f), { dialogSale = false }) {
                    Icon(Icons.Default.TrendingDown, null, tint = Red)
                }
                QuickAction("নতুন কাস্টমার", MaterialTheme.colorScheme.primary, Modifier.weight(1f), { onAddParty(false) }) {
                    Icon(Icons.Default.PersonAdd, null, tint = MaterialTheme.colorScheme.primary)
                }
                QuickAction("নতুন সাপ্লায়ার", MaterialTheme.colorScheme.primary, Modifier.weight(1f), { onAddParty(true) }) {
                    Icon(Icons.Default.Storefront, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (all.isEmpty()) {
            item {
                KCard(Modifier.padding(horizontal = 16.dp)) {
                    EmptyState(Icons.Default.Person, "খাতা এখনো খালি", "প্রথম কাস্টমার যোগ করে বাকির হিসাব শুরু করুন")
                    Button(
                        onClick = { onAddParty(false) },
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 24.dp)
                    ) { BtnIcon(Icons.Default.PersonAdd); Text("কাস্টমার যোগ করুন") }
                }
            }
        }

        // আজকের ক্যাশবক্স
        item { SectionHeader("আজকের ক্যাশবক্স", "বিস্তারিত", onSeeTxns) }
        item {
            KCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    StatColumn("বিক্রি", sales.taka(), Green, Modifier.weight(1f))
                    StatColumn("খরচ", expenses.taka(), Red, Modifier.weight(1f))
                    StatColumn("লাভ/ক্ষতি", net.takaSigned(), if (net >= 0) Green else Red, Modifier.weight(1f))
                }
            }
        }

        // সবচেয়ে বেশি পাওনা
        if (topReceivable.isNotEmpty()) {
            item { SectionHeader("সবচেয়ে বেশি পাওনা", "সব দেখুন", onSeeParties) }
            item {
                KCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    topReceivable.forEachIndexed { i, p ->
                        if (i > 0) RowDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenParty(p.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(p.name, 40.dp, p.photoUrl)
                            Spacer(Modifier.width(12.dp))
                            Text(p.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.balance.taka(), color = Green, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // সাম্প্রতিক লেনদেন
        if (recent.isNotEmpty()) {
            item { SectionHeader("সাম্প্রতিক লেনদেন", "সব দেখুন", onSeeTxns) }
            item {
                KCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    recent.take(5).forEachIndexed { i, t ->
                        if (i > 0) RowDivider()
                        TxnRow(t) { onOpenParty(t.partyId) }
                    }
                }
            }
        }
    }

    dialogSale?.let { sale ->
        AmountDialog(
            title = if (sale) "বিক্রি" else "খরচ",
            onDismiss = { dialogSale = null },
            onConfirm = { amt, note, _ -> onAddCash(sale, amt, note); dialogSale = null }
        )
    }
}

@Composable
private fun HeroStat(label: String, amount: Long, icon: ImageVector, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f)).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(2.dp))
        Text(amount.taka(), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickAction(
    label: String,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { icon() }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}
