package tz.mac.home

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Mipangilio yote. `version` huongezeka kila kitu kinapobadilika ili Home ijichore upya. */
object Prefs {
    lateinit var sp: SharedPreferences
    var version = 0
    /** Huongezeka tu pale ikoni zenyewe zinapotakiwa kuchorwa upya. */
    var iconVersion = 0

    fun init(c: Context) {
        if (!::sp.isInitialized) {
            sp = c.applicationContext.getSharedPreferences("mac_home", Context.MODE_PRIVATE)
            split()
        }
    }

    /** Dock na orodha ya app zina ukubwa wao wenyewe. Mara ya kwanza huanza na ukubwa wa Home. */
    private fun split() {
        for (k in arrayOf("dockPct", "drawerPct")) if (!sp.contains(k)) put(k, iconPct)
    }

    fun b(k: String, d: Boolean): Boolean = sp.getBoolean(k, d)
    fun i(k: String, d: Int): Int = sp.getInt(k, d)
    fun s(k: String, d: String): String = sp.getString(k, d) ?: d
    fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is String -> e.putString(k, v)
        }
        e.apply()
        version++
    }

    fun remove(k: String) { sp.edit().remove(k).apply(); version++ }

    val cols get() = i("cols", 4)
    val rows get() = i("rows", 6)
    val dockMax get() = i("dockMax", 4)
    val iconPct get() = i("iconPct", 100)
    val dockOn get() = b("dockOn", true)
    val dockPct get() = i("dockPct", 100)
    val dockLabels get() = b("dockLabels", false)
    val dockAlpha get() = i("dockAlpha", 22)
    /** Majina yanayoteleza: 0 zima, 1 marefu tu, 2 yote */
    val drawerSlide get() = i("drawerSlide", 0)
    val homeSlide get() = i("homeSlide", 0)
    val tabSlide get() = b("tabSlide", true)
    /** App za pembeni zijiteleze zenyewe, na kasi yake. */
    val appSlide get() = b("appSlide", true)
    /** 0 bila mwisho, 1 yenye mwisho */
    val appEnd get() = i("appEnd", 0)
    val appSpeed get() = i("appSpeed", 26)
    val slideSpeed get() = i("slideSpeed", 26)
    val dockColor get() = i("dockColor", -1)
    val dockRadius get() = i("dockRadius", 34)
    val dockPad get() = i("dockPad", 15)
    val dockSide get() = i("dockSide", 12)
    val drawerPct get() = i("drawerPct", 100)
    val drawerGap get() = i("drawerGap", 18)
    val drawerDark get() = i("drawerDark", if (blur && android.os.Build.VERSION.SDK_INT >= 31) 60 else 92)
    val drawerSort get() = i("drawerSort", 0)
    val drawerSearch get() = b("drawerSearch", true)
    val drawerLetters get() = b("drawerLetters", false)
    val drawerKeyboard get() = b("drawerKeyboard", false)
    // Home
    val homeText get() = i("homeText", 12)
    val homePadX get() = i("homePadX", 10)
    val homePadY get() = i("homePadY", 12)
    val homeSearch get() = i("homeSearch", 0)
    val homeShadow get() = b("homeShadow", false)
    val widgetRadius get() = i("widgetRadius", 22)
    val loop get() = b("loop", false)
    val dots get() = i("dots", 0)
    val dockText get() = i("dockText", 12)
    val dockMatch get() = b("dockMatch", false)
    // Orodha ya app
    val drawerMatch get() = b("drawerMatch", false)
    val drawerText get() = i("drawerText", 12)
    val drawerRows get() = i("drawerRows", 5)
    val drawerColor get() = i("drawerColor", 0)
    val drawerStyle get() = i("drawerStyle", 0)
    val drawerAnim get() = i("drawerAnim", 0)
    val drawerBar get() = i("drawerBar", if (b("drawerSearch", true)) 1 else 0)
    val drawerTabs get() = b("drawerTabs", false)
    val drawerTop get() = b("drawerTop", false)
    val drawerFolders get() = b("drawerFolders", false)
    val drawerPull get() = b("drawerPull", false)
    val drawerClose get() = b("drawerClose", true)
    val drawerKeep get() = b("drawerKeep", false)
    // Folda
    val folderMatch get() = b("folderMatch", true)
    val folderPct get() = i("folderPct", 100)
    val folderLabels get() = b("folderLabels", true)
    val folderText get() = i("folderText", 12)
    val folderCols get() = i("folderCols", 3)
    val folderFull get() = i("folderFull", 0)
    val folderRadius get() = i("folderRadius", 38)
    val folderAlpha get() = i("folderAlpha", 30)
    val folderName get() = b("folderName", true)
    val folderScroll get() = i("folderScroll", 0)
    val folderIcon get() = i("folderIcon", 0)
    // Mwonekano
    val rotate get() = b("rotate", false)
    val appAnim get() = i("appAnim", 0)
    val menuShortcuts get() = b("menuShortcuts", true)
    val dropTargets get() = b("dropTargets", false)
    val undo get() = b("undo", true)
    val noAnim get() = b("noAnim", false)
    val statusBar get() = b("statusBar", true)
    val statusClear get() = b("statusClear", true)
    val navClear get() = b("navClear", true)
    val darkIcons get() = i("darkIcons", 0)
    fun ms(n: Int): Long = if (noAnim) 0L else n.toLong()
    val labels get() = b("labels", true)
    val drawerLabels get() = b("drawerLabels", true)
    val drawerCols get() = i("drawerCols", 4)
    val shape get() = i("shape", 0)
    val iconStyle get() = i("iconStyle", 0)
    val pack get() = s("pack", "")
    val badges get() = i("badges", 1)
    val today get() = b("today", true)
    /** 0 Kiswahili, 1 English */
    val lang get() = i("lang", 0)
    val blur get() = b("blur", true)
    val parallax get() = b("parallax", true)
    val effect get() = i("effect", 0)
    val locked get() = b("locked", false)
    val autoAdd get() = b("autoAdd", true)
    val dockGlass get() = b("dockGlass", true)
    val darkText get() = b("darkText", false)
    /** Bluu ya zamani ya Machembe (2A50A8) hubadilika yenyewe kuwa mpya. */
    val accent get() = i("accent", 0xFF002F94.toInt()).let { if (it == 0xFF2A50A8.toInt()) 0xFF002F94.toInt() else it }
    val contacts get() = b("contacts", false)

    fun set(k: String): MutableSet<String> {
        val out = LinkedHashSet<String>()
        try {
            val a = JSONArray(s(k, "[]"))
            for (n in 0 until a.length()) out.add(a.getString(n))
        } catch (_: Exception) {}
        return out
    }

    fun putSet(k: String, v: Collection<String>) {
        val a = JSONArray()
        for (x in v) a.put(x)
        put(k, a.toString())
    }

    fun export(): String {
        val o = JSONObject()
        for ((k, v) in sp.all) {
            if (v is Boolean || v is Int || v is String) o.put(k, v)
        }
        return JSONObject().put("app", "mac-home").put("toleo", 1).put("data", o).toString(1)
    }

    /** Hurudisha nakala. Hutupa kosa kama faili si la Mac Home. */
    fun restore(text: String) {
        val root = JSONObject(text)
        require(root.optString("app") == "mac-home")
        val o = root.getJSONObject("data")
        val e = sp.edit().clear()
        for (k in o.keys()) {
            when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is String -> e.putString(k, v)
            }
        }
        e.commit()
        split()
        // Widget za Android haziwezi kuhamishwa na nakala: namba zake ni za simu hii tu.
        Layout.load()
        for (p in Layout.pages) p.removeAll { it.type == Item.WIDGET }
        Layout.save()
        version++
        iconVersion++
    }
}

