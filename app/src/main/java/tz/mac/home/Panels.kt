package tz.mac.home

import android.app.AlertDialog
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.provider.ContactsContract
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.util.Calendar
import java.util.Locale

/** Kisanduku cha kutafuta (kinafungua utafutaji kamili). */
fun searchPill(h: HomeActivity, hint: String): View {
    val l = row(h)
    l.background = glass(16f, 0x3D)
    l.setPadding(14.dp, 0, 14.dp, 0)
    val i = ImageView(h)
    i.setImageResource(R.drawable.ic_search)
    l.addView(i, lp(20.dp, 20.dp))
    l.addView(text(h, hint, 16f, 0xE6FFFFFF.toInt()), lp(0, WRAP, 1f, l = 10.dp))
    l.setOnClickListener { openSearch(h) }
    return l
}

/** Huweka vitu kwenye mraba kulingana na upana wake. */
class Square(c: Context) : FrameLayout(c) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(View.MeasureSpec.getSize(w), View.MeasureSpec.EXACTLY))
}

// ---------------------------------------------------------------- Leo

fun buildToday(h: HomeActivity): View {
    val sc = ScrollView(h)
    sc.isVerticalScrollBarEnabled = false
    val col = column(h)
    col.setPadding(20.dp, h.top + 18.dp, 20.dp, h.bottom + 30.dp)
    sc.addView(col)
    val ink = if (Prefs.darkText) 0xFF001B57.toInt() else Color.WHITE
    val n = Calendar.getInstance()
    col.addView(text(h, L("Leo"), 34f, ink, true))
    col.addView(text(h, DAYS[n.get(Calendar.DAY_OF_WEEK) - 1] + ", " + n.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[n.get(Calendar.MONTH)], 16f, ink))
    if (Prefs.b("leoSearch", true)) col.addView(searchPill(h, L("Tafuta")), lp(MATCH, 46.dp, t = 14.dp))
    val often = Prefs.i("leoApps", 1)
    if (often > 0) {
        val box = column(h)
        box.background = glass(24f, 0x3D)
        box.setPadding(6.dp, 8.dp, 6.dp, 6.dp)
        for (r in Apps.top(often * 4).chunked(4)) {
            val l = row(h)
            for (n in 0..3) {
                val a = r.getOrNull(n)
                if (a == null) { l.addView(View(h), lp(0, 1, 1f)); continue }
                val c = CellView(h, a.icon, a.label, true, 52.dp)
                c.setOnClickListener { Apps.launch(h, a, c) }
                l.addView(c, lp(0, 82.dp, 1f))
            }
            box.addView(l, lp(MATCH, WRAP))
        }
        col.addView(box, lp(MATCH, WRAP, t = 14.dp))
    }

    fun card(kind: String): Boxed {
        val k = InfoCard(h, kind)
        val b = Boxed(h, k, true)
        b.setPadding(0, 0, 0, 0)
        b.onTap = { k.tapped() }
        return b
    }
    if (Prefs.b("leoClock", true)) col.addView(card("digital"), lp(MATCH, 150.dp, t = 14.dp))
    val pair = ArrayList<String>()
    if (Prefs.b("leoCal", true)) pair.add("cal")
    if (Prefs.b("leoBattery", true)) pair.add("battery")
    if (pair.isNotEmpty()) {
        val two = row(h)
        for ((n, k) in pair.withIndex()) {
            val s = Square(h)
            s.addView(card(k), fp(MATCH, MATCH))
            two.addView(s, lp(0, WRAP, 1f, l = if (n > 0) 14.dp else 0))
        }
        if (pair.size == 1) two.addView(View(h), lp(0, 1, 1f, l = 14.dp))
        col.addView(two, lp(MATCH, WRAP, t = 14.dp))
    }
    val ev = events(h)
    if (ev != null) {
        val box = column(h)
        box.background = rounded(0xF2FFFFFF.toInt(), 24f)
        box.setPadding(18.dp, 14.dp, 18.dp, 14.dp)
        box.addView(text(h, L("Matukio yajayo"), 14f, 0xFF0B7A35.toInt(), true))
        if (ev.isEmpty()) box.addView(text(h, L("Hakuna tukio kwa siku saba zijazo"), 15f, 0xFF5B6785.toInt()), lp(MATCH, WRAP, t = 6.dp))
        for ((w, s) in ev) {
            box.addView(text(h, s, 16f, 0xFF001B57.toInt(), true), lp(MATCH, WRAP, t = 8.dp))
            box.addView(text(h, w, 13f, 0xFF5B6785.toInt()))
        }
        box.setOnClickListener { Apps.open(h, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)) }
        col.addView(box, lp(MATCH, WRAP, t = 14.dp))
    }

    // vidhibiti
    val box = column(h)
    box.background = glass(24f, 0x3D)
    box.setPadding(8.dp, 14.dp, 8.dp, 10.dp)
    val all = listOf(
        Triple(L("Tochi"), R.drawable.ic_torch) { v: View -> torch(h, v) },
        Triple("Wi-Fi", R.drawable.ic_wifi) { _: View -> panel(h, "android.settings.panel.action.WIFI", Settings.ACTION_WIFI_SETTINGS) },
        Triple("Bluetooth", R.drawable.ic_bt) { _: View -> Apps.open(h, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
        Triple(L("Data"), R.drawable.ic_data) { _: View -> panel(h, "android.settings.panel.action.INTERNET_CONNECTIVITY", Settings.ACTION_DATA_ROAMING_SETTINGS) },
        Triple(L("Sauti"), R.drawable.ic_vol) { _: View -> h.getSystemService(AudioManager::class.java).adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) },
        Triple(L("Kengele"), R.drawable.ic_alarm) { _: View -> Apps.open(h, Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)) },
        Triple(L("Funga"), R.drawable.ic_lock) { _: View -> h.lock() },
        Triple(L("Mipangilio"), R.drawable.ic_tune) { _: View -> Apps.open(h, Intent(Settings.ACTION_SETTINGS)) }
    )
    for (r in all.chunked(4)) {
        val l = row(h)
        for ((name, icon, f) in r) {
            val c = column(h)
            c.gravity = Gravity.CENTER_HORIZONTAL
            val i = ImageView(h)
            i.setImageResource(icon)
            i.setPadding(15.dp, 15.dp, 15.dp, 15.dp)
            i.background = rounded(0x4D000000, 27f)
            i.contentDescription = name
            i.setOnClickListener { f(i) }
            c.addView(i, lp(54.dp, 54.dp))
            val t = text(h, name, 12f)
            t.gravity = Gravity.CENTER
            c.addView(t, lp(MATCH, WRAP, t = 5.dp))
            l.addView(c, lp(0, WRAP, 1f, b = 8.dp))
        }
        box.addView(l, lp(MATCH, WRAP))
    }
    val controls = Prefs.b("leoTools", true)
    if (controls) col.addView(box, lp(MATCH, WRAP, t = 14.dp))

    // kumbukumbu fupi
    val note = column(h)
    note.background = rounded(0xFFE3F7EA.toInt(), 24f)
    note.setPadding(18.dp, 14.dp, 18.dp, 14.dp)
    note.addView(text(h, L("Kumbukumbu"), 14f, 0xFF0B7A35.toInt(), true))
    val e = EditText(h)
    e.background = null
    e.setPadding(0, 6.dp, 0, 0)
    e.setText(Prefs.s("note", ""))
    e.hint = L("Andika jambo la kukumbuka leo")
    e.setHintTextColor(0x88000000.toInt())
    e.setTextColor(0xFF001B57.toInt())
    e.textSize = 16f
    e.gravity = Gravity.TOP
    e.minLines = 2
    e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    e.addTextChangedListener(watch { s -> val v = Prefs.version; Prefs.put("note", s); Prefs.version = v })
    note.addView(e, lp(MATCH, WRAP))
    // iko juu ya vidhibiti ili kibodi isiifunike
    if (Prefs.b("leoNote", true)) col.addView(note, if (controls) col.childCount - 1 else col.childCount, lp(MATCH, WRAP, t = 14.dp))
    return sc
}

