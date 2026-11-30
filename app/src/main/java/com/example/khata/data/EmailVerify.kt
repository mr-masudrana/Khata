package com.example.khata.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.tasks.await

/**
 * ইমেইল-পাসওয়ার্ডে নতুন অ্যাকাউন্টের ইমেইল ভেরিফিকেশন — Firebase-এর নিজস্ব কনফার্মেশন লিংক দিয়ে।
 * আলাদা সার্ভার/ওয়ার্কার/তৃতীয় পক্ষের ইমেইল সার্ভিস লাগে না।
 */
object EmailVerify {
    // আগের OTP সংস্করণে যারা এই ফোনে ভেরিফাই করেছিলেন, তাদের আবার লিংক দিতে হয় না
    private fun prefs() = FirebaseApp.getInstance().applicationContext
        .getSharedPreferences("khata_otp", Context.MODE_PRIVATE)

    private fun isVerifiedLocally(uid: String) = prefs().getBoolean("v_$uid", false)
    private fun markVerified(uid: String) { prefs().edit().putBoolean("v_$uid", true).apply() }

    /** ইমেইল-পাসওয়ার্ডের অ্যাকাউন্ট, যেটা এখনো ভেরিফাই হয়নি */
    fun needsVerification(user: FirebaseUser?): Boolean {
        if (user == null) return false
        val ids = user.providerData.map { it.providerId }
        if ("google.com" in ids) return false       // Google নিজেই ইমেইল যাচাই করেছে
        if ("password" !in ids) return false
        if (user.isEmailVerified) return false
        return !isVerifiedLocally(user.uid)
    }

    /** ভেরিফিকেশন লিংকসহ ইমেইল পাঠায় */
    suspend fun send() {
        FirebaseAuth.getInstance().currentUser?.sendEmailVerification()?.await()
    }

    /** সার্ভার থেকে সর্বশেষ অবস্থা এনে দেখে ইউজার লিংকে ক্লিক করেছেন কিনা */
    suspend fun check(): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        user.reload().await()
        val ok = FirebaseAuth.getInstance().currentUser?.isEmailVerified == true
        if (ok) markVerified(user.uid)
        return ok
    }

    fun errorText(e: Throwable): String = EmailAuth.errorText(e)
}
