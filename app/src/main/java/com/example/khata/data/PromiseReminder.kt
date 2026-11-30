package com.example.khata.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * কাস্টমারের "প্রতিশ্রুত পরিশোধের তারিখ"-এর দৈনিক রিমাইন্ডার।
 * প্রতিদিন সকাল ~৯টায় (ফোনের ব্যাটারি-নীতি অনুযায়ী কিছু আগে-পরে হতে পারে) চলে।
 * আজ বা গত ৩ দিনের মধ্যে প্রতিশ্রুত তারিখ ছিল এবং এখনো বাকি আছে, কিংবা এক মাসের বেশি বাকি — এমন কাস্টমারদের নোটিফিকেশন দেয়।
 */
object PromiseReminder {
    private const val WORK = "promise_reminder"
    private const val CHANNEL = "promise"
    private const val NOTIF_ID = 2001
    private const val OVERDUE_DAYS = 3
    private const val OLD_REPEAT_MS = 7L * 24 * 60 * 60 * 1000

    fun dayStart(plusDays: Int = 0, from: Long = System.currentTimeMillis()): Long = Calendar.getInstance().apply {
        timeInMillis = from
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, plusDays)
    }.timeInMillis

    private fun delayToNextMorning(): Long {
        val now = System.currentTimeMillis()
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now + 15 * 60 * 1000L) add(Calendar.DAY_OF_YEAR, 1)
        }
        return c.timeInMillis - now
    }

    /** অ্যাপ চালুর সময় ডাকা হয়; চলতি সময়সূচি থাকলে অক্ষত রাখে */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<PromiseWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayToNextMorning(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(ctx.applicationContext)
            .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    internal suspend fun run(ctx: Context) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return     // লগআউট থাকলে কিছু না
        if (!canNotify(ctx)) return
        val d = AppDatabase.forUser(ctx, uid).dao()
        val all = DueAlerts.compute(d.partiesWithBalance(false).first(), d.allTxns())

        // প্রতিশ্রুত তারিখ: আজ বা গত ৩ দিনের মধ্যে। এক মাসের বেশি বাকি: প্রতি কাস্টমারকে সপ্তাহে একবার (রোজ বিরক্ত নয়)
        val promises = all.filter { it.kind == AlertKind.PROMISE_TODAY || (it.kind == AlertKind.PROMISE_OVERDUE && it.days <= OVERDUE_DAYS) }
        val prefs = ctx.getSharedPreferences("khata_alerts", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val old = all.filter { it.kind == AlertKind.OLD_DEBT && now - prefs.getLong("old_${uid}_${it.partyId}", 0L) >= OLD_REPEAT_MS }
        if (promises.isEmpty() && old.isEmpty()) return

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "বাকি ও পেমেন্টের প্রতিশ্রুতি", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val lines = buildList {
            if (promises.isNotEmpty()) add("প্রতিশ্রুত তারিখ: " + promises.joinToString(", ") { it.name })
            if (old.isNotEmpty()) add("এক মাসের বেশি বাকি: " + old.joinToString(", ") { it.name })
        }
        val title = "${toBn((promises.size + old.size).toLong())}টি বাকি-সতর্কতা"
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(ctx, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        // লক স্ক্রিনে নাম দেখায় না — গোপনীয়তার জন্য শুধু সাধারণ লেখা
        val publicVersion = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("বাকি আদায়ের সতর্কতা আছে")
            .build()
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
        if (old.isNotEmpty()) prefs.edit().apply { old.forEach { putLong("old_${uid}_${it.partyId}", now) } }.apply()
    }

    private fun toBn(v: Long): String {
        val d = "০১২৩৪৫৬৭৮৯"
        return v.toString().map { if (it.isDigit()) d[it - '0'] else it }.joinToString("")
    }
}

class PromiseWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { PromiseReminder.run(applicationContext) }   // ব্যর্থ হলে চুপচাপ; পরের দিন আবার
        return Result.success()
    }
}
