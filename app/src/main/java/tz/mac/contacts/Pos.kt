package tz.mac.contacts

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class BK { CUSTOMER, SUPPLIER, STAFF, LOAN }
fun BK.title() = when (this) { BK.CUSTOMER -> t("Wateja", "Customers"); BK.SUPPLIER -> t("Wasambazaji", "Suppliers"); BK.STAFF -> t("Wafanyakazi", "Staff"); BK.LOAN -> t("Mac Pesa", "Mac Pesa") }
/** Lebo kwenye Google: haibadiliki na lugha ya app. */
fun BK.label() = when (this) { BK.CUSTOMER -> "Wateja Machembe"; BK.SUPPLIER -> "Wasambazaji Machembe"; BK.STAFF -> "Wafanyakazi Machembe"; BK.LOAN -> "Mac Pesa" }
data class Biz(val kind: BK, val name: String, val phone: String, val debt: Long = 0, val since: String = "", val sub: String = "") { val key get() = Prefs.key(phone) }

/** Watu wa Machembe kutoka Mac POS na Mac Pesa. Seva yenyewe inaamua akaunti hii ione nini. */
object Pos {
    private const val SB = "https://tajxjovqsagjxdxrdjrm.supabase.co"
    private const val KEY = "sb_publishable_2g_gKeXCe6QpETo6jmi4Uw_ti7vnrTO"
    val people = mutableStateOf<List<Biz>>(emptyList())
    val user = mutableStateOf("")
    val at = mutableStateOf(0L)
    private var token = ""; private var exp = 0L
    private fun file(c: Context) = File(c.filesDir, "biashara.json")

    fun init(c: Context) { user.value = Prefs.str("posUser"); at.value = Prefs.str("posAt").toLongOrNull() ?: 0
        if (user.value.isNotEmpty()) try { val a = JSONArray(file(c).readText())
            people.value = (0 until a.length()).map { a.getJSONObject(it) }.map { Biz(BK.valueOf(it.getString("k")), it.getString("n"), it.getString("p"), it.optLong("d"), it.optString("s"), it.optString("x")) } } catch (_: Exception) { } }

    private fun http(method: String, path: String, body: String?, auth: String?): Pair<Int, String> {
        val h = URL(SB + path).openConnection() as HttpURLConnection
        try {
            h.requestMethod = method; h.connectTimeout = 15000; h.readTimeout = 25000
            h.setRequestProperty("apikey", KEY); h.setRequestProperty("Content-Type", "application/json")
            if (auth != null) h.setRequestProperty("Authorization", "Bearer $auth")
            if (body != null) { h.doOutput = true; h.outputStream.use { it.write(body.toByteArray()) } }
            val code = h.responseCode
            return code to ((if (code in 200..299) h.inputStream else h.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
        } finally { h.disconnect() }
    }
    private fun session(txt: String) { val j = JSONObject(txt); token = j.getString("access_token"); exp = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000; Prefs.put("posRt", j.getString("refresh_token")) }

    /** Password haihifadhiwi kwenye simu; kinachobaki ni kibali cha kuingia tu. */
    fun login(c: Context, u: String, p: String) {
        val name = u.trim().lowercase()
        val r = http("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", if ('@' in name) name else "$name@machembe.app").put("password", p).toString(), null)
        if (r.first !in 200..299) error(if (r.first == 400) t("Username au password si sahihi.", "Wrong username or password.") else t("Seva haijibu. Jaribu tena.", "Server is not responding. Try again."))
        session(r.second); sync(c); Prefs.put("posUser", name); user.value = name
    }
    fun logout(c: Context) { token = ""; exp = 0; Prefs.put("posRt", ""); Prefs.put("posUser", ""); user.value = ""; people.value = emptyList(); file(c).delete() }

    private fun auth(c: Context): String {
        if (token.isNotEmpty() && System.currentTimeMillis() < exp - 60_000) return token
        val r = http("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", Prefs.str("posRt")).toString(), null)
        if (r.first in 400..499) { logout(c); error(t("Kipindi kimeisha. Ingia upya.", "Session expired. Sign in again.")) }
        if (r.first !in 200..299) error("HTTP ${r.first}")
        session(r.second); return token
    }
    private fun get(c: Context, path: String, post: Boolean = false): JSONArray {
        val r = http(if (post) "POST" else "GET", "/rest/v1/$path", if (post) "{}" else null, auth(c))
        if (r.first !in 200..299) error("HTTP ${r.first}")
        return JSONArray(r.second)
    }
    private fun JSONObject.s(k: String) = if (isNull(k)) "" else optString(k).trim()

    @Synchronized fun sync(c: Context) {
        val out = ArrayList<Biz>()
        fun JSONArray.each(f: (JSONObject) -> Unit) { for (i in 0 until length()) f(getJSONObject(i)) }
        get(c, "rpc/caller_list", true).each { out.add(Biz(BK.CUSTOMER, it.s("n"), it.s("ph"), Math.round(it.optDouble("debt", 0.0)), it.s("since"))) }
        get(c, "records?select=data&collection=eq.suppliers&deleted=is.false").each { val d = it.getJSONObject("data"); out.add(Biz(BK.SUPPLIER, d.s("n"), d.s("ph"), sub = d.s("ad"))) }
        get(c, "profiles?select=name,phone,role&role=neq.pending&active=is.true").each { out.add(Biz(BK.STAFF, it.s("name"), it.s("phone"), sub = when (it.s("role")) { "ceo" -> "Mkurugenzi"; "meneja" -> "Meneja"; "muuzaji" -> "Muuzaji"; else -> "Mfanyakazi" })) }
        get(c, "loan_records?select=data&c=eq.customers&del=is.false").each { val d = it.getJSONObject("data"); out.add(Biz(BK.LOAN, d.s("name"), d.s("phone"), sub = d.s("job"))) }
        val l = out.filter { it.name.isNotBlank() && it.key.length >= 9 }.distinctBy { it.kind to it.key }.sortedBy { it.name.lowercase() }
        file(c).writeText(JSONArray().apply { l.forEach { put(JSONObject().put("k", it.kind.name).put("n", it.name).put("p", it.phone).put("d", it.debt).put("s", it.since).put("x", it.sub)) } }.toString())
        people.value = l; at.value = System.currentTimeMillis(); Prefs.put("posAt", at.value.toString())
    }
    fun find(keys: Set<String>): List<Biz> = people.value.filter { it.key in keys }
    fun missing(l: List<Biz>) = l.filter { it.key !in Store.index.value }

    fun intl(p: String): String { val d = p.filter { it.isDigit() }; return if (d.length >= 9) "+255" + d.takeLast(9) else p }
    fun save(c: Context, l: List<Biz>, acc: Acc?, step: (Int) -> Unit = {}): Int {
        var n = 0; val done = HashSet<String>()
        l.forEachIndexed { i, b ->
            if (done.add(b.key)) try { Repo.insert(c, acc, b.name, listOf(Field(null, K.PHONE, intl(b.phone), Phone.TYPE_MOBILE), Field(null, K.ORG, "Machembe", 0, listOf(b.kind.label().substringBefore(" Machembe"), b.sub).filter { it.isNotBlank() }.joinToString(", "))), labels = listOf(b.kind.label())); n++ } catch (_: Exception) { }
            step(i + 1)
        }
        Repo.sync(acc); return n
    }
}

fun money(v: Long) = "TSh " + String.format(java.util.Locale.US, "%,d", v)