/** Matukio ya kalenda ya siku saba zijazo. null = kipengele kimezimwa au hakuna ruhusa. */
private fun events(c: Context): List<Pair<String, String>>? {
    if (!Prefs.b("leoEvents", false)) return null
    if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
    val out = ArrayList<Pair<String, String>>()
    try {
        val now = System.currentTimeMillis()
        val u = Uri.withAppendedPath(android.provider.CalendarContract.Instances.CONTENT_URI, "$now/${now + 7L * 86400000}")
        c.contentResolver.query(u, arrayOf("title", "begin", "allDay"), null, null, "begin ASC")?.use { k ->
            while (k.moveToNext() && out.size < 4) {
                val d = Calendar.getInstance()
                d.timeInMillis = k.getLong(1)
                val day = DAYS[d.get(Calendar.DAY_OF_WEEK) - 1] + ", " + d.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[d.get(Calendar.MONTH)]
                val at = d.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0') + ":" + d.get(Calendar.MINUTE).toString().padStart(2, '0')
                out.add(Pair(if (k.getInt(2) == 1) day else "$day, $at", k.getString(0) ?: ""))
            }
        }
    } catch (_: Exception) {}
    return out
}

private fun panel(c: Context, panel: String, old: String) = Apps.open(c, Intent(if (Build.VERSION.SDK_INT >= 29) panel else old))

