package com.example.khata.data

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.room.withTransaction
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream

/**
 * CSV / Excel (.xlsx) ইমপোর্ট। শুধু যোগ করে — আগের হিসাব মোছে না বা বদলায় না।
 * হেডার দেখে ছক চেনে (বাংলা বা ইংরেজি), তাই নিজের এক্সেল ফাইলও চলে। ধাপ: read → plan (প্রিভিউ) → apply।
 */
object DataImport {
    private const val MAX_FILE = 10 * 1024 * 1024
    private const val MAX_ENTRY = 30 * 1024 * 1024
    private const val MAX_TOTAL = 60 * 1024 * 1024      // xlsx-এর ভেতরের সব XML মিলিয়ে
    private const val MAX_ROWS = 20_000

    class Table(val name: String, val rows: List<List<String>>)
    class NewParty(val tempId: Long, val name: String, val phone: String?, val isSupplier: Boolean, var promiseDate: Long? = null)
    class PlanTxn(val partyRef: Long, val type: TxType, val amount: Long, val date: Long, val note: String?)
    class PlanCash(val isSale: Boolean, val amount: Long, val date: Long, val note: String?)
    class Plan(
        val newParties: List<NewParty>, val txns: List<PlanTxn>, val cash: List<PlanCash>,
        val duplicates: Int, val badRows: Int, val notes: List<String>
    ) {
        val isEmpty get() = newParties.isEmpty() && txns.isEmpty() && cash.isEmpty()
    }

