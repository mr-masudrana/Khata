package com.example.khata.data

import java.util.Calendar

enum class AlertKind { PROMISE_TODAY, PROMISE_OVERDUE, OLD_DEBT }

/** হোমের নোটিফিকেশন তালিকার একটি সারি; days = প্রতিশ্রুত তারিখ কত দিন আগে পেরিয়েছে / বাকি কত দিনের পুরনো */
data class DueAlert(
    val partyId: Long,
    val name: String,
    val photoUrl: String?,
    val kind: AlertKind,
    val balance: Long,
    val days: Int
)

object DueAlerts {
    const val OLD_DEBT_DAYS = 30   // এর বেশি দিন বাকি থাকলে সতর্কতা
    private const val DAY = 24L * 60 * 60 * 1000

    private fun dayStart(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** দিনের সংখ্যা (DST-নিরাপদ: আধা দিন যোগ করে ভাগ) */
    private fun daysBetween(from: Long, to: Long): Int = ((to - from + DAY / 2) / DAY).toInt()

    /**
     * সবচেয়ে পুরনো যে বাকি এখনো শোধ হয়নি তার তারিখ। পেলাম (GOT) পুরনো দিলাম (GAVE)-এর থেকে আগে কাটে (FIFO)।
     * কিছু বাকি না থাকলে null।
     */
    fun oldestUnpaid(txns: List<Txn>): Long? {
        var got = txns.filter { it.type == TxType.GOT }.sumOf { it.amount }
        for (g in txns.filter { it.type == TxType.GAVE }.sortedBy { it.date }) {
            if (got >= g.amount) got -= g.amount else return g.date
        }
        return null
    }

    /** শুধু কাস্টমার (আপনি পাবেন এমন) নিয়ে; সবচেয়ে জরুরি আগে */
    fun compute(customers: List<PartyWithBalance>, txns: List<Txn>, now: Long = System.currentTimeMillis()): List<DueAlert> {
        val today = dayStart(now)
        val byParty = txns.groupBy { it.partyId }
        val out = ArrayList<DueAlert>()
        for (p in customers) {
            if (p.isSupplier || p.balance <= 0) continue
            p.promiseDate?.let { pd ->
                when {
                    pd < today -> out += DueAlert(p.id, p.name, p.photoUrl, AlertKind.PROMISE_OVERDUE, p.balance, daysBetween(pd, today))
                    pd == today || dayStart(pd) == today -> out += DueAlert(p.id, p.name, p.photoUrl, AlertKind.PROMISE_TODAY, p.balance, 0)
                }
            }
            byParty[p.id]?.let { list ->
                oldestUnpaid(list)?.let { d ->
                    val age = daysBetween(dayStart(d), today)
                    if (age > OLD_DEBT_DAYS) out += DueAlert(p.id, p.name, p.photoUrl, AlertKind.OLD_DEBT, p.balance, age)
                }
            }
        }
        return out.sortedWith(compareBy<DueAlert> { it.kind.ordinal }.thenByDescending { it.days })
    }
}
