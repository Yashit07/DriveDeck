package com.yashit.drivedeck.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.yashit.drivedeck.data.PrefsStore

/**
 * Minimal manifest receiver that records cold-boot timing so the welcome sequence
 * can distinguish a fresh boot from resuming an already-running head unit.
 * Intentionally does NOT start any foreground service or delay boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = PrefsStore(context)
            prefs.lastBootElapsedMs = SystemClock.elapsedRealtime()
            prefs.lastBootWallMs = System.currentTimeMillis()
        }
    }
}
