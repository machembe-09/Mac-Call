package tz.mac.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallActionReceiver : BroadcastReceiver() {
    companion object {
        const val DECLINE = "tz.mac.call.DECLINE"
        const val HANGUP = "tz.mac.call.HANGUP"
        const val CALLBACK = "tz.mac.call.CALLBACK"
        const val CLEAR_MISSED = "tz.mac.call.CLEAR_MISSED"
    }

    override fun onReceive(ctx: Context, i: Intent) {
        Prefs.init(ctx)
        when (i.action) {
            DECLINE -> { Effects.stopAlert(); CallManager.ringing()?.reject(false, null) }
            HANGUP -> CallManager.primary()?.disconnect()
            CALLBACK -> {
                Notifier.cancelMissed(ctx)
                i.getStringExtra("n")?.let { Dialer.place(ctx, it) }
            }
            CLEAR_MISSED -> Prefs.put("missed_count", 0)
        }
    }
}
