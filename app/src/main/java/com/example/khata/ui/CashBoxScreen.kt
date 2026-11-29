package com.example.khata.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.khata.data.CashEntry
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashBoxScreen(entries: List<CashEntry>, onAdd: (Boolean, Long, String?) -> Unit, onBack: () -> Unit) {
    var dialogSale by remember { mutableStateOf<Boolean?>(null) }
    val sales = entries.filter { it.isSale }.sumOf { it.amount }
    val expenses = entries.filter { !it.isSale }.sumOf { it.amount }
    val net = sales - expenses

    Scaffold(topBar = {
        TopAppBar(title = { Text("আজকের ক্যাশবক্স") },
            navigationIcon = { TextButton(onClick = onBack) { Text("পিছনে") } })
    }, bottomBar = {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ dialogSale = true }, Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("বিক্রি") }
            Button({ dialogSale = false }, Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("খরচ") }
        }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column { Text("বিক্রি"); Text("৳ ${sales.bn()}", color = Green) }
                Column { Text("খরচ"); Text("৳ ${expenses.bn()}", color = Red) }
                Column { Text("লাভ/ক্ষতি"); Text("৳ ${if (net < 0) "-" else ""}${abs(net).bn()}", color = if (net >= 0) Green else Red) }
            }
            HorizontalDivider()
            LazyColumn {
                items(entries, key = { it.id }) { e ->
                    ListItem(
                        headlineContent = { Text(if (e.isSale) "বিক্রি" else "খরচ") },
                        supportingContent = { e.note?.let { Text(it) } },
                        trailingContent = { Text("৳ ${e.amount.bn()}", color = if (e.isSale) Green else Red) }
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    dialogSale?.let { sale ->
        AmountDialog(
            title = if (sale) "বিক্রি" else "খরচ",
            onDismiss = { dialogSale = null },
            onConfirm = { amt, note, _ -> onAdd(sale, amt, note); dialogSale = null }
        )
    }
}
