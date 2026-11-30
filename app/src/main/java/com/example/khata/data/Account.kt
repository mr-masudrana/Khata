package com.example.khata.data

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.tasks.await

/**
 * লগইন করা ব্যবহারকারীর নাম/ছবি (Firebase Auth-এর প্রোফাইল)।
 * Google দিয়ে লগইন করলে Firebase নিজেই Google-এর নাম ও ছবি বসিয়ে দেয়।
 * Compose state, তাই বদলালে সব পাতা নিজে হালনাগাদ হয়।
 */
object Account {
    var name: String? by mutableStateOf(null)
        private set
    var photoUrl: String? by mutableStateOf(null)
        private set
    var email: String? by mutableStateOf(null)
        private set

    fun refresh() {
        val u = FirebaseAuth.getInstance().currentUser
        name = u?.displayName?.takeIf { it.isNotBlank() }
        photoUrl = u?.photoUrl?.toString()
        email = u?.email
    }

    /** নাম না থাকলে ইমেইলের প্রথম অংশ */
    fun shownName(): String = name ?: email?.substringBefore('@')?.takeIf { it.isNotBlank() } ?: "ব্যবহারকারী"

    private suspend fun update(req: UserProfileChangeRequest) {
        val u = FirebaseAuth.getInstance().currentUser ?: error("আগে লগইন করুন")
        u.updateProfile(req).await()
        u.reload().await()
        refresh()
    }

    suspend fun updateName(newName: String) =
        update(UserProfileChangeRequest.Builder().setDisplayName(newName.trim()).build())

    /** null দিলে ছবি সরে যায় */
    suspend fun updatePhoto(url: String?) =
        update(UserProfileChangeRequest.Builder().setPhotoUri(url?.let { Uri.parse(it) }).build())
}
