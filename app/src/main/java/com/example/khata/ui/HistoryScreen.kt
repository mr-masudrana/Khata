package com.example.khata.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.khata.data.AppDatabase

private val Amber = Color(0xFFE59A1F)

/** কে/কখন কোন লেনদেন বদলেছে বা মুছেছে — নতুন আগে (সর্বশেষ ১০০০টি) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val flow = remember { AppDatabase.get(ctx).dao().auditFlow() }
    val items by flow.collectAsStateWithLifecycle(emptyList())

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("পরিবর্তনের ইতিহাস") },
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
            if (items.isEmpty()) {
                item {
                    EmptyState(Icons.Default.History, "কোনো পরিবর্তন নেই",
                        "লেনদেন বদলালে বা মুছলে, খাতা মুছলে এবং ইমপোর্ট করলে এখানে লেখা থাকবে")
                }
            }
            items(items, key = { it.id }) { a ->
                val (label, color) = when (a.action) {
                    "DELETE" -> "মোছা" to Red
                    "IMPORT" -> "ইমপোর্ট" to Green
                    else -> "বদল" to Amber
                }
                KCard {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(label, color)
                            Spacer(Modifier.width(8.dp))
                            if (a.partyName.isNotEmpty()) {
                                Text(a.partyName, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            } else Spacer(Modifier.weight(1f))
                            Text("${dayLabel(a.ts)}, ${timeLabel(a.ts)}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(a.summary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
