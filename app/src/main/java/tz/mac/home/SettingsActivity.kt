package tz.mac.home

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.concurrent.Executors

/** Mipangilio kwa mtindo wa makundi yenye kona za mviringo. */
class SettingsActivity : Activity() {
    private lateinit var scroll: ScrollView
    private lateinit var col: LinearLayout
    private var page = "main"
    private var unlocked = false
    private var top = 0
    private var bottom = 0
    private val worker = Executors.newSingleThreadExecutor()

    private val dark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val bg get() = if (dark) 0xFF000000.toInt() else 0xFFF1F2F6.toInt()
    private val card get() = if (dark) 0xFF1B1C20.toInt() else Color.WHITE
    private val ink get() = if (dark) Color.WHITE else 0xFF16181D.toInt()
    private val dim get() = if (dark) 0xFF9A9FAA.toInt() else 0xFF6B707A.toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        page = b?.getString("page") ?: intent.getStringExtra("page") ?: "main"
        if (page == "hidden") page = "main"
        scroll = ScrollView(this)
        scroll.setBackgroundColor(bg)
        col = column(this)
        scroll.addView(col)
        setContentView(scroll)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or (if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        scroll.setOnApplyWindowInsetsListener { _, i ->
            @Suppress("DEPRECATION") val t = i.systemWindowInsetTop
            @Suppress("DEPRECATION") val bt = i.systemWindowInsetBottom
            top = t; bottom = bt
            col.setPadding(16.dp, top + 14.dp, 16.dp, bottom + 30.dp)
            i
        }
        if (Apps.loaded) draw() else Apps.load(this) { if (!isDestroyed) draw() }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("page", page) }

    override fun onResume() { super.onResume(); if (Apps.loaded) draw() }

