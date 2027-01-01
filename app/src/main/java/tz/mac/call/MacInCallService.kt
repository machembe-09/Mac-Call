package tz.mac.call

import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager

class MacInCallService : InCallService() {

    private val stateCb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (CallManager.top().size > 1) CallManager.waitingChanged()
            when (state) {
                Call.STATE_ACTIVE -> {
                    Effects.stopAlert()
                    // Mitetemo miwili yenye nguvu kuonyesha simu imepokelewa (unapompigia mtu au unapopokea)
                    if (Prefs.bool("vib_connect", true)) Effects.vibrateConnected(this@MacInCallService)
                    Notifier.ongoing(this@MacInCallService)
                    autoRecord(call)
                }
                Call.STATE_DISCONNECTED -> {
                    Effects.stopAlert()
                    val cause = call.details.disconnectCause
                    // Arifa ya simu uliyokosa inatolewa na MissedCallReceiver (utaratibu wa mfumo) ili kuepuka marudio
                    if (Prefs.bool("vib_end")) Effects.vibrate(this@MacInCallService, 120)
                }
                else -> if (CallManager.ringing() == null) Notifier.ongoing(this@MacInCallService)
            }
        }
    }

    /** Rekodi simu zote kiotomatiki (ikiwashwa kwenye Mipangilio > Rekodi za simu). Namba za Private hazirekodiwi. */
    private fun autoRecord(call: Call) {
        try {
            if (!Prefs.bool("rec_auto") || Recorder.active.value) return
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED) return
            val n = call.number()
            if (n != null && PrivateBridge.isPrivate(this, n)) return
            val who = PosBridge.nameOf(this, n) ?: n ?: ""
            if (Prefs.bool("rec_speaker", false) && CallManager.audio.value?.route != CallAudioState.ROUTE_SPEAKER)
                CallManager.setRoute(CallAudioState.ROUTE_SPEAKER)
            androidx.core.content.ContextCompat.startForegroundService(this, Intent(this, RecordService::class.java).putExtra("who", who))
        } catch (_: Exception) { }
    }

    /** Simu zilizoita (zilizoingia): Android 9 kushuka haisemi mwelekeo wa simu. */
    private val rang: MutableSet<Call> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    override fun onCallAdded(call: Call) {
        if (call.st() == Call.STATE_RINGING) rang += call
        super.onCallAdded(call)
        Prefs.init(this)
        CallManager.service = this
        CallManager.add(call)
        call.registerCallback(stateCb)
        RecCleaner.run(this)

        // Jua mapema kama namba iko Private (skrini na arifa zitaonyesha "Private" tu)
        call.number()?.let { PrivateBridge.isPrivate(this, it) }

        if (call.st() == Call.STATE_RINGING) {
            val hidden = call.details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED
            if (Screening.shouldBlock(this, call.number(), hidden)) {
                call.reject(false, null)
                return
            }
            val others = CallManager.top().count { it != call && it.st() != Call.STATE_DISCONNECTED }
            Notifier.incoming(this, call)
            if (others > 0) CallManager.keepSpeaker()
            if (others == 0) Effects.startAlert(this, call) else Effects.vibrate(this, 300)
            // Washa skrini na onyesha simu moja kwa moja ikiwa kioo kimezimwa au kimefungwa (lock),
            // au kama arifa haziwezi kuonekana. Simu nyingine inapoendelea, acha arifa tu.
            if (others == 0 && (screenOffOrLocked() || !Notifier.canShow(this))) openUi()
        } else {
            Notifier.ongoing(this)
            openUi()
        }
    }

    private fun screenOffOrLocked(): Boolean = try {
        val pm = getSystemService(android.os.PowerManager::class.java)
        val km = getSystemService(android.app.KeyguardManager::class.java)
        (pm != null && !pm.isInteractive) || (km != null && km.isKeyguardLocked)
    } catch (_: Exception) { false }

    private fun openUi() {
        try {
            startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(stateCb)
        CallManager.remove(call)
        CallManager.waitingChanged()
        // Simu ya namba ya Private: andika taarifa yake Mac - SMS Private, kisha ifute KABISA kwenye call logs.
        call.number()?.takeIf { PrivateBridge.isPrivate(this, it) }?.let { n ->
            val app = applicationContext
            try {
                val cause = call.details.disconnectCause?.code
                val answered = call.details.connectTimeMillis > 0
                val outgoing = if (android.os.Build.VERSION.SDK_INT >= 29) call.details.callDirection == Call.Details.DIRECTION_OUTGOING else !rang.contains(call)
                val kind = when {
                    cause == android.telecom.DisconnectCause.MISSED -> "missed"
                    !answered && !outgoing -> "declined"
                    outgoing -> "outgoing"
                    else -> "incoming"
                }
                PrivateBridge.recordCall(this, n, kind)
            } catch (_: Exception) { }
            // Futa baada ya muda mfupi (mfumo huandika mstari simu inapoisha), na tena kuhakikisha
            Thread {
                try { Thread.sleep(2500) } catch (_: Exception) { }
                PrivateBridge.deleteFromSystemLog(app, n); Store.bump()
                try { Thread.sleep(3000) } catch (_: Exception) { }
                PrivateBridge.deleteFromSystemLog(app, n); Store.bump()
            }.start()
        }
        if (CallManager.top().isEmpty()) {
            CallManager.callsEnded()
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
        // Mfumo ukiiondoa spika (mf. simu ya pili ikiingia), irudishe kama mtumiaji aliiwasha
        CallManager.audioChanged(audioState)
        if (CallManager.ringing() == null && CallManager.top().isNotEmpty()) Notifier.ongoing(this)
    }

    override fun onDestroy() {
        if (CallManager.service === this) CallManager.service = null
        super.onDestroy()
    }
}
