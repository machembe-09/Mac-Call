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

    /**
     * Rudisha spika iwapo mtumiaji aliiwasha lakini mfumo umeirejesha earpiece
     * (hutokea simu ya pili inapoingia, ikifanya simu unayoongea nayo isikike kwa sauti ya chini).
     * Hairudishi spika kama kuna headset ya waya au bluetooth imeunganishwa.
     */
    @Suppress("DEPRECATION")
    fun reassertSpeaker() {
        if (!wantSpeaker) return
        val a = audio.value ?: return
        if (a.route == CallAudioState.ROUTE_SPEAKER) return
        if (a.route == CallAudioState.ROUTE_BLUETOOTH || a.route == CallAudioState.ROUTE_WIRED_HEADSET) { wantSpeaker = false; return }
        if ((a.supportedRouteMask and CallAudioState.ROUTE_SPEAKER) == 0) return
        if (top().none { it.st() != Call.STATE_DISCONNECTED }) return
        service?.setAudioRoute(CallAudioState.ROUTE_SPEAKER)
    }
}
