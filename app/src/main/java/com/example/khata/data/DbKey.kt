package com.example.khata.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import java.security.UnrecoverableKeyException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * লোকাল ডাটাবেসের (SQLCipher) পাসফ্রেজ: র‍্যান্ডম ৩২ বাইট, Android Keystore-এর AES কী দিয়ে মোড়ানো অবস্থায় রাখা হয়।
 * Keystore কী ডিভাইস ছেড়ে বের হয় না, তাই DB ফাইল কপি করলেও খোলা যায় না।
 */
object DbKey {
    private const val ALIAS = "khata_db_wrap"

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return g.generateKey()
    }

    private fun fresh(ctx: Context, prefs: android.content.SharedPreferences): ByteArray {
        // কী নেই/নষ্ট হলে পুরনো এনক্রিপ্টেড ফাইল আর খোলা সম্ভব নয় — মুছে নতুন করে শুরু (ক্লাউড ব্যাকআপ থেকে ফেরানো যাবে)
        AppDatabase.deleteEncrypted(ctx)
        val pass = ByteArray(32).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }.toByteArray()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrapKey())
        val ct = c.doFinal(pass)
        prefs.edit().putString("k", Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)).commit()
        return pass
    }

    fun passphrase(ctx: Context): ByteArray {
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences("dbkey", Context.MODE_PRIVATE)
        val stored = prefs.getString("k", null) ?: return fresh(app, prefs)
        var last: Exception? = null
        repeat(3) { attempt ->
            try {
                val raw = Base64.decode(stored, Base64.NO_WRAP)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
                return c.doFinal(raw, 12, raw.size - 12)
            } catch (e: Exception) {
                // কী সত্যিই হারিয়েছে/অকেজো — শুধু তখনই নতুন করে শুরু (ক্লাউড ব্যাকআপ থেকে ফেরানো যাবে)
                if (isPermanent(e)) return fresh(app, prefs)
                // অন্য ত্রুটি (Keystore সাময়িক সমস্যা ইত্যাদি) — হিসাব না মুছে আবার চেষ্টা
                last = e
                if (attempt < 2) Thread.sleep(300)
            }
        }
        throw IllegalStateException("সুরক্ষা কী পড়া যায়নি। ফোন রিস্টার্ট করে আবার চেষ্টা করুন (আপনার হিসাব মোছা হয়নি)", last)
    }

    private fun isPermanent(e: Exception) =
        e is KeyPermanentlyInvalidatedException || e is UnrecoverableKeyException ||
            e is javax.crypto.BadPaddingException || e is IllegalArgumentException
}
