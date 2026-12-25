package tz.mac.home

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot

/** Tabaka la juu kabisa. Wakati wa kuburuta, hupeleka miguso yote kwa HomeActivity. */
class Root(private val h: HomeActivity) : FrameLayout(h) {
    var tx = 0f
    var ty = 0f
    private var taken = false
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        tx = e.x; ty = e.y
        if (e.actionMasked == MotionEvent.ACTION_DOWN) taken = false
        if (h.dragState != 0) {
            if (!taken) {
                taken = true
                val c = MotionEvent.obtain(e)
                c.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(c)
                c.recycle()
            }
            h.dragEvent(e)
            return true
        }
        // baada ya kuburuta kuisha, puuza mabaki ya mguso uleule
        if (taken && e.actionMasked != MotionEvent.ACTION_DOWN) return true
        return super.dispatchTouchEvent(e)
    }
}

class MenuRow(val label: String, val icon: android.graphics.drawable.Drawable? = null, val danger: Boolean = false, val act: () -> Unit)

class HomeActivity : Activity() {
    lateinit var root: Root
    private lateinit var content: FrameLayout
    private lateinit var pager: Pager
    private lateinit var shade: Shade
    private var bar: View? = null
    private lateinit var dots: Dots
    private lateinit var dockBox: FrameLayout
    private lateinit var editBar: LinearLayout
    private var dock: CellPage? = null
    private var todayPage: View? = null
    val layers = ArrayList<View>()
    val ui = Handler(Looper.getMainLooper())

    var top = 0
    var bottom = 0
    var editing = false
    private var seen = -1
    private var ready = false
    private var resumed = false

    lateinit var host: AppWidgetHost
    lateinit var awm: AppWidgetManager
    private val widgetViews = HashMap<Int, AppWidgetHostView>()
    private var pendingId = 0

    private val homeStart get() = if (todayPage != null) 1 else 0

    // ---------- maisha ya activity ----------

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        awm = AppWidgetManager.getInstance(this)
        host = AppWidgetHost(applicationContext, 1024)
        root = Root(this)
        root.clipChildren = false
        content = FrameLayout(this)
        content.clipChildren = false
        pager = Pager(this)
        dots = Dots(this)
        dockBox = FrameLayout(this)
        editBar = row(this)
        shade = Shade(this)
        content.addView(shade, fp(MATCH, MATCH))
        content.addView(pager, fp(MATCH, MATCH))
        content.addView(dots, fp(MATCH, 20.dp, Gravity.BOTTOM))
        content.addView(dockBox, fp(MATCH, 90.dp, Gravity.BOTTOM))
        content.addView(editBar, fp(MATCH, 40.dp, Gravity.TOP))
        root.addView(content, fp(MATCH, MATCH))
        setContentView(root)
        edge()
        root.setOnApplyWindowInsetsListener { _, i ->
            @Suppress("DEPRECATION") val t = i.systemWindowInsetTop
            @Suppress("DEPRECATION") val bt = i.systemWindowInsetBottom
            // kibodi pia huja kama inset ya chini kwenye simu za zamani; isiibadilishe dock
            if ((t != top || bt != bottom) && bt < 120.dp) {
                top = t; bottom = bt
                if (ready) rebuild(true)
            }
            i
        }
        buildEditBar()
        pager.onScroll = { p -> scrolled(p) }
        pager.onPage = { hideKeyboard() }
        pager.onSwipe = { up -> if (!editing) gesture(if (up) "gUp" else "gDown", if (up) 1 else 2) }
        pager.onDoubleSwipe = { up -> if (!editing) gesture(if (up) "gTapUp" else "gTapDown", 0) }
        pager.onMulti = { k -> if (!editing) gesture(k, 0) }
        pager.onDouble = { if (!editing) gesture("gDouble", 4) }
        pager.onHold = { if (Prefs.locked) homeMenu() else edit(true) }
        pager.onTap = { if (editing) edit(false) }

