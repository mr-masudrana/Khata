package com.example.khata.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.khata.data.CashEntry
import com.example.khata.data.TxType
import com.example.khata.data.TxnWithParty

@Composable
fun TransactionsScreen(
    txns: List<TxnWithParty>,
    cash: List<CashEntry>,
    onOpenParty: (Long) -> Unit,
    onAddCash: (Boolean, Long, String?) -> Unit
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var dialogSale by remember { mutableStateOf<Boolean?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("লেনদেন")
        SegmentedTabs(listOf("বাকির লেনদেন", "আজকের ক্যাশবক্স"), mode, { mode = it }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(12.dp))

        if (mode == 0) {
            ChipRow(listOf("সব", "দিলাম", "পেলাম"), filter, { filter = it }, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            val filtered = remember(txns, filter) {
                when (filter) {
                    1 -> txns.filter { it.type == TxType.GAVE }
                    2 -> txns.filter { it.type == TxType.GOT }
                    else -> txns
                }
            }
            val groups = remember(filtered) { filtered.groupBy { dayLabel(it.date) } }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyState(Icons.AutoMirrored.Filled.List, "কোনো লেনদেন নেই",
                            "কাস্টমার বা সরবরাহকারীর খাতায় দিলাম/পেলাম যোগ করলে এখানে দেখা যাবে")
                    }
                }
                groups.forEach { (label, list) ->
                    item(key = label) {
                        Column {
                            Text(
                                label, style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp)
                            )
                            KCard {
                                list.forEachIndexed { i, t ->
                                    if (i > 0) RowDivider()
                                    TxnRow(t) { onOpenParty(t.partyId) }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val sales = cash.filter { it.isSale }.sumOf { it.amount }
            val expenses = cash.filter { !it.isSale }.sumOf { it.amount }
            val net = sales - expenses
            KCard(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    StatColumn("বিক্রি", sales.taka(), Green, Modifier.weight(1f))
                    StatColumn("খরচ", expenses.taka(), Red, Modifier.weight(1f))
                    StatColumn("লাভ/ক্ষতি", net.takaSigned(), if (net >= 0) Green else Red, Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { dialogSale = true },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = androidx.compose.ui.graphics.Color.White)
                ) { Text("+ বিক্রি", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { dialogSale = false },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = androidx.compose.ui.graphics.Color.White)
                ) { Text("− খরচ", fontWeight = FontWeight.Bold) }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
            ) {
                if (cash.isEmpty()) {
                    item {
                        EmptyState(Icons.Default.ShoppingCart, "আজ কোনো এন্ট্রি নেই",
                            "উপরের বোতাম দিয়ে আজকের বিক্রি বা খরচ লিখুন")
                    }
                } else {
                    item {
                        KCard {
                            cash.forEachIndexed { i, e ->
                                if (i > 0) RowDivider(16.dp)
                                CashRow(e)
                            }
                        }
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
private fun CashRow(e: CashEntry) {
    val tint = if (e.isSale) Green else Red
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text(if (e.isSale) "+" else "−", color = tint, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (e.isSale) "বিক্রি" else "খরচ", fontWeight = FontWeight.SemiBold)
            e.note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(e.amount.taka(), color = tint, fontWeight = FontWeight.Bold)
            Text(timeLabel(e.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
