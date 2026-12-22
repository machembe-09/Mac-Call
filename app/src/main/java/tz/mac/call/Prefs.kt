package tz.mac.call

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/** Lugha: Kiswahili au Kiingereza (inabadilishwa kwenye Chaguo za mwonekano). */
fun t(sw: String, en: String): String = if (Prefs.lang.value == "en") en else sw

data class Loc(val mkoa: String, val wilaya: String, val kijiji: String) {
    fun text(): String = listOf(kijiji, wilaya, mkoa).filter { it.isNotBlank() }.joinToString(", ")
    fun isEmpty() = text().isBlank()
}

object Prefs {
    private lateinit var sp: SharedPreferences
    val theme = mutableIntStateOf(0)          // 0 fuata simu, 1 mwanga, 2 giza
    val lang = mutableStateOf("sw")
    val largeText = mutableStateOf(false)
    val version = mutableIntStateOf(0)        // huongezeka kila mpangilio ukibadilika

    fun init(c: Context) {
        if (::sp.isInitialized) return
        sp = c.applicationContext.getSharedPreferences("mac_call", Context.MODE_PRIVATE)
        theme.intValue = sp.getInt("theme", 0)
        lang.value = sp.getString("lang", "sw") ?: "sw"
        largeText.value = sp.getBoolean("large_text", false)
    }

    private fun changed() { version.intValue = version.intValue + 1 }

    fun bool(k: String, d: Boolean = false) = sp.getBoolean(k, d)
    fun str(k: String, d: String = "") = sp.getString(k, d) ?: d
    fun int(k: String, d: Int = 0) = sp.getInt(k, d)
    fun set(k: String): Set<String> = sp.getStringSet(k, emptySet())?.toSet() ?: emptySet()

    fun put(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply(); if (k == "large_text") largeText.value = v; changed() }
    fun put(k: String, v: String) { sp.edit().putString(k, v).apply(); if (k == "lang") lang.value = v; changed() }
    fun put(k: String, v: Int) { sp.edit().putInt(k, v).apply(); if (k == "theme") theme.intValue = v; changed() }
    fun putSet(k: String, v: Set<String>) { sp.edit().putStringSet(k, v).apply(); changed() }
    fun remove(k: String) { sp.edit().remove(k).apply(); changed() }

    // ---------- Kufuli ya Settings (nenosiri la kuingia Mipangilio) ----------
    val settingsUnlocked = mutableStateOf(false)   // imefunguliwa kwa kipindi hiki tu
    fun settingsLocked(): Boolean = str("settings_pin").isNotBlank()
    private fun hashPin(s: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    fun checkPin(s: String): Boolean = settingsLocked() && str("settings_pin") == hashPin(s)
    fun setPin(s: String) { if (s.isBlank()) remove("settings_pin") else put("settings_pin", hashPin(s)) }

    /** Tarakimu 9 za mwisho: 0754123456 na +255754123456 zinakuwa namba moja. */
    fun key(n: String?): String = (n ?: "").filter { it.isDigit() }.takeLast(9)

    // ---------- Spam ----------
    fun isSpam(n: String?): Boolean { val k = key(n); return k.length >= 6 && k in set("spam") }
    fun isNotSpam(n: String?): Boolean = key(n) in set("notspam")
    fun markSpam(n: String?, spam: Boolean) {
        val k = key(n); if (k.isEmpty()) return
        val s = set("spam").toMutableSet(); val ns = set("notspam").toMutableSet()
        if (spam) { s += k; ns -= k } else { s -= k; ns += k }
        sp.edit().putStringSet("spam", s).putStringSet("notspam", ns).apply(); changed()
    }

    // ---------- Mahali (Mkoa / Wilaya / Kijiji) ulipohifadhi wewe ----------
    fun location(n: String?): Loc? {
        val k = key(n); if (k.isEmpty()) return null
        val v = str("loc_$k"); if (v.isBlank()) return null
        val p = v.split("|")
        return Loc(p.getOrElse(0) { "" }, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }).takeIf { !it.isEmpty() }
    }
    fun setLocation(n: String?, l: Loc?) {
        val k = key(n); if (k.isEmpty()) return
        if (l == null || l.isEmpty()) remove("loc_$k") else put("loc_$k", "${l.mkoa.trim()}|${l.wilaya.trim()}|${l.kijiji.trim()}")
    }

    // ---------- Majibu ya haraka ----------
    private const val SEP = "\u0001"
    fun defaultQuick(): List<String> = if (lang.value == "en") listOf(
        "Can't talk now. I'll call you back.", "I'm on my way.", "I'm in a meeting, text me please.", "I'll call you in a few minutes."
    ) else listOf(
        "Siwezi kuongea sasa, nitakupigia baadaye.", "Niko njiani.", "Niko kwenye kikao, nitumie ujumbe tafadhali.", "Nitakupigia baada ya dakika chache."
    )
    fun quick(): List<String> = str("quick").takeIf { it.isNotBlank() }?.split(SEP) ?: defaultQuick()
    fun setQuick(l: List<String>?) { if (l == null) remove("quick") else put("quick", l.joinToString(SEP)) }

    // ---------- Upigaji wa haraka (2-9) ----------
    fun speed(d: Char): String = str("speed_$d")
    fun setSpeed(d: Char, n: String) { if (n.isBlank()) remove("speed_$d") else put("speed_$d", n.trim()) }
}
