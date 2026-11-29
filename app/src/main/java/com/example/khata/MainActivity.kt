package com.example.khata

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.rememberNavController
import com.example.khata.data.PinStore
import com.example.khata.ui.AppNav
import com.example.khata.ui.LockScreen

// BiometricPrompt এর জন্য ComponentActivity নয়, FragmentActivity লাগে
class MainActivity : FragmentActivity() {
    private lateinit var store: PinStore
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PinStore(this)
        // স্ক্রিন ঘোরানো/ডার্ক মোড বদলের মতো কনফিগ-বদলে আনলক অবস্থা ধরে রাখা হয়।
        // নতুন চালু বা প্রসেস মরে যাওয়ার পর (savedInstanceState-এ true থাকে) লক থাকে।
        locked = store.isEnabled && (savedInstanceState?.getBoolean(KEY_LOCKED, true) ?: true)
        if (store.isEnabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        setContent {
            MaterialTheme {
                val nav = rememberNavController()   // লক হলেও পাতার অবস্থা হারাবে না
                if (locked) {
                    LockScreen(store, this@MainActivity) { locked = false }
                } else {
                    Surface(Modifier.fillMaxSize()) { AppNav(nav) }
                }
            }
        }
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
