package tz.mac.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import kotlinx.coroutines.flow.MutableStateFlow

fun Call.st(): Int = if (Build.VERSION.SDK_INT >= 31) details.state else @Suppress("DEPRECATION") state
fun Call.number(): String? = details?.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() }
fun Call.isConf(): Boolean = details.hasProperty(Call.Details.PROPERTY_CONFERENCE)

object CallManager {
    val calls = MutableStateFlow<List<Call>>(emptyList())
    val tick = MutableStateFlow(0)
    val audio = MutableStateFlow<CallAudioState?>(null)
    var service: InCallService? = null

    /** Nia ya mtumiaji: je, amewasha spika? Hutumika kurudisha spika pale mfumo unapoiondoa (mf. simu nyingine ikiingia). */
    @Volatile var wantSpeaker = false

    private val cb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = bump()
        override fun onDetailsChanged(call: Call, details: Call.Details) = bump()
        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) = bump()
        override fun onChildrenChanged(call: Call, children: List<Call>) = bump()
        override fun onParentChanged(call: Call, parent: Call?) = bump()
    }

    fun bump() { tick.value = tick.value + 1 }

    fun add(c: Call) { c.registerCallback(cb); calls.value = calls.value + c; bump() }
    fun remove(c: Call) { c.unregisterCallback(cb); calls.value = calls.value - c; bump() }

    /** Simu zisizo sehemu ya kikundi (conference). */
    fun top(): List<Call> = calls.value.filter { it.parent == null }

    fun ringing(): Call? = top().firstOrNull { it.st() == Call.STATE_RINGING }

    fun primary(): Call? {
        val t = top()
        return t.firstOrNull { it.st() == Call.STATE_ACTIVE }
            ?: t.firstOrNull { it.st() == Call.STATE_DIALING || it.st() == Call.STATE_CONNECTING || it.st() == Call.STATE_SELECT_PHONE_ACCOUNT || it.st() == Call.STATE_NEW }
            ?: t.firstOrNull { it.st() == Call.STATE_HOLDING }
            ?: t.firstOrNull { it.st() == Call.STATE_RINGING }
            ?: t.firstOrNull()
    }

    @Suppress("DEPRECATION")
    fun setMuted(on: Boolean) { service?.setMuted(on) }

    @Suppress("DEPRECATION")
    fun setRoute(route: Int) {
        // Kumbuka nia ya mtumiaji: spika iwashwe au izimwe
        if (route == CallAudioState.ROUTE_SPEAKER) wantSpeaker = true
        else wantSpeaker = false
        service?.setAudioRoute(route)
    }

    // ---------- Spika wakati simu ya pili inaita ----------
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private var kicks = 0
    private var rounds = 0
    private var waitAt = 0L
    /** Tunazima na kuwasha spika haraka; hali ya katikati isionyeshwe wala kuhesabiwa. */
    @Volatile private var kicking = false

    /** Simu ya pili inaita wakati nyingine inaendelea. */
    private fun waiting(): Boolean = ringing() != null && top().any { it.st() == Call.STATE_ACTIVE || it.st() == Call.STATE_HOLDING }

    /** Simu ya pili imeingia, imepokelewa au imeisha: sekunde chache zijazo mfumo unaweza kuiondoa spika. */
    fun waitingChanged() { waitAt = android.os.SystemClock.elapsedRealtime() }

    /**
     * Simu ya pili ikianza kuita, baadhi ya simu hupeleka sauti kwenye spika ndogo huku Telecom ikiendelea
     * kudai kuwa spika imewashwa. Kuomba SPEAKER peke yake hapo hakufanyi kitu, hivyo tunaizima na kuiwasha.
     */
    fun keepSpeaker() {
        waitingChanged()
        if (audio.value?.route == CallAudioState.ROUTE_SPEAKER) wantSpeaker = true
        if (!wantSpeaker) return
        h.removeCallbacks(watch); kicks = 0; rounds = 0
        h.postDelayed(watch, 500)
    }

    private val watch = object : Runnable {
        override fun run() {
            if (!wantSpeaker || !waiting() || rounds++ > 40) return
            // Mara mbili za mwanzo bila masharti (mlio wa simu ya pili huanza kwa kuchelewa), kisha ikibidi tu
            if (kicks < 2 || (kicks < 8 && !reallyOnSpeaker())) kick()
            h.postDelayed(this, 1600)
        }
    }

    @Suppress("DEPRECATION")
    private fun reallyOnSpeaker(): Boolean = try {
        val am = service?.getSystemService(android.media.AudioManager::class.java)
        am == null || am.isSpeakerphoneOn
    } catch (_: Exception) { true }

    @Suppress("DEPRECATION")
    private fun kick() {
        val s = service ?: return
        val a = s.callAudioState ?: return
        // Usiguse kama anatumia bluetooth au earphone
        if (a.route == CallAudioState.ROUTE_BLUETOOTH || a.route == CallAudioState.ROUTE_WIRED_HEADSET) { wantSpeaker = false; return }
        if ((a.supportedRouteMask and CallAudioState.ROUTE_SPEAKER) == 0) return
        kicks++; kicking = true
        s.setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE)
        h.postDelayed({ if (wantSpeaker) service?.setAudioRoute(CallAudioState.ROUTE_SPEAKER) }, 150)
        h.postDelayed({ kicking = false; service?.callAudioState?.let { audioChanged(it) } }, 900)
    }

    /** Mfumo umebadilisha njia ya sauti. */
    @Suppress("DEPRECATION")
    fun audioChanged(a: CallAudioState) {
        if (kicking && a.route != CallAudioState.ROUTE_SPEAKER) return
        audio.value = a
        when {
            a.route == CallAudioState.ROUTE_SPEAKER -> wantSpeaker = true
            !wantSpeaker -> {}
            a.route == CallAudioState.ROUTE_BLUETOOTH || a.route == CallAudioState.ROUTE_WIRED_HEADSET -> wantSpeaker = false
            // Spika imeondolewa kwa sababu ya simu ya pili: irudishe
            waiting() || android.os.SystemClock.elapsedRealtime() - waitAt < 4000 ->
                if ((a.supportedRouteMask and CallAudioState.ROUTE_SPEAKER) != 0 && top().any { it.st() != Call.STATE_DISCONNECTED })
                    service?.setAudioRoute(CallAudioState.ROUTE_SPEAKER)
            else -> wantSpeaker = false // imezimwa kwingine (mf. kwenye arifa ya mfumo)
        }
    }

    fun callsEnded() { wantSpeaker = false; kicking = false; waitAt = 0; h.removeCallbacksAndMessages(null) }
}
