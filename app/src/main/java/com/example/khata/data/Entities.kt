package com.example.khata.data

import androidx.room.*

@Entity(tableName = "parties")
data class Party(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val isSupplier: Boolean = false,   // false = কাস্টমার, true = সরবরাহকারী
    val createdAt: Long = System.currentTimeMillis()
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

data class PartyWithBalance(
    val id: Long,
    val name: String,
    val phone: String?,
    val isSupplier: Boolean,
    val balance: Long   // ধনাত্মক = আপনি পাবেন, ঋণাত্মক = আপনি দেবেন
)
