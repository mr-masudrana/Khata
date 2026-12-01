package com.example.khata.ui

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.khata.data.AppDatabase
import com.example.khata.data.AuditEntry
import kotlinx.coroutines.launch

private val Amber = Color(0xFFE59A1F)
private val Blue = Color(0xFF2F6FD6)

// ফিল্টার: (নাম, কোন action দেখাবে — null মানে সব)
private val FILTERS = listOf("সব" to null, "নতুন" to "ADD", "বদল" to "EDIT", "মোছা" to "DELETE", "ইমপোর্ট" to "IMPORT")

/** অ্যাপের সব কাজের লগ: নতুন কাস্টমার/সাপ্লায়ার, নতুন লেনদেন, ক্যাশবক্স, বদল, মোছা ও ইমপোর্ট — নতুন আগে (সর্বশেষ ২০০০টি) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onBack: () -> Unit, onOpenParty: (Long) -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.get(ctx).dao() }
    val flow = remember { dao.auditFlow() }
    val all by flow.collectAsStateWithLifecycle(emptyList())
    var filter by remember { mutableIntStateOf(0) }
    val items = remember(all, filter) {
        val act = FILTERS[filter].second
        if (act == null) all else all.filter { it.action == act }
    }

    // পার্টি পরে মুছে গিয়ে থাকলে খোলার চেষ্টায় ক্র্যাশ/ফাঁকা পাতা নয় — আগে আছে কিনা দেখি
    fun open(a: AuditEntry) {
        val id = a.partyId ?: return
        scope.launch {
            if (dao.partyById(id) != null) onOpenParty(id)
            else Toast.makeText(ctx, "এই খাতাটি আর নেই", Toast.LENGTH_SHORT).show()
        }
    }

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
        Column(Modifier.padding(pad).fillMaxSize()) {
            ChipRow(
                FILTERS.map { it.first }, filter, { filter = it },
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (items.isEmpty()) {
                    item {
                        EmptyState(Icons.Default.History, if (all.isEmpty()) "কোনো লগ নেই" else "এই ধরনের কিছু নেই",
                            "নতুন কাস্টমার বা লেনদেন যোগ, বদল, মোছা ও ইমপোর্ট করলে এখানে লেখা থাকবে")
                    }
                }
                items(items, key = { it.id }) { a ->
                    val (label, color) = when (a.action) {
                        "ADD" -> "নতুন" to Blue
                        "DELETE" -> "মোছা" to Red
                        "IMPORT" -> "ইমপোর্ট" to Green
                        else -> "বদল" to Amber
                    }
                    val tappable = a.partyId != null && !(a.action == "DELETE" && a.entity == "PARTY")
                    val body: @Composable ColumnScope.() -> Unit = {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Pill(label, color)
                                Spacer(Modifier.width(8.dp))
                                if (a.partyName.isNotEmpty()) {
                                    Text(a.partyName, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                } else Spacer(Modifier.weight(1f))
                                Text("${dayLabel(a.ts)}, ${timeLabel(a.ts)}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(a.summary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (tappable) KCard(onClick = { open(a) }, content = body) else KCard(content = body)
                }
            }
        }
    }
}