private var torchOn = false
fun torch(c: Context, v: View?) {
    try {
        val cm = c.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        cm.setTorchMode(id, !torchOn)
        torchOn = !torchOn
        v?.background = rounded(if (torchOn) 0xFFE8A200.toInt() else 0x4D000000, 27f)
    } catch (_: Exception) { Toast.makeText(c, L("Tochi haipatikani sasa"), Toast.LENGTH_SHORT).show() }
}

// ---------------------------------------------------------------- Orodha ya app zote

private var drawerPos = 0

fun openDrawer(h: HomeActivity) {
    val light = Prefs.drawerColor == 2 && Prefs.drawerDark > 45
    val ink = if (light) 0xFF001B57.toInt() else Color.WHITE
    Slide.start()
    val layer = FrameLayout(h)
    layer.setBackgroundColor(drawerBack)
    layer.isClickable = true
    val col = column(h)
    col.setPadding(0, h.top + 10.dp, 0, 0)
    val q = field(h, L("Tafuta app"))
    if (light) {
        h.edge(true)
        layer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { h.edge() }
        })
        val i = h.getDrawable(R.drawable.ic_search)!!
        i.setTint(0x99000000.toInt())
        i.setBounds(0, 0, 20.dp, 20.dp)
        q.setCompoundDrawables(i, null, null, null)
        q.setTextColor(ink); q.setHintTextColor(0x99000000.toInt()); q.background = rounded(0x1F000000, 16f) }
    if (Prefs.drawerBar != 0) col.addView(q, lp(MATCH, 46.dp, l = 16.dp, r = 16.dp, b = 8.dp))
    if (Prefs.drawerBar == 2) q.visibility = View.GONE

    var group: String? = null
    val tabs = Ribbon(h)
    val often = row(h)
    val body = FrameLayout(h)
    fun go(a: AppInfo, v: View?) { Apps.launch(h, a, v); if (Prefs.drawerClose) h.close(layer) }
    fun cell(a: AppInfo): CellView {
        val c = CellView(h, a.icon, a.label, Prefs.drawerLabels, drawerPx, light, Prefs.drawerText, Prefs.drawerSlide)
        c.badge = Badges.of(a.pkg)
        c.setOnClickListener { go(a, c) }
        c.setOnLongClickListener { h.hideKeyboard(); h.press(c, Item(Item.APP, a.key), null); true }
        return c
    }
    fun folderCell(g: Pair<*, *>): CellView {
        val name = g.first as String
        val keys = (g.second as List<*>).map { (it as AppInfo).key }
        val c = CellView(h, Icons.folder(keys), L(name), Prefs.drawerLabels, drawerPx, light, Prefs.drawerText, Prefs.drawerSlide)
        c.setOnClickListener { h.hideKeyboard(); h.appPanel(L(name), keys, null) }
        return c
    }

    fun render() {
        val s = q.text.toString()
        val apps = (if (s.isBlank()) Apps.sorted() else find(s)).filter { group == null || it.category == group }
        val items = ArrayList<Any>()
        if (Prefs.drawerFolders && s.isBlank() && group == null) items.addAll(Apps.groups().filter { it.second.size > 1 })
        val lead = items.size
        items.addAll(apps)
        often.visibility = if (Prefs.drawerTop && s.isBlank() && group == null) View.VISIBLE else View.GONE
        body.removeAllViews()
        val cols = Prefs.drawerCols
        if (Prefs.drawerStyle == 2) {
            // ukurasa mmoja mrefu: app hupangwa juu kwenda chini, na mstari wote huteleza kushoto
            val rows = Prefs.drawerRows
            val rib = Ribbon(h)
            rib.fill = true
            rib.speed = { if (Prefs.appSlide && q.text.isBlank()) Prefs.appSpeed else 0 }
            rib.onPull = { h.close(layer); if (Prefs.drawerPull) openSearch(h) }
            val screen = h.resources.displayMetrics.widthPixels
            val cw = screen / cols
            val stacks = items.chunked(rows)
            rib.copies = if (Prefs.appEnd == 0 && stacks.size * cw > screen) 2 else 1
            for (k in 0 until rib.copies) for (part in stacks) {
                val v = column(h)
                for (n in 0 until rows) {
                    val a = part.getOrNull(n)
                    v.addView(if (a == null) View(h) else if (a is AppInfo) cell(a) else folderCell(a as Pair<*, *>), lp(MATCH, 0, 1f))
                }
                rib.row.addView(v, lp(cw, MATCH))
            }
            if (Prefs.drawerKeep && s.isBlank() && group == null) {
                rib.off = drawerPos.toFloat()
                rib.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {}
                    override fun onViewDetachedFromWindow(v: View) { drawerPos = rib.off.toInt() }
                })
            }
            body.addView(rib, fp(MATCH, MATCH, b = h.bottom + 8.dp))
            return
        }
        if (Prefs.drawerStyle == 3) {
            // kurasa za pembeni
            val pg = Pager(h)
            val rows = Prefs.drawerRows
            for (part in items.chunked(cols * rows)) {
                val v = CellPage(h, cols, rows)
                v.padX = 8.dp
                part.forEachIndexed { n, a ->
                    val c = if (a is AppInfo) cell(a) else folderCell(a as Pair<*, *>)
                    c.tag = Item(Item.APP, x = n % cols, y = n / cols)
                    v.addView(c)
                }
                pg.addView(v)
            }
            val ds = Dots(h)
            pg.onScroll = { p -> ds.set(pg.childCount, p); drawerPos = p.toInt() }
            pg.onSwipe = { up -> if (!up) { h.close(layer); if (Prefs.drawerPull) openSearch(h) } }
            if (Prefs.drawerKeep && s.isBlank()) pg.current = drawerPos.coerceIn(0, (pg.childCount - 1).coerceAtLeast(0))
            body.addView(pg, fp(MATCH, MATCH, b = h.bottom + 28.dp))
            body.addView(ds, fp(MATCH, 20.dp, Gravity.BOTTOM, b = h.bottom + 6.dp))
            return
        }
        val asList = Prefs.drawerStyle == 1
        val letters1 = Prefs.drawerLetters && Prefs.drawerSort == 0 && s.isBlank()
        val grid = GridView(h)
        grid.numColumns = if (asList) 1 else cols
        grid.isVerticalScrollBarEnabled = false
        grid.clipToPadding = false
        grid.setPadding(8.dp, 4.dp, if (letters1) 26.dp else 8.dp, h.bottom + 20.dp)
        grid.selector = rounded(0, 0f)
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(p: Int): Any = items[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, old: View?, parent: ViewGroup?): View {
                val a = items[p]
                if (!asList) {
                    val c = if (a is AppInfo) cell(a) else folderCell(a as Pair<*, *>)
                    c.layoutParams = AbsListView.LayoutParams(MATCH, drawerCell)
                    return c
                }
                val r = row(h)
                val px = minOf(drawerPx, 52.dp)
                r.setPadding(12.dp, 0, 12.dp, 0)
                val i = ImageView(h)
                val name = if (a is AppInfo) a.label else L((a as Pair<*, *>).first as String)
                i.setImageBitmap(if (a is AppInfo) a.icon else Icons.folder(((a as Pair<*, *>).second as List<*>).map { (it as AppInfo).key }))
                r.addView(i, lp(px, px))
                r.addView(text(h, name, Prefs.drawerText + 4f, ink), lp(0, WRAP, 1f, l = 16.dp))
                r.background = h.ripple()
                r.layoutParams = AbsListView.LayoutParams(MATCH, px + Prefs.drawerGap.dp)
                if (a is AppInfo) {
                    r.setOnClickListener { go(a, i) }
                    r.setOnLongClickListener { h.hideKeyboard(); h.press(r, Item(Item.APP, a.key), null); true }
                } else {
                    val f = folderCell(a as Pair<*, *>)
                    r.setOnClickListener { f.performClick() }
                }
                return r
            }
        }
        body.addView(grid, fp(MATCH, MATCH))
        if (Prefs.drawerKeep && s.isBlank() && group == null) {
            grid.setSelection(drawerPos)
            grid.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { drawerPos = grid.firstVisiblePosition }
            })
        }
        grid.setOnTouchListener(pullDown(h, layer) { grid.firstVisiblePosition == 0 && (grid.getChildAt(0)?.top ?: 0) >= 0 })
        if (!letters1) return
        val letters = apps.mapNotNull { it.label.firstOrNull()?.uppercaseChar() }.map { if (it.isLetter()) it else '#' }.distinct()
        val side = column(h)
        side.gravity = Gravity.CENTER
        for (l in letters) {
            val t = text(h, l.toString(), 11f, ink, true)
            t.gravity = Gravity.CENTER
            side.addView(t, lp(MATCH, 0, 1f))
        }
        side.setOnTouchListener { v, e ->
            val i = (e.y / v.height * letters.size).toInt().coerceIn(0, (letters.size - 1).coerceAtLeast(0))
            val l = letters.getOrNull(i)
            val at = apps.indexOfFirst { a -> val c = a.label.firstOrNull()?.uppercaseChar() ?: '#'; c == l || (l == '#' && !c.isLetter()) }
            if (at >= 0) grid.setSelection(lead + at)
            true
        }
        body.addView(side, fp(24.dp, minOf(letters.size * 19.dp, h.root.height / 2), Gravity.RIGHT or Gravity.CENTER_VERTICAL, b = h.bottom + 40.dp))
    }

    if (Prefs.drawerTabs) {
        val names = listOf<String?>(null) + Apps.groups().map { it.first }
        fun paint() {
            tabs.row.removeAllViews()
            tabs.copies = 5
            for (k in 0 until tabs.copies) for (g in names) {
                val on = g == group
                val t = text(h, if (g == null) L("Zote") else L(g), 14f, if (on) Color.WHITE else ink, true)
                t.gravity = Gravity.CENTER
                t.setPadding(14.dp, 0, 14.dp, 0)
                t.background = rounded(if (on) Prefs.accent else if (light) 0x1F000000 else 0x2EFFFFFF, 17f)
                t.setOnClickListener { group = g; paint(); render() }
                tabs.row.addView(t, lp(WRAP, 34.dp, r = 8.dp))
            }
        }
        paint()
        col.addView(tabs, lp(MATCH, WRAP, b = 8.dp))
    }
    for (a in Apps.top(Prefs.drawerCols)) often.addView(cell(a), lp(0, drawerCell, 1f))
    often.background = rounded(if (light) 0x14000000 else 0x1FFFFFFF, 20f)
    col.addView(often, lp(MATCH, drawerCell, l = 8.dp, r = 8.dp, b = 6.dp))
    col.addView(body, lp(MATCH, 0, 1f))
    render()
    fun keyboard() {
        q.requestFocus()
        q.postDelayed({ h.getSystemService(InputMethodManager::class.java).showSoftInput(q, 0) }, 200)
    }
    if (Prefs.drawerBar == 2) {
        // kisanduku cha chini: kikiguswa, sehemu ya kuandika huhamia juu ili kibodi isiifunike
        val pill = searchPill(h, L("Tafuta app"))
        if (light) pill.background = rounded(0x99303338.toInt(), 16f)
        pill.setOnClickListener { pill.visibility = View.GONE; q.visibility = View.VISIBLE; keyboard() }
        col.addView(pill, lp(MATCH, 46.dp, l = 16.dp, t = 6.dp, r = 16.dp, b = h.bottom + 10.dp))
    }
    q.addTextChangedListener(watch { render() })
    q.setOnEditorActionListener { _, _, _ -> find(q.text.toString()).firstOrNull()?.let { go(it, null) }; true }
    layer.addView(col, fp(MATCH, MATCH))
    val slow = android.view.animation.DecelerateInterpolator(2f)
    when (Prefs.drawerAnim) {
        0 -> { col.translationY = h.root.height * .25f; col.animate().translationY(0f).setDuration(Prefs.ms(260)).setInterpolator(slow).start() }
        1 -> { col.scaleX = .85f; col.scaleY = .85f; col.animate().scaleX(1f).scaleY(1f).setDuration(Prefs.ms(240)).setInterpolator(slow).start() }
    }
    h.show(layer)
    if (Prefs.drawerBar == 1 && Prefs.drawerKeyboard) keyboard()
}

