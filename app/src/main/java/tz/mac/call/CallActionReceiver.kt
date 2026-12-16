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
        const val MUTE = "tz.mac.call.MUTE"
        const val HOLD = "tz.mac.call.HOLD"
    }

    override fun onReceive(ctx: Context, i: Intent) {
        Prefs.init(ctx)
        when (i.action) {
            DECLINE -> {
                Effects.stopAlert()
                CallManager.ringing()?.let { PrivateBridge.recordDeclined(ctx, it.number()); it.reject(false, null) }
            }
            HANGUP -> CallManager.primary()?.disconnect()
            MUTE -> {
                CallManager.setMuted(CallManager.audio.value?.isMuted != true)
                Notifier.ongoing(ctx)
            }
            HOLD -> {
                val c = CallManager.primary()
                if (c?.st() == android.telecom.Call.STATE_HOLDING) c.unhold() else c?.hold()
            }
            CALLBACK -> {
                Notifier.cancelMissed(ctx)
                i.getStringExtra("n")?.let { Dialer.place(ctx, it) }
            }
            CLEAR_MISSED -> Prefs.put("missed_count", 0)
        }
    }
}
