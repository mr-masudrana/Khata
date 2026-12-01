package com.example.khata.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.khata.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * নতুন সংস্করণ এলে নোটিফিকেশন দেয়। উৎস: GitHub Releases (ট্যাগ v* পুশ করলে CI সই-করা APK সহ রিলিজ বানায়)।
 * নোটিফিকেশনে ট্যাপ করলে রিলিজ-পাতা খোলে, সেখান থেকে APK নামিয়ে ইনস্টল করলেই আপডেট হয়।
 * (Play Store ছাড়া অ্যাপ নিজে নিজে চুপচাপ ইনস্টল হতে পারে না — তাই ইনস্টলের ধাপটা ব্যবহারকারীর ট্যাপে।)
 */
object UpdateChecker {
    class Release(val version: String, val pageUrl: String, val apkUrl: String?, val notes: String)

    sealed class Result {
        object NotConfigured : Result()
        object UpToDate : Result()
        class Available(val release: Release) : Result()
        class Failed(val message: String) : Result()
    }

    private const val WORK = "update_check"
    private const val CHANNEL = "updates"
    private const val NOTIF_ID = 3001
    private const val PREFS = "khata_update"

    val configured: Boolean get() = BuildConfig.GITHUB_REPO.contains('/')

    // ---- সেটিং ----
    fun enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
    }

    // ---- সংস্করণ তুলনা ("v1.10" > "1.9") ----
    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V").takeWhile { it.isDigit() || it == '.' }
            .split('.').mapNotNull { it.toIntOrNull() }

    fun isNewer(remote: String, local: String): Boolean {
        val r = parts(remote); val l = parts(local)
        if (r.isEmpty()) return false
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    // ---- GitHub থেকে সর্বশেষ রিলিজ ----
    private suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val conn = URL("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
            .openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            when (val code = conn.responseCode) {
                200 -> {
                    val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val assets = o.optJSONArray("assets")
                    var apk: String? = null
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            if (a.optString("name").endsWith(".apk", true)) {
                                apk = a.optString("browser_download_url").ifBlank { null }
                                break
                            }
                        }
                    }
                    Release(
                        version = o.optString("tag_name").removePrefix("v"),
                        pageUrl = o.optString("html_url"),
                        apkUrl = apk,
                        notes = o.optString("body").trim()
                    )
                }
                404 -> null   // রিলিজ এখনো নেই (বা রিপো প্রাইভেট)
                else -> error("সার্ভার সাড়া দিয়েছে (কোড $code)")
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun check(): Result {
        if (!configured) return Result.NotConfigured
        return try {
            val r = fetchLatest()
            if (r != null && r.pageUrl.startsWith("https://") && isNewer(r.version, BuildConfig.VERSION_NAME)) Result.Available(r)
            else Result.UpToDate
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Failed("ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন")
        }
    }

    // ---- ব্যাকগ্রাউন্ড চেক ----
    /** অ্যাপ চালুর সময় ডাকা হয়; চলতি সময়সূচি থাকলে অক্ষত রাখে। দিনে একবার, ইন্টারনেট থাকলে */
    fun schedule(ctx: Context) {
        if (!configured) return
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx.applicationContext)
            .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    internal suspend fun runInBackground(ctx: Context) {
        if (!enabled(ctx)) return
        val res = check() as? Result.Available ?: return
        recordAvailable(ctx, res.release)   // ফোনের অনুমতি না থাকলেও নোটিফিকেশন পাতায় থাকে
        if (!PromiseReminder.canNotify(ctx)) return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("notified", null) == res.release.version) return   // একই সংস্করণের জন্য একবারই
        notify(ctx, res.release)
        prefs.edit().putString("notified", res.release.version).apply()
    }

    /** নোটিফিকেশন পাতায় "নতুন সংস্করণ" লাইন যোগ করে (একই সংস্করণ একবারই); হাতে আপডেট খুঁজলেও এটা ডাকা হয় */
    fun recordAvailable(ctx: Context, r: Release) {
        AppNotifications.add(
            ctx, AppNotifications.UPDATE_AVAILABLE, "খাতা অ্যাপের নতুন সংস্করণ এসেছে",
            "সংস্করণ ${r.version} ডাউনলোডের জন্য প্রস্তুত — ট্যাপ করে ডাউনলোড করুন",
            url = r.apkUrl ?: r.pageUrl, ver = r.version, key = "update_${r.version}"
        )
    }

    private fun notify(ctx: Context, r: Release) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "অ্যাপ আপডেট", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            ctx, 1, Intent(Intent.ACTION_VIEW, Uri.parse(r.pageUrl)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("খাতা অ্যাপের নতুন সংস্করণ এসেছে")
            .setContentText("সংস্করণ ${r.version} — ডাউনলোড করতে ট্যাপ করুন")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
    }
}

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { UpdateChecker.runInBackground(applicationContext) }   // ব্যর্থ হলে চুপচাপ; পরের দিন আবার
        return Result.success()
    }
}
