package tz.mac.call

import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.TelecomManager

class MacInCallService : InCallService() {

    private val stateCb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            when (state) {
                Call.STATE_ACTIVE -> {
                    Effects.stopAlert()
                    if (Prefs.bool("vib_connect", true)) Effects.vibrate(this@MacInCallService, 60)
                    Notifier.ongoing(this@MacInCallService)
                }
                Call.STATE_DISCONNECTED -> {
                    Effects.stopAlert()
                    if (CallManager.top().none { it != call && it.st() != Call.STATE_DISCONNECTED }) RecorderService.stop(this@MacInCallService)
                    val cause = call.details.disconnectCause
                    if (cause != null && cause.code == DisconnectCause.MISSED) Notifier.missed(this@MacInCallService, call.number())
                    if (Prefs.bool("vib_end")) Effects.vibrate(this@MacInCallService, 120)
                }
                else -> if (CallManager.ringing() == null) Notifier.ongoing(this@MacInCallService)
            }
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        Prefs.init(this)
        CallManager.service = this
        CallManager.add(call)
        call.registerCallback(stateCb)

        if (call.st() == Call.STATE_RINGING) {
            val hidden = call.details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED
            if (Screening.shouldBlock(this, call.number(), hidden)) {
                call.reject(false, null)
                return
            }
            val others = CallManager.top().count { it != call && it.st() != Call.STATE_DISCONNECTED }
            Notifier.incoming(this, call)
            if (others == 0) Effects.startAlert(this, call) else Effects.vibrate(this, 300)
            if (!Notifier.canShow(this)) openUi()
        } else {
            Notifier.ongoing(this)
            openUi()
        }
    }

    private fun openUi() {
        try {
            startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(stateCb)
        CallManager.remove(call)
        if (CallManager.top().isEmpty()) {
            Recorder.stop(this)
            Notifier.cancelCall(this)
            Effects.stopAlert()
        } else if (CallManager.ringing() != null) {
            CallManager.ringing()?.let { Notifier.incoming(this, it) }
        } else {
            Notifier.ongoing(this)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        CallManager.audio.value = audioState
    }

    override fun onDestroy() {
        if (CallManager.service === this) CallManager.service = null
        super.onDestroy()
    }
}
