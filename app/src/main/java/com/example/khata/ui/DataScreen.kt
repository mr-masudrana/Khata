package com.example.khata.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.khata.data.PartyWithBalance
import com.example.khata.data.AppDatabase
import com.example.khata.data.DataExport
import com.example.khata.data.DataImport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

private fun shareFile(ctx: Context, file: File, mime: String, title: String) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    val i = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(i, title))
}

/** শেয়ার করা এক্সপোর্ট/PDF ফাইল (গ্রাহকের তথ্য) ক্যাশে পড়ে না থাকুক — ১৫ মিনিটের পুরনো মুছে ফেলে */
fun cleanOldExports(ctx: Context, maxAgeMs: Long = 15 * 60 * 1000L) {
    val cutoff = System.currentTimeMillis() - maxAgeMs
    for (d in listOf("export", "pdf")) {
        File(ctx.cacheDir, d).listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    }
}

private fun exportFile(ctx: Context, base: String, ext: String, bytes: ByteArray): File {
    val dir = File(ctx.cacheDir, "export").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }                 // পুরনো এক্সপোর্ট জমতে দেই না
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    return File(dir, "${base}_$stamp.$ext").also { it.writeBytes(bytes) }
}

/** PDF রিপোর্ট এবং Excel/CSV এক্সপোর্ট ও ইমপোর্ট */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScreen(customers: List<PartyWithBalance>, suppliers: List<PartyWithBalance>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var msgIsError by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<DataImport.Plan?>(null) }
    var fileName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { cleanOldExports(ctx) } }

    fun fail(e: Throwable) { msg = e.message ?: "কিছু একটা ভুল হয়েছে"; msgIsError = true }

    fun runExport(label: String, build: suspend () -> Triple<String, String, ByteArray>, mime: String) {
        scope.launch {
            busy = true; msg = null
            try {
                val (base, ext, bytes) = withContext(Dispatchers.IO) { build() }
                val f = withContext(Dispatchers.IO) { exportFile(ctx, base, ext, bytes) }
                shareFile(ctx, f, mime, label)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
            finally { busy = false }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; msg = null
            try {
                fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "ফাইল"
                val p = withContext(Dispatchers.IO) { DataImport.plan(db, DataImport.read(ctx, uri)) }
                plan = p
            } catch (e: CancellationException) { throw e }
            catch (e: OutOfMemoryError) { fail(IllegalStateException("ফাইল অনেক বড় — ছোট করে ভাগ করে ইমপোর্ট করুন")) }
            catch (e: Exception) { fail(e) }
            finally { busy = false }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("PDF / Excel / CSV") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            msg?.let {
                Text(it, color = if (msgIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium)
            }

            // ---- PDF রিপোর্ট ----
            KCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PDF রিপোর্ট", style = MaterialTheme.typography.titleMedium)
                    Button(
                        enabled = !busy, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        onClick = {
                            scope.launch {
                                busy = true; msg = null
                                try {
                                    // PDF তৈরি মেইন থ্রেডের বাইরে
                                    val f = withContext(Dispatchers.IO) { PdfReport.summary(ctx, customers, suppliers) }
                                    PdfReport.share(ctx, f)
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { fail(e) }
                                finally { busy = false }
                            }
                        }
                    ) { Text("সব হিসাবের PDF") }
                    Text("একজনের আলাদা বিবরণ পেতে তার পাতায় গিয়ে উপরের শেয়ার আইকন চাপুন।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // ---- এক্সপোর্ট ----
            KCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("এক্সপোর্ট", style = MaterialTheme.typography.titleMedium)
                    Text("সব হিসাব এক ফাইলে — হিসাবরক্ষক বা নিজের ব্যাকআপের জন্য। এই ফাইল আবার ইমপোর্টও করা যায়।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        enabled = !busy, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        onClick = {
                            runExport("Excel পাঠান / সংরক্ষণ করুন",
                                { Triple("khata", "xlsx", DataExport.xlsx(DataExport.sheets(db))) }, XLSX_MIME)
                        }
                    ) { Text("Excel (.xlsx) — পার্টি, লেনদেন, ক্যাশবক্স", fontWeight = FontWeight.SemiBold) }
                    Text("CSV (একটি করে তালিকা)", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for ((label, sheetName, base) in listOf(
                        Triple("পার্টি (কাস্টমার/সাপ্লায়ার)", DataExport.SHEET_PARTIES, "khata_parties"),
                        Triple("লেনদেন", DataExport.SHEET_TXNS, "khata_transactions"),
                        Triple("ক্যাশবক্স", DataExport.SHEET_CASH, "khata_cashbox")
                    )) {
                        OutlinedButton(
                            enabled = !busy, shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                runExport("CSV পাঠান / সংরক্ষণ করুন", {
                                    val sh = DataExport.sheets(db).first { it.name == sheetName }
                                    Triple(base, "csv", DataExport.csv(sh))
                                }, "text/csv")
                            }
                        ) { Text("CSV — $label") }
                    }
                }
            }

            // ---- ইমপোর্ট ----
            KCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ইমপোর্ট", style = MaterialTheme.typography.titleMedium)
                    Text("CSV বা Excel (.xlsx) ফাইল থেকে কাস্টমার, লেনদেন ও ক্যাশবক্স যোগ করুন। শুধু নতুন যোগ হয় — আগের হিসাব মোছে বা বদলায় না, আর আগে থেকে থাকা একই লেনদেন দ্বিতীয়বার যোগ হয় না। যোগ করার আগে প্রিভিউ দেখাবে।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        enabled = !busy, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        onClick = { picker.launch(arrayOf("*/*")) }
                    ) { Text("ফাইল বেছে নিন", fontWeight = FontWeight.SemiBold) }
                    OutlinedButton(
                        enabled = !busy, shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            runExport("নমুনা ফাইল পাঠান",
                                { Triple("khata_sample", "csv", DataExport.csv(DataExport.templateSheet())) }, "text/csv")
                        }
                    ) { Text("নমুনা CSV ফাইল নিন") }
                    Text("প্রথম সারিতে কলামের নাম লাগবে: তারিখ, নাম, ফোন, পার্টির ধরন (কাস্টমার/সাপ্লায়ার), লেনদেনের ধরন (দিলাম/পেলাম), টাকা, নোট। " +
                        "শুধু নাম-ফোন-ব্যালান্স থাকলেও চলে (ব্যালান্স ধনাত্মক = আপনি পাবেন)। ইংরেজি কলামের নামও চলে (name, phone, type, amount, date, note)।",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    plan?.let { p ->
        AlertDialog(
            onDismissRequest = { if (!busy) plan = null },
            title = { Text(if (p.isEmpty) "ইমপোর্ট করার মতো কিছু নেই" else "ইমপোর্ট প্রিভিউ") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fileName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!p.isEmpty) {
                        Text("নতুন কাস্টমার/সাপ্লায়ার: ${p.newParties.size.toLong().bn()}")
                        Text("নতুন লেনদেন: ${p.txns.size.toLong().bn()}")
                        Text("নতুন ক্যাশবক্স এন্ট্রি: ${p.cash.size.toLong().bn()}")
                    }
                    if (p.duplicates > 0) Text("আগে থেকেই আছে (বাদ): ${p.duplicates.toLong().bn()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.badRows > 0) Text("ভুল/অসম্পূর্ণ সারি (বাদ): ${p.badRows.toLong().bn()}", color = Red)
                    p.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            confirmButton = {
                if (!p.isEmpty) TextButton(enabled = !busy, onClick = {
                    if (busy) return@TextButton
                    busy = true          // launch-এর আগেই সেট — দ্রুত ডাবল-ট্যাপে দুবার ইমপোর্ট ঠেকাতে
                    scope.launch {
                        try {
                            val summary = "ইমপোর্ট ($fileName): নতুন পার্টি ${p.newParties.size.toLong().bn()}, " +
                                "লেনদেন ${p.txns.size.toLong().bn()}, ক্যাশবক্স ${p.cash.size.toLong().bn()}"
                            withContext(Dispatchers.IO) { DataImport.apply(db, p, summary) }
                            msg = "ইমপোর্ট সম্পন্ন: ${p.newParties.size.toLong().bn()} পার্টি, ${p.txns.size.toLong().bn()} লেনদেন, ${p.cash.size.toLong().bn()} ক্যাশবক্স এন্ট্রি যোগ হয়েছে"
                            msgIsError = false
                            plan = null
                        } catch (e: CancellationException) { throw e }
                        catch (e: OutOfMemoryError) { fail(IllegalStateException("মেমরি কম — ফাইল ছোট করে ইমপোর্ট করুন")); plan = null }
                        catch (e: Exception) { fail(e); plan = null }
                        finally { busy = false }
                    }
                }) { Text("ইমপোর্ট করুন") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { plan = null }) { Text(if (p.isEmpty) "ঠিক আছে" else "বাতিল") } }
        )
    }
}