/** Kuvuta chini ukiwa juu kabisa ya orodha hufunga tabaka. */
private fun pullDown(h: HomeActivity, layer: View, atTop: () -> Boolean): View.OnTouchListener {
    var y0 = 0f
    var armed = false
    return View.OnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN || !armed) { armed = atTop(); y0 = e.rawY }
                else if (e.rawY < y0) y0 = e.rawY
            }
            MotionEvent.ACTION_UP -> { if (armed && atTop() && e.rawY - y0 > 90.dp) { h.close(layer); if (Prefs.drawerPull) openSearch(h) }; armed = false }
        }
        false
    }
}

fun field(c: Context, hint: String): EditText {
    val q = EditText(c)
    q.hint = hint
    q.setHintTextColor(0xB3FFFFFF.toInt())
    q.setTextColor(Color.WHITE)
    q.textSize = 17f
    q.setSingleLine()
    q.imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    q.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    q.background = glass(16f, 0x33)
    q.setPadding(14.dp, 0, 14.dp, 0)
    val i = c.getDrawable(R.drawable.ic_search)!!
    i.setBounds(0, 0, 20.dp, 20.dp)
    q.setCompoundDrawables(i, null, null, null)
    q.compoundDrawablePadding = 10.dp
    return q
}

/** Hutafuta kwa mwanzo wa jina, mwanzo wa neno, kisha popote. */
fun find(s: String): List<AppInfo> {
    val q = s.trim().lowercase(Locale.ROOT)
    if (q == "") return Apps.visible
    return Apps.visible.mapNotNull { a ->
        val l = a.label.lowercase(Locale.ROOT)
        val r = when {
            l.startsWith(q) -> 0
            l.contains(" $q") -> 1
            l.contains(q) || a.realLabel.lowercase(Locale.ROOT).contains(q) -> 2
            else -> return@mapNotNull null
        }
        Pair(r, a)
    }.sortedWith(compareBy({ it.first }, { -(Apps.uses[it.second.key] ?: 0) })).map { it.second }
}

