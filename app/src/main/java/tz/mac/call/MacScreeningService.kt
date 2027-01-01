package tz.mac.call

import android.content.Context
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager

/** Inazuia spam/namba zilizozuiwa kabla simu haijaanza kuita. */
class MacScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        Prefs.init(this)
        // Android 9 kushuka huuliza kwa simu zinazoingia tu
        val incoming = android.os.Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
        val hidden = details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED
        val block = incoming && Screening.shouldBlock(this, details.handle?.schemeSpecificPart, hidden)
        val resp = CallResponse.Builder()
            .setDisallowCall(block)
            .setRejectCall(block)
            .setSkipCallLog(false)
            .setSkipNotification(block)
            .build()
        respondToCall(details, resp)
    }
}

object Screening {
    fun shouldBlock(ctx: Context, number: String?, hidden: Boolean): Boolean {
        if (hidden || number.isNullOrBlank()) return Prefs.bool("block_private")
        if (Prefs.bool("spam_filter", true) && Prefs.isSpam(number)) return true
        if (Prefs.key(number) in Prefs.set("blocked_local")) return true
        if (Prefs.bool("block_unknown") && PosBridge.nameOf(ctx, number) == null) return true
        return false
    }
}
