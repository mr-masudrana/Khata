package com.example.khata.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Insert suspend fun insertParty(p: Party): Long
    @Insert suspend fun insertTxn(t: Txn): Long
    @Insert suspend fun insertCash(c: CashEntry): Long
    @Delete suspend fun deleteTxn(t: Txn)
    @Update suspend fun updateTxn(t: Txn)

    @Query("UPDATE parties SET name = :name, phone = :phone WHERE id = :id")
    suspend fun updatePartyInfo(id: Long, name: String, phone: String?)

    @Query("UPDATE parties SET promiseDate = :ts WHERE id = :id")
    suspend fun updatePartyPromise(id: Long, ts: Long?)

    // রিমাইন্ডারের জন্য: প্রতিশ্রুত তারিখ [from, to]-এর মধ্যে এবং এখনো বাকি আছে এমন কাস্টমার
    @Query("""
        SELECT p.id, p.name, p.phone, p.isSupplier, p.photoUrl,
        COALESCE(SUM(CASE WHEN t.type = 'GAVE' THEN t.amount
                          WHEN t.type = 'GOT' THEN -t.amount END), 0) AS balance, p.promiseDate AS promiseDate
        FROM parties p LEFT JOIN transactions t ON t.partyId = p.id
        WHERE p.isSupplier = 0 AND p.promiseDate IS NOT NULL AND p.promiseDate BETWEEN :from AND :to
        GROUP BY p.id HAVING balance > 0 ORDER BY p.promiseDate
    """)
    suspend fun promisesDue(from: Long, to: Long): List<PartyWithBalance>

    @Query("UPDATE parties SET photoUrl = :url WHERE id = :id")
    suspend fun updatePartyPhoto(id: Long, url: String?)

    // লেনদেনগুলো ForeignKey.CASCADE এ নিজে মুছে যায়
    @Query("DELETE FROM parties WHERE id = :id")
    suspend fun deleteParty(id: Long)

    // GAVE (দিলাম) = আপনি পাবেন (+), GOT (পেলাম) = কমবে (-)
    @Query("""
        SELECT p.id, p.name, p.phone, p.isSupplier, p.photoUrl,
        COALESCE(SUM(CASE WHEN t.type = 'GAVE' THEN t.amount
                          WHEN t.type = 'GOT' THEN -t.amount END), 0) AS balance, p.promiseDate AS promiseDate
        FROM parties p LEFT JOIN transactions t ON t.partyId = p.id
        WHERE p.isSupplier = :supplier
        GROUP BY p.id ORDER BY p.name
    """)
    fun partiesWithBalance(supplier: Boolean): Flow<List<PartyWithBalance>>

    @Query("SELECT * FROM transactions WHERE partyId = :id ORDER BY date DESC")
    fun txnsFor(id: Long): Flow<List<Txn>>

    // লেনদেন ট্যাব ও হোমের "সাম্প্রতিক লেনদেন" — সব পার্টির মিলিয়ে, নতুন আগে
    @Query("""
        SELECT t.id AS id, t.partyId AS partyId, t.type AS type, t.amount AS amount,
               t.note AS note, t.date AS date, p.name AS partyName, p.isSupplier AS isSupplier, p.photoUrl AS partyPhoto
        FROM transactions t INNER JOIN parties p ON p.id = t.partyId
        ORDER BY t.date DESC, t.id DESC LIMIT 500
    """)
    fun allTxnsWithParty(): Flow<List<TxnWithParty>>

    // লেনদেন ট্যাব ও PDF রিপোর্টের জন্য — কোনো সীমা নেই, নইলে পুরনো তারিখের ফিল্টার/মোট ভুল আসে
    @Query("""
        SELECT t.id AS id, t.partyId AS partyId, t.type AS type, t.amount AS amount,
               t.note AS note, t.date AS date, p.name AS partyName, p.isSupplier AS isSupplier, p.photoUrl AS partyPhoto
        FROM transactions t INNER JOIN parties p ON p.id = t.partyId
        ORDER BY t.date DESC, t.id DESC
    """)
    fun allTxnsWithPartyAll(): Flow<List<TxnWithParty>>

    // ক্যাশবক্স ট্যাবে তারিখ ফিল্টারের জন্য সব এন্ট্রি (নতুন আগে)
    @Query("SELECT * FROM cash_entries ORDER BY date DESC, id DESC")
    fun cashEntriesFlow(): Flow<List<CashEntry>>

    @Query("SELECT * FROM cash_entries WHERE date BETWEEN :from AND :to ORDER BY date DESC")
    fun cashBetween(from: Long, to: Long): Flow<List<CashEntry>>

    @Query("""
        SELECT p.id, p.name, p.phone, p.isSupplier, p.photoUrl,
        COALESCE(SUM(CASE WHEN t.type = 'GAVE' THEN t.amount
                          WHEN t.type = 'GOT' THEN -t.amount END), 0) AS balance, p.promiseDate AS promiseDate
        FROM parties p LEFT JOIN transactions t ON t.partyId = p.id
        WHERE p.id = :id GROUP BY p.id
    """)
    fun partyWithBalance(id: Long): Flow<PartyWithBalance?>

    // ইতিহাস (নতুন আগে)
    @Insert suspend fun insertAudit(a: AuditEntry): Long
    @Query("SELECT * FROM audit_log ORDER BY ts DESC, id DESC LIMIT 2000")
    fun auditFlow(): Flow<List<AuditEntry>>
    @Query("SELECT * FROM transactions WHERE id = :id") suspend fun txnById(id: Long): Txn?
    @Query("SELECT * FROM parties WHERE id = :id") suspend fun partyById(id: Long): Party?
    @Query("SELECT COUNT(*) FROM transactions WHERE partyId = :id") suspend fun txnCountFor(id: Long): Int

    // ব্যাকআপ / রিস্টোর
    @Query("SELECT * FROM audit_log ORDER BY id") suspend fun allAudit(): List<AuditEntry>
    @Query("DELETE FROM audit_log") suspend fun clearAudit()
    @Insert suspend fun insertAudits(l: List<AuditEntry>)
    @Query("SELECT * FROM parties") suspend fun allParties(): List<Party>
    @Query("SELECT * FROM transactions") suspend fun allTxns(): List<Txn>
    @Query("SELECT * FROM transactions") fun allTxnsFlow(): Flow<List<Txn>>
    @Query("SELECT * FROM cash_entries") suspend fun allCash(): List<CashEntry>
    @Query("DELETE FROM transactions") suspend fun clearTxns()
    @Query("DELETE FROM parties") suspend fun clearParties()
    @Query("DELETE FROM cash_entries") suspend fun clearCash()
    @Insert suspend fun insertParties(l: List<Party>)
    @Insert suspend fun insertTxns(l: List<Txn>)
    @Insert suspend fun insertCashes(l: List<CashEntry>)

    // নোট (id আগে থেকেই দেওয়া থাকে, তাই REPLACE দিয়ে একই নোট বারবার সেভ করলে ডুপ্লিকেট হয় না)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertNote(n: Note): Long
    @Query("DELETE FROM notes WHERE id = :id") suspend fun deleteNote(id: Long)
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun noteById(id: Long): Note?
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAt DESC") fun notesFlow(): Flow<List<Note>>
    @Query("SELECT * FROM notes ORDER BY id") suspend fun allNotes(): List<Note>
    @Query("DELETE FROM notes") suspend fun clearNotes()
    @Insert suspend fun insertNotes(l: List<Note>)
}
