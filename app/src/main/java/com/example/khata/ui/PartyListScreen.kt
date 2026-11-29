package com.example.khata.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.khata.data.PartyWithBalance
import kotlin.math.abs

val Green = Color(0xFF2E7D32)
val Red = Color(0xFFC62828)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartyListScreen(
    title: String,
    switchLabel: String,
    parties: List<PartyWithBalance>,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onSwitch: () -> Unit,
    onCash: () -> Unit,
    onBackup: () -> Unit,
    onSecurity: () -> Unit
) {
    val toReceive = parties.filter { it.balance > 0 }.sumOf { it.balance }
    val toPay = parties.filter { it.balance < 0 }.sumOf { -it.balance }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(title) }, actions = {
                TextButton(onClick = onSwitch) { Text(switchLabel) }
                var menu by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { menu = true }) { Text("আরও") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("ক্যাশবক্স") }, onClick = { menu = false; onCash() })
                        DropdownMenuItem(text = { Text("রিপোর্ট ও ব্যাকআপ") }, onClick = { menu = false; onBackup() })
                        DropdownMenuItem(text = { Text("নিরাপত্তা (পিন লক)") }, onClick = { menu = false; onSecurity() })
                    }
                }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Default.Add, null) },
                text = { Text("নতুন যোগ করুন") })
        }
    ) { pad ->
        Column(Modifier.padding(pad)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column { Text("আমি পাব"); Text("৳ ${toReceive.bn()}", color = Green, style = MaterialTheme.typography.titleLarge) }
                Column { Text("আমি দেব"); Text("৳ ${toPay.bn()}", color = Red, style = MaterialTheme.typography.titleLarge) }
            }
            HorizontalDivider()
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {   // FAB যেন শেষ আইটেম না ঢাকে
                items(parties, key = { it.id }) { p ->
                    ListItem(
                        modifier = Modifier.clickable { onOpen(p.id) },
                        headlineContent = { Text(p.name) },
                        supportingContent = { p.phone?.let { Text(it) } },
                        trailingContent = {
                            Text("৳ ${abs(p.balance).bn()}",
                                color = if (p.balance > 0) Green else if (p.balance < 0) Red else Color.Gray)
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
