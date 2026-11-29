package com.example.khata.data

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

object GoogleAuth {
    /** Gmail অ্যাকাউন্ট বেছে নিয়ে Firebase-এ লগইন */
    suspend fun signIn(activity: Activity): FirebaseUser {
        // google-services.json এ Google সাইন-ইন চালু থাকলে এই রিসোর্স নিজে তৈরি হয়
        val resId = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        require(resId != 0) { "google-services.json আবার ডাউনলোড করে অ্যাপে দিন (Google সাইন-ইন চালু করার পর)" }

        val option = GetGoogleIdOption.Builder()
            .setServerClientId(activity.getString(resId))
            .setFilterByAuthorizedAccounts(false)   // সব Gmail অ্যাকাউন্ট দেখাবে
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()

        val cred = CredentialManager.create(activity).getCredential(activity, request).credential
        check(cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "লগইন করা যায়নি"
        }
        val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
        return FirebaseAuth.getInstance()
            .signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
            .await().user!!
    }

    suspend fun signOut(ctx: Context) {
        FirebaseAuth.getInstance().signOut()
        CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest())
    }
}
