package com.example.khata

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.rememberNavController
import com.example.khata.data.Account
import com.example.khata.data.AutoBackup
import com.example.khata.data.EmailVerify
import com.example.khata.data.PinStore
import com.example.khata.data.PromiseReminder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.example.khata.ui.AppNav
import com.example.khata.ui.AuthScreen
import com.example.khata.ui.KhataTheme
import com.example.khata.ui.LockScreen
import com.example.khata.ui.VerifyEmailScreen
import com.example.khata.ui.cleanOldExports

// BiometricPrompt এর জন্য ComponentActivity নয়, FragmentActivity লাগে
class MainActivity : FragmentActivity() {
    private lateinit var store: PinStore
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L

    // লগইন অবস্থা — লগআউট/লগইন হলে Firebase এই listener-কে জানায়, UI নিজে বদলায়
    private var user by mutableStateOf<FirebaseUser?>(null)
    private var otpPending by mutableStateOf(false)   // ইমেইল ভেরিফিকেশন (কনফার্মেশন লিংক) বাকি
    private val authListener = FirebaseAuth.AuthStateListener {
        user = it.currentUser
        otpPending = EmailVerify.needsVerification(user)
        Account.refresh()
        if (!otpPending) AutoBackup.sync(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PinStore(this)
        user = FirebaseAuth.getInstance().currentUser
        otpPending = EmailVerify.needsVerification(user)
        Account.refresh()
        Thread { runCatching { cleanOldExports(applicationContext) } }.start()   // পুরনো এক্সপোর্ট/PDF মুছে ফেলা
        PromiseReminder.schedule(applicationContext)   // প্রতিশ্রুত তারিখের দৈনিক রিমাইন্ডার
        com.example.khata.data.UpdateChecker.schedule(applicationContext)   // নতুন সংস্করণের নোটিফিকেশন
        Thread { runCatching { com.example.khata.data.AppNotifications.onAppStart(applicationContext) } }.start()   // অ্যাপ আপডেট হয়ে থাকলে খবর
        FirebaseAuth.getInstance().addAuthStateListener(authListener)
        // স্ক্রিন ঘোরানো/ডার্ক মোড বদলের মতো কনফিগ-বদলে আনলক অবস্থা ধরে রাখা হয়।
        // নতুন চালু বা প্রসেস মরে যাওয়ার পর (savedInstanceState-এ true থাকে) লক থাকে।
        locked = store.isEnabled && (savedInstanceState?.getBoolean(KEY_LOCKED, true) ?: true)
        if (store.isEnabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        setContent {
            KhataTheme {
                val u = user
                // অ্যাকাউন্ট বদলালে নেভিগেশন/স্টেট নতুন করে শুরু — আগের অ্যাকাউন্টের পাতা থেকে যায় না
                key(u?.uid) {
                    val nav = rememberNavController()   // লক হলেও পাতার অবস্থা হারাবে না
                    if (locked) {
                        LockScreen(store, this@MainActivity) { locked = false }
                    } else if (u == null) {
                        AuthScreen()   // লগইন ছাড়া অ্যাপে ঢোকা যায় না
                    } else if (otpPending) {
                        VerifyEmailScreen {   // লিংকে ক্লিক করলে অ্যাপে ঢোকে
                            otpPending = false
                            AutoBackup.sync(applicationContext)
                        }
                    } else {
                        Surface(Modifier.fillMaxSize()) { AppNav(nav, u.uid) }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        FirebaseAuth.getInstance().removeAuthStateListener(authListener)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LOCKED, if (isChangingConfigurations) locked else true)
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt != 0L && store.isEnabled &&
            SystemClock.elapsedRealtime() - stoppedAt > AUTO_LOCK_MS) locked = true
    }

    companion object {
        const val AUTO_LOCK_MS = 30_000L   // স্বয়ংক্রিয় লকের সময়
        private const val KEY_LOCKED = "locked"
    }
}
