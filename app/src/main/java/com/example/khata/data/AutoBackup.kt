package com.example.khata.data

import android.app.NotificationManager
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * নিজে নিজে ক্লাউড ব্যাকআপ — প্রতি ১/৩/৬/১২/২৪ ঘণ্টা পর (ডিফল্ট ২৪)। সেটিংস অ্যাকাউন্ট অনুযায়ী আলাদা।
 * - "শুধু Wi-Fi" চালু থাকলে মোবাইল ডাটায় চলে না (UNMETERED নেটওয়ার্ক লাগে)
 * - কোনো পরিবর্তন না থাকলে আপলোড হয় না
 * - নিরাপত্তা: ফাঁকা ফোনের ডাটা দিয়ে ক্লাউডের পুরনো ব্যাকআপ কখনো মুছে ফেলে না (নিচে "baseline" দেখুন)
 */
object AutoBackup {
    private const val WORK = "khata_auto_backup"
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("autobackup", Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context, uid: String) = prefs(ctx).getBoolean("${uid}_on", true)
    /** কত ঘণ্টা পর পর অটো ব্যাকআপ; এই পাঁচটি মানের একটি */
    val INTERVALS = listOf(1, 3, 6, 12, 24)
    fun intervalHours(ctx: Context, uid: String): Int =
        prefs(ctx).getInt("${uid}_hours", 24).let { if (it in INTERVALS) it else 24 }
    fun setIntervalHours(ctx: Context, uid: String, h: Int) {
        prefs(ctx).edit().putInt("${uid}_hours", if (h in INTERVALS) h else 24).apply()
        sync(ctx, replace = true)
    }

    fun wifiOnly(ctx: Context, uid: String) = prefs(ctx).getBoolean("${uid}_wifi", true)

    /** অটো ব্যাকআপের ফল (সফল/সমস্যা) নোটিফিকেশনে জানানো হবে কি — বন্ধ করলে ফোনেও আসে না, তালিকাতেও যোগ হয় না */
    fun notifyEnabled(ctx: Context, uid: String) = prefs(ctx).getBoolean("${uid}_notify", true)
    fun setNotify(ctx: Context, uid: String, v: Boolean) { prefs(ctx).edit().putBoolean("${uid}_notify", v).apply() }

