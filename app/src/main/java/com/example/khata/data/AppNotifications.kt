package com.example.khata.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.khata.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** নোটিফিকেশন পাতায় দেখানো একটি সিস্টেম-খবর (অটো ব্যাকআপ, অ্যাপ আপডেট ইত্যাদি) */
data class AppNotif(
    val id: Long,
    val ts: Long,
    val kind: String,        // AppNotifications.BACKUP_OK | BACKUP_PROBLEM | UPDATE_AVAILABLE | APP_UPDATED
    val title: String,
    val body: String,
    val uid: String? = null, // null = সব অ্যাকাউন্টের জন্য (যেমন অ্যাপ আপডেট)
    val url: String? = null, // ট্যাপে খোলার লিংক (আপডেটের রিলিজ-পাতা)
    val ver: String? = null, // আপডেটের সংস্করণ
    val key: String? = null, // একই খবর বারবার জমা হওয়া ঠেকায়
    val read: Boolean = false
)

/**
 * অ্যাপের ভেতরের নোটিফিকেশন-কেন্দ্র। ব্যাকগ্রাউন্ড ওয়ার্কার (অটো ব্যাকআপ/আপডেট-চেক) এখানে লেখে, UI এখান থেকে পড়ে।
 * এতে কোনো হিসাব/টাকার তথ্য রাখা হয় না — শুধু "ব্যাকআপ হয়েছে/হয়নি", "নতুন সংস্করণ" ধরনের খবর।
 * SharedPreferences-এ JSON হিসেবে থাকে (ডাটাবেস স্কিমা বদলাতে হয় না), সর্বোচ্চ MAX টি।
 */
object AppNotifications {
    const val BACKUP_OK = "BACKUP_OK"
    const val BACKUP_PROBLEM = "BACKUP_PROBLEM"
    const val UPDATE_AVAILABLE = "UPDATE_AVAILABLE"
    const val APP_UPDATED = "APP_UPDATED"

    private const val PREFS = "khata_notifs"
    private const val KEY_ITEMS = "items"
    private const val KEY_LAST_BUILD = "last_build"
    private const val MAX = 60

    const val CH_BACKUP_OK = "auto_backup"
    const val CH_BACKUP_PROBLEM = "auto_backup_problem"
    const val ID_BACKUP_OK = 4001
    const val ID_BACKUP_PROBLEM = 4002

    private val lock = Any()
    private val state = MutableStateFlow<List<AppNotif>>(emptyList())
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun ensureLoaded(ctx: Context) {
        if (loaded) return
        state.value = runCatching { parse(prefs(ctx).getString(KEY_ITEMS, null)) }.getOrDefault(emptyList())
        loaded = true
    }

    /** নতুন আগে সাজানো তালিকা; UI এটা সরাসরি দেখে */
    fun flow(ctx: Context): StateFlow<List<AppNotif>> = synchronized(lock) { ensureLoaded(ctx); state }

    private fun commit(ctx: Context, list: List<AppNotif>) {
        val trimmed = list.sortedByDescending { it.ts }.take(MAX)
        prefs(ctx).edit().putString(KEY_ITEMS, toJson(trimmed)).apply()
        state.value = trimmed
    }

    /** যোগ করে; একই key আগে থেকে থাকলে কিছু করে না (false ফেরত) */
    fun add(
        ctx: Context, kind: String, title: String, body: String,
        uid: String? = null, url: String? = null, ver: String? = null, key: String? = null
    ): Boolean = synchronized(lock) {
        ensureLoaded(ctx)
        val cur = state.value
        if (key != null && cur.any { it.key == key }) return false
        val id = (cur.maxOfOrNull { it.id } ?: 0L) + 1
        commit(ctx, cur + AppNotif(id, System.currentTimeMillis(), kind, title, body, uid, url, ver, key))
        true
    }

    fun markAllRead(ctx: Context) = synchronized(lock) {
        ensureLoaded(ctx)
        if (state.value.any { !it.read }) commit(ctx, state.value.map { it.copy(read = true) })
    }

    /** শুধু এই অ্যাকাউন্টের (ও সবার জন্য) খবরগুলো মোছে — অন্য অ্যাকাউন্টের খবর থাকে */
    fun clearFor(ctx: Context, uid: String) = synchronized(lock) {
        ensureLoaded(ctx)
        commit(ctx, state.value.filter { it.uid != null && it.uid != uid })
    }

    // ---------- অ্যাপ নিজে আপডেট হয়েছে কি ----------
    /** অ্যাপ চালুর সময় ডাকা হয়: নতুন বিল্ড চালু হলে "আপডেট হয়েছে" খবর দেয়, আর ইনস্টল হয়ে যাওয়া সংস্করণের "নতুন সংস্করণ এসেছে" খবর সরায় */
    fun onAppStart(ctx: Context) {
        val p = prefs(ctx)
        val now = BuildConfig.VERSION_CODE
        val last = p.getInt(KEY_LAST_BUILD, -1)
        if (last != now) {
            p.edit().putInt(KEY_LAST_BUILD, now).apply()
            if (last != -1) {
                add(ctx, APP_UPDATED, "অ্যাপ আপডেট হয়েছে",
                    "খাতা এখন সংস্করণ ${BuildConfig.VERSION_NAME} (বিল্ড $now) চলছে", key = "updated_$now")
            }
        }
        synchronized(lock) {
            ensureLoaded(ctx)
            val keep = state.value.filterNot {
                it.kind == UPDATE_AVAILABLE && it.ver != null && !UpdateChecker.isNewer(it.ver, BuildConfig.VERSION_NAME)
            }
            if (keep.size != state.value.size) commit(ctx, keep)
        }
    }

    // ---------- ফোনের নোটিফিকেশন (পুশ) ----------
    fun push(
        ctx: Context, channel: String, channelName: String, importance: Int, notifId: Int,
        title: String, text: String, smallIcon: Int
    ) {
        if (!PromiseReminder.canNotify(ctx)) return
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(channel, channelName, importance))
            val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
                it.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                PendingIntent.getActivity(ctx, notifId, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val n = NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(smallIcon)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(notifId, n)
        }
    }

    // ---------- JSON ----------
    private fun toJson(l: List<AppNotif>): String = JSONArray().also { a ->
        l.forEach {
            a.put(JSONObject().put("id", it.id).put("ts", it.ts).put("kind", it.kind).put("title", it.title).put("body", it.body)
                .put("uid", it.uid ?: JSONObject.NULL).put("url", it.url ?: JSONObject.NULL)
                .put("ver", it.ver ?: JSONObject.NULL).put("key", it.key ?: JSONObject.NULL).put("read", it.read))
        }
    }.toString()

    private fun parse(s: String?): List<AppNotif> {
        if (s.isNullOrBlank()) return emptyList()
        val a = JSONArray(s)
        fun JSONObject.str(k: String) = if (isNull(k)) null else getString(k)
        return List(a.length()) { i ->
            val o = a.getJSONObject(i)
            AppNotif(o.getLong("id"), o.getLong("ts"), o.getString("kind"), o.getString("title"), o.getString("body"),
                o.str("uid"), o.str("url"), o.str("ver"), o.str("key"), o.optBoolean("read", false))
        }
    }
}
