package com.example.khata.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** পাসফ্রেজ দিয়ে AES-256-GCM এনক্রিপশন। ফরম্যাট: "v1:" + Base64(salt16 | iv12 | ciphertext) */
object BackupCrypto {
    private const val PREFIX = "v1:"
    private const val ITER = 150_000

    private fun key(pass: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pass, salt, ITER, 256)
        val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(k, "AES")
    }

    fun isEncrypted(s: String) = s.startsWith(PREFIX)

    fun encrypt(plain: String, pass: CharArray): String {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(salt + iv + ct, Base64.NO_WRAP)
    }

    fun decrypt(data: String, pass: CharArray): String {
        val raw = Base64.decode(data.removePrefix(PREFIX), Base64.NO_WRAP)
        require(raw.size > 28) { "ব্যাকআপ নষ্ট" }
        val salt = raw.copyOfRange(0, 16)
        val iv = raw.copyOfRange(16, 28)
        val ct = raw.copyOfRange(28, raw.size)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
        return try {
            String(c.doFinal(ct), Charsets.UTF_8)
        } catch (e: BadPaddingException) {
            error("পাসফ্রেজ ভুল (বা ব্যাকআপ নষ্ট)")
        }
    }
}
