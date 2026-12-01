package com.example.khata.data

import androidx.room.*

@Entity(tableName = "parties")
data class Party(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val isSupplier: Boolean = false,   // false = কাস্টমার, true = সাপ্লায়ার
    val createdAt: Long = System.currentTimeMillis(),
    val photoUrl: String? = null,      // Cloudinary ছবির লিংক (ঐচ্ছিক)
    val promiseDate: Long? = null      // কাস্টমার যে দিন পরিশোধের কথা দিয়েছে (দিনের শুরু, স্থানীয় সময়)
)

// type: GAVE = দিলাম, GOT = পেলাম
enum class TxType { GAVE, GOT }

@Entity(
    tableName = "transactions",
    foreignKeys = [ForeignKey(
        entity = Party::class,
        parentColumns = ["id"],
        childColumns = ["partyId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("partyId")]
)
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val partyId: Long,
    val type: TxType,
    val amount: Long,              // পয়সা নয়, টাকা (পূর্ণ সংখ্যা) — পরে পয়সায় বদলানো যাবে
    val note: String? = null,
    val date: Long = System.currentTimeMillis()
)

@Entity(tableName = "cash_entries")
data class CashEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isSale: Boolean,           // true = বিক্রি, false = খরচ
    val amount: Long,
    val note: String? = null,
    val date: Long = System.currentTimeMillis()
)

// এডিট/ডিলিট/ইমপোর্টের ইতিহাস। action: EDIT | DELETE | IMPORT; entity: TXN | PARTY | DATA
@Entity(tableName = "audit_log")
data class AuditEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    val action: String,
    val entity: String,
    val partyId: Long? = null,     // পার্টি মুছে গেলেও ইতিহাস থাকে, তাই ForeignKey নেই
    val partyName: String,
    val summary: String
)

// Google Keep-এর মতো নোট। চেকলিস্ট হলে body-র প্রতি লাইন "[ ] লেখা" বা "[x] লেখা"
@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val body: String = "",
    val isChecklist: Boolean = false,
    val color: Int = 0,                // NoteColors-এর ইনডেক্স (০ = ডিফল্ট)
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class PartyWithBalance(
    val id: Long,
    val name: String,
    val phone: String?,
    val isSupplier: Boolean,
    val photoUrl: String?,
    val balance: Long,  // ধনাত্মক = আপনি পাবেন, ঋণাত্মক = আপনি দেবেন
    val promiseDate: Long? = null
)

// সব পার্টির লেনদেন একসাথে দেখানোর জন্য (টেবিল নয়, শুধু কোয়েরির ফলাফল — স্কিমা বদলায় না)
data class TxnWithParty(
    val id: Long,
    val partyId: Long,
    val type: TxType,
    val amount: Long,
    val note: String?,
    val date: Long,
    val partyName: String,
    val isSupplier: Boolean,
    val partyPhoto: String?
)
