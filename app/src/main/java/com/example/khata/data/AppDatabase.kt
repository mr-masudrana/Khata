package com.example.khata.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

class Converters {
    @TypeConverter fun toType(v: String) = TxType.valueOf(v)
    @TypeConverter fun fromType(t: TxType) = t.name
}

// স্কিমা বদলালে version বাড়িয়ে Migration লিখুন (fallbackToDestructiveMigration দেবেন না — হিসাব মুছে যাবে)
@Database(entities = [Party::class, Txn::class, CashEntry::class], version = 3, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): LedgerDao

    companion object {
        private const val PLAIN_NAME = "khata.db"        // আগের সংস্করণের এনক্রিপশনহীন ডাটাবেস
        private const val LEGACY_ENC_NAME = "khata_enc.db"   // অ্যাকাউন্ট চালুর আগের এনক্রিপ্টেড ডাটাবেস (একটাই ছিল)
        const val ENC_PREFIX = "khata_enc"               // এখন প্রতি অ্যাকাউন্টের আলাদা ফাইল: khata_enc_<uid>.db
        private val cache = HashMap<String, AppDatabase>()

        // v1 → v2: পার্টির ছবির লিংক (পুরনো হিসাব অক্ষত থাকে)
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE parties ADD COLUMN photoUrl TEXT")
            }
        }

        // v2 → v3: কাস্টমারের প্রতিশ্রুত পরিশোধের তারিখ (পুরনো হিসাব অক্ষত থাকে)
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE parties ADD COLUMN promiseDate INTEGER")
            }
        }

        /** বন্ধ/মোছার পর বাড়ে — ViewModel-এর কী-তে মিশিয়ে পুরনো (বন্ধ) ডাটাবেসের ViewModel এড়ানো হয় */
        @Volatile var generation: Int = 0
            private set

        private fun fileName(uid: String) = "${ENC_PREFIX}_${uid.replace(Regex("[^A-Za-z0-9_-]"), "_")}.db"

        /** এখন লগইন থাকা অ্যাকাউন্টের ডাটাবেস */
        fun get(ctx: Context): AppDatabase {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: error("আগে লগইন করুন")
            return forUser(ctx, uid)
        }

        fun forUser(ctx: Context, uid: String): AppDatabase = synchronized(this) {
            cache.getOrPut(uid) { create(ctx.applicationContext, uid) }
        }

        private fun create(app: Context, uid: String): AppDatabase {
            System.loadLibrary("sqlcipher")
            val name = fileName(uid)
            claimLegacy(app, name)
            val db = Room.databaseBuilder(app, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .openHelperFactory(SupportOpenHelperFactory(DbKey.passphrase(app)))
                .build()
            migratePlainIfAny(app, db)
            return db
        }

        /**
         * অ্যাকাউন্ট-ব্যবস্থার আগের একক ডাটাবেস থাকলে প্রথম যে অ্যাকাউন্টে লগইন হয় সে-ই সেটা পায় (ফাইল সরিয়ে, কপি নয়)।
         * এতে পুরনো ইউজারের হিসাব হারায় না।
         */
        private fun claimLegacy(app: Context, target: String) {
            val legacy = app.getDatabasePath(LEGACY_ENC_NAME)
            val dest = app.getDatabasePath(target)
            if (!legacy.exists() || dest.exists()) return
            if (!legacy.renameTo(dest)) return
            for (suffix in listOf("-wal", "-shm", "-journal")) {
                val f = File(legacy.path + suffix)
                if (f.exists()) f.renameTo(File(dest.path + suffix))
            }
        }

        fun closeAll() {
            synchronized(this) {
                cache.values.forEach { runCatching { it.close() } }
                cache.clear()
                generation++
            }
        }

        /** সব অ্যাকাউন্টের এনক্রিপ্টেড লোকাল ডাটাবেস মোছে (Keystore কী নষ্ট হলে) */
        fun deleteEncrypted(ctx: Context) {
            val app = ctx.applicationContext
            closeAll()
            app.databaseList().filter { it.startsWith(ENC_PREFIX) }.forEach { app.deleteDatabase(it) }
        }

        /** পিন-ভুলে-যাওয়ার রিসেট: এই ফোনের সব লোকাল হিসাব (সব অ্যাকাউন্টের) মোছে */
        fun deleteAllLocal(ctx: Context) {
            deleteEncrypted(ctx)
            ctx.applicationContext.deleteDatabase(PLAIN_NAME)
        }

        /**
         * পুরনো খাতা থাকলে একবার এনক্রিপ্টেড ডাটাবেসে কপি করে, সংখ্যা মিলিয়ে, পুরনো ফাইল মুছে ফেলে।
         * মিল না হলে exception দেয় (পুরনো ফাইল অক্ষত থাকে) — চুপচাপ ডাটা হারানোর চেয়ে ক্র্যাশ ভালো।
         */
        private fun migratePlainIfAny(app: Context, enc: AppDatabase) {
            if (!app.getDatabasePath(PLAIN_NAME).exists()) return
            runBlocking(Dispatchers.IO) {
                val plain = Room.databaseBuilder(app, AppDatabase::class.java, PLAIN_NAME).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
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
