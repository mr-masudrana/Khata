package com.example.khata.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.khata.data.Account
import com.example.khata.data.PartyWithBalance
import com.example.khata.data.PromiseReminder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

private val dateFmt get() = SimpleDateFormat("d MMMM yyyy", Locale("bn"))

fun promiseText(dayStartMs: Long): String = dateFmt.format(Date(dayStartMs))

/** প্রতিশ্রুত দিন আজকের আগে হলে true (পেরিয়ে গেছে) */
fun promiseOverdue(dayStartMs: Long): Boolean = dayStartMs < PromiseReminder.dayStart()

/** ০১৭..., +৮৮০১৭..., ১৭... — সবকিছু থেকে আন্তর্জাতিক ফরম্যাট (WhatsApp-এর জন্য): 8801XXXXXXXXX */
fun intlPhone(raw: String): String {
    val d = raw.mapNotNull { Character.digit(it, 10).takeIf { v -> v >= 0 } }.joinToString("")
    return when {
        d.startsWith("880") -> d
        d.startsWith("0") && d.length == 11 -> "88$d"
        d.length == 10 && d.startsWith("1") -> "880$d"
        else -> d
    }
}

private fun open(ctx: Context, intent: Intent, missing: String) {
    try { ctx.startActivity(intent) }
    catch (e: ActivityNotFoundException) { Toast.makeText(ctx, missing, Toast.LENGTH_SHORT).show() }
}

private fun defaultMessage(p: PartyWithBalance): String {
    val promise = p.promiseDate?.let { " আপনি ${promiseText(it)} তারিখে দেওয়ার কথা বলেছিলেন।" } ?: ""
    return "আসসালামু আলাইকুম ${p.name}, আপনার কাছে আমার ৳${abs(p.balance).bn()} বাকি আছে।$promise " +
        "অনুগ্রহ করে পরিশোধ করুন। ধন্যবাদ।\n— ${Account.shownName()}"
}

/** তাগাদার মেসেজ দেখে/বদলে SMS, WhatsApp বা অন্য অ্যাপে পাঠানো */
@Composable
fun ReminderDialog(p: PartyWithBalance, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember(p.id) { mutableStateOf(defaultMessage(p)) }
    val phone = p.phone

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("তাগাদা পাঠান") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    text, { text = it }, minLines = 4, maxLines = 8,
                    label = { Text("মেসেজ (বদলাতে পারেন)") },
                    shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()
                )
                if (phone == null) {
                    Text("এই কাস্টমারের ফোন নম্বর নেই, তাই শুধু \"অন্য অ্যাপে\" পাঠানো যাবে।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = phone != null && text.isNotBlank(),
                        onClick = {
                            open(ctx, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", phone, null)).putExtra("sms_body", text),
                                "মেসেজ পাঠানোর অ্যাপ পাওয়া যায়নি")
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("SMS", maxLines = 1) }
                    Button(
                        enabled = phone != null && text.isNotBlank(),
                        onClick = {
                            val uri = Uri.parse("https://wa.me/${intlPhone(phone!!)}?text=${Uri.encode(text)}")
                            open(ctx, Intent(Intent.ACTION_VIEW, uri), "WhatsApp পাওয়া যায়নি")
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("WhatsApp", maxLines = 1) }
                }
                OutlinedButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        open(ctx, Intent.createChooser(send, "তাগাদা পাঠান"), "শেয়ার করার অ্যাপ পাওয়া যায়নি")
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("অন্য অ্যাপে পাঠান") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("বন্ধ") } }
    )
}

// তারিখ-বাছাইকারী UTC মধ্যরাতে তারিখ দেয়; স্থানীয় দিনের শুরুতে বদলাই
private fun utcToLocalStart(utcMs: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMs }
    return Calendar.getInstance().apply { clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
}

private fun localToUtc(localMs: Long): Long {
    val l = Calendar.getInstance().apply { timeInMillis = localMs }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
}

/** কাস্টমার কোন দিন দেবে বলেছে — তারিখ বাছাই; null পাঠালে তারিখ মুছে যায় */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromiseDateDialog(initial: Long?, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = localToUtc(initial ?: PromiseReminder.dayStart(1))
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { onPick(utcToLocalStart(state.selectedDateMillis!!)) }
            ) { Text("ঠিক আছে") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = { onPick(null) }) { Text("তারিখ মুছুন") }
                TextButton(onClick = onDismiss) { Text("বাতিল") }
            }
        }
    ) {
        DatePicker(state, title = { Text("কবে দেবে বলেছে?", Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}
