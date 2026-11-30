package com.example.khata.ui

import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.khata.data.PartyWithBalance

@Composable
fun PartiesScreen(
    customers: List<PartyWithBalance>,
    suppliers: List<PartyWithBalance>,
    onOpen: (Long) -> Unit,
    onAdd: (Boolean) -> Unit
) {
    var seg by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val isSupplier = seg == 1
    val base = if (isSupplier) suppliers else customers

    val shown = remember(base, query, filter) {
        val q = query.trim()
        base.filter { p ->
            (q.isEmpty() || p.name.contains(q, ignoreCase = true) || (p.phone ?: "").contains(q)) &&
                when (filter) {
                    1 -> p.balance > 0
                    2 -> p.balance < 0
                    else -> true
                }
        }
    }
    val toReceive = base.filter { it.balance > 0 }.sumOf { it.balance }
    val toPay = base.filter { it.balance < 0 }.sumOf { -it.balance }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(if (isSupplier) "সাপ্লায়ার" else "কাস্টমার")
            SegmentedTabs(
                listOf("কাস্টমার (${customers.size.toLong().bn()})", "সাপ্লায়ার (${suppliers.size.toLong().bn()})"),
                seg, { seg = it }, Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("নাম বা ফোন দিয়ে খুঁজুন") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "মুছুন") } }
                } else null,
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KCard(Modifier.weight(1f)) {
                    StatColumn("আমি পাব", toReceive.taka(), Green, Modifier.padding(14.dp))
                }
                KCard(Modifier.weight(1f)) {
                    StatColumn("আমি দেব", toPay.taka(), Red, Modifier.padding(14.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            FilterDropdown(
                "ব্যালান্স",
                listOf(
                    FilterOption("সব", Icons.Default.FilterList),
                    FilterOption("আমি পাব", Icons.Default.ArrowDownward),
                    FilterOption("আমি দেব", Icons.Default.ArrowUpward)
                ),
                filter, { filter = it }, Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),   // FAB যেন শেষ আইটেম না ঢাকে
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (shown.isEmpty()) {
                    item {
                        if (base.isEmpty()) {
                            EmptyState(Icons.Default.Person,
                                if (isSupplier) "কোনো সাপ্লায়ার নেই" else "কোনো কাস্টমার নেই",
                                "নিচের বোতাম চেপে নতুন যোগ করুন")
                        } else {
                            EmptyState(Icons.Default.Search, "কিছু পাওয়া যায়নি", "অন্য নাম বা ফিল্টার চেষ্টা করুন")
                        }
                    }
                }
                items(shown, key = { it.id }) { p ->
                    KCard(onClick = { onOpen(p.id) }) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(p.name, 46.dp, p.photoUrl)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                p.phone?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (!p.isSupplier && p.balance > 0) p.promiseDate?.let {
                                    val late = promiseOverdue(it)
                                    Text(if (late) "প্রতিশ্রুত: ${promiseText(it)} (পেরিয়ে গেছে)" else "প্রতিশ্রুত: ${promiseText(it)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (late) Red else MaterialTheme.colorScheme.primary)
                                }
                            }
                            BalanceTag(p.balance)
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { onAdd(isSupplier) },
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text(if (isSupplier) "নতুন সাপ্লায়ার" else "নতুন কাস্টমার") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }
}