// ---------------------------------------------------------------- Tafuta

fun openSearch(h: HomeActivity) {
    val layer = FrameLayout(h)
    layer.setBackgroundColor(if (Build.VERSION.SDK_INT >= 31 && Prefs.blur) 0x80000B26.toInt() else 0xE0000B26.toInt())
    layer.setOnClickListener { h.close(layer) }
    val col = column(h)
    col.setPadding(16.dp, h.top + 10.dp, 16.dp, 0)
    val q = field(h, L("Tafuta app, watu, mtandao, hesabu"))
    col.addView(q, lp(MATCH, 48.dp))
    val sc = ScrollView(h)
    sc.isVerticalScrollBarEnabled = false
    val out = column(h)
    out.setPadding(0, 14.dp, 0, h.bottom + 320.dp)
    sc.addView(out)
    col.addView(sc, lp(MATCH, 0, 1f))
    layer.addView(col, fp(MATCH, MATCH))

    fun head(s: String) = out.addView(text(h, s, 14f, 0xCCFFFFFF.toInt(), true), lp(MATCH, WRAP, l = 6.dp, t = 10.dp, b = 6.dp))
    fun apps(l: List<AppInfo>) {
        val box = column(h)
        box.background = glass(22f, 0x2E)
        box.setPadding(4.dp, 8.dp, 4.dp, 4.dp)
        for (r in l.chunked(4)) {
            val w = row(h)
            for (n in 0..3) {
                val a = r.getOrNull(n)
                if (a == null) { w.addView(View(h), lp(0, 1, 1f)); continue }
                val c = CellView(h, a.icon, a.label, true)
                c.setOnClickListener { Apps.launch(h, a, c); h.close(layer) }
                c.setOnLongClickListener { h.hideKeyboard(); h.press(c, Item(Item.APP, a.key), null); true }
                w.addView(c, lp(0, iconPx + 32.dp, 1f))
            }
            box.addView(w, lp(MATCH, WRAP))
        }
        out.addView(box, lp(MATCH, WRAP))
    }
    fun rows(l: List<Pair<String, () -> Unit>>) {
        val box = column(h)
        box.background = glass(18f, 0x2E)
        l.forEachIndexed { n, (s, f) ->
            if (n > 0) { val d = View(h); d.setBackgroundColor(0x26FFFFFF); box.addView(d, lp(MATCH, 1, l = 16.dp)) }
            val t = text(h, s, 16f)
            t.gravity = Gravity.CENTER_VERTICAL
            t.maxLines = 1
            t.setPadding(16.dp, 0, 16.dp, 0)
            t.background = h.ripple()
            t.setOnClickListener { h.close(layer); f() }
            box.addView(t, lp(MATCH, 50.dp))
        }
        out.addView(box, lp(MATCH, WRAP))
    }
    fun web(s: String) = Apps.open(h, Intent(Intent.ACTION_VIEW, Uri.parse(listOf("https://www.google.com/search?q=", "https://duckduckgo.com/?q=", "https://www.bing.com/search?q=")[Prefs.i("engine", 0).coerceIn(0, 2)] + Uri.encode(s))))

    fun fill(s: String) {
        out.removeAllViews()
        val t = s.trim()
        if (t == "") {
            head(L("Mapendekezo"))
            apps(Apps.top(8))
            return
        }
        calc(t)?.let { v ->
            head(L("Hesabu"))
            rows(listOf(Pair("$t = $v") {
                h.getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("hesabu", v.replace(",", "")))
                h.toast(L("Jibu limenakiliwa"))
            }))
        }
        val found = find(t).take(8)
        if (found.isNotEmpty()) { head(L("App")); apps(found) }
        val people = contacts(h, t)
        if (people.isNotEmpty()) {
            head(L("Watu"))
            rows(people.map { (n, num) -> Pair("$n  $num") { Apps.open(h, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", num, null))) } })
        }
        val more = ArrayList<Pair<String, () -> Unit>>()
        if (Prefs.b("webOn", true)) more.add(Pair((if (Prefs.lang == 1) "Web: " else "Mtandaoni: ") + t) { web(t) })
        if (Prefs.b("storeOn", true)) more.add(Pair("Play Store: $t") { Apps.open(h, Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(t)))) })
        if (Prefs.b("tubeOn", true)) more.add(Pair("YouTube: $t") { Apps.open(h, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(t)))) })
        if (Prefs.b("mapsOn", true)) more.add(Pair((if (Prefs.lang == 1) "Maps: " else "Ramani: ") + t) { Apps.open(h, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(t)))) })
        if (more.isNotEmpty()) { head(L("Tafuta zaidi")); rows(more) }
    }
    q.addTextChangedListener(watch { s -> fill(s) })
    q.setOnEditorActionListener { _, _, _ ->
        val t = q.text.toString().trim()
        val a = if (t == "") null else find(t).firstOrNull()
        if (a != null) { Apps.launch(h, a, null); h.close(layer) } else if (t != "") { h.close(layer); web(t) }
        true
    }
    fill("")
    h.show(layer)
    q.requestFocus()
    q.postDelayed({ h.getSystemService(InputMethodManager::class.java).showSoftInput(q, 0) }, 120)
}

