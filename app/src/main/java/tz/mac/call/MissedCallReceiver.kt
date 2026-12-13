package tz.mac.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager

/**
 * Inapokea taarifa ya simu uliyokosa kutoka mfumo wa simu (Mac-Call ikiwa app ya msingi).
 * Kwa kuwa na kipokezi hiki, mfumo wa Android HAUtoi arifa yake ya ziada — kwa hiyo
 * inabaki arifa MOJA tu ya Mac-Call badala ya mbili.
 */
class MissedCallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        Prefs.init(ctx)
        val count = i.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        val number = i.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        if (count <= 0) { Notifier.cancelMissed(ctx); return }
        Notifier.missed(ctx, number, count)
    }
}