class Item(
    var type: Int,
    var key: String = "",
    var title: String = "",
    var x: Int = 0,
    var y: Int = 0,
    var w: Int = 1,
    var h: Int = 1,
    var widgetId: Int = 0,
    val apps: MutableList<String> = ArrayList()
) {
    companion object {
        const val APP = 0
        const val FOLDER = 1
        const val WIDGET = 2
        const val CARD = 3

        fun from(o: JSONObject): Item {
            val it = Item(
                o.getInt("t"), o.optString("k"), o.optString("n"),
                o.optInt("x"), o.optInt("y"), o.optInt("w", 1), o.optInt("h", 1), o.optInt("id")
            )
            val a = o.optJSONArray("a")
            if (a != null) for (n in 0 until a.length()) it.apps.add(a.getString(n))
            return it
        }
    }

    val small get() = type == APP || type == FOLDER

    fun hits(ox: Int, oy: Int, ow: Int, oh: Int) = x < ox + ow && ox < x + w && y < oy + oh && oy < y + h

    fun json(): JSONObject {
        val o = JSONObject().put("t", type).put("k", key).put("n", title)
            .put("x", x).put("y", y).put("w", w).put("h", h).put("id", widgetId)
        if (type == FOLDER) {
            val a = JSONArray()
            for (s in apps) a.put(s)
            o.put("a", a)
        }
        return o
    }
}

/** Mpangilio wa kurasa za Home na dock. */
object Layout {
    val pages: MutableList<MutableList<Item>> = ArrayList()
    val dock: MutableList<Item> = ArrayList()
    val exists get() = Prefs.s("layout", "") != ""