    private fun nowText() = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("bn")).format(Date())

    /** আপলোড সফল হলে: ফোনে নিঃশব্দ নোটিফিকেশন + নোটিফিকেশন পাতায় লাইন */
    internal fun announceDone(ctx: Context, uid: String) {
        if (!notifyEnabled(ctx, uid)) return
        val body = "আপনার হিসাব ক্লাউডে ব্যাকআপ হয়েছে — ${nowText()}"
        AppNotifications.add(ctx, AppNotifications.BACKUP_OK, "অটো ব্যাকআপ সম্পন্ন", body, uid = uid)
        AppNotifications.push(ctx, AppNotifications.CH_BACKUP_OK, "অটো ব্যাকআপ (সফল)", NotificationManager.IMPORTANCE_LOW,
            AppNotifications.ID_BACKUP_OK, "অটো ব্যাকআপ সম্পন্ন", body, android.R.drawable.stat_sys_upload_done)
    }

    /** ব্যাকআপ হয়নি / আগে কিছু করতে হবে: একই সমস্যা দিনে একবারই জানানো হয় */
    internal fun announceProblem(ctx: Context, uid: String, problem: String) {
        if (!notifyEnabled(ctx, uid)) return
        val day = System.currentTimeMillis() / (24L * 60 * 60 * 1000)
        val fresh = AppNotifications.add(ctx, AppNotifications.BACKUP_PROBLEM, "অটো ব্যাকআপ হয়নি", problem,
            uid = uid, key = "bp_${uid}_${problem.hashCode()}_$day")
        if (fresh) AppNotifications.push(ctx, AppNotifications.CH_BACKUP_PROBLEM, "অটো ব্যাকআপ (সমস্যা)", NotificationManager.IMPORTANCE_DEFAULT,
            AppNotifications.ID_BACKUP_PROBLEM, "অটো ব্যাকআপ হয়নি", problem, android.R.drawable.stat_notify_error)
    }

    fun setEnabled(ctx: Context, uid: String, v: Boolean) {
        prefs(ctx).edit().putBoolean("${uid}_on", v).apply()
        sync(ctx, replace = true)
    }

    fun setWifiOnly(ctx: Context, uid: String, v: Boolean) {
        prefs(ctx).edit().putBoolean("${uid}_wifi", v).apply()
        sync(ctx, replace = true)
    }

    /**
     * baseline = এই ফোন থেকে এই অ্যাকাউন্টের ক্লাউডের সাথে একবার মিলিয়ে নেওয়া হয়েছে (হাতে ব্যাকআপ/রিস্টোর বা প্রথম অটো ব্যাকআপ)।
     * এটা না থাকলে আর ক্লাউডে আগের ব্যাকআপ থাকলে অটো ব্যাকআপ চুপচাপ ওভাররাইট করে না — নতুন ফোনে অল্প ডাটা দিয়ে পুরনো ব্যাকআপ মুছে যাওয়া ঠেকায়।
     */
    fun hasBaseline(ctx: Context, uid: String) = prefs(ctx).getBoolean("${uid}_base", false)
    fun markBaseline(ctx: Context, uid: String) { prefs(ctx).edit().putBoolean("${uid}_base", true).apply() }

    /**
     * লোকাল ডাটাবেস মুছে গেলে (পিন রিসেট / Keystore কী নষ্ট) — আগের "ক্লাউডের সাথে মেলানো" তথ্য আর সত্য নয়।
     * না মুছলে নতুন অল্প ডাটা দিয়ে অটো ব্যাকআপ ক্লাউডের পুরো ব্যাকআপ ওভাররাইট করত এবং রিস্টোর প্রম্পট আসত না।
     */
    fun resetAfterWipe(ctx: Context) {
        val app = ctx.applicationContext
        val p = prefs(app)
        val e = p.edit()
        p.all.keys.filter { it.endsWith("_base") || it.endsWith("_hash") || it.endsWith("_auto_at") }.forEach { e.remove(it) }
        e.apply()
        app.getSharedPreferences("restore_prompt", Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun lastHash(ctx: Context, uid: String): String? = prefs(ctx).getString("${uid}_hash", null)

    /** সফল ব্যাকআপের (হাতে বা অটো) পর */
    fun markDone(ctx: Context, uid: String, hash: String, auto: Boolean = false) {
        val e = prefs(ctx).edit().putBoolean("${uid}_base", true).putString("${uid}_hash", hash)
        if (auto) e.putLong("${uid}_auto_at", System.currentTimeMillis())
        e.apply()
        if (auto) record(ctx, uid, null)
    }

    /** সর্বশেষ অটো-চেষ্টার ফল: null = সফল */
    fun record(ctx: Context, uid: String, problem: String?) {
        prefs(ctx).edit().putString("${uid}_problem", problem).putLong("${uid}_problem_at", System.currentTimeMillis()).apply()
    }

    fun lastAutoAt(ctx: Context, uid: String): Long = prefs(ctx).getLong("${uid}_auto_at", 0L)
    fun lastProblem(ctx: Context, uid: String): String? = prefs(ctx).getString("${uid}_problem", null)

    /** বর্তমান অ্যাকাউন্টের সেটিংস অনুযায়ী কাজ নির্ধারণ/বাতিল (লগইন-লগআউট ও অ্যাপ চালুর সময় ডাকা হয়) */
    fun sync(ctx: Context, replace: Boolean = false) {
        val app = ctx.applicationContext
        val wm = WorkManager.getInstance(app)
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null || !isEnabled(app, uid)) {
            wm.cancelUniqueWork(WORK)
            prefs(app).edit().remove("sched_sig").apply()
            return
        }
        val wifi = wifiOnly(app, uid)
        val hours = intervalHours(app, uid)
        val sig = "$uid|$wifi|$hours"
        // অ্যাকাউন্ট, Wi-Fi বা সময়-ব্যবধান বদলালে নতুন করে নির্ধারণ; নইলে চলতি সময়সূচি অক্ষত
        val needReplace = replace || prefs(app).getString("sched_sig", null) != sig
        val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(hours.toLong(), TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .setInitialDelay(15, TimeUnit.MINUTES)   // সেটিং বদলের একটু পরেই প্রথম ব্যাকআপ, তারপর প্রতি N ঘণ্টা
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK,
            if (needReplace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            req
        )
        prefs(app).edit().putString("sched_sig", sig).apply()
    }
}

class AutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()   // লগআউট থাকলে কিছু না
        if (!AutoBackup.isEnabled(ctx, uid)) return Result.success()
        return try {
            val db = AppDatabase.forUser(ctx, uid)
            val d = db.dao()

            // ফাঁকা ডাটা দিয়ে ক্লাউড ব্যাকআপ কখনো ওভাররাইট নয়
            if (d.allParties().isEmpty() && d.allCash().isEmpty()) {
                AutoBackup.record(ctx, uid, "ফোনে এখনো হিসাব নেই, তাই ব্যাকআপ নেওয়া হয়নি")
                return Result.success()
            }
            // এই ফোন ক্লাউডের সাথে মেলানো না থাকলে: ক্লাউডে আগের ব্যাকআপ থাকলে ওভাররাইট না করে থামি
            if (!AutoBackup.hasBaseline(ctx, uid)) {
                if (BackupManager.head()?.updatedAt != null) {      // নেটওয়ার্ক ত্রুটিতে exception → নিচে retry
                    val msg = "ক্লাউডে আগের ব্যাকআপ আছে। আগে \"ফিরিয়ে আনুন\" বা \"এখনই ব্যাকআপ নিন\" চাপুন, তারপর অটো ব্যাকআপ চলবে"
                    AutoBackup.record(ctx, uid, msg)
                    AutoBackup.announceProblem(ctx, uid, msg)
                    return Result.success()
                }
            }
            val json = BackupManager.export(db)
            val hash = BackupManager.sha256(json)
            if (hash == AutoBackup.lastHash(ctx, uid)) {
                AutoBackup.markDone(ctx, uid, hash, auto = true)    // পরিবর্তন নেই — আপলোড লাগেনি
                return Result.success()
            }
            BackupManager.uploadJson(json)
            AutoBackup.markDone(ctx, uid, hash, auto = true)
            AutoBackup.announceDone(ctx, uid)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = "ব্যাকআপ হয়নি: ${e.message}"
            AutoBackup.record(ctx, uid, msg)
            if (runAttemptCount < 3) Result.retry()
            else {
                AutoBackup.announceProblem(ctx, uid, msg)   // বারবার চেষ্টার পর হাল ছাড়লে তবেই জানাই (প্রতি চেষ্টায় বিরক্ত নয়)
                Result.success()                            // পরের দিন আবার চেষ্টা হবে
            }
        }
    }
}
