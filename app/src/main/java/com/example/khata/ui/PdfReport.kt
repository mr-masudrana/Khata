package com.example.khata.ui

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.example.khata.data.*
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/** পেজ ভাগ করা সহ খুব সহজ PDF লেখক (অতিরিক্ত লাইব্রেরি লাগে না) */
class SimplePdf {
    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private lateinit var canvas: Canvas
    private var y = 0f
    private var pageNo = 0
    private val W = 595; private val H = 842; private val M = 40f

    val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; color = Color.BLACK }
    val bold = Paint(normal).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 13f }
    val title = Paint(normal).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 20f }
    private val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

    init { newPage() }

    private fun newPage() {
        page?.let { doc.finishPage(it) }
        pageNo++
        page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
        canvas = page!!.canvas
        y = M + 14
    }
    private fun ensure(h: Float) { if (y + h > H - M) newPage() }

    fun heading(text: String) { ensure(34f); canvas.drawText(text, M, y, title); y += 30 }
    fun space(h: Float = 10f) { y += h }
    fun divider() { ensure(12f); canvas.drawLine(M, y - 8, W - M, y - 8, line); y += 6 }

    fun row(left: String, right: String = "", p: Paint = normal, rightColor: Int? = null) {
        ensure(20f)
        // বাম লেখা ডানের অঙ্কের উপর যেন না চড়ে: জায়গা মেপে "…" দিয়ে ছোট করা হয় (অক্ষর কাটে না)
        val rightW = if (right.isNotEmpty()) p.measureText(right) else 0f
        val maxLeft = (W - 2 * M - rightW - 12f).coerceAtLeast(60f)
        val shown = TextUtils.ellipsize(left, TextPaint(p), maxLeft, TextUtils.TruncateAt.END)
        canvas.drawText(shown, 0, shown.length, M, y, p)
        if (right.isNotEmpty()) {
            val rp = Paint(p).apply { textAlign = Paint.Align.RIGHT; rightColor?.let { color = it } }
            canvas.drawText(right, W - M, y, rp)
        }
        y += 20
    }

    fun save(file: File) {
        try {
            page?.let { doc.finishPage(it) }; page = null
            file.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }
}

object PdfReport {
    private val GREEN = Color.rgb(46, 125, 50)
    private val RED = Color.rgb(198, 40, 40)
    private fun dateFmt() = SimpleDateFormat("dd/MM/yyyy", Locale("bn"))
    private fun outFile(ctx: Context, name: String): File {
        val dir = File(ctx.cacheDir, "pdf").apply { mkdirs() }
        // পুরনো PDF (গ্রাহকের তথ্য) ক্যাশে জমে না থাকুক
        val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
        dir.listFiles()?.forEach { if (it.name != name && it.lastModified() < cutoff) it.delete() }
        return File(dir, name)
    }

    /** একজনের হিসাবের বিবরণ */
    fun partyStatement(ctx: Context, party: PartyWithBalance, txns: List<Txn>, rangeLabel: String? = null): File {
        val f = dateFmt(); val pdf = SimplePdf()
        pdf.heading("হিসাবের বিবরণ")
        pdf.row("নাম: ${party.name}", p = pdf.bold)
        party.phone?.let { pdf.row("ফোন: $it") }
        pdf.row("তারিখ: ${f.format(Date())}")
        rangeLabel?.let { pdf.row("সময়: $it") }
        pdf.space(); pdf.divider()
        val b = party.balance
        pdf.row(if (b >= 0) "আপনি পাবেন" else "আপনি দেবেন", "৳ ${abs(b).bn()}", pdf.bold, if (b >= 0) GREEN else RED)
        pdf.divider()
        txns.sortedBy { it.date }.forEach { t ->
            val label = if (t.type == TxType.GAVE) "দিলাম" else "পেলাম"
            val text = listOfNotNull(f.format(Date(t.date)), label, t.note).joinToString("  ")
            pdf.row(text, "৳ ${t.amount.bn()}", rightColor = if (t.type == TxType.GAVE) RED else GREEN)
        }
        if (rangeLabel != null) {
            pdf.divider()
            pdf.row("এই সময়ে দিলাম", "৳ ${txns.filter { it.type == TxType.GAVE }.sumOf { it.amount }.bn()}", pdf.bold, RED)
            pdf.row("এই সময়ে পেলাম", "৳ ${txns.filter { it.type == TxType.GOT }.sumOf { it.amount }.bn()}", pdf.bold, GREEN)
        }
        val file = outFile(ctx, "statement_${party.id}.pdf"); pdf.save(file); return file
    }

