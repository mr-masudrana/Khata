package com.example.khata.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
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
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("bn")) }

    fun sendReminder(p: PartyWithBalance, phone: String) {
        val msg = "আসসালামু আলাইকুম ${p.name}, আপনার কাছে আমার ৳${abs(p.balance).bn()} বাকি আছে। অনুগ্রহ করে পরিশোধ করুন। ধন্যবাদ।"
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", phone, null)).putExtra("sms_body", msg)
        try { ctx.startActivity(intent) }
        catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "মেসেজ পাঠানোর অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(party?.name ?: "") },
            navigationIcon = { TextButton(onClick = onBack) { Text("পিছনে") } },
            actions = {
                if (party != null) {
                    TextButton(onClick = {
                        scope.launch {
                            // PDF তৈরি মেইন থ্রেডের বাইরে
                            val f = withContext(Dispatchers.IO) { PdfReport.partyStatement(ctx, party, txns) }
                            PdfReport.share(ctx, f)
                        }
                    }) { Text("PDF") }

                    var menu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { menu = true }) { Text("আরও") }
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
    }, bottomBar = {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ dialogType = TxType.GAVE }, Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("দিলাম") }
            Button({ dialogType = TxType.GOT }, Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("পেলাম") }
        }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            val b = party?.balance ?: 0L
            Text(
                if (b >= 0) "আপনি পাবেন ৳ ${b.bn()}" else "আপনি দেবেন ৳ ${abs(b).bn()}",
                color = if (b >= 0) Green else Red,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp)
            )
            if (txns.isNotEmpty()) {
                Text("সম্পাদনা করতে লেনদেনে ট্যাপ করুন", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            }
            HorizontalDivider()
            LazyColumn {
                items(txns, key = { it.id }) { t ->
                    ListItem(
                        modifier = Modifier.clickable { editing = t },
                        headlineContent = { Text(if (t.type == TxType.GAVE) "দিলাম" else "পেলাম") },
                        supportingContent = { Text(listOfNotNull(fmt.format(Date(t.date)), t.note).joinToString(" • ")) },
                        trailingContent = {
                            Row {
                                Text("৳ ${t.amount.bn()}", color = if (t.type == TxType.GAVE) Red else Green)
                                TextButton(onClick = { deleting = t }) { Text("মুছুন", color = Color.Gray) }
                            }
                        }
                    )
                    HorizontalDivider()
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