private fun contacts(c: Context, q: String): List<Pair<String, String>> {
    if (!Prefs.contacts || q.length < 2) return emptyList()
    if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyList()
    val out = ArrayList<Pair<String, String>>()
    try {
        val u = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q))
        c.contentResolver.query(u, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { k ->
            while (k.moveToNext() && out.size < 5) out.add(Pair(k.getString(0) ?: "", k.getString(1) ?: ""))
        }
    } catch (_: Exception) {}
    return out.distinctBy { it.first + it.second.filter { d -> d.isDigit() } }
}

/** Kikokotoo: + - * / x ÷ % na mabano. Hurudisha null kama si hesabu. */
fun calc(src: String): String? {
    val s = src.replace(" ", "").replace(",", "").replace('x', '*').replace('X', '*').replace('×', '*').replace('÷', '/')
    if (s.none { it.isDigit() } || s.drop(1).none { it in "+-*/%" } || s.any { it !in "0123456789.+-*/%()" }) return null
    var i = 0
    fun expr(): Double {
        fun atom(): Double {
            if (i >= s.length) throw IllegalArgumentException()
            if (s[i] == '-') { i++; return -atom() }
            var v: Double
            if (s[i] == '(') { i++; v = expr(); if (i >= s.length || s[i] != ')') throw IllegalArgumentException(); i++ }
            else {
                val b = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                v = s.substring(b, i).toDouble()
            }
            while (i < s.length && s[i] == '%') { v /= 100; i++ }
            return v
        }
        fun term(): Double {
            var v = atom()
            while (i < s.length && (s[i] == '*' || s[i] == '/')) { val o = s[i++]; val r = atom(); v = if (o == '*') v * r else v / r }
            return v
        }
        var v = term()
        while (i < s.length && (s[i] == '+' || s[i] == '-')) { val o = s[i++]; val r = term(); v = if (o == '+') v + r else v - r }
        return v
    }
    return try {
        val v = expr()
        if (i != s.length || v.isNaN() || v.isInfinite()) null
        else java.text.DecimalFormat("#,##0.########", java.text.DecimalFormatSymbols(Locale.US)).format(v)
    } catch (_: Exception) { null }
}

