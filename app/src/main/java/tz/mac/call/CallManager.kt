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
    fun setRoute(route: Int) { service?.setAudioRoute(route) }
}
