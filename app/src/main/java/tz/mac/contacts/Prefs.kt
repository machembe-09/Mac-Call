package tz.mac.contacts

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

object Prefs {
    lateinit var sp: SharedPreferences
    val theme = mutableIntStateOf(0)      // 0 simu, 1 mwanga, 2 giza
    val en = mutableStateOf(false)
    val byLast = mutableStateOf(false)    // panga kwa jina la mwisho
    val account = mutableStateOf<Acc?>(null) // akaunti ya kuhifadhi watu wapya

    fun init(c: Context) {
        sp = c.applicationContext.getSharedPreferences("mac_contacts", Context.MODE_PRIVATE)
        theme.intValue = sp.getInt("theme", 0); en.value = sp.getBoolean("en", false); byLast.value = sp.getBoolean("byLast", false)
        sp.getString("acc", null)?.split("\n")?.takeIf { it.size == 2 }?.let { account.value = Acc(it[0], it[1]) }
    }
    fun setTheme(v: Int) { theme.intValue = v; sp.edit().putInt("theme", v).apply() }
    fun setEn(v: Boolean) { en.value = v; sp.edit().putBoolean("en", v).apply() }
    fun setByLast(v: Boolean) { byLast.value = v; sp.edit().putBoolean("byLast", v).apply() }
    fun setAccount(a: Acc) { account.value = a; sp.edit().putString("acc", (a.name ?: "") + "\n" + (a.type ?: "")).apply() }
    fun bool(k: String, d: Boolean) = sp.getBoolean(k, d)
    fun put(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    fun str(k: String) = sp.getString(k, "") ?: ""
    fun put(k: String, v: String) = sp.edit().putString(k, v).apply()

    /** Tarakimu 9 za mwisho: 0712…, +255712… na 255712… ni namba moja. */
    fun key(n: String?): String { val d = (n ?: "").filter { it.isDigit() }; return if (d.length >= 9) d.takeLast(9) else d }
}

fun t(sw: String, en: String) = if (Prefs.en.value) en else sw
