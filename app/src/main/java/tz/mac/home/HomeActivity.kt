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
    private lateinit var dots: Dots
    private lateinit var dockBox: FrameLayout
    private lateinit var editBar: LinearLayout
    private var dock: CellPage? = null
    private var todayPage: View? = null
    private var libraryPage: View? = null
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
        pager.onSwipe = { up -> if (!editing) act(Prefs.i(if (up) "gUp" else "gDown", if (up) 1 else 2)) }
        pager.onDouble = { if (!editing) act(Prefs.i("gDouble", 4)) }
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
    private fun edge() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            (if (Prefs.darkText) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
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
        closeAll()
        edit(false)
        if (!busy && resumed) pager.snap(homeStart) else if (!resumed) pager.jump(homeStart)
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
        rebuild(true)
        if (first) {
            pager.jump(homeStart)
            content.alpha = 0f
            content.animate().alpha(1f).setDuration(250).start()
            if (!isDefault() && !Prefs.b("asked", false)) { Prefs.put("asked", true); seen = Prefs.version; welcome() }
        }
    }

    /** Huchora kurasa zote upya kutoka kwenye Layout. */
    fun rebuild(full: Boolean = false) {
        if (!ready) return
        val rel = pager.current - homeStart
        val wasLib = libraryPage != null && pager.current == pager.childCount - 1
        val icon = iconPx
        val dockH = icon + 30.dp
        val dockBottom = maxOf(bottom, 6.dp) + 6.dp
        (dockBox.layoutParams as FrameLayout.LayoutParams).let {
            it.height = dockH
            it.setMargins(12.dp, 0, 12.dp, dockBottom)
            dockBox.layoutParams = it
        }
        dockBox.background = if (Prefs.dockGlass) glass(34f, 0x38) else null
        (dots.layoutParams as FrameLayout.LayoutParams).let {
            it.setMargins(0, 0, 0, dockBottom + dockH + 4.dp)
            dots.layoutParams = it
        }
        (editBar.layoutParams as FrameLayout.LayoutParams).let {
            it.setMargins(14.dp, top + 4.dp, 14.dp, 0)
            editBar.layoutParams = it
        }
        if (full) {
            todayPage = if (Prefs.today) buildToday(this) else null
            libraryPage = if (Prefs.library) buildLibrary(this) else null
        }
        pager.removeAllViews()
        todayPage?.let { pager.addView(it) }
        for (p in Layout.pages) pager.addView(makePage(p, dockBottom + dockH + 26.dp))
        libraryPage?.let { pager.addView(it) }

        dockBox.removeAllViews()
        val d = CellPage(this, Prefs.dockMax, 1, true)
        d.padX = 6.dp
        for (it in Layout.dock) d.addView(makeCell(it, false))
        dockBox.addView(d, fp(MATCH, MATCH))
        dock = d

        pager.current = when {
            wasLib -> pager.childCount - 1
            else -> (rel + homeStart).coerceIn(0, pager.childCount - 1)
        }
        pager.requestLayout()
        if (pager.width > 0) pager.jump(pager.current)
        showBadges()
        if (editing) wiggle()
    }

    /** Wakati wa kuhariri, kurasa hushuka kidogo kuacha nafasi ya vitufe vya juu. */
    private val padTop get() = top + (if (editing) 50 else 12).dp

    private fun makePage(p: MutableList<Item>, padB: Int): CellPage {
        val v = CellPage(this, Prefs.cols, Prefs.rows)
        v.padX = 10.dp
        v.padTop = padTop
        v.padBottom = padB
        for (it in p) v.addView(makeCell(it, Prefs.labels))
        return v
    }

    private fun makeCell(it: Item, label: Boolean): View {
        val v: View = when (it.type) {
            Item.APP, Item.FOLDER -> {
                val a = Apps[it.key]
                val name = if (it.type == Item.FOLDER) it.title else a?.label ?: ""
                val c = CellView(this, if (it.type == Item.FOLDER) Icons.folder(it.apps) else a?.icon, name, label, dark = Prefs.darkText)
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
            val t = text(this, "Widget haipatikani", 13f)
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
        val w = (resources.displayMetrics.widthPixels - 20.dp) / Prefs.cols * it.w - 14.dp
        val h = (resources.displayMetrics.heightPixels - top - bottom - iconPx - 90.dp) / Prefs.rows * it.h - 14.dp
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
        dots.set(n + (if (libraryPage != null) 1 else 0), p - hs)
        // dock na vidoti hufifia kwenye "Leo" na "Maktaba"
        var a = 1f
        if (todayPage != null) a = minOf(a, p.coerceIn(0f, 1f))
        if (libraryPage != null) a = minOf(a, (hs + n - p).coerceIn(0f, 1f))
        dockBox.alpha = a
        dots.alpha = a
        dockBox.translationY = (1 - a) * 60.dp
        dockBox.visibility = if (a < .02f) View.INVISIBLE else View.VISIBLE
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
        fun pill(s: String, f: () -> Unit): TextView {
            val t = text(this, s, 14f, bold = true)
            t.gravity = Gravity.CENTER
            t.setPadding(14.dp, 0, 14.dp, 0)
            t.background = rounded(0x99303338.toInt(), 18f, 0x30FFFFFF)
            t.setOnClickListener { f() }
            return t
        }
        editBar.addView(pill("+ Widget") { widgetPicker(this) }, lp(WRAP, 36.dp))
        editBar.addView(pill("Mandhari") { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "themes")) }, lp(WRAP, 36.dp, l = 8.dp))
        editBar.addView(pill("Mipangilio") { openSettings() }, lp(WRAP, 36.dp, l = 8.dp))
        editBar.addView(View(this), lp(0, 1, 1f))
        editBar.addView(pill("Tayari") { edit(false) }, lp(WRAP, 36.dp))
        editBar.visibility = View.GONE
    }

    fun edit(on: Boolean) {
        if (editing == on) return
        editing = on
        editBar.visibility = if (on) View.VISIBLE else View.GONE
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
        if (it.type == Item.WIDGET) { host.deleteAppWidgetId(it.widgetId); widgetViews.remove(it.widgetId) }
        Layout.remove(it)
        Layout.save()
        rebuild()
        if (it.small) toast("Imetolewa Home. App bado ipo kwenye orodha ya app zote.")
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
        g.animate().scaleX(1.1f).scaleY(1.1f).alpha(.92f).setDuration(120).start()
        ghost = g
        px -= g.translationX
        py -= g.translationY
        jiggle(v, false)
        v.visibility = View.INVISIBLE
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

    private fun overDock(y: Float) = y > dockBox.top - 6.dp && dragItem?.small == true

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
            if (hypot(lx - (v.left + r.centerX()), ly - (v.top + r.centerY())) < v.px * .42f) return v
        }
        return null
    }

    private fun endDrag() {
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
        if (!ok) toast("Hakuna nafasi hapa")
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
        if (a != null) {
            for (s in shortcuts(a)) {
                val la = getSystemService(LauncherApps::class.java)
                val ic = try { la.getShortcutIconDrawable(s, resources.displayMetrics.densityDpi) } catch (_: Exception) { null }
                rows.add(MenuRow((s.shortLabel ?: s.id).toString(), ic) {
                    try { la.startShortcut(s, null, null) } catch (_: Exception) { toast("Imeshindikana kufungua") }
                })
            }
        }
        if (it.type == Item.FOLDER) {
            rows.add(MenuRow("Fungua folda") { openFolder(it) })
            rows.add(MenuRow("Badili jina") { ask("Jina la folda", it.title) { s -> it.title = s; Layout.save(); rebuild() } })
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
                    if (s == null) { toast("Hakuna nafasi ya kutosha kwenye ukurasa huu"); return }
                    it.x = s.first; it.y = s.second; it.w = w; it.h = h
                }
                Layout.save()
                rebuild()
            }
            rows.add(MenuRow("Ongeza upana") { size(1, 0) })
            rows.add(MenuRow("Punguza upana") { size(-1, 0) })
            rows.add(MenuRow("Ongeza urefu") { size(0, 1) })
            rows.add(MenuRow("Punguza urefu") { size(0, -1) })
        }
        if (a != null) {
            if (folder != null && !Prefs.locked) rows.add(MenuRow("Toa kwenye folda") {
                folder.apps.remove(it.key)
                Layout.shrink(folder)
                Layout.add(Item(Item.APP, it.key), (pager.current - homeStart).coerceIn(0, Layout.pages.size - 1))
                Layout.save(); closeAll(); rebuild()
            })
            if (!Layout.has(a.key)) rows.add(MenuRow("Weka Home") {
                val n = Layout.add(Item(Item.APP, a.key), (pager.current - homeStart).coerceIn(0, Layout.pages.size - 1))
                Layout.save(); closeAll(); rebuild(); pager.snap(homeStart + n)
            })
            rows.add(MenuRow("Badili jina") {
                ask("Jina la app (acha wazi kurudisha la asili)", a.label) { s ->
                    if (s == "" || s == a.realLabel) Prefs.remove("name:" + a.key) else Prefs.put("name:" + a.key, s)
                    seen = Prefs.version; closeAll(); rebuild(true)
                }
            })
            rows.add(MenuRow("Ficha app") {
                Apps.hidden.add(a.key)
                Prefs.putSet("hidden", Apps.hidden)
                toast("Imefichwa. Utaipata: Mipangilio, Programu zilizofichwa")
                closeAll(); refresh()
            })
            rows.add(MenuRow("Taarifa za app") {
                try { getSystemService(LauncherApps::class.java).startAppDetailsActivity(a.comp, a.user, null, null) } catch (_: Exception) {}
            })
        }
        if (onHome && !Prefs.locked) {
            rows.add(MenuRow("Panga skrini") { edit(true) })
            rows.add(MenuRow(if (it.small) "Toa Home" else "Ondoa", danger = true) { removeItem(it) })
        }
        if (a != null && !a.system) rows.add(MenuRow("Futa app kwenye simu", danger = true) {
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
        copy.animate().scaleX(1.06f).scaleY(1.06f).setDuration(160).start()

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
        sc.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        show(layer)
    }

    private fun homeMenu() = popup(dots, listOf(
        MenuRow("Mandhari") { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "themes")) },
        MenuRow("Mipangilio ya Mac Home") { openSettings() }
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
            .setPositiveButton("Hifadhi") { _, _ -> ok(e.text.toString().trim()) }
            .setNegativeButton("Ghairi", null).show()
    }

    // ---------- tabaka za juu ----------

    fun show(v: View) {
        layers.add(v)
        v.alpha = 0f
        root.addView(v, fp(MATCH, MATCH))
        v.animate().alpha(1f).setDuration(180).start()
        blur(true)
    }

    fun close(v: View) {
        if (!layers.remove(v)) return
        hideKeyboard()
        v.animate().alpha(0f).setDuration(150).withEndAction { root.removeView(v) }.start()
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

    /** Vitendo vya ishara. Namba hizi ndizo zinazohifadhiwa kwenye mipangilio. */
    fun act(n: Int) {
        when (n) {
            1 -> openDrawer(this)
            2 -> openSearch(this)
            3 -> if (!LockService.notifications(this)) toast("Simu haijaruhusu kufungua arifa")
            4 -> lock()
            5 -> openSettings()
            6 -> pager.snap(0)
        }
    }

    fun lock() {
        if (LockService.lock()) return
        if (Build.VERSION.SDK_INT < 28) { toast("Kufunga skrini kunahitaji Android 9 au zaidi"); return }
        AlertDialog.Builder(this).setTitle("Kufunga skrini")
            .setMessage("Ili Mac Home ifunge skrini, washa \"Mac Home: funga skrini\" kwenye Accessibility. Haisomi chochote kwenye skrini yako.")
            .setPositiveButton("Fungua") { _, _ -> Apps.open(this, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Sio sasa", null).show()
    }

    // ---------- folda ----------

    fun openFolder(f: Item) = appPanel(f.title.ifEmpty { "Folda" }, f.apps.toList(), f)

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

        val per = 3
        val cw = (root.width - 72.dp) / per
        val ch = iconPx + 40.dp
        val grid = column(this)
        val apps = keys.mapNotNull { Apps[it] }
        for (r in apps.chunked(per)) {
            val l = row(this)
            for (a in r) {
                val c = CellView(this, a.icon, a.label, true)
                c.badge = Badges.of(a.pkg)
                c.setOnClickListener { Apps.launch(this, a, c); close(layer) }
                c.setOnLongClickListener { press(c, Item(Item.APP, a.key), folder); true }
                l.addView(c, lp(cw, ch))
            }
            grid.addView(l, lp(MATCH, ch))
        }
        val sc = ScrollView(this)
        sc.isVerticalScrollBarEnabled = false
        sc.setPadding(12.dp, 14.dp, 12.dp, 14.dp)
        sc.clipToPadding = false
        sc.addView(grid)
        sc.background = glass(38f, 0x4D)
        sc.clipToOutline = true
        val rows = ceil(apps.size / per.toFloat()).toInt().coerceAtLeast(1)
        val h = minOf(maxOf(rows, 2) * ch + 28.dp, root.height - top - bottom - 200.dp)
        val col = column(this)
        col.addView(t, lp(MATCH, 60.dp))
        col.addView(sc, lp(MATCH, h, t = 10.dp))
        layer.addView(col, fp(MATCH, WRAP, Gravity.CENTER, 24.dp, 0, 24.dp, 40.dp))
        col.scaleX = .7f; col.scaleY = .7f
        col.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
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
        } catch (_: Exception) { host.deleteAppWidgetId(id); toast("Simu haijaruhusu widget hii") }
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
        val cellW = (resources.displayMetrics.widthPixels - 20.dp) / Prefs.cols
        val cellH = (resources.displayMetrics.heightPixels - top - bottom - iconPx - 90.dp) / Prefs.rows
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
        AlertDialog.Builder(this).setTitle("Karibu Mac Home")
            .setMessage("Ifanye kuwa skrini kuu ya simu yako? Unaweza kurudi kwenye ya zamani wakati wowote kwenye mipangilio ya simu.")
            .setPositiveButton("Ndiyo") { _, _ -> askDefault(this) }
            .setNegativeButton("Baadaye", null).show()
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
