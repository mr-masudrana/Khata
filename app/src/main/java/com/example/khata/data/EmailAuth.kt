package com.example.khata.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await

object EmailAuth {
    const val MIN_PASSWORD = 6   // Firebase-এর ন্যূনতম

    suspend fun signIn(email: String, password: String): FirebaseUser =
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), password).await().user!!

    /**
     * নাম সহ অ্যাকাউন্ট। অ্যাকাউন্ট তৈরি হওয়ামাত্র লগইন-পাতা সরে যায় (এবং তার স্কোপ বাতিল হয়),
     * তাই নাম বসানোর ধাপটা NonCancellable-এ চলে — মাঝপথে থামে না।
     */
    suspend fun register(name: String, email: String, password: String): FirebaseUser =
        withContext(NonCancellable) {
            val auth = FirebaseAuth.getInstance()
            val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user!!
            try {
                user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
                user.reload().await()
            } catch (e: Exception) {
                // অ্যাকাউন্ট হয়ে গেছে; নাম পরে "প্রোফাইল" থেকে বদলানো যাবে
            }
            Account.refresh()
            user
        }

    suspend fun sendReset(email: String) {
        FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).await()
    }

    /** Firebase-এর ত্রুটিকে সহজ বাংলায় */
    fun errorText(e: Throwable): String = when (e) {
        is FirebaseNetworkException -> "ইন্টারনেট সংযোগ নেই। সংযোগ চেক করে আবার চেষ্টা করুন"
        is FirebaseTooManyRequestsException -> "অনেকবার চেষ্টা হয়েছে। কিছুক্ষণ পর আবার চেষ্টা করুন"
        is FirebaseAuthUserCollisionException -> "এই ইমেইলে আগেই অ্যাকাউন্ট আছে। \"লগইন\" ট্যাবে গিয়ে ঢুকুন"
        is FirebaseAuthWeakPasswordException -> "পাসওয়ার্ড দুর্বল। কমপক্ষে ${MIN_PASSWORD}টি অক্ষর দিন"
        is FirebaseAuthInvalidUserException -> "এই ইমেইলে কোনো অ্যাকাউন্ট নেই। \"নতুন অ্যাকাউন্ট\" ট্যাব থেকে খুলুন"
        is FirebaseAuthInvalidCredentialsException ->
            if (e.errorCode == "ERROR_INVALID_EMAIL") "ইমেইল ঠিকানা সঠিক নয়" else "ইমেইল বা পাসওয়ার্ড ভুল"
        else -> "ব্যর্থ: ${e.message ?: "অজানা সমস্যা"}"
    }
}
