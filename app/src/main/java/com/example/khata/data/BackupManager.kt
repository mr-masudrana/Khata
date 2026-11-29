package com.example.khata.data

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

object BackupManager {
    private const val CHUNK = 250_000          // Base64 (ASCII) অক্ষর; Firestore ডকুমেন্ট ১MB সীমার অনেক নিচে
    private const val MAX_CHUNKS = 30          // একটি ব্যাচে ১০MB সীমা এড়াতে
    private const val TIMEOUT_MS = 30_000L

    private class Snapshot(val parties: List<Party>, val txns: List<Txn>, val cash: List<CashEntry>)

    private fun uid() = FirebaseAuth.getInstance().currentUser?.uid ?: error("আগে লগইন করুন")
    private fun doc() = FirebaseFirestore.getInstance().collection("backups").document(uid())

    /** নেটওয়ার্ক কাজে সময়সীমা: অফলাইনে অনন্তকাল ঝুলে থাকবে না */
    private suspend fun <T> net(block: suspend () -> T): T =
        try { withTimeout(TIMEOUT_MS) { block() } }
        catch (e: TimeoutCancellationException) { error("সময় শেষ — ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন") }

    suspend fun export(db: AppDatabase): String {
        val d = db.dao()
        val parties = d.allParties(); val txns = d.allTxns(); val cash = d.allCash()
        return withContext(Dispatchers.Default) {
            val root = JSONObject().put("version", 1)
            root.put("parties", JSONArray().also { a -> parties.forEach {
                a.put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone ?: JSONObject.NULL)
                    .put("isSupplier", it.isSupplier).put("createdAt", it.createdAt)) } })
            root.put("txns", JSONArray().also { a -> txns.forEach {
                a.put(JSONObject().put("id", it.id).put("partyId", it.partyId).put("type", it.type.name)
                    .put("amount", it.amount).put("note", it.note ?: JSONObject.NULL).put("date", it.date)) } })
            root.put("cash", JSONArray().also { a -> cash.forEach {
                a.put(JSONObject().put("id", it.id).put("isSale", it.isSale).put("amount", it.amount)
                    .put("note", it.note ?: JSONObject.NULL).put("date", it.date)) } })
            root.toString()
        }
    }

    private fun parse(json: String): Snapshot {
        val root = JSONObject(json)
        require(root.optInt("version", 0) == 1) { "অজানা ব্যাকআপ সংস্করণ" }
        fun JSONObject.str(k: String) = if (isNull(k)) null else getString(k)
        val parties = root.getJSONArray("parties").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            Party(it.getLong("id"), it.getString("name"), it.str("phone"), it.getBoolean("isSupplier"), it.getLong("createdAt")) }
        val txns = root.getJSONArray("txns").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            Txn(it.getLong("id"), it.getLong("partyId"), TxType.valueOf(it.getString("type")),
                it.getLong("amount"), it.str("note"), it.getLong("date")) }
        val cash = root.getJSONArray("cash").let { a -> List(a.length()) { a.getJSONObject(it) } }.map {
            CashEntry(it.getLong("id"), it.getBoolean("isSale"), it.getLong("amount"), it.str("note"), it.getLong("date")) }
        return Snapshot(parties, txns, cash)
    }

    suspend fun restore(db: AppDatabase, json: String) {
        val s = withContext(Dispatchers.Default) { parse(json) }   // আগে পুরো যাচাই, তারপর মোছা (অ্যাটমিক)
        db.withTransaction {
            val d = db.dao()
            d.clearTxns(); d.clearParties(); d.clearCash()
            d.insertParties(s.parties); d.insertTxns(s.txns); d.insertCashes(s.cash)
        }
    }

    /** ডাটা পাসফ্রেজ দিয়ে এনক্রিপ্ট হয়ে যায়; পাসফ্রেজ ছাড়া ক্লাউডের ডাটা পড়া যায় না */
    suspend fun upload(db: AppDatabase, pass: CharArray) {
        val parts = withContext(Dispatchers.Default) { BackupCrypto.encrypt(export(db), pass).chunked(CHUNK) }
        require(parts.size <= MAX_CHUNKS) { "ব্যাকআপ অনেক বড় (সীমা প্রায় ৭ MB)" }
        val doc = doc()
        val fs = FirebaseFirestore.getInstance()
        net {
            val old = doc.collection("chunks").get(Source.SERVER).await()
            val batch = fs.batch()
            old.documents.forEach { batch.delete(it.reference) }
            parts.forEachIndexed { i, p -> batch.set(doc.collection("chunks").document("c$i"), mapOf("i" to i, "data" to p)) }
            batch.set(doc, mapOf("count" to parts.size, "enc" to 1, "updatedAt" to System.currentTimeMillis()))
            batch.commit().await()
        }
    }

    suspend fun download(db: AppDatabase, pass: CharArray) {
        val doc = doc()
        val data = net {
            val head = doc.get(Source.SERVER).await()
            if (!head.exists()) error("কোনো ব্যাকআপ পাওয়া যায়নি")
            val count = head.getLong("count")?.toInt() ?: error("ব্যাকআপ নষ্ট")
            val chunks = doc.collection("chunks").orderBy("i").get(Source.SERVER).await()
            check(chunks.size() == count) { "ব্যাকআপ অসম্পূর্ণ" }
            chunks.documents.joinToString("") { it.getString("data") ?: error("ব্যাকআপ নষ্ট") }
        }
        // পুরনো (এনক্রিপশনহীন) ব্যাকআপও ফেরানো যাবে
        val json = withContext(Dispatchers.Default) {
            if (BackupCrypto.isEncrypted(data)) BackupCrypto.decrypt(data, pass) else data
        }
        restore(db, json)
    }

    suspend fun lastBackupOrNull(): Long? =
        try { net { doc().get(Source.SERVER).await().getLong("updatedAt") } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { null }
}