    fun load() {
        pages.clear()
        dock.clear()
        try {
            val o = JSONObject(Prefs.s("layout", "{}"))
            val ps = o.optJSONArray("pages") ?: JSONArray()
            for (n in 0 until ps.length()) pages.add(list(ps.getJSONArray(n)))
            dock.addAll(list(o.optJSONArray("dock") ?: JSONArray()))
        } catch (_: Exception) {}
        if (pages.isEmpty()) pages.add(ArrayList())
    }

    private fun list(a: JSONArray): MutableList<Item> {
        val l = ArrayList<Item>()
        for (n in 0 until a.length()) l.add(Item.from(a.getJSONObject(n)))
        return l
    }

    private fun arr(l: List<Item>): JSONArray {
        val a = JSONArray()
        for (it in l) a.put(it.json())
        return a
    }

    fun save() {
        val ps = JSONArray()
        for (p in pages) ps.put(arr(p))
        val v = Prefs.version
        Prefs.put("layout", JSONObject().put("pages", ps).put("dock", arr(dock)).toString())
        Prefs.version = v // mpangilio haulazimishi kujichora upya
    }

    fun free(page: List<Item>, x: Int, y: Int, w: Int, h: Int, skip: Item?): Boolean {
        if (x < 0 || y < 0 || x + w > Prefs.cols || y + h > Prefs.rows) return false
        return page.none { it !== skip && it.hits(x, y, w, h) }
    }

    /** Nafasi tupu iliyo karibu zaidi na (nx, ny). */
    fun spot(page: List<Item>, w: Int, h: Int, skip: Item?, nx: Int = 0, ny: Int = 0): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bd = Int.MAX_VALUE
        for (y in 0..Prefs.rows - h) for (x in 0..Prefs.cols - w) {
            if (!free(page, x, y, w, h, skip)) continue
            val d = if (nx == 0 && ny == 0) y * 100 + x else (x - nx) * (x - nx) + (y - ny) * (y - ny)
            if (d < bd) { bd = d; best = Pair(x, y) }
        }
        return best
    }

    /** Huweka kitu kwenye ukurasa wa kwanza wenye nafasi, kuanzia `from`. Hurudisha namba ya ukurasa. */
    fun add(it: Item, from: Int = 0): Int {
        it.w = it.w.coerceIn(1, Prefs.cols)
        it.h = it.h.coerceIn(1, Prefs.rows)
        var n = from.coerceAtLeast(0)
        while (true) {
            if (n >= pages.size) pages.add(ArrayList())
            val p = pages[n]
            val s = spot(p, it.w, it.h, it)
            if (s != null) {
                it.x = s.first; it.y = s.second
                p.add(it)
                return n
            }
            n++
        }
    }

    fun has(key: String): Boolean =
        dock.any { it.key == key || key in it.apps } || pages.any { p -> p.any { it.key == key || key in it.apps } }

    fun ownerOf(it: Item): MutableList<Item>? = if (dock.any { d -> d === it }) dock else pages.firstOrNull { p -> p.any { d -> d === it } }

    fun remove(it: Item) {
        ownerOf(it)?.removeAll { d -> d === it }
        renumberDock()
    }

    fun renumberDock() { dock.forEachIndexed { n, d -> d.x = n; d.y = 0 } }

    /** Folda yenye app moja inageuka app; isiyo na kitu inaondolewa. */
    fun shrink(f: Item) {
        if (f.type != Item.FOLDER) return
        if (f.apps.size == 1) {
            f.type = Item.APP; f.key = f.apps[0]; f.title = ""; f.apps.clear()
        } else if (f.apps.isEmpty()) remove(f)
    }

    /** Ondoa app zilizofutwa au kufichwa, na rekebisha vitu visivyoenea gridi mpya. */
    fun clean(alive: Set<String>) {
        for (l in pages + listOf(dock)) {
            l.removeAll { it.type == Item.APP && it.key !in alive }
            for (f in l.filter { it.type == Item.FOLDER }) {
                f.apps.retainAll(alive)
                shrink(f)
            }
        }
        val homeless = ArrayList<Pair<Item, Int>>()
        pages.forEachIndexed { n, p ->
            val ok = ArrayList<Item>()
            for (it in p) {
                it.w = it.w.coerceIn(1, Prefs.cols)
                it.h = it.h.coerceIn(1, Prefs.rows)
                if (free(ok, it.x, it.y, it.w, it.h, it)) ok.add(it) else homeless.add(Pair(it, n))
            }
            p.clear()
            p.addAll(ok)
        }
        while (dock.size > Prefs.dockMax) homeless.add(Pair(dock.removeAt(dock.size - 1), 0))
        for ((it, n) in homeless) add(it, n)
        renumberDock()
    }

    fun prune(): Boolean {
        val before = pages.size
        pages.removeAll { it.isEmpty() }
        if (pages.isEmpty()) pages.add(ArrayList())
        return pages.size != before
    }
}
