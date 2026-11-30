package com.example.khata.ui

import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.khata.data.CashEntry
import com.example.khata.data.TxType
import com.example.khata.data.TxnWithParty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TransactionsScreen(
    txns: List<TxnWithParty>,
    allCash: List<CashEntry>,
    onOpenParty: (Long) -> Unit,
    onAddCash: (Boolean, Long, String?) -> Unit
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var dialogSale by remember { mutableStateOf<Boolean?>(null) }
    val df = rememberDateFilter()
    val cdf = rememberDateFilter(initialPreset = 1)        // ক্যাশবক্স আগের মতোই প্রথমে "আজ" দেখায়
    var cashFilter by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("লেনদেন")
        SegmentedTabs(listOf("বাকির লেনদেন", "ক্যাশবক্স"), mode, { mode = it }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(12.dp))

        if (mode == 0) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterDropdown(
                    "ধরন",
                    listOf(
                        FilterOption("সব", Icons.Default.FilterList),
                        FilterOption("দিলাম", Icons.Default.ArrowUpward),
                        FilterOption("পেলাম", Icons.Default.ArrowDownward)
                    ),
                    filter, { filter = it }
                )
                DateFilterBar(df)
            }
            Spacer(Modifier.height(8.dp))
            val filtered = remember(txns, filter, df.preset, df.from, df.to) {
                txns.filter {
                    (filter == 0 || (filter == 1 && it.type == TxType.GAVE) || (filter == 2 && it.type == TxType.GOT)) &&
                        df.matches(it.date)
                }
            }
            val groups = remember(filtered) { filtered.groupBy { dayLabel(it.date) } }
            val gaveTotal = filtered.filter { it.type == TxType.GAVE }.sumOf { it.amount }
            val gotTotal = filtered.filter { it.type == TxType.GOT }.sumOf { it.amount }
            val typeLabel = listOf("সব লেনদেন", "শুধু দিলাম", "শুধু পেলাম")[filter]

            // তালিকা (তারিখ ও ধরন ফিল্টার করা) থেকে PDF বানিয়ে প্রিন্ট বা শেয়ার
            fun export(print: Boolean) {
                scope.launch {
                    try {
                        val file = withContext(Dispatchers.IO) { PdfReport.transactions(ctx, filtered, df.label(), typeLabel) }
                        if (print) PdfReport.print(ctx, file, "লেনদেনের রিপোর্ট") else PdfReport.share(ctx, file)
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { Toast.makeText(ctx, "ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isNotEmpty()) {
                    item {
                        KCard {
                            Column(Modifier.padding(16.dp)) {
                                Row(Modifier.fillMaxWidth()) {
                                    StatColumn("দিলাম", gaveTotal.taka(), Red, Modifier.weight(1f))
                                    StatColumn("পেলাম", gotTotal.taka(), Green, Modifier.weight(1f))
                                    StatColumn("লেনদেন", filtered.size.toLong().bn(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { export(true) }, modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.medium) { BtnIcon(Icons.Default.Print); Text("প্রিন্ট") }
                                    OutlinedButton(onClick = { export(false) }, modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.medium) { BtnIcon(Icons.Default.PictureAsPdf); Text("PDF শেয়ার") }
                                }
                            }
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item {
                        EmptyState(Icons.AutoMirrored.Filled.List, "কোনো লেনদেন নেই",
                            if (txns.isEmpty()) "কাস্টমার বা সাপ্লায়ারের খাতায় দিলাম/পেলাম যোগ করলে এখানে দেখা যাবে"
                            else "এই ফিল্টারে কোনো লেনদেন মেলেনি — অন্য সময় বা ধরন বাছুন")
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
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterDropdown(
                    "ধরন",
                    listOf(
                        FilterOption("সব", Icons.Default.FilterList),
                        FilterOption("বিক্রি", Icons.Default.TrendingUp),
                        FilterOption("খরচ", Icons.Default.TrendingDown)
                    ),
                    cashFilter, { cashFilter = it }
                )
                DateFilterBar(cdf)
            }
            Spacer(Modifier.height(8.dp))

            val cashShown = remember(allCash, cashFilter, cdf.preset, cdf.from, cdf.to) {
                allCash.filter {
                    (cashFilter == 0 || (cashFilter == 1 && it.isSale) || (cashFilter == 2 && !it.isSale)) &&
                        cdf.matches(it.date)
                }
            }
            val cashGroups = remember(cashShown) { cashShown.groupBy { dayLabel(it.date) } }
            val sales = cashShown.filter { it.isSale }.sumOf { it.amount }
            val expenses = cashShown.filter { !it.isSale }.sumOf { it.amount }
            val net = sales - expenses
            val cashTypeLabel = listOf("বিক্রি ও খরচ", "শুধু বিক্রি", "শুধু খরচ")[cashFilter]

            fun exportCash(print: Boolean) {
                scope.launch {
                    try {
                        val file = withContext(Dispatchers.IO) { PdfReport.cash(ctx, cashShown, cdf.label(), cashTypeLabel) }
                        if (print) PdfReport.print(ctx, file, "ক্যাশবক্সের রিপোর্ট") else PdfReport.share(ctx, file)
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { Toast.makeText(ctx, "ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { dialogSale = true },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = androidx.compose.ui.graphics.Color.White)
                ) { BtnIcon(Icons.Default.TrendingUp); Text("বিক্রি", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { dialogSale = false },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = androidx.compose.ui.graphics.Color.White)
                ) { BtnIcon(Icons.Default.TrendingDown); Text("খরচ", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    KCard {
                        Column(Modifier.padding(16.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                StatColumn("বিক্রি", sales.taka(), Green, Modifier.weight(1f))
                                StatColumn("খরচ", expenses.taka(), Red, Modifier.weight(1f))
                                StatColumn("লাভ/ক্ষতি", net.takaSigned(), if (net >= 0) Green else Red, Modifier.weight(1f))
                            }
                            if (cashShown.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { exportCash(true) }, modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.medium) { BtnIcon(Icons.Default.Print); Text("প্রিন্ট") }
                                    OutlinedButton(onClick = { exportCash(false) }, modifier = Modifier.weight(1f),
                                        shape = MaterialTheme.shapes.medium) { BtnIcon(Icons.Default.PictureAsPdf); Text("PDF শেয়ার") }
                                }
                            }
                        }
                    }
                }
                if (cashShown.isEmpty()) {
                    item {
                        EmptyState(Icons.Default.ShoppingCart, "কোনো এন্ট্রি নেই",
                            if (allCash.isEmpty()) "উপরের বোতাম দিয়ে বিক্রি বা খরচ লিখুন"
                            else "এই ফিল্টারে কোনো এন্ট্রি মেলেনি — অন্য সময় বা ধরন বাছুন")
                    }
                }
                cashGroups.forEach { (label, list) ->
                    item(key = "cash_$label") {
                        Column {
                            Text(
                                label, style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp)
                            )
                            KCard {
                                list.forEachIndexed { i, e ->
                                    if (i > 0) RowDivider(16.dp)
                                    CashRow(e)
                                }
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
            Icon(if (e.isSale) Icons.Default.TrendingUp else Icons.Default.TrendingDown, null, Modifier.size(20.dp), tint = tint)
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
