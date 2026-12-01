package com.example.khata.data

import android.util.Base64
import androidx.room.withTransaction
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object BackupManager {
    private const val CHUNK = 250_000          // Base64 (ASCII) অক্ষর; Firestore ডকুমেন্ট ১MB সীমার অনেক নিচে
    private const val MAX_CHUNKS = 30          // একটি ব্যাচে ১০MB সীমা এড়াতে
    private const val TIMEOUT_MS = 30_000L

    private class Snapshot(val parties: List<Party>, val txns: List<Txn>, val cash: List<CashEntry>, val audit: List<AuditEntry>?)

    private fun uid() = FirebaseAuth.getInstance().currentUser?.uid ?: error("আগে লগইন করুন")
    private fun doc() = FirebaseFirestore.getInstance().collection("backups").document(uid())

    /** নেটওয়ার্ক কাজে সময়সীমা: অফলাইনে অনন্তকাল ঝুলে থাকবে না */
    private suspend fun <T> net(block: suspend () -> T): T =
        try { withTimeout(TIMEOUT_MS) { block() } }
        catch (e: TimeoutCancellationException) { error("সময় শেষ — ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন") }

    suspend fun export(db: AppDatabase): String {
        val d = db.dao()
        val parties = d.allParties(); val txns = d.allTxns(); val cash = d.allCash(); val audit = d.allAudit()
        return withContext(Dispatchers.Default) {
            val root = JSONObject().put("version", 1)
            root.put("parties", JSONArray().also { a -> parties.forEach {
                a.put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone ?: JSONObject.NULL)
                    .put("isSupplier", it.isSupplier).put("createdAt", it.createdAt)
                    .put("photoUrl", it.photoUrl ?: JSONObject.NULL)
                    .put("promiseDate", it.promiseDate ?: JSONObject.NULL)) } })
            root.put("txns", JSONArray().also { a -> txns.forEach {
                a.put(JSONObject().put("id", it.id).put("partyId", it.partyId).put("type", it.type.name)
                    .put("amount", it.amount).put("note", it.note ?: JSONObject.NULL).put("date", it.date)) } })
            root.put("cash", JSONArray().also { a -> cash.forEach {
                a.put(JSONObject().put("id", it.id).put("isSale", it.isSale).put("amount", it.amount)
                    .put("note", it.note ?: JSONObject.NULL).put("date", it.date)) } })
            root.put("audit", JSONArray().also { a -> audit.forEach {
                a.put(JSONObject().put("id", it.id).put("ts", it.ts).put("action", it.action).put("entity", it.entity)
                    .put("partyId", it.partyId ?: JSONObject.NULL).put("partyName", it.partyName).put("summary", it.summary)) } })
            root.toString()
        }
    }

    private fun parse(json: String): Snapshot {
        val root = JSONObject(json)
        require(root.optInt("version", 0) == 1) { "অজানা ব্যাকআপ সংস্করণ" }
        fun JSONObject.str(k: String) = if (isNull(k)) null else getString(k)
        val parties = root.getJSONArray("parties").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            Party(it.getLong("id"), it.getString("name"), it.str("phone"), it.getBoolean("isSupplier"), it.getLong("createdAt"), it.str("photoUrl"),
                if (it.isNull("promiseDate") || !it.has("promiseDate")) null else it.getLong("promiseDate")) }
        val txns = root.getJSONArray("txns").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            Txn(it.getLong("id"), it.getLong("partyId"), TxType.valueOf(it.getString("type")),
                it.getLong("amount"), it.str("note"), it.getLong("date")) }
        val cash = root.getJSONArray("cash").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            CashEntry(it.getLong("id"), it.getBoolean("isSale"), it.getLong("amount"), it.str("note"), it.getLong("date")) }
        // পুরনো ব্যাকআপে "audit" নেই — তখন null (রিস্টোরে বর্তমান ইতিহাস অক্ষত থাকে)
        val audit = if (root.has("audit")) root.getJSONArray("audit").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            AuditEntry(it.getLong("id"), it.getLong("ts"), it.getString("action"), it.getString("entity"),
                if (it.isNull("partyId")) null else it.getLong("partyId"), it.getString("partyName"), it.getString("summary")) } else null
        return Snapshot(parties, txns, cash, audit)
    }

    suspend fun restore(db: AppDatabase, json: String) {
        val s = withContext(Dispatchers.Default) { parse(json) }   // আগে পুরো যাচাই, তারপর মোছা (অ্যাটমিক)
        db.withTransaction {
            val d = db.dao()
            d.clearTxns(); d.clearParties(); d.clearCash()
            d.insertParties(s.parties); d.insertTxns(s.txns); d.insertCashes(s.cash)
            if (s.audit != null) { d.clearAudit(); d.insertAudits(s.audit) }
        }
    }

    /** পুরনো পাসফ্রেজ-এনক্রিপ্টেড ব্যাকআপ ফেরাতে পুরনো পাসফ্রেজ লাগে */
    class NeedsPassphrase : Exception("এটি আগের পাসফ্রেজ দিয়ে তালাবদ্ধ পুরনো ব্যাকআপ। নিচে আগের পাসফ্রেজ লিখে আবার চেষ্টা করুন")

    class Head(val updatedAt: Long?, val legacyEncrypted: Boolean)

    private const val PLAIN_PREFIX = "z1:"

    // GZIP + Base64: ছোট হয়, ASCII থাকে (Firestore-এর আকার-সীমা নিরাপদ)
    private fun pack(json: String): String {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return PLAIN_PREFIX + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    private fun unpack(data: String): String {
        val bytes = Base64.decode(data.removePrefix(PLAIN_PREFIX), Base64.NO_WRAP)
        return GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    /**
     * অ্যাকাউন্টের (uid) নিচে ব্যাকআপ রাখা হয়; Firestore নিয়মে শুধু ওই অ্যাকাউন্টই পড়তে/লিখতে পারে।
     * আলাদা কোনো কী/পাসফ্রেজ লাগে না।
     */
    /** ব্যাকআপ আপলোড করে; পরিবর্তন চেনার জন্য ডাটার SHA-256 ফেরত দেয় */
    suspend fun upload(db: AppDatabase): String {
        val json = export(db)
        uploadJson(json)
        return sha256(json)
    }

    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    suspend fun uploadJson(json: String) {
        val parts = withContext(Dispatchers.Default) { pack(json).chunked(CHUNK) }
        require(parts.size <= MAX_CHUNKS) { "ব্যাকআপ অনেক বড় (সীমা প্রায় ৭ MB)" }
        val doc = doc()
        val fs = FirebaseFirestore.getInstance()
        net {
            val old = doc.collection("chunks").get(Source.SERVER).await()
            val batch = fs.batch()
            old.documents.forEach { batch.delete(it.reference) }
            parts.forEachIndexed { i, p -> batch.set(doc.collection("chunks").document("c$i"), mapOf("i" to i, "data" to p)) }
            batch.set(doc, mapOf("count" to parts.size, "enc" to 0, "fmt" to "z1", "updatedAt" to System.currentTimeMillis()))
            batch.commit().await()
        }
    }

    /** oldPass: শুধু আগের (পাসফ্রেজ-এনক্রিপ্টেড) ব্যাকআপ ফেরাতে লাগে */
    suspend fun download(db: AppDatabase, oldPass: CharArray? = null) {
        val doc = doc()
        val data = net {
            val head = doc.get(Source.SERVER).await()
            if (!head.exists()) error("এই অ্যাকাউন্টে কোনো ব্যাকআপ পাওয়া যায়নি")
            val count = head.getLong("count")?.toInt() ?: error("ব্যাকআপ নষ্ট")
            val chunks = doc.collection("chunks").orderBy("i").get(Source.SERVER).await()
            check(chunks.size() == count) { "ব্যাকআপ অসম্পূর্ণ" }
            chunks.documents.joinToString("") { it.getString("data") ?: error("ব্যাকআপ নষ্ট") }
        }
        val json = withContext(Dispatchers.Default) {
            when {
                BackupCrypto.isEncrypted(data) -> {
                    if (oldPass == null || oldPass.isEmpty()) throw NeedsPassphrase()
                    BackupCrypto.decrypt(data, oldPass)
                }
                data.startsWith(PLAIN_PREFIX) -> unpack(data)
                else -> data   // সবচেয়ে পুরনো সরল JSON ব্যাকআপ
            }
        }
        restore(db, json)
    }

    /** ক্লাউডের ব্যাকআপের তথ্য; ব্যাকআপ না থাকলে null, নেটওয়ার্ক ত্রুটিতে exception */
    suspend fun head(): Head? = net {
        val s = doc().get(Source.SERVER).await()
        if (!s.exists()) null else Head(s.getLong("updatedAt"), s.getLong("enc") == 1L)
    }

    suspend fun headOrNull(): Head? =
        try { head() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { null }

    suspend fun lastBackupOrNull(): Long? = headOrNull()?.updatedAt
}
