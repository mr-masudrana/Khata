package com.example.khata.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** পিন কখনো সরাসরি রাখা হয় না; লবণ (salt) সহ PBKDF2 হ্যাশ রাখা হয় */
class PinStore(ctx: Context) {
    private val app = ctx.applicationContext
    private val p = app.getSharedPreferences("lock", Context.MODE_PRIVATE)

    sealed class Result {
        object Ok : Result()
        class Wrong(val left: Int) : Result()
        class Locked(val secs: Long) : Result()
    }

    val isEnabled: Boolean get() = p.contains("hash")

    /** পুরনো ৪ সংখ্যার পিনও কাজ করে; নতুন পিন ৬ সংখ্যার */
    val pinLength: Int get() = p.getInt("len", 4)

    var biometric: Boolean
        get() = p.getBoolean("bio", false)
        set(v) { p.edit().putBoolean("bio", v).apply() }

    /** ভারী PBKDF2 মেইন থ্রেডের বাইরে চলে */
    suspend fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val h = withContext(Dispatchers.Default) { hash(pin, salt) }
        p.edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(h, Base64.NO_WRAP))
            .putInt("fails", 0).putLong("delay", 0L).putInt("len", pin.length)
            .remove("until").remove("untilE")
            .apply()
    }

    private fun bootCount(): Int = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /**
     * অপেক্ষার সময় মাপা হয় elapsedRealtime দিয়ে, তাই ফোনের ঘড়ি বদলে লক এড়ানো যায় না।
     * রিবুট হলে elapsedRealtime শূন্য থেকে শুরু হয়; তখন পুরো অপেক্ষা আবার ধরা হয় (কমে না)।
     */
    fun lockedSecs(): Long {
        val delay = p.getLong("delay", 0L)
        if (delay <= 0L) return 0
        val now = SystemClock.elapsedRealtime()
        var until = p.getLong("untilE", 0L)
        if (p.getInt("boot", -1) != bootCount()) {
            until = now + delay * 1000
            p.edit().putLong("untilE", until).putInt("boot", bootCount()).apply()
        }
        val left = until - now
        if (left <= 0) { p.edit().putLong("delay", 0L).apply(); return 0 }
        return (left + 999) / 1000
    }

    suspend fun verify(pin: String): Result {
        val locked = lockedSecs()
        if (locked > 0) return Result.Locked(locked)

        val salt = Base64.decode(p.getString("salt", "") ?: "", Base64.NO_WRAP)
        val stored = Base64.decode(p.getString("hash", "") ?: "", Base64.NO_WRAP)
        val ok = withContext(Dispatchers.Default) { MessageDigest.isEqual(hash(pin, salt), stored) }
        if (ok) {
            p.edit().putInt("fails", 0).putLong("delay", 0L).apply()
            return Result.Ok
        }
        val fails = p.getInt("fails", 0) + 1
        if (fails % 5 == 0) {
            // ৫ বার ভুল হলে অপেক্ষা: ৩০ সেকেন্ড, ১ মি., ২ মি. ... সর্বোচ্চ ১৫ মিনিট
            val delay = minOf(30L shl minOf(fails / 5 - 1, 5), 900L)
            p.edit().putInt("fails", fails).putLong("delay", delay)
                .putLong("untilE", SystemClock.elapsedRealtime() + delay * 1000)
                .putInt("boot", bootCount()).apply()
            return Result.Locked(delay)
        }
        p.edit().putInt("fails", fails).apply()
        return Result.Wrong(5 - fails % 5)
    }

    fun disable() { p.edit().clear().apply() }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 60_000, 256)).encoded
}
