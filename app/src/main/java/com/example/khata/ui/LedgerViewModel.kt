package com.example.khata.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CancellationException
import java.io.File
import androidx.lifecycle.viewModelScope
import com.example.khata.data.*
import androidx.room.withTransaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class LedgerViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val dao = db.dao()

    val customers = dao.partiesWithBalance(false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val suppliers = dao.partiesWithBalance(true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentTxns = dao.allTxnsWithParty()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // লেনদেন ট্যাবের জন্য সীমাহীন তালিকা (হোমের recentTxns সীমিত থাকে)
    val allTxnsState = dao.allTxnsWithPartyAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCashState = dao.cashEntriesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // হোমের নোটিফিকেশন: প্রতিশ্রুত তারিখ আজ/পেরিয়ে গেছে, বা এক মাসের বেশি বাকি
    val alerts = combine(dao.partiesWithBalance(false), dao.allTxnsFlow()) { parties, txns ->
        DueAlerts.compute(parties, txns)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // নোট (Google Keep-এর মতো)
    val notes = dao.notesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    suspend fun noteById(id: Long): Note? = dao.noteById(id)
    fun saveNote(n: Note) = viewModelScope.launch { dao.upsertNote(n) }
    fun deleteNote(id: Long) = viewModelScope.launch { dao.deleteNote(id) }

    fun party(id: Long) = dao.partyWithBalance(id)
    fun txns(id: Long) = dao.txnsFor(id)

    // ছবি থাকলে পার্টি আগে সংরক্ষণ হয়, ছবি ব্যাকগ্রাউন্ডে আপলোড হয়ে পরে যুক্ত হয় (অফলাইনে/ব্যর্থ হলেও পার্টি হারায় না)
    fun addParty(name: String, phone: String?, isSupplier: Boolean, photo: Uri? = null) = viewModelScope.launch {
        val pName = name.trim(); val pPhone = phone?.trim()?.ifBlank { null }
        val id = db.withTransaction {   // পার্টি আর ইতিহাস একসাথে
            val newId = dao.insertParty(Party(name = pName, phone = pPhone, isSupplier = isSupplier))
            dao.insertAudit(AuditEntry(action = "ADD", entity = "PARTY", partyId = newId, partyName = pName,
                summary = "নতুন ${if (isSupplier) "সাপ্লায়ার" else "কাস্টমার"} যোগ করেছেন: $pName${pPhone?.let { " ($it)" } ?: ""}"))
            newId
        }
        if (photo != null) {
            val app = getApplication<Application>()
            try {
                dao.updatePartyPhoto(id, Cloudinary.upload(app, photo, "parties"))
                log("EDIT", "PARTY", id, pName, "ছবি যুক্ত করেছেন")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(app, "যুক্ত হয়েছে, কিন্তু ছবি আপলোড হয়নি — পাতা থেকে আবার দিন (${e.message ?: "ত্রুটি"})", Toast.LENGTH_LONG).show()
            } finally {
                if (photo.scheme == "file") photo.path?.let { runCatching { File(it).delete() } }   // কন্টাক্ট-ছবির অস্থায়ী কপি
            }
        }
    }

    // ইতিহাসে এক লাইন (action: ADD | EDIT | DELETE | IMPORT; entity: TXN | PARTY | CASH | DATA)
    private suspend fun log(action: String, entity: String, partyId: Long?, partyName: String, summary: String) {
        dao.insertAudit(AuditEntry(action = action, entity = entity, partyId = partyId, partyName = partyName, summary = summary))
    }

    fun addTxn(partyId: Long, type: TxType, amount: Long, note: String?, date: Long) = viewModelScope.launch {
        val t = Txn(partyId = partyId, type = type, amount = amount, note = note?.trim()?.ifBlank { null }, date = date)
        db.withTransaction {
            val name = dao.partyById(partyId)?.name ?: ""
            dao.insertTxn(t)
            log("ADD", "TXN", partyId, name, "নতুন লেনদেন: ${describe(t)}")
        }
    }

    private fun describe(t: Txn): String {
        val fmt = SimpleDateFormat("d MMM yyyy", Locale("bn"))
        val kind = if (t.type == TxType.GAVE) "দিলাম" else "পেলাম"
        return "$kind ${t.amount.taka()} (${fmt.format(Date(t.date))})" + (t.note?.let { ", নোট: $it" } ?: "")
    }

    // এডিট/ডিলিটের ইতিহাস রাখা হয় (লেনদেন বদল/মোছা, নাম-ফোন বদল, খাতা মোছা)
    fun updateTxn(t: Txn) = viewModelScope.launch {
        val new = t.copy(note = t.note?.trim()?.ifBlank { null })
        db.withTransaction {      // বদল আর ইতিহাস একসাথে — মাঝপথে ক্র্যাশ করলে অর্ধেক লেখা থাকবে না
            val old = dao.txnById(t.id)
            val name = dao.partyById(t.partyId)?.name ?: ""
            dao.updateTxn(new)
            if (old != null && old != new) {
                dao.insertAudit(AuditEntry(action = "EDIT", entity = "TXN", partyId = t.partyId, partyName = name,
                    summary = "লেনদেন বদলেছেন: ${describe(old)} → ${describe(new)}"))
            }
        }
    }

    fun deleteTxn(t: Txn) = viewModelScope.launch {
        db.withTransaction {
            val name = dao.partyById(t.partyId)?.name ?: ""
            dao.deleteTxn(t)
            dao.insertAudit(AuditEntry(action = "DELETE", entity = "TXN", partyId = t.partyId, partyName = name,
                summary = "লেনদেন মুছেছেন: ${describe(t)}"))
        }
    }

    fun updateParty(id: Long, name: String, phone: String?) = viewModelScope.launch {
        val newName = name.trim(); val newPhone = phone?.trim()?.ifBlank { null }
        db.withTransaction {
            val old = dao.partyById(id)
            dao.updatePartyInfo(id, newName, newPhone)
            if (old != null && (old.name != newName || old.phone != newPhone)) {
                dao.insertAudit(AuditEntry(action = "EDIT", entity = "PARTY", partyId = id, partyName = newName,
                    summary = "নাম/ফোন বদলেছেন: ${old.name}${old.phone?.let { " ($it)" } ?: ""} → $newName${newPhone?.let { " ($it)" } ?: ""}"))
            }
        }
    }
    fun updatePartyPhoto(id: Long, url: String?) = viewModelScope.launch {
        db.withTransaction {
            val p = dao.partyById(id)
            dao.updatePartyPhoto(id, url)
            if (p != null && p.photoUrl != url) {
                log("EDIT", "PARTY", id, p.name, when {
                    url == null -> "ছবি সরিয়েছেন"
                    p.photoUrl == null -> "ছবি যুক্ত করেছেন"
                    else -> "ছবি বদলেছেন"
                })
            }
        }
    }

    fun setPromise(id: Long, ts: Long?) = viewModelScope.launch {
        db.withTransaction {
            val p = dao.partyById(id)
            dao.updatePartyPromise(id, ts)
            if (p != null && p.promiseDate != ts) {
                val fmt = SimpleDateFormat("d MMM yyyy", Locale("bn"))
                log("EDIT", "PARTY", id, p.name,
                    if (ts == null) "প্রতিশ্রুত পরিশোধের তারিখ মুছেছেন"
                    else "প্রতিশ্রুত পরিশোধের তারিখ ঠিক করেছেন: ${fmt.format(Date(ts))}")
            }
        }
    }

    fun deleteParty(id: Long) = viewModelScope.launch {
        db.withTransaction {
            val p = dao.partyById(id)
            val n = dao.txnCountFor(id)
            dao.deleteParty(id)
            if (p != null) {
                dao.insertAudit(AuditEntry(action = "DELETE", entity = "PARTY", partyId = id, partyName = p.name,
                    summary = "${if (p.isSupplier) "সাপ্লায়ার" else "কাস্টমার"}-এর খাতা মুছেছেন: ${p.name}, ${n.toLong().bn()}টি লেনদেনসহ"))
            }
        }
    }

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
        val c = CashEntry(isSale = isSale, amount = amount, note = note?.trim()?.ifBlank { null })
        db.withTransaction {
            dao.insertCash(c)
            log("ADD", "CASH", null, "", "ক্যাশবক্সে ${if (isSale) "বিক্রি" else "খরচ"} যোগ করেছেন: ${amount.taka()}" + (c.note?.let { ", নোট: $it" } ?: ""))
        }
    }

    // হোম ও লেনদেন ট্যাব একই প্রবাহ ব্যবহার করে
    val todayCashState = todayCash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}
