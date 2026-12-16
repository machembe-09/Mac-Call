package tz.mac.call

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CallLog.Calls

/**
 * Namba zilizo kwenye Private ya Mac - SMS.
 * Mac-Call inauliza Mac - SMS (dirisha lake la siri) kama namba iko Private; ikiwa iko:
 * jina na namba havionyeshwi popote — inaonekana "Private" tu.
 */
object PrivateBridge {
    const val LABEL = "Private"
    private val URI: Uri = Uri.parse("content://tz.mac.sms.privatecheck/check")
    private const val TTL_MS = 60_000L
    private val cache = HashMap<String, Pair<Boolean, Long>>()

    /** Je, namba hii iko Private kwenye Mac - SMS? (haraka; inakumbuka kwa dakika 1) */
    fun isPrivate(ctx: Context, number: String?): Boolean {
        val k = Prefs.key(number)
        if (k.length < 6) return false
        synchronized(cache) {
            cache[k]?.let { (v, at) -> if (System.currentTimeMillis() - at < TTL_MS) return v }
        }
        val v = privateKeys(ctx, listOf(number!!)).contains(k)
        synchronized(cache) { cache[k] = v to System.currentTimeMillis() }
        return v
    }

    /** Kati ya namba hizi, zipi ziko Private (kama "key" za tarakimu 9 za mwisho). */
    fun privateKeys(ctx: Context, numbers: Collection<String>): Set<String> {
        val out = HashSet<String>()
        val list = numbers.filter { Prefs.key(it).length >= 6 }.distinctBy { Prefs.key(it) }
        list.chunked(150).forEach { chunk ->
            try {
                ctx.contentResolver.query(URI, null, null, chunk.toTypedArray(), null)?.use { c ->
                    while (c.moveToNext()) out.add(Prefs.key(c.getString(0)))
                }
            } catch (_: Exception) { } // Mac - SMS haipo au haijasasishwa: hakuna namba ya Private
        }
        val now = System.currentTimeMillis()
        synchronized(cache) { list.forEach { cache[Prefs.key(it)] = (Prefs.key(it) in out) to now } }
        return out
    }

    /** Simu ya Private uliyoikata: iandikwe kwenye mazungumzo ya Private ya Mac - SMS. */
    fun recordDeclined(ctx: Context, number: String?) = record(ctx, number, "declined")

    /** Simu ya Private uliyoikosa (hukupokea wala hukuikata). */
    fun recordMissed(ctx: Context, number: String?) = record(ctx, number, "missed")

    /** Taarifa yoyote ya simu ya Private (incoming, outgoing) iandikwe Mac - SMS Private. */
    fun recordCall(ctx: Context, number: String?, kind: String) = record(ctx, number, kind)

    private fun record(ctx: Context, number: String?, kind: String) {
        if (number.isNullOrBlank() || !isPrivate(ctx, number)) return
        val app = ctx.applicationContext
        Thread {
            try {
                app.contentResolver.insert(Uri.parse("content://tz.mac.sms.privatecheck/$kind"),
                    ContentValues().apply { put("n", number); put("date", System.currentTimeMillis()) })
            } catch (_: Exception) { }
        }.start()
    }

    /**
     * Huondoa KABISA kumbukumbu za simu za mfumo za namba hii (hazionekani popote kwenye call logs).
     * Taarifa za simu hii zinabaki kwenye mazungumzo ya Private ya Mac - SMS pekee.
     */
    fun deleteFromSystemLog(ctx: Context, number: String) {
        val k = Prefs.key(number)
        if (k.length < 6) return
        try { ctx.contentResolver.delete(Calls.CONTENT_URI, "${Calls.NUMBER} LIKE ?", arrayOf("%$k")) } catch (_: Exception) { }
    }

    /**
     * Husafisha mistari ya zamani iliyowahi kuwekwa alama "Private" (bila namba) kwenye call logs,
     * ili neno "Private" lisibaki kabisa.
     */
    fun purgePrivateRows(ctx: Context) {
        try {
            ctx.contentResolver.delete(Calls.CONTENT_URI,
                "${Calls.CACHED_NAME} = ? AND (${Calls.NUMBER} IS NULL OR ${Calls.NUMBER} = '')", arrayOf(LABEL))
        } catch (_: Exception) { }
    }
}
