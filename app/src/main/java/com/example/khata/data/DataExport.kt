package com.example.khata.data

import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Excel (.xlsx) ও CSV এক্সপোর্ট। কোনো বাইরের লাইব্রেরি লাগে না — .xlsx আসলে XML-এর ZIP, নিজেই বানানো হয়।
 * কলামের নাম/মান এমনভাবে রাখা যাতে এক্সপোর্ট করা ফাইল আবার ইমপোর্ট করা যায় (DataImport)।
 */
object DataExport {
    /** cell: String, Long বা null */
    class Sheet(val name: String, val header: List<String>, val rows: List<List<Any?>>)

    const val SHEET_PARTIES = "পার্টি"
    const val SHEET_TXNS = "লেনদেন"
    const val SHEET_CASH = "ক্যাশবক্স"

    private fun dt(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))
    private fun d(ms: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    suspend fun sheets(db: AppDatabase): List<Sheet> {
        val dao = db.dao()
        val parties = dao.allParties()
        val txns = dao.allTxns().sortedBy { it.date }
        val cash = dao.allCash().sortedBy { it.date }
        val byId = parties.associateBy { it.id }
        val bal = HashMap<Long, Long>()
        txns.forEach { bal.merge(it.partyId, if (it.type == TxType.GAVE) it.amount else -it.amount, Long::plus) }
        fun kind(p: Party) = if (p.isSupplier) "সাপ্লায়ার" else "কাস্টমার"

        val ps = Sheet(SHEET_PARTIES,
            listOf("নাম", "ফোন", "ধরন", "ব্যালান্স (ধনাত্মক=আপনি পাবেন, ঋণাত্মক=আপনি দেবেন)", "প্রতিশ্রুত তারিখ"),
            parties.sortedBy { it.name }.map { p ->
                listOf(p.name, p.phone, kind(p), bal[p.id] ?: 0L, p.promiseDate?.let { d(it) })
            })
        val ts = Sheet(SHEET_TXNS,
            listOf("তারিখ", "নাম", "ফোন", "পার্টির ধরন", "লেনদেনের ধরন", "টাকা", "নোট"),
            txns.mapNotNull { t ->
                val p = byId[t.partyId] ?: return@mapNotNull null
                listOf(dt(t.date), p.name, p.phone, kind(p), if (t.type == TxType.GAVE) "দিলাম" else "পেলাম", t.amount, t.note)
            })
        val cs = Sheet(SHEET_CASH,
            listOf("তারিখ", "ধরন", "টাকা", "নোট"),
            cash.map { c -> listOf(dt(c.date), if (c.isSale) "বিক্রি" else "খরচ", c.amount, c.note) })
        return listOf(ps, ts, cs)
    }

    /** ইমপোর্টের ফরম্যাট বোঝাতে নমুনা */
    fun templateSheet() = Sheet(SHEET_TXNS,
        listOf("তারিখ", "নাম", "ফোন", "পার্টির ধরন", "লেনদেনের ধরন", "টাকা", "নোট"),
        listOf(
            listOf("2026-11-01", "রহিম", "01711000000", "কাস্টমার", "দিলাম", 1500L, "চাল-ডাল"),
            listOf("2026-11-10", "রহিম", "01711000000", "কাস্টমার", "পেলাম", 500L, "আংশিক জমা"),
            listOf("2026-11-05", "করিম ট্রেডার্স", null, "সাপ্লায়ার", "পেলাম", 8000L, "মাল নিলাম")
        ))

    // ---------------- CSV ----------------
    private fun csvCell(v: Any?): String {
        var s = when (v) { null -> ""; else -> v.toString() }
        // Excel-এ ফর্মুলা হিসেবে চলা ঠেকাতে (CSV injection)
        // শুধু লেখার (String) ঘরে; সংখ্যা (যেমন ঋণাত্মক ব্যালান্স) যেমন আছে তেমন
        if (v is String && s.isNotEmpty() && s[0] in "=+-@\t\r") s = "'$s"
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    /** UTF-8 (BOM সহ — Excel-এ বাংলা ঠিক দেখায়) */
    fun csv(sheet: Sheet): ByteArray {
        val sb = StringBuilder("\uFEFF")
        sb.append(sheet.header.joinToString(",") { csvCell(it) }).append("\r\n")
        sheet.rows.forEach { r -> sb.append(r.joinToString(",") { csvCell(it) }).append("\r\n") }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    // ---------------- XLSX ----------------
    private fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) when {
            c == '&' -> sb.append("&amp;")
            c == '<' -> sb.append("&lt;")
            c == '>' -> sb.append("&gt;")
            c == '"' -> sb.append("&quot;")
            c < ' ' && c != '\t' && c != '\n' && c != '\r' -> {}     // XML-এ অবৈধ নিয়ন্ত্রণ অক্ষর বাদ
            else -> sb.append(c)
        }
        return sb.toString()
    }

    private fun colName(i: Int): String {
        var n = i; val sb = StringBuilder()
        do { sb.insert(0, ('A' + n % 26)); n = n / 26 - 1 } while (n >= 0)
        return sb.toString()
    }

    private fun sheetXml(sh: Sheet): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        sb.append("""<cols><col min="1" max="${sh.header.size}" width="24" customWidth="1"/></cols><sheetData>""")
        fun cell(r: Int, c: Int, v: Any?, style: Int) {
            val ref = colName(c) + r
            when (v) {
                null -> {}
                is Long -> sb.append("""<c r="$ref"><v>$v</v></c>""")
                is Int -> sb.append("""<c r="$ref"><v>$v</v></c>""")
                else -> sb.append("""<c r="$ref" t="inlineStr"${if (style > 0) " s=\"$style\"" else ""}><is><t xml:space="preserve">${esc(v.toString())}</t></is></c>""")
            }
        }
        sb.append("""<row r="1">""")
        sh.header.forEachIndexed { c, h -> cell(1, c, h, 1) }
        sb.append("</row>")
        sh.rows.forEachIndexed { i, row ->
            sb.append("""<row r="${i + 2}">""")
            row.forEachIndexed { c, v -> cell(i + 2, c, v, 0) }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun xlsx(sheets: List<Sheet>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            val xml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
            put("[Content_Types].xml", xml +
                """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
                """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
                """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
                sheets.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } +
                "</Types>")
            put("_rels/.rels", xml +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", xml +
                """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""" +
                sheets.mapIndexed { i, s -> """<sheet name="${esc(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") +
                "</sheets></workbook>")
            put("xl/_rels/workbook.xml.rels", xml +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" } +
                """<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            put("xl/styles.xml", xml +
                """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
                """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>""" +
                """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
                """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
                """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
                """<cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
                """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs>""" +
                """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        }
        return bos.toByteArray()
    }
}
