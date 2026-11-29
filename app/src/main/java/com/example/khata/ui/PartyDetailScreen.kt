package com.example.khata.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.khata.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartyDetailScreen(
    party: PartyWithBalance?,
    txns: List<Txn>,
    onAdd: (TxType, Long, String?, Long) -> Unit,
    onUpdate: (Txn) -> Unit,
    onDelete: (Txn) -> Unit,
    onEditParty: (String, String?) -> Unit,
    onDeleteParty: () -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialogType by remember { mutableStateOf<TxType?>(null) }
    var deleting by remember { mutableStateOf<Txn?>(null) }
    var editing by remember { mutableStateOf<Txn?>(null) }
    var editingParty by remember { mutableStateOf(false) }
    var deletingParty by remember { mutableStateOf(false) }
    val groups = remember(txns) { txns.groupBy { dayLabel(it.date) } }

    fun sendReminder(p: PartyWithBalance, phone: String) {
        val msg = "আসসালামু আলাইকুম ${p.name}, আপনার কাছে আমার ৳${abs(p.balance).bn()} বাকি আছে। অনুগ্রহ করে পরিশোধ করুন। ধন্যবাদ।"
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", phone, null)).putExtra("sms_body", msg)
        try { ctx.startActivity(intent) }
        catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "মেসেজ পাঠানোর অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    fun dial(phone: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))) }
        catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "কল করার অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(party?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    if (party != null) {
                        IconButton(onClick = {
                            scope.launch {
                                // PDF তৈরি মেইন থ্রেডের বাইরে
                                val f = withContext(Dispatchers.IO) { PdfReport.partyStatement(ctx, party, txns) }
                                PdfReport.share(ctx, f)
                            }
                        }) { Icon(Icons.Default.Share, contentDescription = "PDF শেয়ার") }

                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "আরও") }
                            DropdownMenu(menu, { menu = false }) {
                                val phone = party.phone
                                if (phone != null && party.balance > 0) {
                                    DropdownMenuItem(text = { Text("এসএমএস রিমাইন্ডার") },
                                        onClick = { menu = false; sendReminder(party, phone) })
                                }
                                DropdownMenuItem(text = { Text("নাম/ফোন বদলান") },
                                    onClick = { menu = false; editingParty = true })
                                DropdownMenuItem(text = { Text("খাতা মুছুন", color = Red) },
                                    onClick = { menu = false; deletingParty = true })
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        { dialogType = TxType.GAVE },
                        Modifier.weight(1f).height(52.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)
                    ) { Text("দিলাম", fontWeight = FontWeight.Bold) }
                    Button(
                        { dialogType = TxType.GOT },
                        Modifier.weight(1f).height(52.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White)
                    ) { Text("পেলাম", fontWeight = FontWeight.Bold) }
                }
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ব্যালান্স কার্ড
            item {
                val b = party?.balance ?: 0L
                val tint = when {
                    b > 0 -> Green
                    b < 0 -> Red
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                KCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(party?.name ?: "?", 64.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(party?.name ?: "", style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        party?.phone?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            when { b > 0 -> "আপনি পাবেন"; b < 0 -> "আপনি দেবেন"; else -> "হিসাব মিটে গেছে" },
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(abs(b).taka(), color = tint, style = MaterialTheme.typography.headlineLarge)
                        val phone = party?.phone
                        if (party != null && phone != null) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { dial(phone) }, shape = MaterialTheme.shapes.small) {
                                    Icon(Icons.Default.Phone, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("কল")
                                }
                                if (b > 0) {
                                    OutlinedButton(onClick = { sendReminder(party, phone) }, shape = MaterialTheme.shapes.small) {
                                        Text("এসএমএস রিমাইন্ডার")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (txns.isEmpty()) {
                item {
                    EmptyState(Icons.Default.Info, "এখনো কোনো লেনদেন নেই",
                        "নিচের \"দিলাম\" বা \"পেলাম\" চেপে প্রথম লেনদেন লিখুন")
                }
            } else {
                item {
                    Column(Modifier.padding(start = 4.dp, top = 6.dp)) {
                        Text("লেনদেনসমূহ (${txns.size.toLong().bn()})", style = MaterialTheme.typography.titleMedium)
                        Text("সম্পাদনা করতে লেনদেনে ট্যাপ করুন", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            groups.forEach { (label, list) ->
                item(key = label) {
                    Column {
                        Text(label, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                        KCard {
                            list.forEachIndexed { i, t ->
                                if (i > 0) RowDivider(16.dp)
                                val tint = if (t.type == TxType.GAVE) Red else Green
                                Row(
                                    Modifier.fillMaxWidth().clickable { editing = t }
                                        .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Pill(if (t.type == TxType.GAVE) "দিলাম" else "পেলাম", tint)
                                            Spacer(Modifier.width(8.dp))
                                            Text(timeLabel(t.date), style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        t.note?.let { Text(it, Modifier.padding(top = 4.dp)) }
                                    }
                                    Text(t.amount.taka(), color = tint, fontWeight = FontWeight.Bold)
                                    IconButton(onClick = { deleting = t }) {
                                        Icon(Icons.Default.Delete, contentDescription = "মুছুন",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // নতুন লেনদেন (তারিখ বাছাই করা যায়)
    dialogType?.let { type ->
        AmountDialog(
            title = if (type == TxType.GAVE) "দিলাম" else "পেলাম",
            showDate = true,
            onDismiss = { dialogType = null },
            onConfirm = { amt, note, date -> onAdd(type, amt, note, date); dialogType = null }
        )
    }

    // লেনদেন সম্পাদনা
    editing?.let { t ->
        AmountDialog(
            title = if (t.type == TxType.GAVE) "দিলাম — সম্পাদনা" else "পেলাম — সম্পাদনা",
            initialAmount = t.amount.toString(),
            initialNote = t.note ?: "",
            initialDate = t.date,
            showDate = true,
            onDismiss = { editing = null },
            onConfirm = { amt, note, date ->
                onUpdate(t.copy(amount = amt, note = note, date = date)); editing = null
            }
        )
    }

    // লেনদেন মোছার নিশ্চিতকরণ
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("লেনদেন মুছবেন?") },
            text = { Text("${if (t.type == TxType.GAVE) "দিলাম" else "পেলাম"} ৳ ${t.amount.bn()} — মুছলে ফেরত আনা যাবে না।") },
            confirmButton = { TextButton(onClick = { onDelete(t); deleting = null }) { Text("মুছুন", color = Red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("বাতিল") } }
        )
    }

    // নাম/ফোন বদলানো
    if (editingParty && party != null) {
        EditPartyDialog(
            name = party.name, phone = party.phone ?: "",
            onDismiss = { editingParty = false },
            onSave = { n, ph -> onEditParty(n, ph); editingParty = false }
        )
    }

    // পুরো খাতা মোছা (সব লেনদেনসহ)
    if (deletingParty && party != null) {
        AlertDialog(
            onDismissRequest = { deletingParty = false },
            title = { Text("খাতা মুছবেন?") },
            text = { Text("${party.name}-এর খাতা এবং তার সব লেনদেন মুছে যাবে। ফেরত আনা যাবে না।") },
            confirmButton = { TextButton(onClick = { deletingParty = false; onDeleteParty() }) { Text("মুছুন", color = Red) } },
            dismissButton = { TextButton(onClick = { deletingParty = false }) { Text("বাতিল") } }
        )
    }
}

@Composable
fun EditPartyDialog(name: String, phone: String, onDismiss: () -> Unit, onSave: (String, String?) -> Unit) {
    var n by remember { mutableStateOf(name) }
    var p by remember { mutableStateOf(phone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("নাম/ফোন বদলান") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(n, { n = it }, label = { Text("নাম") }, singleLine = true)
                OutlinedTextField(p, { p = it }, label = { Text("ফোন নম্বর (ঐচ্ছিক)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            }
        },
        confirmButton = {
            TextButton(enabled = n.isNotBlank(), onClick = { onSave(n.trim(), p.trim().ifBlank { null }) }) { Text("সংরক্ষণ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল") } }
    )
}

// ডেট-পিকার UTC মধ্যরাত দেয়; লোকাল তারিখে (আগের সময়-অংশ রেখে) বদলানো হয়
private fun localToPickerUtc(ms: Long): Long {
    val l = Calendar.getInstance().apply { timeInMillis = ms }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

private fun pickedToLocal(utcMillis: Long, timeOfDayFrom: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val t = Calendar.getInstance().apply { timeInMillis = timeOfDayFrom }
    return Calendar.getInstance().apply {
        set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH),
            t.get(Calendar.HOUR_OF_DAY), t.get(Calendar.MINUTE), t.get(Calendar.SECOND))
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmountDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Long, String?, Long) -> Unit,
    initialAmount: String = "",
    initialNote: String = "",
    initialDate: Long = System.currentTimeMillis(),
    showDate: Boolean = false
) {
    var amount by remember { mutableStateOf(initialAmount) }
    var note by remember { mutableStateOf(initialNote) }
    var date by remember { mutableStateOf(initialDate) }
    var picking by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("bn")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("টাকার পরিমাণ") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(note, { note = it }, label = { Text("নোট (ঐচ্ছিক)") }, singleLine = true)
                if (showDate) {
                    TextButton(onClick = { picking = true }) { Text("তারিখ: ${fmt.format(Date(date))}") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = (amount.toLongOrNull() ?: 0) > 0,
                onClick = { onConfirm(amount.toLong(), note.ifBlank { null }, date) }) { Text("সংরক্ষণ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল") } }
    )

    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = localToPickerUtc(date))
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = pickedToLocal(it, date) }
                    picking = false
                }) { Text("ঠিক আছে") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("বাতিল") } }
        ) { DatePicker(state = state) }
    }
}
