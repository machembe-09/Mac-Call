package tz.mac.call

import android.content.Context
import android.net.Uri

/** Mteja aliyeandikwa kwenye Mac-POS (jina na deni), kutoka Mac - SMS iliyoingia kwenye akaunti ya Mac-POS. */
data class PosClient(val name: String, val debt: Long, val since: String, val at: Long)

object PosBridge {
    private const val BASE = "content://tz.mac.sms.privatecheck/"
    private const val TTL_MS = 60_000L
    private val cache = HashMap<String, Pair<PosClient?, Long>>()

    /** Haraka: orodha iliyohifadhiwa kwenye simu (hufanya kazi bila mtandao). */
    fun find(ctx: Context, number: String?): PosClient? {
        val k = Prefs.key(number); if (k.length < 9) return null
        synchronized(cache) { cache[k]?.let { (v, at) -> if (System.currentTimeMillis() - at < TTL_MS) return v } }
        return query(ctx, "caller", listOf(number!!))[k]
    }

    /** Deni la sasa hivi kutoka seva; likishindwa hurudisha lililohifadhiwa. Usiite kwenye main thread. */
    fun fresh(ctx: Context, number: String?): PosClient? {
        val k = Prefs.key(number); if (k.length < 9) return null
        return query(ctx, "fresh", listOf(number!!))[k]
    }

    /** Kwa orodha ya simu: majina ya wateja kwa mkupuo. */
    fun names(ctx: Context, numbers: Collection<String>): Map<String, String> {
        val out = HashMap<String, String>()
        numbers.filter { Prefs.key(it).length == 9 }.distinctBy { Prefs.key(it) }.chunked(150).forEach { ch ->
            query(ctx, "caller", ch).forEach { (k, v) -> out[k] = v.name }
        }
        return out
    }

    private fun query(ctx: Context, kind: String, numbers: List<String>): Map<String, PosClient> {
        val out = HashMap<String, PosClient>()
        try {
            ctx.contentResolver.query(Uri.parse(BASE + kind), null, null, numbers.toTypedArray(), null)?.use { c ->
                // Mac - SMS ya zamani hurudisha safu moja tu ("n"): hakuna taarifa za mteja
                if (c.columnCount < 5) return emptyMap()
                while (c.moveToNext()) out[Prefs.key(c.getString(0))] =
                    PosClient(c.getString(1) ?: "", c.getLong(2), c.getString(3) ?: "", c.getLong(4))
            }
        } catch (_: Exception) { return out }
        val now = System.currentTimeMillis()
        synchronized(cache) { numbers.forEach { val k = Prefs.key(it); cache[k] = out[k] to now } }
        return out
    }

    fun money(v: Long): String = "TSh " + String.format(java.util.Locale.US, "%,d", v)

    fun day(iso: String): String = try {
        val m = arrayOf("Jan", "Feb", "Mac", "Apr", "Mei", "Jun", "Jul", "Ago", "Sep", "Okt", "Nov", "Des")
        iso.substring(8, 10).toInt().toString() + " " + m[iso.substring(5, 7).toInt() - 1]
    } catch (_: Exception) { "" }

    /** "Anadaiwa TSh 45,000 · tangu 12 Des" au "✓ Hadaiwi". */
    fun debtText(p: PosClient): String = if (p.debt > 0)
        t("Anadaiwa ", "Owes ") + money(p.debt) + (day(p.since).takeIf { it.isNotEmpty() }?.let { t(" · tangu ", " · since ") + it } ?: "")
    else t("✓ Hadaiwi", "✓ No debt")

    /** Jina la kuonyesha: la anwani za simu kwanza, kisha la Mac-POS. */
    fun nameOf(ctx: Context, number: String?): String? = Repo.lookup(ctx, number)?.name ?: find(ctx, number)?.name
}
