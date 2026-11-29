package com.example.khata.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

class Converters {
    @TypeConverter fun toType(v: String) = TxType.valueOf(v)
    @TypeConverter fun fromType(t: TxType) = t.name
}

// স্কিমা বদলালে version বাড়িয়ে Migration লিখুন (fallbackToDestructiveMigration দেবেন না — হিসাব মুছে যাবে)
@Database(entities = [Party::class, Txn::class, CashEntry::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): LedgerDao

    companion object {
        private const val PLAIN_NAME = "khata.db"        // আগের সংস্করণের এনক্রিপশনহীন ডাটাবেস
        const val ENC_NAME = "khata_enc.db"              // এখনকার SQLCipher ডাটাবেস
        @Volatile private var inst: AppDatabase? = null

        fun get(ctx: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: create(ctx.applicationContext).also { inst = it }
        }

        private fun create(app: Context): AppDatabase {
            System.loadLibrary("sqlcipher")
            val db = Room.databaseBuilder(app, AppDatabase::class.java, ENC_NAME)
                .openHelperFactory(SupportOpenHelperFactory(DbKey.passphrase(app)))
                .build()
            migratePlainIfAny(app, db)
            return db
        }

        /**
         * পুরনো খাতা থাকলে একবার এনক্রিপ্টেড ডাটাবেসে কপি করে, সংখ্যা মিলিয়ে, পুরনো ফাইল মুছে ফেলে।
         * মিল না হলে exception দেয় (পুরনো ফাইল অক্ষত থাকে) — চুপচাপ ডাটা হারানোর চেয়ে ক্র্যাশ ভালো।
         */
        private fun migratePlainIfAny(app: Context, enc: AppDatabase) {
            if (!app.getDatabasePath(PLAIN_NAME).exists()) return
            runBlocking(Dispatchers.IO) {
                val plain = Room.databaseBuilder(app, AppDatabase::class.java, PLAIN_NAME).build()
                try {
                    val s = plain.dao()
                    val parties = s.allParties(); val txns = s.allTxns(); val cash = s.allCash()
                    val d = enc.dao()
                    enc.withTransaction {
                        d.clearTxns(); d.clearParties(); d.clearCash()
                        d.insertParties(parties); d.insertTxns(txns); d.insertCashes(cash)
                    }
                    check(d.allParties().size == parties.size && d.allTxns().size == txns.size &&
                          d.allCash().size == cash.size) { "ডাটাবেস স্থানান্তরে সংখ্যা মেলেনি" }
                } finally {
                    plain.close()
                }
            }
            app.deleteDatabase(PLAIN_NAME)
        }
    }
}