    override fun onDestroy() { worker.shutdown(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (page != "main" && intent.getStringExtra("page") != page) go("main") else finish()
    }

    private fun go(p: String) { page = p; if (p != "hidden") unlocked = false; draw(); scroll.scrollTo(0, 0) }

    // ---------- vipande vya ukurasa ----------

    private var group: LinearLayout? = null

    private fun title(s: String) {
        if (page != "main") {
            val t = text(this, "‹ Rudi", 17f, if (dark) 0xFF8FB0F5.toInt() else 0xFF2A50A8.toInt())
            t.setPadding(0, 6.dp, 20.dp, 6.dp)
            @Suppress("DEPRECATION")
            t.setOnClickListener { onBackPressed() }
            col.addView(t, lp(WRAP, WRAP))
        }
        col.addView(text(this, s, 32f, ink, true), lp(MATCH, WRAP, t = 6.dp, b = 6.dp))
    }

    private fun section(s: String, note: String? = null) {
        if (s != "") col.addView(text(this, s, 14f, dim, true), lp(MATCH, WRAP, l = 14.dp, t = 20.dp, b = 7.dp))
        val g = column(this)
        g.background = rounded(card, 20f)
        g.clipToOutline = true
        col.addView(g, lp(MATCH, WRAP, t = if (s == "") 14.dp else 0))
        if (note != null) col.addView(text(this, note, 13f, dim), lp(MATCH, WRAP, l = 14.dp, t = 7.dp, r = 14.dp))
        group = g
    }

    private fun line(name: String, sub: String?, right: View?, click: (() -> Unit)?): LinearLayout {
        val g = group!!
        if (g.childCount > 0) { val d = View(this); d.setBackgroundColor(if (dark) 0x22FFFFFF else 0x16000000); g.addView(d, lp(MATCH, 1, l = 16.dp)) }
        val r = row(this)
        r.minimumHeight = 54.dp
        r.setPadding(16.dp, 9.dp, 14.dp, 9.dp)
        val c = column(this)
        c.addView(text(this, name, 16.5f, ink))
        if (sub != null) c.addView(text(this, sub, 13f, dim), lp(MATCH, WRAP, t = 1.dp))
        r.addView(c, lp(0, WRAP, 1f))
        if (right != null) r.addView(right, lp(WRAP, WRAP, l = 10.dp))
        if (click != null) {
            val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            r.background = a.getDrawable(0)
            a.recycle()
            r.setOnClickListener { click() }
        }
        g.addView(r, lp(MATCH, WRAP))
        return r
    }

    private fun toggle(name: String, key: String, def: Boolean, sub: String? = null, icons: Boolean = false, before: ((Boolean) -> Boolean)? = null) {
        val s = Switch(this)
        s.isChecked = Prefs.b(key, def)
        s.isClickable = false
        s.isFocusable = false
        line(name, sub, s) {
            val v = !s.isChecked
            if (before == null || before(v)) {
                s.isChecked = v
                Prefs.put(key, v)
                if (icons) Prefs.iconVersion++
            }
        }
    }

    private fun choice(name: String, key: String, def: Int, names: List<String>, values: List<Int> = names.indices.toList(), icons: Boolean = false) {
        val at = values.indexOf(Prefs.i(key, def)).coerceAtLeast(0)
        line(name, null, text(this, names[at] + "  ›", 15f, dim)) {
            AlertDialog.Builder(this).setTitle(name).setSingleChoiceItems(names.toTypedArray(), at) { d, n ->
                Prefs.put(key, values[n])
                if (icons) Prefs.iconVersion++
                d.dismiss()
                draw()
            }.setNegativeButton("Ghairi", null).show()
        }
    }

    private fun nav(name: String, sub: String?, f: () -> Unit) = line(name, sub, text(this, "›", 20f, dim), f)

    // ---------- kurasa ----------

    private fun draw() {
        col.removeAllViews()
        when (page) {
            "themes" -> themes()
            "hidden" -> hidden()
            else -> main()
        }
    }

    private fun nums(r: IntRange) = r.toList()

    private fun main() {
        title("Mac Home")
        if (!isDefaultHome(this)) {
            section("")
            nav("Fanya Mac Home iwe skrini kuu", "Bado simu inatumia launcher nyingine") { askDefault(this) }
        }
        section("Mwonekano")
        nav("Mandhari", "Picha ya nyuma, rangi na ikoni kwa mguso mmoja") { go("themes") }
        choice("Umbo la ikoni", "shape", 0, listOf("Squircle", "Duara", "Mraba wenye kona", "Asili ya app"), icons = true)
        choice("Rangi ya ikoni", "iconStyle", 0, listOf("Kawaida", "Rangi ya mandhari", "Nyeusi na nyeupe"), icons = true)
        val packs = IconPack.list(this)
        val now = packs.firstOrNull { it.first == Prefs.pack }?.second ?: "Hakuna"
        line("Icon pack", if (packs.isEmpty()) "Hakuna iliyowekwa kwenye simu. Zile za Nova hufanya kazi hapa." else null, text(this, "$now  ›", 15f, dim)) {
            val names = listOf("Hakuna") + packs.map { it.second }
            AlertDialog.Builder(this).setTitle("Icon pack").setItems(names.toTypedArray()) { _, n ->
                Prefs.put("pack", if (n == 0) "" else packs[n - 1].first)
                Prefs.iconVersion++
                draw()
            }.show()
        }
        choice("Ukubwa wa ikoni", "iconPct", 100, listOf("Ndogo", "Kawaida", "Kubwa", "Kubwa zaidi"), listOf(86, 100, 112, 125))
        toggle("Maandishi meusi", "darkText", false, "Kwa picha ya nyuma yenye mwanga")
        toggle("Ukungu wa kioo", "blur", true, "Android 12 au zaidi")

        section("Skrini ya Home")
        choice("Safu za kulala", "cols", 4, nums(3..6).map { "$it" }, nums(3..6))
        choice("Safu za kusimama", "rows", 6, nums(4..8).map { "$it" }, nums(4..8))
        toggle("Majina ya app", "labels", true)
        choice("Mwondoko wa kurasa", "effect", 0, listOf("Kawaida", "Mchemraba", "Kufifia", "Kupungua", "Kina"))
        toggle("Picha ya nyuma isogee na kurasa", "parallax", true)
        toggle("Ukurasa wa Leo", "today", true, "Kushoto kabisa: saa, vidhibiti, kumbukumbu")
        toggle("Maktaba ya App", "library", true, "Kulia kabisa: app kwa makundi")
        toggle("Weka app mpya Home", "autoAdd", true)
        toggle("Funga mpangilio", "locked", false, "Ikoni hazitahamishika")

        section("Dock")
        choice("Idadi ya app", "dockMax", 4, nums(3..6).map { "$it" }, nums(3..6))
        toggle("Kioo cha nyuma", "dockGlass", true)

        section("Orodha ya app zote")
        choice("Safu", "drawerCols", 4, nums(3..6).map { "$it" }, nums(3..6))
        toggle("Majina ya app", "drawerLabels", true)

        val acts = listOf("Hakuna", "App zote", "Tafuta", "Arifa", "Funga skrini", "Mipangilio", "Ukurasa wa Leo")
        section("Ishara")
        choice("Telezesha juu", "gUp", 1, acts)
        choice("Telezesha chini", "gDown", 2, acts)
        choice("Gusa mara mbili", "gDouble", 4, acts)
        line("Ruhusa ya kufunga skrini", if (LockService.on) "Imewashwa" else "Washa \"Mac Home: funga skrini\" kwenye Accessibility", null) {
            Apps.open(this, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        section("Namba za arifa", "Mac Home huhesabu arifa tu. Haihifadhi wala kutuma ujumbe wako popote.")
        choice("Aina", "badges", 1, listOf("Zima", "Namba", "Kidoti"))
        val allowed = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "")
            .contains(ComponentName(this, BadgeService::class.java).flattenToString())
        line("Ruhusa ya arifa", if (allowed) "Imewashwa" else "Gusa kuwasha, vinginevyo namba hazitaonekana", null) {
            Apps.open(this, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        section("Tafuta")
        toggle("Tafuta watu kwenye contacts", "contacts", false, "Kugusa jina hufungua app ya simu") { on ->
            if (on && checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS), 5)
                false
            } else true
        }

        section("Faragha")
        nav("Programu zilizofichwa", "${Prefs.set("hidden").size} zimefichwa. Hufunguliwa kwa alama ya kidole au PIN ya simu") { unlock() }

        section("Hifadhi nakala", "Widget za Android hazihami na nakala. Utaziongeza upya kwenye simu nyingine.")
        nav("Hifadhi mipangilio", "Mpangilio wa ikoni, folda na mipangilio yote") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "Mac-Home-nakala.json"), SAVE)
        }
        nav("Rudisha mipangilio", null) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LOAD)
        }
        nav("Panga Home upya", "Hurudisha mpangilio wa mwanzo") {
            AlertDialog.Builder(this).setTitle("Panga upya?")
                .setMessage("Folda, kurasa na widget ulizopanga zitaondolewa. App zenyewe hazitafutwa.")
                .setPositiveButton("Panga upya") { _, _ -> Prefs.put("layout", ""); toast("Rudi Home kuona mpangilio mpya") }
                .setNegativeButton("Ghairi", null).show()
        }

        section("Kuhusu")
        nav("Badili launcher", null) { Apps.open(this, Intent(Settings.ACTION_HOME_SETTINGS)) }
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }
        line("Toleo", null, text(this, v ?: "", 15f, dim), null)
    }

    private fun themes() {
        title("Mandhari")
        col.addView(text(this, "Kugusa mandhari kutabadili picha ya nyuma ya simu yako.", 14f, dim))
        val w = resources.displayMetrics.widthPixels
        val tw = (w - 32.dp - 2 * 12.dp) / 3
        val th = tw * 2
        for (r in Looks.all.chunked(3)) {
            val l = row(this)
            for (k in 0..2) {
                val t = r.getOrNull(k)
                val left = if (k > 0) 12.dp else 0
                if (t == null) { l.addView(View(this), lp(tw, 1, l = left)); continue }
                val c = column(this)
                val f = FrameLayout(this)
                val i = ImageView(this)
                i.setImageBitmap(Looks.paint(t, tw / 2, th / 2))
                i.scaleType = ImageView.ScaleType.FIT_XY
                f.addView(i, fp(MATCH, MATCH))
                val dock = View(this)
                dock.background = glass(12f, 0x55)
                f.addView(dock, fp(MATCH, 26.dp, Gravity.BOTTOM, 7.dp, 0, 7.dp, 8.dp))
                f.background = rounded(card, 20f)
                f.clipToOutline = true
                f.contentDescription = "Mandhari ${t.name}"
                f.setOnClickListener { apply(t) }
                c.addView(f, lp(tw, th))
                val n = text(this, t.name, 14f, ink, Prefs.s("look", "") == t.name)
                n.gravity = Gravity.CENTER
                c.addView(n, lp(MATCH, WRAP, t = 6.dp))
                l.addView(c, lp(tw, WRAP, l = left))
            }
            col.addView(l, lp(MATCH, WRAP, t = 16.dp))
        }
        section("")
        nav("Tumia picha yangu", "Fungua kichagua picha cha simu") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Chagua picha ya nyuma"))
        }
    }

    private fun apply(t: Look) {
        toast("Inaweka mandhari ya ${t.name}...")
        val m = resources.displayMetrics
        val w = m.widthPixels
        val h = maxOf(m.heightPixels, w * 2)
        worker.execute {
            val ok = try {
                WallpaperManager.getInstance(this).setBitmap(Looks.paint(t, w * 5 / 4, h), null, true, WallpaperManager.FLAG_SYSTEM)
                true
            } catch (_: Exception) { false }
            runOnUiThread {
                if (ok) {
                    Prefs.put("look", t.name)
                    Prefs.put("accent", t.accent)
                    Prefs.put("iconStyle", t.style)
                    Prefs.put("darkText", t.name == "Mawingu")
                    Prefs.iconVersion++
                    if (!isDestroyed) draw()
                    toast("Tayari. Rudi Home uone.")
                } else toast("Simu imekataa kubadili picha ya nyuma")
            }
        }
    }

    // ---------- app zilizofichwa ----------

    @Suppress("DEPRECATION")
    private fun unlock() {
        val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Programu zilizofichwa", "Thibitisha ni wewe")
        if (i == null) {
            toast("Simu haina PIN, kwa hiyo sehemu hii haijafungwa")
            go("hidden")
        } else startActivityForResult(i, UNLOCK)
    }

    private fun hidden() {
        title("Zilizofichwa")
        val h = Prefs.set("hidden")
        val l = Apps.all.filter { it.key in h }
        section("", if (l.isEmpty()) null else "Gusa app kuifungua. Gusa \"Onyesha\" kuirudisha.")
        if (l.isEmpty()) line("Hakuna app iliyofichwa", "Kuficha: bonyeza ikoni kwa muda, kisha \"Ficha app\"", null, null)
        for (a in l) {
            val b = text(this, "Onyesha", 15f, if (dark) 0xFF8FB0F5.toInt() else 0xFF2A50A8.toInt(), true)
            b.setPadding(10.dp, 10.dp, 4.dp, 10.dp)
            b.setOnClickListener {
                h.remove(a.key)
                Prefs.putSet("hidden", h)
                Apps.hidden = h
                draw()
            }
            val r = line(a.label, null, b) { Apps.launch(this, a, null) }
            val i = ImageView(this)
            i.setImageBitmap(a.icon)
            r.addView(i, 0, lp(38.dp, 38.dp, r = 14.dp))
        }
    }

    override fun onStop() {
        super.onStop()
        // ukitoka kwenye ukurasa huu, PIN itahitajika tena
        if (page == "hidden") page = "main"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        if (rs != RESULT_OK) return
        if (rq == UNLOCK) { go("hidden"); return }
        val u = d?.data ?: return
        try {
            if (rq == SAVE) {
                contentResolver.openOutputStream(u, "wt")!!.use { it.write(Prefs.export().toByteArray()) }
                toast("Nakala imehifadhiwa")
            } else if (rq == LOAD) {
                val s = contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                Prefs.restore(s)
                toast("Mipangilio imerudishwa")
                draw()
            }
        } catch (_: Exception) {
            toast(if (rq == LOAD) "Faili hili si nakala ya Mac Home" else "Imeshindikana kuhifadhi")
        }
    }

    override fun onRequestPermissionsResult(rq: Int, p: Array<out String>, g: IntArray) {
        if (rq == 5 && g.firstOrNull() == PackageManager.PERMISSION_GRANTED) { Prefs.put("contacts", true); draw() }
        else if (rq == 5) toast("Ruhusa ya contacts haijatolewa")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    companion object { const val SAVE = 1; const val LOAD = 2; const val UNLOCK = 3 }
}