// ---------------------------------------------------------------- Kuchagua widget

fun widgetPicker(h: HomeActivity) {
    val layer = FrameLayout(h)
    layer.setBackgroundColor(0x66000000)
    layer.setOnClickListener { h.close(layer) }
    val box = column(h)
    box.isClickable = true
    box.background = rounded(0xFF0A1D4A.toInt(), 28f)
    box.addView(text(h, L("Ongeza widget"), 20f, bold = true), lp(MATCH, WRAP, l = 20.dp, t = 18.dp, b = 8.dp))

    val pm = h.packageManager
    val items = ArrayList<Any>()
    items.add(L("Kadi za Mac Home"))
    items.addAll(InfoCard.NAMES.keys.map { Pair("card", it) })
    val um = h.getSystemService(UserManager::class.java)
    val prov = um.userProfiles.flatMap { h.awm.getInstalledProvidersForProfile(it) }
    val name = HashMap<String, String>()
    for (p in prov) name.getOrPut(p.provider.packageName) {
        try { pm.getApplicationLabel(pm.getApplicationInfo(p.provider.packageName, 0)).toString() } catch (_: Exception) { p.provider.packageName }
    }
    for ((pkg, l) in prov.groupBy { it.provider.packageName }.toList().sortedBy { name[it.first]!!.lowercase(Locale.ROOT) }) {
        items.add(name[pkg]!!)
        items.addAll(l)
    }
    val lv = ListView(h)
    lv.divider = null
    lv.isVerticalScrollBarEnabled = false
    lv.clipToPadding = false
    lv.setPadding(16.dp, 0, 16.dp, h.bottom + 16.dp)
    lv.selector = rounded(0, 0f)
    val cache = HashMap<Any, Drawable?>()
    lv.adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, old: View?, parent: ViewGroup?): View {
            val it = items[p]
            if (it is String) {
                val t = text(h, it, 14f, 0xFFA5B3D3.toInt(), true)
                t.setPadding(6.dp, 16.dp, 6.dp, 6.dp)
                return t
            }
            val f = FrameLayout(h)
            val r = row(h)
            r.background = rounded(0xFF12275C.toInt(), 18f)
            r.setPadding(12.dp, 12.dp, 12.dp, 12.dp)
            f.addView(r, fp(MATCH, WRAP, b = 8.dp))
            if (it is AppWidgetProviderInfo) {
                val i = ImageView(h)
                i.adjustViewBounds = true
                i.setImageDrawable(cache.getOrPut(it) {
                    try { it.loadPreviewImage(h, 0) ?: it.loadIcon(h, h.resources.displayMetrics.densityDpi) } catch (_: Throwable) { null }
                })
                r.addView(i, lp(110.dp, 80.dp))
                r.addView(text(h, it.loadLabel(pm) ?: "", 16f), lp(0, WRAP, 1f, l = 14.dp))
                r.setOnClickListener { _ -> h.addWidget(it) }
            } else {
                val k = (it as Pair<*, *>).second as String
                val b = Boxed(h, InfoCard(h, k), true)
                b.setPadding(0, 0, 0, 0)
                b.onTap = { h.addCard(k) }
                r.addView(b, lp(if (InfoCard.spanW(k) == 4) 170.dp else 84.dp, 84.dp))
                r.addView(text(h, L(InfoCard.NAMES[k] ?: k), 16f), lp(0, WRAP, 1f, l = 14.dp))
                r.setOnClickListener { _ -> h.addCard(k) }
            }
            return f
        }
    }
    box.addView(lv, lp(MATCH, 0, 1f))
    layer.addView(box, fp(MATCH, h.root.height * 4 / 5, Gravity.BOTTOM))
    box.translationY = h.root.height * .4f
    box.animate().translationY(0f).setDuration(Prefs.ms(260)).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
    h.show(layer)
}
