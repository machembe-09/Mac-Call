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
    /** Kichwa na mfano: hubaki juu wakati mipangilio inateleza. */
    private lateinit var head: LinearLayout
    private val trail = ArrayList<String>()
    private var page = "main"
    private var unlocked = false
    private var top = 0
    private var bottom = 0
    private val worker = Executors.newSingleThreadExecutor()

    private val dark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val bg get() = if (dark) 0xFF000B26.toInt() else 0xFFEEF3FC.toInt()
    private val card get() = if (dark) 0xFF0A1D4A.toInt() else Color.WHITE
    private val ink get() = if (dark) Color.WHITE else 0xFF001B57.toInt()
    private val dim get() = if (dark) 0xFFA5B3D3.toInt() else 0xFF5B6785.toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        page = b?.getString("page") ?: intent.getStringExtra("page") ?: "main"
        if (page == "hidden") page = "main"
        scroll = ScrollView(this)
        scroll.setBackgroundColor(bg)
        col = column(this)
        scroll.addView(col)
        val outer = column(this)
        outer.setBackgroundColor(bg)
        head = column(this)
        outer.addView(head, lp(MATCH, WRAP))
        outer.addView(scroll, lp(MATCH, 0, 1f))
        setContentView(outer)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or (if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        outer.setOnApplyWindowInsetsListener { _, i ->
            @Suppress("DEPRECATION") val t = i.systemWindowInsetTop
            @Suppress("DEPRECATION") val bt = i.systemWindowInsetBottom
            top = t; bottom = bt
            outer.setPadding(0, top, 0, 0)
            col.setPadding(16.dp, 6.dp, 16.dp, bottom + 30.dp)
            i
        }
        if (Apps.loaded) draw() else Apps.load(this) { if (!isDestroyed) draw() }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("page", page) }

    override fun onResume() { super.onResume(); if (Apps.loaded) draw() }

    override fun onDestroy() { worker.shutdown(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (trail.isEmpty()) finish() else { val p = trail.removeAt(trail.size - 1); show(p) }
    }

    private var mainScroll = 0

    private fun go(p: String) { trail.add(page); show(p) }

    private fun show(p: String) {
        if (page == "main") mainScroll = scroll.scrollY
        page = p
        if (p != "hidden") unlocked = false
        draw()
        if (p == "main") scroll.post { scroll.scrollTo(0, mainScroll) } else scroll.scrollTo(0, 0)
    }

    // ---------- vipande vya ukurasa ----------

    private var group: LinearLayout? = null

    private fun title(s: String) {
        if (page == "main") { col.addView(text(this, s, 32f, ink, true), lp(MATCH, WRAP, t = 8.dp, b = 6.dp)); return }
        val r = row(this)
        val t = text(this, "‹", 34f, if (dark) 0xFF8FB0FF.toInt() else 0xFF002F94.toInt())
        t.gravity = Gravity.CENTER
        t.contentDescription = L("‹ Rudi")
        @Suppress("DEPRECATION")
        t.setOnClickListener { onBackPressed() }
        r.addView(t, lp(48.dp, 52.dp))
        r.addView(text(this, s, 23f, ink, true), lp(0, WRAP, 1f))
        head.addView(r, lp(MATCH, WRAP))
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

    private fun toggle(name: String, key: String, def: Boolean, sub: String? = null, icons: Boolean = false, after: () -> Unit = {}, before: ((Boolean) -> Boolean)? = null) {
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
                after()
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
            }.setNegativeButton(L("Ghairi"), null).show()
        }
    }

    /** Mstari wa kuteleza wenye thamani yake kulia. */
    private fun slider(name: String, key: String, now: Int, low: Int, high: Int, unit: String, moved: () -> Unit = {}) {
        val g = group!!
        if (g.childCount > 0) { val d = View(this); d.setBackgroundColor(if (dark) 0x22FFFFFF else 0x16000000); g.addView(d, lp(MATCH, 1, l = 16.dp)) }
        val box = column(this)
        box.setPadding(16.dp, 11.dp, 16.dp, 3.dp)
        val head = row(this)
        val num = text(this, "$now$unit", 16f, ink, true)
        head.addView(text(this, name, 16.5f, ink), lp(0, WRAP, 1f))
        head.addView(num, lp(WRAP, WRAP))
        box.addView(head, lp(MATCH, WRAP))
        val bar = SeekBar(this)
        bar.max = high - low
        bar.progress = now - low
        bar.contentDescription = name
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                num.text = "${p + low}$unit"
                if (user) { Prefs.put(key, p + low); moved() }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val r = row(this)
        fun step(s: String, d: Int) {
            val t = text(this, s, 20f, Color.WHITE, true)
            t.gravity = Gravity.CENTER
            t.background = rounded(0xFF002F94.toInt(), 14f)
            t.contentDescription = "$name $s"
            t.setOnClickListener {
                val v = (bar.progress + d).coerceIn(0, bar.max)
                bar.progress = v
                Prefs.put(key, v + low)
                moved()
            }
            r.addView(t, lp(28.dp, 28.dp))
        }
        step("−", -1)
        r.addView(bar, lp(0, 44.dp, 1f))
        step("+", 1)
        box.addView(r, lp(MATCH, WRAP))
        g.addView(box, lp(MATCH, WRAP))
    }

    /** Eneo la mfano juu ya ukurasa. Hurudisha kitendo cha kuuchora upya. */
    private fun preview(height: Int, fill: (FrameLayout) -> Unit): () -> Unit {
        val f = FrameLayout(this)
        f.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(lighten(Prefs.accent), Prefs.accent)).also { it.cornerRadius = 20f.dp }
        f.clipToOutline = true
        head.addView(f, lp(MATCH, height, l = 16.dp, t = 2.dp, r = 16.dp, b = 6.dp))
        val go = { f.removeAllViews(); fill(f) }
        go()
        return go
    }

    private fun sample(apps: List<AppInfo>, px: Int, label: Boolean, into: LinearLayout, h: Int, sp: Int, black: Boolean = false) {
        for (a in apps) into.addView(CellView(this, a.icon, a.label, label, px, black, sp), lp(0, h, 1f))
    }

    private fun nav(name: String, sub: String?, f: () -> Unit) = line(name, sub, text(this, "›", 20f, dim), f)

    // ---------- kurasa ----------

    private fun draw() {
        col.removeAllViews()
        head.removeAllViews()
        when (page) {
            "themes" -> themes()
            "home" -> homePage()
            "dock" -> dockPage()
            "list" -> listPage()
            "folders" -> folderPage()
            "look" -> lookPage()
            "gestures" -> gesturePage()
            "leo" -> leoPage()
            "search" -> searchPage()
            "badges" -> badgePage()
            "backup" -> backupPage()
            "hidden" -> hidden()
            else -> main()
        }
    }

    private fun nums(r: IntRange) = r.toList()
    private fun num(name: String, key: String, def: Int, r: IntRange) = choice(name, key, def, nums(r).map { "$it" }, nums(r))

    private fun main() {
        title("Mac Home")
        if (!isDefaultHome(this)) {
            section("")
            nav(L("Fanya Mac Home iwe skrini kuu"), L("Bado simu inatumia launcher nyingine")) { askDefault(this) }
        }
        section("Lugha / Language")
        choice("Lugha / Language", "lang", 0, listOf("Kiswahili", "English"))

        section(L("Panga kila sehemu"))
        nav(L("Skrini ya Home"), L("Ikoni, gridi, kisanduku cha kutafuta, kurasa")) { go("home") }
        nav(L("Dock"), L("Ukubwa wa ikoni, idadi, nyuma, urefu, kona")) { go("dock") }
        nav(L("Orodha ya app zote"), L("Ikoni, mtindo, rangi, vichupo, mpangilio")) { go("list") }
        nav(L("Folda"), L("Ikoni, dirisha, kona, mwonekano wa folda")) { go("folders") }
        nav(L("Ukurasa wa Leo"), L("Chagua kadi za ukurasa wa kushoto")) { go("leo") }
        nav(L("Tafuta"), L("Watu, mtandao, Play Store, YouTube")) { go("search") }

        section(L("Mwonekano na matumizi"))
        nav(L("Mandhari"), L("Picha ya nyuma, rangi na ikoni kwa mguso mmoja")) { go("themes") }
        nav(L("Mwonekano"), L("Umbo la ikoni, miondoko, bar ya juu")) { go("look") }
        nav(L("Ishara"), L("Kutelezesha, kugusa, vidole viwili, kitufe cha Home")) { go("gestures") }
        nav(L("Namba za arifa"), L("Namba au kidoti kwenye ikoni")) { go("badges") }

        section(L("Faragha na usalama"))
        nav(L("Programu zilizofichwa"), Prefs.set("hidden").size.let { n ->
            if (Prefs.lang == 1) "$n hidden. Opens with your fingerprint or phone PIN" else "$n zimefichwa. Hufunguliwa kwa alama ya kidole au PIN ya simu" }) { unlock() }

        nav(L("Hifadhi nakala"), L("Hifadhi, rudisha au panga upya")) { go("backup") }

        section(L("Kuhusu"))
        nav(L("Badili launcher"), null) { Apps.open(this, Intent(Settings.ACTION_HOME_SETTINGS)) }
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }
        line(L("Toleo"), null, text(this, v ?: "", 15f, dim), null)
    }

    private fun homePage() {
        title(L("Skrini ya Home"))
        val again = preview(120.dp) { f ->
            val r = row(this)
            sample(Apps.visible.take(Prefs.cols), iconPx, Prefs.labels, r, 110.dp, Prefs.homeText)
            val side = Prefs.homePadX.dp
            f.addView(r, fp(MATCH, WRAP, Gravity.CENTER, side, 0, side, 0))
        }
        section(L("Ikoni"))
        slider(L("Ukubwa wa ikoni"), "iconPct", Prefs.iconPct, 40, 130, "%", again)
        toggle(L("Majina ya app"), "labels", true, after = again)
        slider(L("Ukubwa wa maandishi"), "homeText", Prefs.homeText, 8, 18, "", again)
        choice(L("Majina yanayoteleza"), "homeSlide", 0, listOf(L("Zima"), L("Marefu tu"), L("Yote")))
        toggle(L("Maandishi meusi"), "darkText", false, L("Kwa picha ya nyuma yenye mwanga"))
        section(L("Gridi"))
        num(L("Ikoni kwa upana"), "cols", 4, 3..7)
        num(L("Ikoni kwa urefu"), "rows", 6, 4..9)
        slider(L("Nafasi ya pembeni"), "homePadX", Prefs.homePadX, 0, 40, "", again)
        slider(L("Nafasi ya juu"), "homePadY", Prefs.homePadY, 0, 60, "")
        nav(L("Dock"), L("Ukubwa wa ikoni, idadi, nyuma, urefu, kona")) { go("dock") }
        section(L("Tafuta"))
        choice(L("Kisanduku cha kutafuta"), "homeSearch", 0, listOf(L("Hakuna"), L("Juu"), L("Chini, juu ya dock")))
        section(L("Kurasa"))
        choice(L("Mwondoko wa kurasa"), "effect", 0, listOf(L("Kawaida"), L("Mchemraba"), L("Kufifia"), L("Kupungua"), L("Kina")))
        choice(L("Alama ya ukurasa"), "dots", 0, listOf(L("Vidoti"), L("Mstari"), L("Hakuna")))
        toggle(L("Zungusha kurasa"), "loop", false, L("Baada ya ukurasa wa mwisho, rudi wa kwanza"))
        toggle(L("Picha ya nyuma isogee na kurasa"), "parallax", true)
        section(L("Widget na vingine"))
        slider(L("Mviringo wa kona za widget"), "widgetRadius", Prefs.widgetRadius, 0, 40, "")
        toggle(L("Weka app mpya Home"), "autoAdd", true)
        toggle(L("Funga mpangilio"), "locked", false, L("Ikoni hazitahamishika"))
        toggle(L("Kivuli juu na chini"), "homeShadow", false, L("Husaidia saa na betri kuonekana kwenye picha yenye mwanga"))
        reset("iconPct", "homeSlide", "labels", "homeText", "darkText", "cols", "rows", "homePadX", "homePadY", "homeSearch", "effect", "dots", "loop", "parallax", "widgetRadius", "autoAdd", "locked", "homeShadow")
    }

    private fun dockPage() {
        title(L("Dock"))
        if (!Layout.exists || Layout.dock.isEmpty()) Layout.load()
        val again = preview(150.dp) { f ->
            val r = row(this)
            val apps = Layout.dock.mapNotNull { Apps[it.key] }.ifEmpty { Apps.visible }.take(Prefs.dockMax)
            if (Prefs.dockGlass) r.background = dockBack()
            sample(apps, dockPx, Prefs.dockLabels, r, dockHeight, Prefs.dockText)
            if (Prefs.dockOn) f.addView(r, fp(MATCH, dockHeight, Gravity.CENTER, Prefs.dockSide.dp, 0, Prefs.dockSide.dp, 0))
        }
        section("", L("Ukizima, app za dock bado zipo kwenye orodha ya app zote."))
        toggle(L("Onyesha dock"), "dockOn", true, after = again)
        section(L("Ikoni"))
        toggle(L("Fuata ukubwa wa Home"), "dockMatch", false, after = { draw() })
        if (!Prefs.dockMatch) slider(L("Ukubwa wa ikoni"), "dockPct", Prefs.dockPct, 40, 130, "%", again)
        num(L("Idadi ya app"), "dockMax", 4, 3..7)
        toggle(L("Majina ya app"), "dockLabels", false, after = again)
        slider(L("Ukubwa wa maandishi"), "dockText", Prefs.dockText, 8, 18, "", again)
        section(L("Umbo na nyuma"))
        toggle(L("Kioo cha nyuma"), "dockGlass", true, after = again)
        dockColors()
        slider(L("Uzito wa rangi"), "dockAlpha", Prefs.dockAlpha, 0, 100, "%", again)
        slider(L("Nafasi ya juu na chini"), "dockPad", Prefs.dockPad, 2, 30, "", again)
        slider(L("Nafasi ya pembeni"), "dockSide", Prefs.dockSide, 0, 48, "", again)
        slider(L("Mviringo wa kona"), "dockRadius", Prefs.dockRadius, 0, 50, "", again)
        reset("dockOn", "dockMatch", "dockPct", "dockMax", "dockLabels", "dockText", "dockGlass", "dockColor", "dockAlpha", "dockPad", "dockSide", "dockRadius")
    }

    private fun setDockColor(c: Int) {
        Prefs.put("dockColor", c)
        Prefs.put("dockGlass", true)
        // rangi haionekani vizuri ikiwa nyepesi sana, kwa hiyo iongezewe uzito mara ya kwanza
        if (c != Color.WHITE && Prefs.dockAlpha < 50) Prefs.put("dockAlpha", 85)
        draw()
    }

    /** Vibonye vya rangi za nyuma ya dock, na cha mwisho kwa rangi yoyote. */
    private fun dockColors() {
        val g = group!!
        val d = View(this)
        d.setBackgroundColor(if (dark) 0x22FFFFFF else 0x16000000)
        g.addView(d, lp(MATCH, 1, l = 16.dp))
        val box = column(this)
        box.setPadding(12.dp, 11.dp, 12.dp, 9.dp)
        box.addView(text(this, L("Rangi ya nyuma"), 16.5f, ink), lp(MATCH, WRAP, l = 4.dp, b = 6.dp))
        val list = listOf("#FFFFFF", "#000000", "#002F94", "#16C955", "#0B7E99", "#0B7A35", "#0E3B1E",
            "#C08A2A", "#E8703A", "#C2306B", "#6A3FB5", "#5B6B7F", "#3A2A20").map { Color.parseColor(it) }
        val names = listOf("Nyeupe", "Nyeusi", "Bluu", "Nyekundu", "Bahari", "Kijani", "Kijani kizito", "Dhahabu", "Chungwa", "Waridi", "Zambarau", "Kijivu", "Kahawia")
        val now = Prefs.dockColor
        for (part in (0..13).chunked(7)) {
            val r = row(this)
            for (n in part) {
                val custom = n == 13
                val c = if (custom) now else list[n]
                val on = if (custom) now !in list else now == c
                val t = text(this, if (on) "✓" else if (custom) "+" else "", 18f, if (Color.red(c) + Color.green(c) + Color.blue(c) > 520) 0xFF001B57.toInt() else Color.WHITE, true)
                t.gravity = Gravity.CENTER
                t.background = rounded(c, 19f, if (on) 0xFF16C955.toInt() else 0x66888888)
                t.contentDescription = L(if (custom) "Rangi nyingine" else names[n])
                t.setOnClickListener { if (custom) pickColor(now) else setDockColor(c) }
                val f = FrameLayout(this)
                f.addView(t, fp(38.dp, 38.dp, Gravity.CENTER))
                r.addView(f, lp(0, 46.dp, 1f))
            }
            box.addView(r, lp(MATCH, WRAP))
        }
        g.addView(box, lp(MATCH, WRAP))
    }

    private fun pickColor(start: Int) {
        val hsv = FloatArray(3)
        Color.colorToHSV(start, hsv)
        val box = column(this)
        box.setPadding(22.dp, 12.dp, 22.dp, 0)
        val show = View(this)
        show.background = rounded(start, 16f, 0x66888888)
        box.addView(show, lp(MATCH, 56.dp, b = 10.dp))
        for ((n, name) in listOf(L("Rangi"), L("Ukolezi"), L("Mwangaza")).withIndex()) {
            box.addView(text(this, name, 14f, dim), lp(MATCH, WRAP, t = 6.dp))
            val b = SeekBar(this)
            b.max = if (n == 0) 360 else 100
            b.progress = (hsv[n] * (if (n == 0) 1 else 100)).toInt()
            b.contentDescription = name
            b.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                    hsv[n] = if (n == 0) p.toFloat() else p / 100f
                    show.background = rounded(Color.HSVToColor(hsv), 16f, 0x66888888)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            box.addView(b, lp(MATCH, 40.dp))
        }
        AlertDialog.Builder(this).setTitle(L("Rangi nyingine")).setView(box)
            .setPositiveButton(L("Hifadhi")) { _, _ -> setDockColor(Color.HSVToColor(hsv)) }
            .setNegativeButton(L("Ghairi"), null).show()
    }

    private fun listPage() {
        title(L("Orodha ya app zote"))
        val again = preview(200.dp) { f ->
            val c = column(this)
            c.setBackgroundColor(drawerBack)
            c.setPadding(8.dp, 8.dp, 8.dp, 0)
            val black = Prefs.drawerColor == 2 && Prefs.drawerDark > 45
            for (l in Apps.sorted().take(Prefs.drawerCols * 3).chunked(Prefs.drawerCols)) {
                val r = row(this)
                sample(l, drawerPx, Prefs.drawerLabels, r, drawerCell, Prefs.drawerText, black)
                for (n in l.size until Prefs.drawerCols) r.addView(View(this), lp(0, 1, 1f))
                c.addView(r, lp(MATCH, drawerCell))
            }
            f.addView(c, fp(MATCH, MATCH))
        }
        section(L("Ikoni"))
        toggle(L("Fuata ukubwa wa Home"), "drawerMatch", false, after = { draw() })
        if (!Prefs.drawerMatch) slider(L("Ukubwa wa ikoni"), "drawerPct", Prefs.drawerPct, 40, 130, "%", again)
        toggle(L("Majina ya app"), "drawerLabels", true, after = again)
        slider(L("Ukubwa wa maandishi"), "drawerText", Prefs.drawerText, 8, 18, "", again)
        choice(L("Majina yanayoteleza"), "drawerSlide", 0, listOf(L("Zima"), L("Marefu tu"), L("Yote")))
        section(L("Mtindo"))
        choice(L("Mtindo wa orodha"), "drawerStyle", 0, listOf(L("Wima (vertical)"), L("Orodha yenye majina"), L("Pembeni (horizontal)"), L("Kurasa za pembeni")))
        if (Prefs.drawerStyle == 2) {
            toggle(L("App ziteleze zenyewe"), "appSlide", true, L("Kuelekea kushoto. Unaweza pia kuzivuta kwa kidole"))
            choice(L("Aina ya kuteleza"), "appEnd", 0, listOf(L("Bila mwisho"), L("Yenye mwisho")))
            slider(L("Kasi ya app"), "appSpeed", Prefs.appSpeed, 8, 120, "")
        }
        num(L("Ikoni kwa upana"), "drawerCols", 4, 3..7)
        if (Prefs.drawerStyle >= 2) num(L("Ikoni kwa urefu"), "drawerRows", 5, 3..8)
        else slider(L("Nafasi kati ya mistari"), "drawerGap", Prefs.drawerGap, 4, 48, "", again)
        choice(L("Mwondoko wa kufungua"), "drawerAnim", 0, listOf(L("Panda juu"), L("Kukua"), L("Kufifia")))
        section(L("Rangi"))
        choice(L("Rangi ya nyuma"), "drawerColor", 0, listOf(L("Nyeusi"), L("Rangi ya mandhari"), L("Nyeupe")))
        slider(L("Uzito wa rangi"), "drawerDark", Prefs.drawerDark, 0, 100, "%", again)
        section(L("Mpangilio"))
        choice(L("Panga app kwa"), "drawerSort", 0, listOf("A - Z", L("Zinazotumika zaidi"), L("Mpya kwanza")))
        toggle(L("App unazotumia zaidi juu"), "drawerTop", false, L("Mstari mmoja wa haraka juu ya orodha"))
        toggle(L("Folda za makundi"), "drawerFolders", false, L("Hupanga app zako kwenye folda, folda zikiwa kwanza"))
        toggle(L("Vichupo vya makundi"), "drawerTabs", false, L("Mawasiliano, Fedha, Kazi na mengine"), after = { draw() })
        if (Prefs.drawerTabs) toggle(L("Vichupo viteleze vyenyewe"), "tabSlide", true, L("Kwenda kushoto bila kuisha"))
        if (Prefs.drawerTabs || Prefs.drawerSlide > 0) slider(L("Kasi ya vichupo"), "slideSpeed", Prefs.slideSpeed, 8, 120, "")
        toggle(L("Herufi za pembeni"), "drawerLetters", false, L("Huonekana ukipanga kwa A - Z"))
        nav(L("Programu zilizofichwa"), null) { unlock() }
        section(L("Tafuta"))
        val old = if (Prefs.drawerBar in 0..2) Prefs.drawerBar else 1
        choice(L("Kisanduku cha kutafuta"), "drawerBar", old, listOf(L("Hakuna"), L("Juu"), L("Chini")))
        toggle(L("Fungua kibodi moja kwa moja"), "drawerKeyboard", false, L("Kwa kisanduku cha juu"))
        toggle(L("Vuta chini kutafuta"), "drawerPull", false, L("Ukizima, kuvuta chini hufunga orodha"))
        section(L("Zaidi"))
        toggle(L("Jifunge app ikifunguliwa"), "drawerClose", true)
        toggle(L("Kumbuka nilipoishia"), "drawerKeep", false, L("Isirudi mwanzo kila ikifunguliwa"))
        nav(L("Namna ya kufungua orodha"), L("Chagua ishara")) { go("gestures") }
        reset("appEnd", "appSlide", "appSpeed", "drawerSlide", "slideSpeed", "tabSlide", "drawerMatch", "drawerPct", "drawerLabels", "drawerText", "drawerStyle", "drawerCols", "drawerRows", "drawerGap", "drawerAnim", "drawerColor", "drawerDark", "drawerSort",
            "drawerTop", "drawerFolders", "drawerTabs", "drawerLetters", "drawerBar", "drawerSearch", "drawerKeyboard", "drawerPull", "drawerClose", "drawerKeep")
    }

    private fun folderPage() {
        title(L("Folda"))
        val again = preview(238.dp) { f ->
            val some = Apps.visible.take(8)
            val r = row(this)
            r.addView(CellView(this, Icons.folder(some.map { it.key }), L("Folda"), true, iconPx), lp(92.dp, 110.dp))
            val c = column(this)
            c.background = glass(if (Prefs.folderFull == 1) 0f else Prefs.folderRadius.toFloat(), Prefs.folderAlpha * 255 / 100)
            c.clipToOutline = true
            c.setPadding(6.dp, 8.dp, 6.dp, 8.dp)
            if (Prefs.folderName) c.addView(text(this, L("Folda"), 17f, bold = true).also { it.gravity = Gravity.CENTER }, lp(MATCH, 28.dp))
            val h = folderPx + (if (Prefs.folderLabels) labelH(Prefs.folderText) else 2.dp) + 8.dp
            for (l in some.take(Prefs.folderCols * 2).chunked(Prefs.folderCols)) {
                val x = row(this)
                sample(l, folderPx, Prefs.folderLabels, x, h, Prefs.folderText)
                for (n in l.size until Prefs.folderCols) x.addView(View(this), lp(0, 1, 1f))
                c.addView(x, lp(MATCH, h))
            }
            r.addView(c, lp(0, WRAP, 1f))
            f.addView(r, fp(MATCH, WRAP, Gravity.CENTER, 0, 0, 10.dp, 0))
        }
        section(L("Ikoni za ndani"))
        toggle(L("Fuata ukubwa wa Home"), "folderMatch", true, after = { draw() })
        if (!Prefs.folderMatch) slider(L("Ukubwa wa ikoni"), "folderPct", Prefs.folderPct, 40, 130, "%", again)
        toggle(L("Majina ya app"), "folderLabels", true, after = again)
        slider(L("Ukubwa wa maandishi"), "folderText", Prefs.folderText, 8, 18, "", again)
        num(L("Ikoni kwa upana"), "folderCols", 3, 2..5)
        section(L("Dirisha la folda"))
        choice(L("Namna ya kufunguka"), "folderFull", 0, listOf(L("Dirisha"), L("Skrini nzima")))
        slider(L("Mviringo wa kona"), "folderRadius", Prefs.folderRadius, 0, 50, "", again)
        slider(L("Uzito wa kioo"), "folderAlpha", Prefs.folderAlpha, 0, 90, "%", again)
        toggle(L("Onyesha jina la folda"), "folderName", true, after = again)
        choice(L("Kutelezesha"), "folderScroll", 0, listOf(L("Juu na chini"), L("Pembeni kwa kurasa")))
        section(L("Folda ikiwa Home"))
        choice(L("Mwonekano wa ikoni ya folda"), "folderIcon", 0, listOf(L("Ikoni 9 ndogo"), L("Ikoni 4"), L("Rundo")))
        reset("folderMatch", "folderPct", "folderLabels", "folderText", "folderCols", "folderFull", "folderRadius", "folderAlpha", "folderName", "folderScroll", "folderIcon")
    }

    private fun lookPage() {
        title(L("Mwonekano"))
        section(L("Ikoni"))
        nav(L("Mandhari"), L("Picha ya nyuma, rangi na ikoni kwa mguso mmoja")) { go("themes") }
        choice(L("Umbo la ikoni"), "shape", 0, listOf("Squircle", L("Duara"), L("Mraba wenye kona"), L("Asili ya app")), icons = true)
        choice(L("Rangi ya ikoni"), "iconStyle", 0, listOf(L("Kawaida"), L("Rangi ya mandhari"), L("Nyeusi na nyeupe")), icons = true)
        val packs = IconPack.list(this)
        val now = packs.firstOrNull { it.first == Prefs.pack }?.second ?: L("Hakuna")
        line("Icon pack", if (packs.isEmpty()) L("Hakuna iliyowekwa kwenye simu. Zile za Nova hufanya kazi hapa.") else null, text(this, "$now  ›", 15f, dim)) {
            val names = listOf(L("Hakuna")) + packs.map { it.second }
            AlertDialog.Builder(this).setTitle("Icon pack").setItems(names.toTypedArray()) { _, n ->
                Prefs.put("pack", if (n == 0) "" else packs[n - 1].first)
                Prefs.iconVersion++
                draw()
            }.show()
        }
        section(L("Miondoko"))
        choice(L("App ikifunguka"), "appAnim", 0, listOf(L("Kutoka kwenye ikoni"), L("Kukua"), L("Kufifia"), L("Ya simu"), L("Hakuna")))
        toggle(L("Zima miondoko yote"), "noAnim", false, L("Hufanya simu ya zamani iwe nyepesi"))
        toggle(L("Ukungu wa kioo"), "blur", true, L("Android 12 au zaidi"))
        toggle(L("Skrini izunguke na simu"), "rotate", false)
        section(L("Kupanga ikoni"))
        toggle(L("Njia za mkato kwenye menyu"), "menuShortcuts", true, L("Unapobonyeza ikoni kwa muda"))
        toggle(L("Maeneo ya kuachia"), "dropTargets", false, L("Ukiburuta ikoni, Ondoa, Taarifa na Futa huonekana juu"))
        toggle(L("Kitufe cha kurudisha"), "undo", true, L("Sekunde 5 za kurudisha kitu ulichokiondoa"))
        section(L("Bar ya juu ya simu"))
        toggle(L("Onyesha bar ya juu"), "statusBar", true, L("Saa, betri na arifa ukiwa Home"))
        toggle(L("Bar ya juu iwe wazi"), "statusClear", true, L("Ukizima inakuwa nyeusi"))
        toggle(L("Bar ya chini iwe wazi"), "navClear", true, L("Ukizima inakuwa nyeusi"))
        choice(L("Alama za bar ya juu"), "darkIcons", 0, listOf(L("Yenyewe"), L("Nyeupe"), L("Nyeusi")))
        reset("shape", "iconStyle", "pack", "appAnim", "noAnim", "blur", "rotate", "menuShortcuts", "dropTargets", "undo", "statusBar", "statusClear", "navClear", "darkIcons")
    }

    private val actNames get() = listOf(
        0 to L("Hakuna"), 1 to L("App zote"), 2 to L("Tafuta"), 3 to L("Arifa"), 9 to L("Vidhibiti vya haraka"), 10 to L("App za karibuni"),
        4 to L("Funga skrini"), 8 to L("Tochi"), 6 to L("Ukurasa wa Leo"), 5 to L("Mipangilio"), 7 to L("Fungua app"))

    private fun gestureRow(name: String, key: String, def: Int) {
        val n = Prefs.i(key, def)
        val now = if (n == 7) Apps[Prefs.s(key + "App", "")]?.label ?: L("Hakuna") else actNames.firstOrNull { it.first == n }?.second ?: L("Hakuna")
        nav(name, now) {
            AlertDialog.Builder(this).setTitle(name).setItems(actNames.map { it.second }.toTypedArray()) { _, i ->
                val pick = actNames[i].first
                if (pick != 7) { Prefs.put(key, pick); draw() }
                else {
                    val apps = Apps.visible
                    AlertDialog.Builder(this).setTitle(L("Chagua app")).setItems(apps.map { it.label }.toTypedArray()) { _, k ->
                        Prefs.put(key + "App", apps[k].key)
                        Prefs.put(key, 7)
                        draw()
                    }.setNegativeButton(L("Ghairi"), null).show()
                }
            }.setNegativeButton(L("Ghairi"), null).show()
        }
    }

    private fun gesturePage() {
        title(L("Ishara"))
        section(L("Kitufe cha Home"), L("Hufanya kazi ukiwa tayari kwenye ukurasa wa kwanza."))
        gestureRow(L("Kitufe cha Home"), "gHome", 0)
        section(L("Kidole kimoja"))
        gestureRow(L("Telezesha juu"), "gUp", 1)
        gestureRow(L("Telezesha chini"), "gDown", 2)
        gestureRow(L("Gusa mara mbili"), "gDouble", 4)
        gestureRow(L("Gusa mara mbili na telezesha juu"), "gTapUp", 0)
        gestureRow(L("Gusa mara mbili na telezesha chini"), "gTapDown", 0)
        section(L("Vidole viwili"))
        gestureRow(L("Vidole viwili juu"), "gTwoUp", 0)
        gestureRow(L("Vidole viwili chini"), "gTwoDown", 0)
        gestureRow(L("Bana ndani"), "gPinchIn", 0)
        gestureRow(L("Tanua nje"), "gPinchOut", 0)
        gestureRow(L("Zungusha kushoto"), "gTurnLeft", 0)
        gestureRow(L("Zungusha kulia"), "gTurnRight", 0)
        section(L("Ruhusa"), L("Inahitajika kwa Funga skrini na App za karibuni."))
        line(L("Ruhusa ya kufunga skrini"), if (LockService.on) L("Imewashwa") else L("Washa \"Mac Home Lock\" kwenye Accessibility"), null) {
            Apps.open(this, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        reset("gHome", "gUp", "gDown", "gDouble", "gTapUp", "gTapDown", "gTwoUp", "gTwoDown", "gPinchIn", "gPinchOut", "gTurnLeft", "gTurnRight")
    }

    private fun leoPage() {
        title(L("Ukurasa wa Leo"))
        section("")
        toggle(L("Onyesha ukurasa wa Leo"), "today", true, L("Kushoto kabisa mwa Home"))
        section(L("Vilivyomo"))
        toggle(L("Kisanduku cha kutafuta"), "leoSearch", true)
        choice(L("App unazotumia zaidi"), "leoApps", 1, listOf(L("Hakuna"), L("Mstari 1"), L("Mistari 2"), L("Mistari 3")))
        toggle(L("Saa na salamu"), "leoClock", true)
        toggle(L("Kalenda ya mwezi"), "leoCal", true)
        toggle(L("Betri"), "leoBattery", true)
        toggle(L("Matukio ya kalenda"), "leoEvents", false, L("Matukio ya siku saba zijazo kutoka kalenda ya simu")) { on ->
            if (on && checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), 6)
                false
            } else true
        }
        toggle(L("Kumbukumbu"), "leoNote", true)
        toggle(L("Vidhibiti"), "leoTools", true, L("Tochi, Wi-Fi, Bluetooth, sauti na mengine"))
        reset("today", "leoSearch", "leoApps", "leoClock", "leoCal", "leoBattery", "leoEvents", "leoNote", "leoTools")
    }

    private fun searchPage() {
        title(L("Tafuta"))
        section(L("Vyanzo"))
        toggle(L("Tafuta watu kwenye contacts"), "contacts", false, L("Kugusa jina hufungua app ya simu")) { on ->
            if (on && checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS), 5)
                false
            } else true
        }

        choice(L("Injini ya mtandao"), "engine", 0, listOf("Google", "DuckDuckGo", "Bing"))
        toggle(L("Tafuta mtandaoni"), "webOn", true)
        toggle("Play Store", "storeOn", true)
        toggle("YouTube", "tubeOn", true)
        toggle(L("Ramani"), "mapsOn", true)
        reset("contacts", "engine", "webOn", "storeOn", "tubeOn", "mapsOn")
    }

    private fun badgePage() {
        title(L("Namba za arifa"))
        section("", L("Mac Home huhesabu arifa tu. Haihifadhi wala kutuma ujumbe wako popote."))
        choice(L("Aina"), "badges", 1, listOf(L("Zima"), L("Namba"), L("Kidoti")))
        val allowed = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "")
            .contains(ComponentName(this, BadgeService::class.java).flattenToString())
        line(L("Ruhusa ya arifa"), if (allowed) L("Imewashwa") else L("Gusa kuwasha, vinginevyo namba hazitaonekana"), null) {
            Apps.open(this, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }

    private fun backupPage() {
        title(L("Hifadhi nakala"))
        section("", L("Widget za Android hazihami na nakala. Utaziongeza upya kwenye simu nyingine."))
        nav(L("Hifadhi mipangilio"), L("Mpangilio wa ikoni, folda na mipangilio yote")) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "Mac-Home-nakala.json"), SAVE)
        }
        nav(L("Rudisha mipangilio"), null) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LOAD)
        }
        nav(L("Panga Home upya"), L("Hurudisha mpangilio wa mwanzo")) {
            AlertDialog.Builder(this).setTitle(L("Panga upya?"))
                .setMessage(L("Folda, kurasa na widget ulizopanga zitaondolewa. App zenyewe hazitafutwa."))
                .setPositiveButton(L("Panga upya")) { _, _ -> Prefs.put("layout", ""); toast(L("Rudi Home kuona mpangilio mpya")) }
                .setNegativeButton(L("Ghairi"), null).show()
        }
    }

    private fun reset(vararg keys: String) {
        section("")
        nav(L("Rudisha ya mwanzo"), L("Kwa ukurasa huu tu")) {
            for (k in keys) Prefs.remove(k)
            if ("shape" in keys) Prefs.iconVersion++
            draw()
        }
    }

    private fun themes() {
        title(L("Mandhari"))
        col.addView(text(this, L("Kugusa mandhari kutabadili picha ya nyuma ya simu yako."), 14f, dim))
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
                f.contentDescription = L("Mandhari") + " " + L(t.name)
                f.setOnClickListener { apply(t) }
                c.addView(f, lp(tw, th))
                val n = text(this, L(t.name), 14f, ink, Prefs.s("look", "") == t.name)
                n.gravity = Gravity.CENTER
                c.addView(n, lp(MATCH, WRAP, t = 6.dp))
                l.addView(c, lp(tw, WRAP, l = left))
            }
            col.addView(l, lp(MATCH, WRAP, t = 16.dp))
        }
        section("")
        nav(L("Tumia picha yangu"), L("Fungua kichagua picha cha simu")) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), L("Chagua picha ya nyuma")))
        }
    }

    private fun apply(t: Look) {
        toast((if (Prefs.lang == 1) "Applying theme: " else "Inaweka mandhari: ") + L(t.name))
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
                    toast(L("Tayari. Rudi Home uone."))
                } else toast(L("Simu imekataa kubadili picha ya nyuma"))
            }
        }
    }

    // ---------- app zilizofichwa ----------

    @Suppress("DEPRECATION")
    private fun unlock() {
        val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(L("Programu zilizofichwa"), L("Thibitisha ni wewe"))
        if (i == null) {
            toast(L("Simu haina PIN, kwa hiyo sehemu hii haijafungwa"))
            go("hidden")
        } else startActivityForResult(i, UNLOCK)
    }

    private fun hidden() {
        title(L("Zilizofichwa"))
        val h = Prefs.set("hidden")
        val l = Apps.all.filter { it.key in h }
        section("", if (l.isEmpty()) null else L("Gusa app kuifungua. Gusa \"Onyesha\" kuirudisha."))
        if (l.isEmpty()) line(L("Hakuna app iliyofichwa"), L("Kuficha: bonyeza ikoni kwa muda, kisha \"Ficha app\""), null, null)
        for (a in l) {
            val b = text(this, L("Onyesha"), 15f, if (dark) 0xFF8FB0FF.toInt() else 0xFF002F94.toInt(), true)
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
        if (page == "hidden") { page = "main"; trail.clear() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        if (rs != RESULT_OK) return
        if (rq == UNLOCK) { go("hidden"); return }
        val u = d?.data ?: return
        try {
            if (rq == SAVE) {
                contentResolver.openOutputStream(u, "wt")!!.use { it.write(Prefs.export().toByteArray()) }
                toast(L("Nakala imehifadhiwa"))
            } else if (rq == LOAD) {
                val s = contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                Prefs.restore(s)
                toast(L("Mipangilio imerudishwa"))
                draw()
            }
        } catch (_: Exception) {
            toast(if (rq == LOAD) L("Faili hili si nakala ya Mac Home") else L("Imeshindikana kuhifadhi"))
        }
    }

    override fun onRequestPermissionsResult(rq: Int, p: Array<out String>, g: IntArray) {
        if (rq == 5 && g.firstOrNull() == PackageManager.PERMISSION_GRANTED) { Prefs.put("contacts", true); draw() }
        else if (rq == 6 && g.firstOrNull() == PackageManager.PERMISSION_GRANTED) { Prefs.put("leoEvents", true); draw() }
        else if (rq == 6) toast(L("Ruhusa ya kalenda haijatolewa"))
        else if (rq == 5) toast(L("Ruhusa ya contacts haijatolewa"))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    companion object { const val SAVE = 1; const val LOAD = 2; const val UNLOCK = 3 }
}