    /** সব পার্টির লেনদেনের রিপোর্ট (তারিখ/ধরন ফিল্টার করা তালিকা) */
    fun transactions(ctx: Context, list: List<TxnWithParty>, rangeLabel: String, typeLabel: String): File {
        val f = dateFmt(); val pdf = SimplePdf()
        pdf.heading("লেনদেনের রিপোর্ট")
        pdf.row("সময়: $rangeLabel")
        pdf.row("ধরন: $typeLabel")
        pdf.row("তৈরির তারিখ: ${f.format(Date())}")
        pdf.space(); pdf.divider()
        val gave = list.filter { it.type == TxType.GAVE }.sumOf { it.amount }
        val got = list.filter { it.type == TxType.GOT }.sumOf { it.amount }
        pdf.row("মোট দিলাম", "৳ ${gave.bn()}", pdf.bold, RED)
        pdf.row("মোট পেলাম", "৳ ${got.bn()}", pdf.bold, GREEN)
        pdf.row("লেনদেনের সংখ্যা", list.size.toLong().bn())
        pdf.divider()
        list.sortedBy { it.date }.forEach { t ->
            val label = if (t.type == TxType.GAVE) "দিলাম" else "পেলাম"
            val text = listOfNotNull(f.format(Date(t.date)), t.partyName, label, t.note).joinToString("  ")
            pdf.row(text, "৳ ${t.amount.bn()}", rightColor = if (t.type == TxType.GAVE) RED else GREEN)
        }
        val file = outFile(ctx, "transactions.pdf"); pdf.save(file); return file
    }

    /** ক্যাশবক্সের (বিক্রি/খরচ) রিপোর্ট — তারিখ/ধরন ফিল্টার করা তালিকা */
    fun cash(ctx: Context, list: List<CashEntry>, rangeLabel: String, typeLabel: String): File {
        val f = dateFmt(); val pdf = SimplePdf()
        pdf.heading("ক্যাশবক্সের রিপোর্ট")
        pdf.row("সময়: $rangeLabel")
        pdf.row("ধরন: $typeLabel")
        pdf.row("তৈরির তারিখ: ${f.format(Date())}")
        pdf.space(); pdf.divider()
        val sales = list.filter { it.isSale }.sumOf { it.amount }
        val expenses = list.filter { !it.isSale }.sumOf { it.amount }
        val net = sales - expenses
        pdf.row("মোট বিক্রি", "৳ ${sales.bn()}", pdf.bold, GREEN)
        pdf.row("মোট খরচ", "৳ ${expenses.bn()}", pdf.bold, RED)
        pdf.row(if (net >= 0) "লাভ" else "ক্ষতি", "৳ ${abs(net).bn()}", pdf.bold, if (net >= 0) GREEN else RED)
        pdf.row("এন্ট্রির সংখ্যা", list.size.toLong().bn())
        pdf.divider()
        list.sortedBy { it.date }.forEach { e ->
            val label = if (e.isSale) "বিক্রি" else "খরচ"
            val text = listOfNotNull(f.format(Date(e.date)), label, e.note).joinToString("  ")
            pdf.row(text, "৳ ${e.amount.bn()}", rightColor = if (e.isSale) GREEN else RED)
        }
        val file = outFile(ctx, "cashbox.pdf"); pdf.save(file); return file
    }

    /** সব কাস্টমার ও সাপ্লায়ারের সারসংক্ষেপ */
    fun summary(ctx: Context, customers: List<PartyWithBalance>, suppliers: List<PartyWithBalance>): File {
        val pdf = SimplePdf()
        pdf.heading("হিসাবের সারসংক্ষেপ")
        pdf.row("তারিখ: ${dateFmt().format(Date())}"); pdf.space()
        fun section(name: String, list: List<PartyWithBalance>) {
            pdf.row(name, p = pdf.bold); pdf.divider()
            list.forEach { p ->
                pdf.row(p.name, "৳ ${abs(p.balance).bn()}", rightColor = if (p.balance > 0) GREEN else if (p.balance < 0) RED else Color.GRAY)
            }
            val get = list.filter { it.balance > 0 }.sumOf { it.balance }
            val pay = list.filter { it.balance < 0 }.sumOf { -it.balance }
            pdf.divider()
            pdf.row("মোট পাবেন", "৳ ${get.bn()}", pdf.bold, GREEN)
            pdf.row("মোট দেবেন", "৳ ${pay.bn()}", pdf.bold, RED)
            pdf.space(14f)
        }
        section("কাস্টমার", customers)
        section("সাপ্লায়ার", suppliers)
        val file = outFile(ctx, "summary.pdf"); pdf.save(file); return file
    }

    /** সিস্টেমের প্রিন্ট ডায়ালগ (প্রিন্টার বা "PDF হিসেবে সংরক্ষণ") */
    fun print(ctx: Context, file: File, jobName: String) {
        val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(jobName, object : PrintDocumentAdapter() {
            override fun onLayout(
                old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?,
                cb: LayoutResultCallback, extras: Bundle?
            ) {
                if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(
                    PrintDocumentInfo.Builder(file.name)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build(),
                    true
                )
            }

            override fun onWrite(
                pages: Array<out PageRange>?, dest: ParcelFileDescriptor,
                cancel: CancellationSignal?, cb: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { i -> FileOutputStream(dest.fileDescriptor).use { o -> i.copyTo(o) } }
                    cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    cb.onWriteFailed(e.message)
                }
            }
        }, null)
    }

    fun share(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "PDF পাঠান / সংরক্ষণ করুন"))
    }
}
