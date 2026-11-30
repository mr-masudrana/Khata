package com.example.khata.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.khata.data.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar

class LedgerViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).dao()

    val customers = dao.partiesWithBalance(false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val suppliers = dao.partiesWithBalance(true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentTxns = dao.allTxnsWithParty()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCashState = dao.cashEntriesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // হোমের নোটিফিকেশন: প্রতিশ্রুত তারিখ আজ/পেরিয়ে গেছে, বা এক মাসের বেশি বাকি
    val alerts = combine(dao.partiesWithBalance(false), dao.allTxnsFlow()) { parties, txns ->
        DueAlerts.compute(parties, txns)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun party(id: Long) = dao.partyWithBalance(id)
    fun txns(id: Long) = dao.txnsFor(id)

    fun addParty(name: String, phone: String?, isSupplier: Boolean) = viewModelScope.launch {
        dao.insertParty(Party(name = name.trim(), phone = phone?.trim()?.ifBlank { null }, isSupplier = isSupplier))
    }

    fun addTxn(partyId: Long, type: TxType, amount: Long, note: String?, date: Long) = viewModelScope.launch {
        dao.insertTxn(Txn(partyId = partyId, type = type, amount = amount, note = note?.trim()?.ifBlank { null }, date = date))
    }

    fun updateTxn(t: Txn) = viewModelScope.launch { dao.updateTxn(t.copy(note = t.note?.trim()?.ifBlank { null })) }
    fun deleteTxn(t: Txn) = viewModelScope.launch { dao.deleteTxn(t) }

    fun updateParty(id: Long, name: String, phone: String?) = viewModelScope.launch {
        dao.updatePartyInfo(id, name.trim(), phone?.trim()?.ifBlank { null })
    }
    fun updatePartyPhoto(id: Long, url: String?) = viewModelScope.launch { dao.updatePartyPhoto(id, url) }
    fun setPromise(id: Long, ts: Long?) = viewModelScope.launch { dao.updatePartyPromise(id, ts) }
    fun deleteParty(id: Long) = viewModelScope.launch { dao.deleteParty(id) }

    // আজকের ক্যাশবক্স — মাঝরাতে নিজে থেকেই নতুন দিনে চলে যায় (DST-নিরাপদ)
    private fun dayStart(plusDays: Int = 0): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, plusDays)
    }.timeInMillis

    @OptIn(ExperimentalCoroutinesApi::class)
    fun todayCash(): Flow<List<CashEntry>> = flow {
        while (true) {
            emit(dayStart())
            delay(dayStart(1) - System.currentTimeMillis() + 1000)
        }
    }.flatMapLatest { start -> dao.cashBetween(start, dayStart(1) - 1) }

    fun addCash(isSale: Boolean, amount: Long, note: String?) = viewModelScope.launch {
        dao.insertCash(CashEntry(isSale = isSale, amount = amount, note = note?.ifBlank { null }))
    }

    // হোম ও লেনদেন ট্যাব একই প্রবাহ ব্যবহার করে
    val todayCashState = todayCash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}