    // ---------------- ফাইল পড়া ----------------
    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) error("ফাইল অনেক বড় — ছোট করে ভাগ করে ইমপোর্ট করুন")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun read(ctx: Context, uri: Uri): List<Table> {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_FILE) } ?: error("ফাইল পড়া যায়নি")
        if (bytes.isEmpty()) error("ফাইলটি ফাঁকা")
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            bytes[2] == 3.toByte() && bytes[3] == 4.toByte()
        return if (isZip) readXlsx(bytes) else listOf(Table("csv", readCsv(decodeText(bytes))))
    }

    private fun decodeText(b: ByteArray): String = when {
        b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> String(b, 2, b.size - 2, Charsets.UTF_16LE)   // Excel "Unicode text"
        b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> String(b, 2, b.size - 2, Charsets.UTF_16BE)
        else -> String(b, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    fun readCsv(text: String): List<List<String>> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delim = listOf(',', ';', '\t').maxByOrNull { d -> firstLine.count { it == d } }!!.let { if (firstLine.count { c -> c == it } == 0) ',' else it }
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endCell() { row.add(cell.toString()); cell.setLength(0) }
        fun endRow() {
            endCell()
            if (row.any { it.isNotBlank() }) {
                rows.add(row)
                if (rows.size > MAX_ROWS) error("সারির সংখ্যা ${MAX_ROWS}-এর বেশি; ফাইল ভাগ করে ইমপোর্ট করুন")
            }
            row = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else inQuotes = false
                } else cell.append(c)
                c == '"' && cell.isEmpty() -> inQuotes = true
                c == delim -> endCell()
                c == '\r' -> { if (i + 1 < text.length && text[i + 1] == '\n') i++; endRow() }
                c == '\n' -> endRow()
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    private fun readXlsx(bytes: ByteArray): List<Table> {
        val files = HashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            var e = z.nextEntry
            while (e != null) {
                val n = e.name
                if (n == "xl/workbook.xml" || n == "xl/_rels/workbook.xml.rels" || n == "xl/sharedStrings.xml" ||
                    (n.startsWith("xl/worksheets/") && n.endsWith(".xml"))) {
                    val data = readLimited(z, MAX_ENTRY)
                    total += data.size
                    if (total > MAX_TOTAL) error("ফাইল অনেক বড় — ছোট করে ভাগ করে ইমপোর্ট করুন")
                    files[n] = data
                }
                e = z.nextEntry
            }
        }
        val wb = files["xl/workbook.xml"] ?: error("এটি সঠিক Excel (.xlsx) ফাইল নয়")
        val rels = HashMap<String, String>()
        files["xl/_rels/workbook.xml.rels"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") {
                    val t = p.getAttributeValue(null, "Target") ?: continue
                    val id = p.getAttributeValue(null, "Id") ?: continue
                    val clean = t.trimStart('/')
                    rels[id] = if (clean.startsWith("xl/")) clean else "xl/$clean"
                }
            }
        }
        val shared = ArrayList<String>()
        files["xl/sharedStrings.xml"]?.let { b ->
            val p = parser(b)
            var inSi = false; var inT = false; var inPh = false
            val sb = StringBuilder()
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.name) {
                        "si" -> { inSi = true; sb.setLength(0) }
                        "rPh" -> inPh = true
                        "t" -> inT = true
                    }
                    XmlPullParser.TEXT -> if (inSi && inT && !inPh) sb.append(p.text)
                    XmlPullParser.END_TAG -> when (p.name) {
                        "si" -> { shared.add(sb.toString()); inSi = false }
                        "rPh" -> inPh = false
                        "t" -> inT = false
                    }
                }
            }
        }
        val tables = ArrayList<Table>()
        val p = parser(wb)
        var idx = 0
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "sheet") {
                idx++
                val state = p.getAttributeValue(null, "state")
                if (state == "hidden" || state == "veryHidden") continue      // লুকানো শিট ইমপোর্ট নয়
                val name = p.getAttributeValue(null, "name") ?: "Sheet$idx"
                val rid = p.getAttributeValue(null, "r:id")
                val path = (rid?.let { rels[it] }) ?: "xl/worksheets/sheet$idx.xml"
                files[path]?.let { tables.add(Table(name, readSheet(it, shared))) }
            }
        }
        if (tables.isEmpty()) error("ফাইলে কোনো শিট পাওয়া যায়নি")
        return tables
    }

    private fun parser(b: ByteArray): XmlPullParser =
        Xml.newPullParser().also { it.setInput(ByteArrayInputStream(b), "UTF-8") }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (ch in ref) { if (ch in 'A'..'Z') n = n * 26 + (ch - 'A' + 1) else if (ch in 'a'..'z') n = n * 26 + (ch - 'a' + 1) else break }
        return n - 1
    }

    private fun readSheet(b: ByteArray, shared: List<String>): List<List<String>> {
        val p = parser(b)
        val rows = ArrayList<List<String>>()
        var cur = HashMap<Int, String>()
        var col = 0; var type: String? = null
        var inV = false; var inT = false
        val text = StringBuilder()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> cur = HashMap()
                    "c" -> {
                        val r = p.getAttributeValue(null, "r")
                        if (r != null) col = colIndex(r)
                        type = p.getAttributeValue(null, "t"); text.setLength(0)
                    }
                    "v" -> { inV = true; text.setLength(0) }
                    "t" -> { inT = true }
                }
                XmlPullParser.TEXT -> if (inV || inT) text.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> {
                        val raw = text.toString()
                        val v = when (type) {
                            "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                            else -> raw
                        }
                        if (v.isNotEmpty()) cur[col] = v
                        col++
                    }
                    "row" -> {
                        if (cur.isNotEmpty()) {
                            val max = cur.keys.max()
                            rows.add(List(max + 1) { cur[it] ?: "" })
                            if (rows.size > MAX_ROWS) error("সারির সংখ্যা ${MAX_ROWS}-এর বেশি; ফাইল ভাগ করে ইমপোর্ট করুন")
                        }
                    }
                }
            }
        }
        return rows
    }

    // ---------------- মান বোঝা ----------------
    private fun ascii(s: String): String = String(s.map { c -> Character.digit(c, 10).let { d -> if (d >= 0) '0' + d else c } }.toCharArray())
    private fun normH(s: String) = s.trim().lowercase(Locale.ROOT).filter { !it.isWhitespace() && it !in "_-()[]:.\u00A0" }

    private val NAME = setOf("নাম", "name", "পার্টি", "পার্টিরনাম", "party", "partyname", "customer", "customername", "গ্রাহক", "গ্রাহকেরনাম", "কাস্টমারেরনাম", "সাপ্লায়ারেরনাম", "supplier")
    private val PHONE = setOf("ফোন", "ফোননম্বর", "মোবাইল", "মোবাইলনম্বর", "phone", "mobile", "phonenumber", "contact")
    private val DATE = setOf("তারিখ", "date", "datetime", "সময়")
    private val NOTE = setOf("নোট", "বিবরণ", "মন্তব্য", "note", "notes", "description", "memo", "details")
    private val PROMISE = setOf("প্রতিশ্রুততারিখ", "প্রতিশ্রুতিরতারিখ", "promisedate", "promise")
    private val AMOUNT = setOf("টাকা", "পরিমাণ", "amount", "অংক", "taka")
    private val BALANCE = setOf("ব্যালান্স", "balance", "বাকি", "due", "বকেয়া")
    private val TYPEISH = setOf("ধরন", "type", "লেনদেনেরধরন", "transactiontype", "txntype", "পার্টিরধরন", "partytype", "ক্যাটাগরি", "category", "group", "গ্রুপ")
    private val GAVE_COL = setOf("দিলাম", "gave", "debit", "দিয়েছি")
    private val GOT_COL = setOf("পেলাম", "got", "credit", "পেয়েছি")

    private val GAVE_V = setOf("দিলাম", "gave", "give", "given", "debit", "dr", "বাকিদিলাম", "দিয়েছি")
    private val GOT_V = setOf("পেলাম", "got", "receive", "received", "credit", "cr", "জমা", "পেয়েছি", "পাইলাম")
    private val SALE_V = setOf("বিক্রি", "sale", "sales", "আয়", "income")
    private val EXPENSE_V = setOf("খরচ", "expense", "খরচা", "ব্যয়", "expenses")
    private val CUSTOMER_V = setOf("কাস্টমার", "customer", "গ্রাহক", "ক্রেতা")
    private val SUPPLIER_V = setOf("সাপ্লায়ার", "supplier", "মহাজন", "vendor", "পাইকার")

    private fun parseAmount(raw: String): Long? {
        var s = ascii(raw).trim()
        if (s.isEmpty()) return null
        val neg = s.startsWith("(") && s.endsWith(")") || s.startsWith("-")
        s = s.filter { it.isDigit() || it == '.' }
        if (s.isEmpty()) return null
        val v = s.toDoubleOrNull() ?: return null
        val r = Math.round(v)
        return if (neg) -r else r
    }

    private val dateFormats = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd",
        "dd/MM/yyyy HH:mm", "dd/MM/yyyy", "d/M/yyyy", "dd-MM-yyyy HH:mm", "dd-MM-yyyy", "d-M-yyyy", "dd.MM.yyyy", "d MMMM yyyy", "d MMM yyyy", "MMM d, yyyy"
    )

    /** Excel সিরিয়াল সংখ্যা বা প্রচলিত তারিখ-লেখা; শুধু তারিখ থাকলে দুপুর ১২টা (দিন যেন না সরে) */
    private fun parseDate(raw: String): Long? {
        val s = ascii(raw).trim()
        if (s.isEmpty()) return null
        s.toDoubleOrNull()?.let { serial ->
            if (serial in 20000.0..80000.0) {
                val days = Math.floor(serial)
                val frac = serial - days
                val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = ((days - 25569.0) * 86_400_000.0).toLong() }
                val cal = Calendar.getInstance().apply {
                    clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
                }
                val ms = cal.timeInMillis + Math.round(frac * 86_400_000.0 / 60_000.0) * 60_000L
                return if (frac == 0.0) ms + 12 * 3_600_000L else ms
            }
            return null
        }
        for (f in dateFormats) {
            val fmt = SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }
            val d = try { fmt.parse(s) } catch (e: Exception) { null } ?: continue
            return if (!f.contains("H")) d.time + 12 * 3_600_000L else d.time
        }
        return null
    }

    private fun minute(ms: Long) = ms / 60_000L
    private fun phoneKey(p: String?): String {
        val d = ascii(p.orEmpty()).filter { it.isDigit() }
        return if (d.length >= 7) d.takeLast(10) else ""
    }
    private fun nameKey(n: String) = n.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private class Cols(
        var name: Int = -1, var phone: Int = -1, var date: Int = -1, var note: Int = -1, var amount: Int = -1,
        var balance: Int = -1, var txType: Int = -1, var cashType: Int = -1, var partyKind: Int = -1,
        var gaveAmt: Int = -1, var gotAmt: Int = -1, var promise: Int = -1
    )

    private enum class Kind { TXN, CASH, PARTIES }

    private fun cols(header: List<String>, body: List<List<String>>): Cols {
        val c = Cols()
        val typeish = ArrayList<Int>()
        header.forEachIndexed { i, raw ->
            // "ব্যালান্স (ধনাত্মক=আপনি পাবেন…)" বা "টাকা (BDT)"-এর মতো হেডারের বন্ধনীর অংশ বাদ দিয়ে চিনি
            val h = normH(raw.replace(Regex("[(\\[].*"), ""))
            when {
                h in PROMISE && c.promise < 0 -> c.promise = i
                h in NAME && c.name < 0 -> c.name = i
                h in PHONE && c.phone < 0 -> c.phone = i
                h in DATE && c.date < 0 -> c.date = i
                h in NOTE && c.note < 0 -> c.note = i
                h in GAVE_COL && c.gaveAmt < 0 -> c.gaveAmt = i
                h in GOT_COL && c.gotAmt < 0 -> c.gotAmt = i
                h in AMOUNT && c.amount < 0 -> c.amount = i
                h in BALANCE && c.balance < 0 -> c.balance = i
                h in TYPEISH -> typeish.add(i)
            }
        }
        // "ধরন" কলামের ভূমিকা মান দেখে ঠিক করি
        for (i in typeish) {
            val sample = body.take(60).mapNotNull { it.getOrNull(i)?.let(::normH)?.takeIf { v -> v.isNotEmpty() } }
            fun score(set1: Set<String>, set2: Set<String>) = sample.count { it in set1 || it in set2 }
            val tx = score(GAVE_V, GOT_V); val cs = score(SALE_V, EXPENSE_V); val pk = score(CUSTOMER_V, SUPPLIER_V)
            val best = maxOf(tx, cs, pk)
            if (best == 0) continue
            when (best) {
                tx -> if (c.txType < 0) c.txType = i
                cs -> if (c.cashType < 0) c.cashType = i
                else -> if (c.partyKind < 0) c.partyKind = i
            }
        }
        return c
    }

    private fun kindOf(c: Cols): Kind? = when {
        c.name >= 0 && ((c.amount >= 0 && c.txType >= 0) || c.gaveAmt >= 0 || c.gotAmt >= 0) -> Kind.TXN
        c.name < 0 && c.amount >= 0 && c.cashType >= 0 -> Kind.CASH
        c.name >= 0 -> Kind.PARTIES
        else -> null
    }

    // ---------------- পরিকল্পনা (প্রিভিউ) ----------------
    /** একই চাবির কতগুলো আগে থেকে ডাটাবেসে আছে — ফাইলের এত সারিই "আগে থেকে আছে" ধরা হয়, বেশি হলে নতুন */
    private class Counter {
        private val m = HashMap<String, Int>()
        fun add(k: String) { m[k] = (m[k] ?: 0) + 1 }
        fun take(k: String): Boolean {
            val c = m[k] ?: 0
            if (c <= 0) return false
            m[k] = c - 1
            return true
        }
    }

    private fun namesCompatible(a: String?, b: String): Boolean {
        val x = nameKey(a.orEmpty()); val y = nameKey(b)
        return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
    }

    private fun localDayStart(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    suspend fun plan(db: AppDatabase, tables: List<Table>): Plan {
        val dao = db.dao()
        val existing = dao.allParties()
        val exTxns = dao.allTxns()
        val exCash = dao.allCash()

        val byPhone = HashMap<String, Long>()
        val byName = HashMap<String, MutableList<Pair<Long, Boolean>>>()
        val nameById = HashMap<Long, String>()
        fun reg(id: Long, name: String, phone: String?, sup: Boolean) {
            phoneKey(phone).takeIf { it.isNotEmpty() }?.let { byPhone.putIfAbsent(it, id) }
            byName.getOrPut(nameKey(name)) { ArrayList() }.add(id to sup)
            nameById[id] = name
        }
        existing.forEach { reg(it.id, it.name, it.phone, it.isSupplier) }

        val newParties = ArrayList<NewParty>()
        var temp = 0L
        /** মিললে (id, false); নতুন হলে তৈরি করে (tempId, true) */
        fun resolve(name: String, phone: String?, sup: Boolean?): Pair<Long, Boolean> {
            // ফোন মিললেও নাম অন্তত কাছাকাছি হতে হবে — একই নম্বরের আলাদা দুজন মানুষ যেন মিশে না যায়
            phoneKey(phone).takeIf { it.isNotEmpty() }?.let { k ->
                val pid = byPhone[k]
                if (pid != null && namesCompatible(nameById[pid], name)) return pid to false
            }
            val list = byName[nameKey(name)]
            val hit = list?.firstOrNull { sup == null || it.second == sup } ?: list?.firstOrNull().takeIf { sup == null }
            if (hit != null) return hit.first to false
            temp -= 1
            val isSup = sup ?: false
            val p = phone?.trim()?.ifBlank { null }
            newParties.add(NewParty(temp, name.trim(), p, isSup))
            reg(temp, name, p, isSup)
            return temp to true
        }

        // ডুপ্লিকেট: আগে থেকে ডাটাবেসে থাকা রেকর্ডের সাথেই মেলানো (এক-এক করে গুনে)। ফাইলের ভেতরের একই রকম দুটি বৈধ সারি বাদ পড়ে না।
        // তারিখ-ছাড়া সারির জন্য আলাদা চাবি (তারিখ ছাড়া), নইলে প্রতিবার "এখন" বসে ডুপ্লিকেট ধরা যেত না।
        val txnFull = Counter(); val txnNoDate = Counter()
        exTxns.forEach {
            val base = "${it.partyId}|${it.type}|${it.amount}"; val n = it.note.orEmpty()
            txnFull.add("$base|${minute(it.date)}|$n"); txnNoDate.add("$base|$n")
        }
        val cashFull = Counter(); val cashNoDate = Counter()
        exCash.forEach {
            val base = "${it.isSale}|${it.amount}"; val n = it.note.orEmpty()
            cashFull.add("$base|${minute(it.date)}|$n"); cashNoDate.add("$base|$n")
        }
        fun isDupTxn(ref: Long, type: TxType, amount: Long, date: Long, noDate: Boolean, note: String?): Boolean {
            if (ref <= 0) return false      // নতুন পার্টির আগের লেনদেন থাকতেই পারে না
            val base = "$ref|$type|$amount"; val n = note.orEmpty()
            return if (noDate) txnNoDate.take("$base|$n") else txnFull.take("$base|${minute(date)}|$n")
        }
        fun isDupCash(isSale: Boolean, amount: Long, date: Long, noDate: Boolean, note: String?): Boolean {
            val base = "$isSale|$amount"; val n = note.orEmpty()
            return if (noDate) cashNoDate.take("$base|$n") else cashFull.take("$base|${minute(date)}|$n")
        }

        // কোন কোন শিট কী। শিটের উপরে টাইটেল/ফাঁকা সারি থাকলে প্রথম ১০ সারির মধ্যে আসল হেডার খুঁজি
        class Parsed(val t: Table, val body: List<List<String>>, val c: Cols, val k: Kind?)
        val parsed = tables.mapNotNull { t ->
            if (t.rows.size < 2) null else {
                var pick: Parsed? = null
                for (hi in 0 until minOf(t.rows.size - 1, 10)) {
                    val body = t.rows.drop(hi + 1)
                    val c = cols(t.rows[hi], body)
                    val k = kindOf(c)
                    if (k != null) { pick = Parsed(t, body, c, k); break }
                }
                pick ?: Parsed(t, t.rows.drop(1), cols(t.rows[0], t.rows.drop(1)), null)
            }
        }
        val hasTxnTable = parsed.any { it.k == Kind.TXN }
        val notes = ArrayList<String>()
        val txns = ArrayList<PlanTxn>(); val cash = ArrayList<PlanCash>()
        var dup = 0; var bad = 0
        val now = System.currentTimeMillis()
        var used = 0

        fun cell(row: List<String>, i: Int): String {
            if (i < 0) return ""
            val t = row.getOrNull(i)?.trim().orEmpty()
            // এক্সপোর্টের ফর্মুলা-সুরক্ষার ' শুধু তখনই বাদ, যখন তার পরে = + - @ থাকে (বৈধ নোটের ' অক্ষত)
            return if (t.length > 1 && t[0] == '\'' && t[1] in "=+-@") t.substring(1) else t
        }
        fun supOf(c: Cols, row: List<String>): Boolean? {
            if (c.partyKind < 0) return null
            val v = normH(cell(row, c.partyKind))
            return when { v in SUPPLIER_V -> true; v in CUSTOMER_V -> false; else -> null }
        }

        for (pt in parsed) {
            val c = pt.c
            when (pt.k) {
                Kind.TXN -> {
                    used++
                    for (row in pt.body) {
                        val name = cell(row, c.name)
                        if (name.isEmpty()) { if (row.any { it.isNotBlank() }) bad++; continue }
                        // টাকা ও ধরন: (১) আলাদা "দিলাম"/"পেলাম" কলাম (দুটোতেই মান থাকলে দুটো লেনদেন), নয়তো (২) "টাকা" + "ধরন"
                        val entries = ArrayList<Pair<TxType, Long>>(2)
                        if (c.gaveAmt >= 0 || c.gotAmt >= 0) {
                            val g = parseAmount(cell(row, c.gaveAmt)); val r = parseAmount(cell(row, c.gotAmt))
                            if (g != null && g > 0) entries.add(TxType.GAVE to g)
                            if (r != null && r > 0) entries.add(TxType.GOT to r)
                        } else {
                            val tv = normH(cell(row, c.txType))
                            val type = when { tv in GAVE_V -> TxType.GAVE; tv in GOT_V -> TxType.GOT; else -> null }
                            val amount = parseAmount(cell(row, c.amount))
                            if (type != null && amount != null && amount > 0) entries.add(type to amount)
                        }
                        if (entries.isEmpty()) { bad++; continue }
                        val dRaw = cell(row, c.date)
                        val noDate = dRaw.isEmpty()
                        val date = if (noDate) now else (parseDate(dRaw) ?: run { bad++; null }) ?: continue
                        val (ref, _) = resolve(name, cell(row, c.phone).ifEmpty { null }, supOf(c, row))
                        val note = cell(row, c.note).ifEmpty { null }
                        for ((type, amount) in entries) {
                            if (isDupTxn(ref, type, amount, date, noDate, note)) { dup++; continue }
                            txns.add(PlanTxn(ref, type, amount, date, note))
                        }
                    }
                }
                Kind.CASH -> {
                    used++
                    for (row in pt.body) {
                        val tv = normH(cell(row, c.cashType))
                        val isSale = when { tv in SALE_V -> true; tv in EXPENSE_V -> false; else -> { if (row.any { it.isNotBlank() }) bad++; continue } }
                        val amount = parseAmount(cell(row, c.amount))
                        if (amount == null || amount <= 0) { bad++; continue }
                        val dRaw = cell(row, c.date)
                        val noDate = dRaw.isEmpty()
                        val date = if (noDate) now else (parseDate(dRaw) ?: run { bad++; null }) ?: continue
                        val note = cell(row, c.note).ifEmpty { null }
                        if (isDupCash(isSale, amount, date, noDate, note)) { dup++; continue }
                        cash.add(PlanCash(isSale, amount, date, note))
                    }
                }
                Kind.PARTIES -> {
                    used++
                    var skippedBalance = false
                    for (row in pt.body) {
                        val name = cell(row, c.name)
                        if (name.isEmpty()) { if (row.any { it.isNotBlank() }) bad++; continue }
                        val (ref, created) = resolve(name, cell(row, c.phone).ifEmpty { null }, supOf(c, row))
                        if (created && c.promise >= 0) {
                            parseDate(cell(row, c.promise))?.let { pd ->
                                newParties.firstOrNull { it.tempId == ref && !it.isSupplier }?.promiseDate = localDayStart(pd)
                            }
                        }
                        val bal = if (c.balance >= 0) parseAmount(cell(row, c.balance)) else null
                        if (created && bal != null && bal != 0L) {
                            if (hasTxnTable) skippedBalance = true      // লেনদেনের শিট থাকলে ব্যালান্স আবার যোগ হলে দ্বিগুণ হয়ে যেত
                            else txns.add(PlanTxn(ref, if (bal > 0) TxType.GAVE else TxType.GOT, Math.abs(bal), now, "আগের বাকি"))
                        }
                    }
                    if (skippedBalance) notes.add("\"${pt.t.name}\" শিটের ব্যালান্স বাদ দেওয়া হয়েছে, কারণ ফাইলে লেনদেনের শিটও আছে (নইলে দ্বিগুণ হতো)")
                }
                null -> notes.add("\"${pt.t.name}\" শিটের কলাম চেনা যায়নি, বাদ দেওয়া হয়েছে")
            }
        }
        if (used == 0) notes.add("কোনো চেনা ছক পাওয়া যায়নি। প্রথম সারিতে কলামের নাম (নাম, টাকা, ধরন, তারিখ…) থাকতে হবে — \"নমুনা ফাইল\" দেখুন")
        return Plan(newParties, txns, cash, dup, bad, notes)
    }

    // ---------------- প্রয়োগ ----------------
    suspend fun apply(db: AppDatabase, plan: Plan, auditSummary: String) {
        val d = db.dao()
        db.withTransaction {
            val idMap = HashMap<Long, Long>()
            plan.newParties.forEach { idMap[it.tempId] = d.insertParty(Party(name = it.name, phone = it.phone, isSupplier = it.isSupplier, promiseDate = it.promiseDate)) }
            d.insertTxns(plan.txns.map {
                Txn(partyId = if (it.partyRef < 0) idMap.getValue(it.partyRef) else it.partyRef,
                    type = it.type, amount = it.amount, note = it.note, date = it.date)
            })
            d.insertCashes(plan.cash.map { CashEntry(isSale = it.isSale, amount = it.amount, note = it.note, date = it.date) })
            d.insertAudit(AuditEntry(action = "IMPORT", entity = "DATA", partyName = "", summary = auditSummary))
        }
    }
}