        getSystemService(LauncherApps::class.java).registerCallback(appsCb, ui)
        val f = IntentFilter(Intent.ACTION_TIME_TICK)
        f.addAction(Intent.ACTION_TIME_CHANGED)
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        f.addAction(Intent.ACTION_BATTERY_CHANGED)
        registerReceiver(tick, f)
        Badges.listener = { showBadges() }
        reload()
    }

    @Suppress("DEPRECATION")
    fun edge(over: Boolean? = null) {
        val dark = over ?: if (Prefs.darkIcons == 0) Prefs.darkText else Prefs.darkIcons == 2
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            (if (dark) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0) or
            (if (Prefs.statusBar) 0 else View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        requestedOrientation = if (Prefs.rotate) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (Build.VERSION.SDK_INT >= 28) {
            val a = window.attributes
            a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = a
        }
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        closeAll()
        ui.post { rebuild(true) }
    }

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { for (k in InfoCard.live) k.invalidate() }
    }

    private val reloadJob = Runnable { reload() }
    private fun reloadSoon() { ui.removeCallbacks(reloadJob); ui.postDelayed(reloadJob, 500) }

    private val appsCb = object : LauncherApps.Callback() {
        override fun onPackageRemoved(p: String?, u: UserHandle?) = reloadSoon()
        override fun onPackageAdded(p: String?, u: UserHandle?) = reloadSoon()
        override fun onPackageChanged(p: String?, u: UserHandle?) = reloadSoon()
        override fun onPackagesAvailable(p: Array<out String>?, u: UserHandle?, r: Boolean) = reloadSoon()
        override fun onPackagesUnavailable(p: Array<out String>?, u: UserHandle?, r: Boolean) {}
    }

    override fun onStart() {
        super.onStart()
        try { host.startListening() } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        try { host.stopListening() } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (ready && seen != Prefs.version) {
            seen = Prefs.version
            edge()
            if (Apps.iconVersion != Prefs.iconVersion) reload() else refresh()
        }
        for (k in InfoCard.live) k.invalidate()
        showBadges()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        if (dragState == 2) cancelDrag()
        dragState = 0
    }

    override fun onDestroy() {
        getSystemService(LauncherApps::class.java).unregisterCallback(appsCb)
        unregisterReceiver(tick)
        Badges.listener = null
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i)
        if (i?.action != Intent.ACTION_MAIN) return
        val busy = layers.isNotEmpty() || editing
        val main = pager.current == homeStart
        closeAll()
        edit(false)
        if (!busy && resumed && main) gesture("gHome", 0)
        else if (!busy && resumed) pager.snap(homeStart) else if (!resumed) pager.jump(homeStart)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            layers.isNotEmpty() -> close(layers.last())
            editing -> edit(false)
            else -> pager.snap(homeStart)
        }
    }

    // ---------- kupakia na kuchora ----------

    private fun reload() {
        Apps.load(this) {
            if (!Apps.loaded || isDestroyed) return@load
            if (dragState == 2) { reloadSoon(); return@load }
            refresh()
        }
    }

    private fun refresh() {
        Apps.hidden = Prefs.set("hidden")
        if (!Layout.exists) Apps.firstLayout(this)
        Layout.load()
        Apps.addNew()
        Layout.clean(Apps.visible.map { it.key }.toSet())
        Layout.save()
        val first = !ready
        ready = true
        seen = Prefs.version
        buildEditBar()
        rebuild(true)
        if (first) {
            pager.jump(homeStart)
            content.alpha = 0f
            content.animate().alpha(1f).setDuration(Prefs.ms(250)).start()
            if (!isDefault() && !Prefs.b("asked", false)) { Prefs.put("asked", true); seen = Prefs.version; welcome() }
        }
    }

    /** Huchora kurasa zote upya kutoka kwenye Layout. */
    fun rebuild(full: Boolean = false) {
        if (!ready) return
        val rel = pager.current - homeStart
        val dockH = dockHeight
        val dockBottom = maxOf(bottom, 6.dp) + 6.dp
        (dockBox.layoutParams as FrameLayout.LayoutParams).let {
            it.height = dockH
            it.setMargins(Prefs.dockSide.dp, 0, Prefs.dockSide.dp, dockBottom)
            dockBox.layoutParams = it
        }
        dockBox.background = if (Prefs.dockGlass) dockBack() else null
        (dots.layoutParams as FrameLayout.LayoutParams).let {
            it.setMargins(0, 0, 0, dockBottom + dockH + 4.dp)
            dots.layoutParams = it
        }
        (editBar.layoutParams as FrameLayout.LayoutParams).let {
            it.setMargins(14.dp, top + 4.dp, 14.dp, 0)
            editBar.layoutParams = it
        }
        shade.top0 = top
        shade.bottom0 = bottom
        shade.invalidate()
        pager.loop = Prefs.loop
        steps = 0
        bar?.let { content.removeView(it) }
        bar = null
        if (Prefs.homeSearch != 0) {
            val s = searchPill(this, L("Tafuta"))
            val up = Prefs.homeSearch == 1
            s.background = rounded(0x73202228, 16f, 0x30FFFFFF)
            content.addView(s, fp(MATCH, 46.dp, if (up) Gravity.TOP else Gravity.BOTTOM, 18.dp, if (up) top + 8.dp else 0, 18.dp, if (up) 0 else dockBottom + dockH + 26.dp))
            if (editing) s.visibility = View.GONE
            bar = s
        }
        if (full) {
            todayPage = if (Prefs.today) buildToday(this) else null
        }
        pager.removeAllViews()
        todayPage?.let { pager.addView(it) }
        for (p in Layout.pages) pager.addView(makePage(p, dockBottom + dockH + 26.dp + (if (Prefs.homeSearch == 2) 54.dp else 0)))

        dockBox.removeAllViews()
        val d = CellPage(this, Prefs.dockMax, 1, true)
        d.padX = 6.dp
        for (it in Layout.dock) d.addView(makeCell(it, Prefs.dockLabels, dockPx, Prefs.dockText))
        dockBox.addView(d, fp(MATCH, MATCH))
        dock = d

        pager.current = (rel + homeStart).coerceIn(0, pager.childCount - 1)
        pager.requestLayout()
        if (pager.width > 0) pager.jump(pager.current)
        showBadges()
        if (editing) wiggle()
    }

    /** Wakati wa kuhariri, kurasa hushuka kidogo kuacha nafasi ya vitufe vya juu. */
    private val padTop get() = top + maxOf(Prefs.homePadY.dp, if (editing) 50.dp else if (Prefs.homeSearch == 1) 62.dp else 0)

    private fun makePage(p: MutableList<Item>, padB: Int): CellPage {
        val v = CellPage(this, Prefs.cols, Prefs.rows)
        v.padX = Prefs.homePadX.dp
        v.padTop = padTop
        v.padBottom = padB
        for (it in p) v.addView(makeCell(it, Prefs.labels, iconPx, Prefs.homeText))
        return v
    }

    private fun makeCell(it: Item, label: Boolean, size: Int, sp: Int): View {
        val v: View = when (it.type) {
            Item.APP, Item.FOLDER -> {
                val a = Apps[it.key]
                val name = if (it.type == Item.FOLDER) L(it.title) else a?.label ?: ""
                val c = CellView(this, if (it.type == Item.FOLDER) Icons.folder(it.apps) else a?.icon, name, label, size, Prefs.darkText, sp, Prefs.homeSlide)
                c.onMinus = { removeItem(it) }
                c.setOnClickListener { _ ->
                    if (it.type == Item.FOLDER) openFolder(it)
                    else if (!editing && a != null) Apps.launch(this, a, c)
                }
                c.setOnLongClickListener { _ -> press(c, it, null); true }
                c
            }
            Item.CARD -> {
                val k = InfoCard(this, it.key)
                val b = Boxed(this, k, true)
                b.onTap = { k.tapped() }
                b
            }
            else -> Boxed(this, widgetView(it), true)
        }
        if (v is Boxed) {
            v.onMinus = { removeItem(it) }
            v.onHold = { press(v, it, null) }
        }
        v.tag = it
        return v
    }

    private fun widgetView(it: Item): View {
        val info = awm.getAppWidgetInfo(it.widgetId)
        if (info == null) {
            val t = text(this, L("Widget haipatikani"), 13f)
            t.gravity = Gravity.CENTER
            t.background = glass(22f)
            return t
        }
        val v = widgetViews.getOrPut(it.widgetId) {
            val h = host.createView(applicationContext, it.widgetId, info)
            h.setAppWidget(it.widgetId, info)
            h.setPadding(0, 0, 0, 0)
            h
        }
        val w = (resources.displayMetrics.widthPixels - 2 * Prefs.homePadX.dp) / Prefs.cols * it.w - 14.dp
        val h = (resources.displayMetrics.heightPixels - top - bottom - dockHeight - 60.dp) / Prefs.rows * it.h - 14.dp
        val dw = (w / density).toInt()
        val dh = (h / density).toInt()
        @Suppress("DEPRECATION")
        try { v.updateAppWidgetSize(null, dw, dh, dw, dh) } catch (_: Exception) {}
        return v
    }

    private var steps = 0

    private fun scrolled(p: Float) {
        val hs = homeStart
        val n = Layout.pages.size
        dots.set(n, p - hs)
        // dock na vidoti hufifia kwenye "Leo"
        var a = 1f
        if (todayPage != null) a = minOf(a, p.coerceIn(0f, 1f))
        dockBox.alpha = a
        dots.alpha = a
        bar?.alpha = a
        if (!editing) bar?.visibility = if (a < .02f) View.INVISIBLE else View.VISIBLE
        dockBox.translationY = (1 - a) * 60.dp
        dockBox.visibility = if (a < .02f || !Prefs.dockOn) View.INVISIBLE else View.VISIBLE
        if (Prefs.parallax && pager.childCount > 1) try {
            val wm = android.app.WallpaperManager.getInstance(this)
            if (steps != pager.childCount) { steps = pager.childCount; wm.setWallpaperOffsetSteps(1f / (steps - 1), 0f) }
            wm.setWallpaperOffsets(root.windowToken, (p / (pager.childCount - 1)).coerceIn(0f, 1f), .5f)
        } catch (_: Exception) {}
    }

    private fun cells(f: (View, Item) -> Unit) {
        val ps = ArrayList<CellPage>()
        for (n in 0 until pager.childCount) (pager.getChildAt(n) as? CellPage)?.let { ps.add(it) }
        dock?.let { ps.add(it) }
        for (p in ps) for (n in 0 until p.childCount) f(p.getChildAt(n), p.getChildAt(n).tag as Item)
    }

    fun badgeOf(it: Item): Int =
        if (it.type == Item.FOLDER) it.apps.mapNotNull { k -> Apps[k]?.pkg }.distinct().sumOf { p -> Badges.of(p) }
        else Apps[it.key]?.let { a -> Badges.of(a.pkg) } ?: 0

    private fun showBadges() = cells { v, it -> if (v is CellView) v.badge = badgeOf(it) }

    // ---------- kuhariri ----------

    private fun buildEditBar() {
        editBar.removeAllViews()
        fun pill(s: String, f: () -> Unit): TextView {
            val t = text(this, s, 14f, bold = true)
            t.gravity = Gravity.CENTER
            t.setPadding(14.dp, 0, 14.dp, 0)
            t.background = rounded(0x99303338.toInt(), 18f, 0x30FFFFFF)
            t.setOnClickListener { f() }
            return t
        }
        editBar.addView(pill("+ Widget") { widgetPicker(this) }, lp(WRAP, 36.dp))
        editBar.addView(pill(L("Mandhari")) { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "themes")) }, lp(WRAP, 36.dp, l = 8.dp))
        editBar.addView(pill(L("Mipangilio")) { openSettings() }, lp(WRAP, 36.dp, l = 8.dp))
        editBar.addView(View(this), lp(0, 1, 1f))
        editBar.addView(pill(L("Tayari")) { edit(false) }, lp(WRAP, 36.dp))
        editBar.visibility = if (editing) View.VISIBLE else View.GONE
    }

    fun edit(on: Boolean) {
        if (editing == on) return
        editing = on
        editBar.visibility = if (on) View.VISIBLE else View.GONE
        bar?.visibility = if (on) View.GONE else View.VISIBLE
        if (!on) {
            if (Layout.prune()) rebuild()
            Layout.save()
        }
        for (n in 0 until pager.childCount) (pager.getChildAt(n) as? CellPage)?.let { it.padTop = padTop; it.requestLayout() }
        wiggle()
    }

    private fun wiggle() = cells { v, _ ->
        if (v is CellView) v.editing = editing
        if (v is Boxed) v.editing = editing
        jiggle(v, editing)
    }

    fun removeItem(it: Item) {
        closeUndo()
        Layout.save()
        val before = Prefs.s("layout", "")
        Layout.remove(it)
        Layout.save()
        rebuild()
        val wid = if (it.type == Item.WIDGET) it.widgetId else 0
        val gone = { if (wid != 0) { host.deleteAppWidgetId(wid); widgetViews.remove(wid) } }
        if (!Prefs.undo) { gone(); if (it.small) toast(L("Imetolewa Home. App bado ipo kwenye orodha ya app zote.")); return }
        val r = row(this)
        r.background = rounded(0xF21C1E24.toInt(), 16f)
        r.setPadding(18.dp, 0, 8.dp, 0)
        r.elevation = 8f.dp
        r.addView(text(this, L("Imeondolewa Home"), 15f), lp(0, WRAP, 1f))
        val b = text(this, L("Rudisha"), 15f, 0xFF9DBBFF.toInt(), true)
        b.gravity = Gravity.CENTER
        b.setPadding(16.dp, 0, 16.dp, 0)
        b.setOnClickListener {
            undoGone = null
            closeUndo()
            val v = Prefs.version
            Prefs.put("layout", before)
            Prefs.version = v
            Layout.load()
            rebuild()
        }
        r.addView(b, lp(WRAP, MATCH))
        undoGone = gone
        undoBar = r
        root.addView(r, fp(MATCH, 50.dp, Gravity.BOTTOM, 16.dp, 0, 16.dp, bottom + dockHeight + 36.dp))
        ui.postDelayed(undoJob, 5000)
    }

    private var undoBar: View? = null
    private var undoGone: (() -> Unit)? = null
    private val undoJob = Runnable { closeUndo() }
    private fun closeUndo() {
        ui.removeCallbacks(undoJob)
        undoBar?.let { root.removeView(it) }
        undoBar = null
        undoGone?.invoke()
        undoGone = null
    }

    // ---------- kubonyeza kwa muda na kuburuta ----------

    /** 0 hakuna, 1 menyu imefunguka na kidole bado kipo, 2 inaburutwa */
    var dragState = 0
    private var dragItem: Item? = null
    private var dragFolder: Item? = null
    private var dragView: View? = null
    private var ghost: ImageView? = null
    private var px = 0f
    private var py = 0f
    private var edgeDir = 0
    private var hoverView: CellView? = null

    /** `folder` = folda ambayo app imetoka, kama ipo. */
    fun press(v: View, it: Item, folder: Item?) {
        if (dragState != 0) return
        dragItem = it
        dragFolder = folder
        dragView = v
        px = root.tx
        py = root.ty
        dragState = 1
        if (editing && !it.small || !editing) itemMenu(v, it, folder)
    }

    fun dragEvent(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (dragState == 1 && hypot(e.x - px, e.y - py) > 12.dp) {
                    if (Prefs.locked) { dragState = 0; return }
                    startDrag()
                }
                if (dragState == 2) moveDrag(e.x, e.y)
            }
            MotionEvent.ACTION_UP -> { if (dragState == 2) drop(e.x, e.y); dragState = 0 }
            MotionEvent.ACTION_CANCEL -> { if (dragState == 2) cancelDrag(); dragState = 0 }
        }
    }

    private fun startDrag() {
        val v = dragView ?: return
        val pos = IntArray(2)
        val rp = IntArray(2)
        v.getLocationInWindow(pos)
        root.getLocationInWindow(rp)
        jiggle(v, false)
        val bmp = snapshot(v)
        closeAll()
        dragState = 2
        if (!editing) edit(true)
        val g = ImageView(this)
        g.setImageBitmap(bmp)
        root.addView(g, fp(bmp.width, bmp.height))
        g.translationX = (pos[0] - rp[0]).toFloat()
        g.translationY = (pos[1] - rp[1]).toFloat()
        g.animate().scaleX(1.1f).scaleY(1.1f).alpha(.92f).setDuration(Prefs.ms(120)).start()
        ghost = g
        px -= g.translationX
        py -= g.translationY
        jiggle(v, false)
        v.visibility = View.INVISIBLE
        if (Prefs.dropTargets) showTargets()
        // app iliyotoka kwenye orodha au folda: rudi kwenye ukurasa wa Home
        if (pager.current < homeStart) pager.snap(homeStart)
        if (pager.current >= homeStart + Layout.pages.size) pager.snap(homeStart + Layout.pages.size - 1)
    }

    fun snapshot(v: View): Bitmap {
        val b = Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val was = (v as? CellView)?.editing ?: false
        if (v is CellView) v.editing = false
        v.draw(Canvas(b))
        if (v is CellView) v.editing = was
        return b
    }

    private val edgeJob: Runnable = Runnable { turnPage() }

    private fun turnPage() {
        if (dragState != 2 || edgeDir == 0) return
        val last = homeStart + Layout.pages.size - 1
        val to = pager.current + edgeDir
        if (to < homeStart) return
        if (to > last) {
            if (Layout.pages.last().none { it !== dragItem }) return
            Layout.pages.add(ArrayList())
            val np = makePage(Layout.pages.last(), (pager.getChildAt(homeStart) as CellPage).padBottom)
            pager.addView(np, homeStart + Layout.pages.size - 1)
            ui.post { if (dragState == 2) pager.snap(homeStart + Layout.pages.size - 1) }
        } else pager.snap(to)
        ui.postDelayed(edgeJob, 900)
    }

    private fun moveDrag(x: Float, y: Float) {
        val g = ghost ?: return
        g.translationX = x - px
        g.translationY = y - py
        val d = if (x < 22.dp) -1 else if (x > root.width - 22.dp) 1 else 0
        if (d != edgeDir) {
            edgeDir = d
            ui.removeCallbacks(edgeJob)
            if (d != 0) ui.postDelayed(edgeJob, 450)
        }
        val h = if (dragItem?.type == Item.APP) mergeTarget(x, y) else null
        if (h !== hoverView) { hoverView?.hover(false); hoverView = h; h?.hover(true) }
    }

    private fun overDock(y: Float) = Prefs.dockOn && y > dockBox.top - 6.dp && dragItem?.small == true

    /** Ikoni iliyo chini ya kidole karibu na katikati: kuachia hapo hutengeneza folda. */
    private fun mergeTarget(x: Float, y: Float): CellView? {
        val onDock = overDock(y)
        val p = (if (onDock) dock else pager.getChildAt(pager.current) as? CellPage) ?: return null
        val lx = if (onDock) x - dockBox.left else x
        val ly = if (onDock) y - dockBox.top else y
        for (n in 0 until p.childCount) {
            val v = p.getChildAt(n) as? CellView ?: continue
            if (v.tag === dragItem) continue
            val r = v.iconRect
            if (hypot(lx - (v.left + r.centerX()), ly - (v.top + r.centerY())) < (r.right - r.left) * .42f) return v
        }
        return null
    }

    private var targets: LinearLayout? = null

    private fun showTargets() {
        val it = dragItem ?: return
        val r = row(this)
        val names = if (it.type == Item.APP) listOf(L("Ondoa"), L("Taarifa"), L("Futa app")) else listOf(L("Ondoa"))
        for ((n, s) in names.withIndex()) {
            val t = text(this, s, 14f, bold = true)
            t.gravity = Gravity.CENTER
            t.background = rounded(if (n == 1) 0xE62A50A8.toInt() else 0xE6D7232A.toInt(), 20f)
            r.addView(t, lp(0, 44.dp, 1f, l = if (n > 0) 8.dp else 0))
        }
        editBar.visibility = View.INVISIBLE
        root.addView(r, fp(MATCH, 44.dp, Gravity.TOP, 14.dp, top + 2.dp, 14.dp, 0))
        targets = r
    }

    /** Hurudisha true kama ikoni imeachiwa kwenye eneo la juu. */
    private fun dropTarget(it: Item, folder: Item?, x: Float, y: Float): Boolean {
        val r = targets ?: return false
        if (y > top + 50.dp) return false
        val n = (x / root.width * r.childCount).toInt().coerceIn(0, r.childCount - 1)
        endDrag()
        val a = Apps[it.key]
        when (n) {
            0 -> if (folder != null) { folder.apps.remove(it.key); Layout.shrink(folder); Layout.save(); rebuild() }
                else if (Layout.ownerOf(it) != null) removeItem(it) else rebuild()
            1 -> { rebuild(); if (a != null) info(a) }
            2 -> { rebuild(); if (a != null) { if (a.system) toast(L("App ya simu haiwezi kufutwa")) else uninstall(a) } }
        }
        return true
    }

    private fun info(a: AppInfo) {
        try { getSystemService(LauncherApps::class.java).startAppDetailsActivity(a.comp, a.user, null, null) } catch (_: Exception) {}
    }

    private fun uninstall(a: AppInfo) =
        Apps.open(this, Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)).putExtra(Intent.EXTRA_USER, a.user))

    private fun endDrag() {
        targets?.let { root.removeView(it); editBar.visibility = if (editing) View.VISIBLE else View.GONE }
        targets = null
        ui.removeCallbacks(edgeJob)
        edgeDir = 0
        hoverView?.hover(false)
        hoverView = null
        ghost?.let { root.removeView(it) }
        ghost = null
        dragView = null
        dragItem = null
        dragFolder = null
        dragState = 0
    }

    private fun cancelDrag() {
        endDrag()
        rebuild()
    }

    private fun drop(x: Float, y: Float) {
        val it = dragItem
        val folder = dragFolder
        if (it == null) { cancelDrag(); return }
        if (dropTarget(it, folder, x, y)) return
        val target = if (it.type == Item.APP) mergeTarget(x, y)?.tag as? Item else null
        val src = if (folder == null) Layout.ownerOf(it) else null
        var ok = false
        if (target != null && target !== folder && it.key !in target.apps && it.key != target.key) {
            src?.remove(it)
            if (target.type == Item.APP) {
                target.title = folderName(target.key, it.key)
                target.apps.add(target.key)
                target.type = Item.FOLDER
                target.key = ""
            }
            target.apps.add(it.key)
            ok = true
        } else if (overDock(y)) ok = dropDock(it, src, x - dockBox.left)
        else (pager.getChildAt(pager.current) as? CellPage)?.let { p -> ok = dropPage(it, src, p, x, y) }

        if (ok && folder != null) {
            folder.apps.remove(it.key)
            Layout.shrink(folder)
        }
        if (!ok) toast(L("Hakuna nafasi hapa"))
        Layout.renumberDock()
        Layout.save()
        endDrag()
        rebuild()
    }

    private fun folderName(a: String, b: String): String {
        val x = Apps[a]?.category
        val y = Apps[b]?.category
        return if (x == y || y == null) x ?: "Folda" else if (x == null || x == "Zana") y else x
    }

    private fun dropDock(it: Item, src: MutableList<Item>?, x: Float): Boolean {
        val d = dock ?: return false
        val at = d.col(x).toInt()
        if (src === Layout.dock) {
            src.remove(it)
            src.add(at.coerceIn(0, src.size), it)
            return true
        }
        if (Layout.dock.size >= Prefs.dockMax) {
            // dock imejaa: badilishana na iliyopo, kama kinachoburutwa kimetoka kwenye ukurasa
            val old = Layout.dock.getOrNull(at.coerceIn(0, Layout.dock.size - 1)) ?: return false
            if (src == null) return false
            val n = Layout.dock.indexOf(old)
            Layout.dock[n] = it
            src.remove(it)
            old.x = it.x; old.y = it.y
            src.add(old)
            return true
        }
        src?.remove(it)
        Layout.dock.add(at.coerceIn(0, Layout.dock.size), it)
        return true
    }

    private fun dropPage(it: Item, src: MutableList<Item>?, p: CellPage, x: Float, y: Float): Boolean {
        val page = Layout.pages.getOrNull(pager.current - homeStart) ?: return false
        var cx = p.col(x).toInt()
        var cy = p.rowAt(y).toInt()
        if (!it.small) {
            // widget: tumia kona ya juu kushoto ya picha inayoburutwa
            cx = Math.round(p.col(x - px))
            cy = Math.round(p.rowAt(y - py))
        }
        cx = cx.coerceIn(0, (Prefs.cols - it.w).coerceAtLeast(0))
        cy = cy.coerceIn(0, (Prefs.rows - it.h).coerceAtLeast(0))
        if (!Layout.free(page, cx, cy, it.w, it.h, it)) {
            val there = page.filter { o -> o !== it && o.hits(cx, cy, it.w, it.h) }
            if (it.small && there.size == 1 && there[0].small && src != null && src !== Layout.dock) {
                // badilishana nafasi
                val o = there[0]
                page.remove(o)
                src.remove(it)
                o.x = it.x; o.y = it.y
                src.add(o)
            } else {
                val s = Layout.spot(page, it.w, it.h, it, cx, cy) ?: return false
                cx = s.first; cy = s.second
                src?.remove(it)
            }
        } else src?.remove(it)
        it.x = cx
        it.y = cy
        page.add(it)
        return true
    }

    // ---------- menyu ----------

    private fun itemMenu(v: View, it: Item, folder: Item?) {
        val rows = ArrayList<MenuRow>()
        val a = if (it.type == Item.APP) Apps[it.key] else null
        val onHome = Layout.ownerOf(it) != null
        if (a != null && Prefs.menuShortcuts) {
            for (s in shortcuts(a)) {
                val la = getSystemService(LauncherApps::class.java)
                val ic = try { la.getShortcutIconDrawable(s, resources.displayMetrics.densityDpi) } catch (_: Exception) { null }
                rows.add(MenuRow((s.shortLabel ?: s.id).toString(), ic) {
                    try { la.startShortcut(s, null, null) } catch (_: Exception) { toast(L("Imeshindikana kufungua")) }
                })
            }
        }
        if (it.type == Item.FOLDER) {
            rows.add(MenuRow(L("Fungua folda")) { openFolder(it) })
            rows.add(MenuRow(L("Badili jina")) { ask(L("Jina la folda"), L(it.title)) { s -> it.title = s; Layout.save(); rebuild() } })
        }
        if (!it.small && !Prefs.locked) {
            fun size(dw: Int, dh: Int) {
                val page = Layout.ownerOf(it) ?: return
                val w = it.w + dw
                val h = it.h + dh
                if (w < 1 || h < 1) return
                if (Layout.free(page, it.x, it.y, w, h, it)) { it.w = w; it.h = h }
                else {
                    val s = Layout.spot(page, w, h, it, it.x, it.y)
                    if (s == null) { toast(L("Hakuna nafasi ya kutosha kwenye ukurasa huu")); return }
                    it.x = s.first; it.y = s.second; it.w = w; it.h = h
                }
                Layout.save()
                rebuild()
            }
            rows.add(MenuRow(L("Ongeza upana")) { size(1, 0) })
            rows.add(MenuRow(L("Punguza upana")) { size(-1, 0) })
            rows.add(MenuRow(L("Ongeza urefu")) { size(0, 1) })
            rows.add(MenuRow(L("Punguza urefu")) { size(0, -1) })
        }
        if (a != null) {
            if (folder != null && !Prefs.locked) rows.add(MenuRow(L("Toa kwenye folda")) {
                folder.apps.remove(it.key)
                Layout.shrink(folder)
                Layout.add(Item(Item.APP, it.key), (pager.current - homeStart).coerceIn(0, Layout.pages.size - 1))
                Layout.save(); closeAll(); rebuild()
            })
            if (!Layout.has(a.key)) rows.add(MenuRow(L("Weka Home")) {
                val n = Layout.add(Item(Item.APP, a.key), (pager.current - homeStart).coerceIn(0, Layout.pages.size - 1))
                Layout.save(); closeAll(); rebuild(); pager.snap(homeStart + n)
            })
            rows.add(MenuRow(L("Badili jina")) {
                ask(L("Jina la app (acha wazi kurudisha la asili)"), a.label) { s ->
                    if (s == "" || s == a.realLabel) Prefs.remove("name:" + a.key) else Prefs.put("name:" + a.key, s)
                    seen = Prefs.version; closeAll(); rebuild(true)
                }
            })
            rows.add(MenuRow(L("Ficha app")) {
                Apps.hidden.add(a.key)
                Prefs.putSet("hidden", Apps.hidden)
                toast(L("Imefichwa. Utaipata: Mipangilio, Programu zilizofichwa"))
                closeAll(); refresh()
            })
            rows.add(MenuRow(L("Taarifa za app")) {
                try { getSystemService(LauncherApps::class.java).startAppDetailsActivity(a.comp, a.user, null, null) } catch (_: Exception) {}
            })
        }
        if (onHome && !Prefs.locked) {
            rows.add(MenuRow(L("Panga skrini")) { edit(true) })
            rows.add(MenuRow(if (it.small) L("Toa Home") else L("Ondoa"), danger = true) { removeItem(it) })
        }
        if (a != null && !a.system) rows.add(MenuRow(L("Futa app kwenye simu"), danger = true) {
            Apps.open(this, Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)).putExtra(Intent.EXTRA_USER, a.user))
        })
        popup(v, rows)
    }

    private fun shortcuts(a: AppInfo): List<ShortcutInfo> {
        return try {
            val la = getSystemService(LauncherApps::class.java)
            if (!la.hasShortcutHostPermission()) return emptyList()
            val q = LauncherApps.ShortcutQuery()
            q.setPackage(a.pkg)
            q.setActivity(a.comp)
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
            (la.getShortcuts(q, a.user) ?: emptyList()).filter { it.isEnabled }
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank })).take(4)
        } catch (_: Exception) { emptyList() }
    }

    private fun popup(v: View, rows: List<MenuRow>) {
        val layer = FrameLayout(this)
        layer.setBackgroundColor(0x40000000)
        layer.setOnClickListener { close(layer) }
        val pos = IntArray(2)
        val rp = IntArray(2)
        v.getLocationInWindow(pos)
        root.getLocationInWindow(rp)
        val vx = pos[0] - rp[0]
        val vy = pos[1] - rp[1]
        val copy = ImageView(this)
        copy.setImageBitmap(snapshot(v))
        layer.addView(copy, fp(v.width, v.height, l = vx, t = vy))
        copy.animate().scaleX(1.06f).scaleY(1.06f).setDuration(Prefs.ms(160)).start()

        val box = column(this)
        rows.forEachIndexed { n, r ->
            if (n > 0) { val s = View(this); s.setBackgroundColor(0x22000000); box.addView(s, lp(MATCH, 1)) }
            val l = row(this)
            l.setPadding(16.dp, 0, 12.dp, 0)
            l.addView(text(this, r.label, 16f, if (r.danger) 0xFFD7232A.toInt() else 0xFF16181D.toInt()).also { it.maxLines = 1 }, lp(0, WRAP, 1f))
            if (r.icon != null) { val i = ImageView(this); i.setImageDrawable(r.icon); l.addView(i, lp(24.dp, 24.dp)) }
            l.background = ripple()
            l.setOnClickListener { close(layer); r.act() }
            box.addView(l, lp(MATCH, 46.dp))
        }
        val sc = ScrollView(this)
        sc.isVerticalScrollBarEnabled = false
        sc.addView(box)
        sc.background = rounded(0xF2F6F7FA.toInt(), 16f)
        sc.clipToOutline = true
        sc.elevation = 12f.dp
        val w = 250.dp
        val rh = root.height
        val below = rh - bottom - (vy + v.height) - 12.dp
        val above = vy - top - 12.dp
        val want = rows.size * 47.dp
        val down = below >= want || below >= above
        val mh = minOf(want, if (down) below else above).coerceAtLeast(100.dp)
        val x = (vx + v.width / 2 - w / 2).coerceIn(12.dp, (root.width - w - 12.dp).coerceAtLeast(12.dp))
        layer.addView(sc, fp(w, mh, l = x, t = if (down) vy + v.height + 4.dp else vy - mh - 4.dp))
        sc.pivotX = (vx + v.width / 2 - x).toFloat()
        sc.pivotY = if (down) 0f else mh.toFloat()
        sc.scaleX = .3f; sc.scaleY = .3f; sc.alpha = 0f
        sc.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Prefs.ms(220)).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        show(layer)
    }

    private fun homeMenu() = popup(dots, listOf(
        MenuRow(L("Mandhari")) { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "themes")) },
        MenuRow(L("Mipangilio ya Mac Home")) { openSettings() }
    ))

    fun ripple(): android.graphics.drawable.Drawable {
        val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        val d = a.getDrawable(0)!!
        a.recycle()
        return d
    }

    fun ask(title: String, now: String, ok: (String) -> Unit) {
        val e = EditText(this)
        e.setText(now)
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        e.setSelection(e.text.length)
        val f = FrameLayout(this)
        f.setPadding(22.dp, 8.dp, 22.dp, 0)
        f.addView(e)
        AlertDialog.Builder(this).setTitle(title).setView(f)
            .setPositiveButton(L("Hifadhi")) { _, _ -> ok(e.text.toString().trim()) }
            .setNegativeButton(L("Ghairi"), null).show()
    }

    // ---------- tabaka za juu ----------

    /** Tabaka lililo chini ya jingine hufifishwa ili lisichanganyike na la juu. */
    private fun dim(v: View, on: Boolean) {
        Slide.hold = on
        if (Build.VERSION.SDK_INT >= 31 && Prefs.blur)
            v.setRenderEffect(if (on) RenderEffect.createBlurEffect(22f.dp, 22f.dp, Shader.TileMode.CLAMP) else null)
        else (v as? ViewGroup)?.let { for (n in 0 until it.childCount) it.getChildAt(n).alpha = if (on) .12f else 1f }
    }

    fun show(v: View) {
        layers.lastOrNull()?.let { dim(it, true) }
        layers.add(v)
        v.alpha = 0f
        root.addView(v, fp(MATCH, MATCH))
        v.animate().alpha(1f).setDuration(Prefs.ms(180)).start()
        blur(true)
    }

    fun close(v: View) {
        if (!layers.remove(v)) return
        layers.lastOrNull()?.let { dim(it, false) }
        hideKeyboard()
        v.animate().alpha(0f).setDuration(Prefs.ms(150)).withEndAction { root.removeView(v) }.start()
        if (layers.isEmpty()) blur(false)
    }

    fun closeAll() { for (l in layers.toList()) close(l) }

    private fun blur(on: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        val go = on && Prefs.blur
        content.setRenderEffect(if (go) RenderEffect.createBlurEffect(22f.dp, 22f.dp, Shader.TileMode.CLAMP) else null)
        try { window.setBackgroundBlurRadius(if (go) 60.dp else 0) } catch (_: Exception) {}
    }

    fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    fun gesture(key: String, def: Int) {
        val n = Prefs.i(key, def)
        if (n == 7) Apps[Prefs.s(key + "App", "")]?.let { Apps.launch(this, it, null) } else act(n)
    }

    /** Vitendo vya ishara. Namba hizi ndizo zinazohifadhiwa kwenye mipangilio. */
    fun act(n: Int) {
        when (n) {
            1 -> openDrawer(this)
            2 -> openSearch(this)
            3 -> if (!LockService.notifications(this)) toast(L("Simu haijaruhusu kufungua arifa"))
            4 -> lock()
            5 -> openSettings()
            6 -> pager.snap(0)
            8 -> torch(this, null)
            9 -> if (!LockService.quick(this)) toast(L("Simu haijaruhusu kufungua hii"))
            10 -> if (!LockService.recents()) needAccess()
        }
    }

    private fun needAccess() {
        AlertDialog.Builder(this).setTitle("Mac Home Lock")
            .setMessage(L("Kitendo hiki kinahitaji kuwasha \"Mac Home Lock\" kwenye Accessibility. Haisomi chochote kwenye skrini yako."))
            .setPositiveButton(L("Fungua")) { _, _ -> Apps.open(this, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton(L("Sio sasa"), null).show()
    }

    fun lock() {
        if (LockService.lock()) return
        if (Build.VERSION.SDK_INT < 28) { toast(L("Kufunga skrini kunahitaji Android 9 au zaidi")); return }
        AlertDialog.Builder(this).setTitle(L("Kufunga skrini"))
            .setMessage(L("Ili Mac Home ifunge skrini, washa \"Mac Home Lock\" kwenye Accessibility. Haisomi chochote kwenye skrini yako."))
            .setPositiveButton(L("Fungua")) { _, _ -> Apps.open(this, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton(L("Sio sasa"), null).show()
    }

    // ---------- folda ----------

    fun openFolder(f: Item) = appPanel(L(f.title).ifEmpty { L("Folda") }, f.apps.toList(), f)

    fun appPanel(title: String, keys: List<String>, folder: Item?) {
        val layer = FrameLayout(this)
        layer.setBackgroundColor(0x59000000)
        layer.setOnClickListener { close(layer) }
        val t: TextView = if (folder != null) {
            val e = EditText(this)
            e.background = null
            e.setSingleLine()
            e.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            e.setText(title)
            e.addTextChangedListener(watch { s -> folder.title = s; Layout.save() })
            e.setOnEditorActionListener { _, _, _ -> hideKeyboard(); e.clearFocus(); true }
            e.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { if (e.text.toString() != title && dragState != 2) rebuild() }
            })
            e
        } else text(this, title, 30f)
        t.textSize = 30f
        t.setTextColor(Color.WHITE)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.gravity = Gravity.CENTER

        val full = Prefs.folderFull == 1
        val per = Prefs.folderCols
        val lab = if (Prefs.folderLabels) labelH(Prefs.folderText) else 2.dp
        val ch = folderPx + lab + 20.dp
        val apps = keys.mapNotNull { Apps[it] }
        fun cell(a: AppInfo): CellView {
            val c = CellView(this, a.icon, a.label, Prefs.folderLabels, folderPx, false, Prefs.folderText)
            c.badge = Badges.of(a.pkg)
            c.setOnClickListener { Apps.launch(this, a, c); close(layer) }
            c.setOnLongClickListener { press(c, Item(Item.APP, a.key), folder); true }
            return c
        }
        val rows = ceil(apps.size / per.toFloat()).toInt().coerceAtLeast(1)
        val room = root.height - top - bottom - 200.dp
        val panel = FrameLayout(this)
        panel.background = glass(if (full) 0f else Prefs.folderRadius.toFloat(), Prefs.folderAlpha * 255 / 100)
        panel.clipToOutline = true
        panel.isClickable = true
        var h = minOf(maxOf(rows, 2) * ch + 28.dp, room)
        if (Prefs.folderScroll == 1) {
            // kurasa za kutelezesha pembeni
            val fit = (((if (full) room else minOf(room, 3 * ch + 48.dp)) - 48.dp) / ch).coerceAtLeast(1)
            val each = minOf(rows, fit)
            val pg = Pager(this)
            for (part in apps.chunked(per * each)) {
                val v = CellPage(this, per, each)
                v.padX = 12.dp
                part.forEachIndexed { n, a -> val c = cell(a); c.tag = Item(Item.APP, a.key, x = n % per, y = n / per); v.addView(c) }
                pg.addView(v)
            }
            val ds = Dots(this)
            pg.onScroll = { p -> ds.set(pg.childCount, p) }
            panel.addView(pg, fp(MATCH, each * ch, t = 14.dp))
            if (pg.childCount > 1) panel.addView(ds, fp(MATCH, 20.dp, Gravity.BOTTOM, b = 6.dp))
            h = each * ch + (if (pg.childCount > 1) 42.dp else 28.dp)
        } else {
            val grid = column(this)
            for (r in apps.chunked(per)) {
                val l = row(this)
                for (n in 0 until per) l.addView(r.getOrNull(n)?.let { cell(it) } ?: View(this), lp(0, ch, 1f))
                grid.addView(l, lp(MATCH, ch))
            }
            val sc = ScrollView(this)
            sc.isVerticalScrollBarEnabled = false
            sc.setPadding(12.dp, 14.dp, 12.dp, 14.dp)
            sc.clipToPadding = false
            sc.addView(grid)
            panel.addView(sc, fp(MATCH, MATCH))
        }
        val col = column(this)
        if (Prefs.folderName || folder == null) col.addView(t, lp(MATCH, 60.dp))
        col.addView(panel, if (full) lp(MATCH, 0, 1f, t = 10.dp) else lp(MATCH, h, t = 10.dp))
        if (full) layer.addView(col, fp(MATCH, MATCH, t = top + 20.dp))
        else layer.addView(col, fp(MATCH, WRAP, Gravity.CENTER, 24.dp, 0, 24.dp, 40.dp))
        col.scaleX = .7f; col.scaleY = .7f
        col.animate().scaleX(1f).scaleY(1f).setDuration(Prefs.ms(240)).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        show(layer)
    }

    // ---------- widget ----------

    fun addCard(kind: String) {
        closeAll()
        val n = Layout.add(Item(Item.CARD, kind, w = InfoCard.spanW(kind), h = 2), (pager.current - homeStart).coerceIn(0, Layout.pages.size - 1))
        Layout.save()
        rebuild()
        pager.snap(homeStart + n)
    }

    fun addWidget(p: AppWidgetProviderInfo) {
        closeAll()
        val id = host.allocateAppWidgetId()
        pendingId = id
        if (awm.bindAppWidgetIdIfAllowed(id, p.profile, p.provider, null)) configure(id)
        else try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, p.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, p.profile), BIND)
        } catch (_: Exception) { host.deleteAppWidgetId(id); toast(L("Simu haijaruhusu widget hii")) }
    }

    private fun configure(id: Int) {
        val info = awm.getAppWidgetInfo(id)
        if (info?.configure != null) {
            try { host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIG, null); return } catch (_: Exception) {}
        }
        place(id)
    }

    private fun place(id: Int) {
        val info = awm.getAppWidgetInfo(id) ?: return
        val cellW = (resources.displayMetrics.widthPixels - 2 * Prefs.homePadX.dp) / Prefs.cols
        val cellH = (resources.displayMetrics.heightPixels - top - bottom - dockHeight - 60.dp) / Prefs.rows
        val it = Item(Item.WIDGET, info.provider.flattenToString(), widgetId = id)
        it.w = ceil((info.minWidth + 14.dp) / cellW.toFloat()).toInt().coerceIn(1, Prefs.cols)
        it.h = ceil((info.minHeight + 14.dp) / cellH.toFloat()).toInt().coerceIn(1, Prefs.rows)
        val n = Layout.add(it, (pager.current - homeStart).coerceIn(0, Layout.pages.size - 1))
        Layout.save()
        rebuild()
        pager.snap(homeStart + n)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        if (rq != BIND && rq != CONFIG) return
        val id = d?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId) ?: pendingId
        if (rs != RESULT_OK) { host.deleteAppWidgetId(id); return }
        if (rq == BIND) configure(id) else place(id)
    }

    // ---------- launcher ya kawaida ----------

    fun isDefault(): Boolean = isDefaultHome(this)

    private fun welcome() {
        AlertDialog.Builder(this).setTitle(L("Karibu Mac Home"))
            .setMessage(L("Ifanye kuwa skrini kuu ya simu yako? Unaweza kurudi kwenye ya zamani wakati wowote kwenye mipangilio ya simu."))
            .setPositiveButton(L("Ndiyo")) { _, _ -> askDefault(this) }
            .setNegativeButton(L("Baadaye"), null).show()
    }

    companion object {
        const val BIND = 11
        const val CONFIG = 12
    }
}

fun isDefaultHome(c: Context): Boolean =
    c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName == c.packageName

fun askDefault(a: Activity) {
    if (Build.VERSION.SDK_INT >= 29) {
        val rm = a.getSystemService(RoleManager::class.java)
        if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
            @Suppress("DEPRECATION")
            try { a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 20); return } catch (_: Exception) {}
        }
    }
    Apps.open(a, Intent(Settings.ACTION_HOME_SETTINGS))
}

fun watch(f: (String) -> Unit) = object : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun afterTextChanged(s: android.text.Editable?) = f(s.toString())
}
