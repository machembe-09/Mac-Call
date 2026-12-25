package tz.mac.home

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Telephony
import android.view.View
import android.widget.Toast
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.text.Collator
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

class AppInfo(
    val key: String,
    val comp: ComponentName,
    val user: UserHandle,
    val realLabel: String,
    val icon: Bitmap,
    val category: String,
    val installed: Long,
    val system: Boolean
) {
    val pkg: String get() = comp.packageName
    val label: String get() = Prefs.s("name:$key", realLabel)
}

object Apps {
    /** Kila app, pamoja na zilizofichwa. */
    var all: List<AppInfo> = emptyList()
    var byKey: Map<String, AppInfo> = emptyMap()
    var hidden: MutableSet<String> = HashSet()
    var loaded = false
    var iconVersion = -1
    val uses = HashMap<String, Int>()
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    val visible: List<AppInfo> get() = all.filter { it.key !in hidden }
    operator fun get(k: String): AppInfo? = byKey[k]

    fun load(c: Context, done: () -> Unit) {
        val ctx = c.applicationContext
        val wanted = Prefs.iconVersion
        worker.execute {
            val list = try { read(ctx) } catch (_: Exception) { null }
            ui.post {
                if (list != null) {
                    all = list
                    byKey = list.associateBy { it.key }
                    iconVersion = wanted
                    loaded = true
                }
                hidden = Prefs.set("hidden")
                loadUses()
                done()
            }
        }
    }

    private fun read(c: Context): List<AppInfo> {
        val la = c.getSystemService(LauncherApps::class.java)
        val um = c.getSystemService(UserManager::class.java)
        val pack = IconPack.load(c, Prefs.pack)
        val out = ArrayList<AppInfo>()
        val dpi = c.resources.displayMetrics.densityDpi
        for (u in um.userProfiles) {
            val serial = um.getSerialNumberForUser(u)
            val acts = try { la.getActivityList(null, u) } catch (_: Exception) { emptyList() }
            for (a in acts) {
                try {
                    val comp = a.componentName
                    val label = a.label.toString()
                    val fromPack = pack?.icon(comp)
                    val d = fromPack ?: a.getIcon(minOf(640, dpi * 3 / 2)) ?: c.packageManager.defaultActivityIcon
                    val bmp = Icons.render(d, fromPack != null)
                    val ai = a.applicationInfo
                    out.add(
                        AppInfo(
                            comp.flattenToString() + "#" + serial, comp, u, label, bmp,
                            category(comp.packageName, ai.category), a.firstInstallTime,
                            ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
                        )
                    )
                } catch (_: Exception) {}
            }
        }
        val col = Collator.getInstance(Locale("sw"))
        return out.sortedWith { x, y -> col.compare(x.label, y.label) }
    }

    fun launch(c: Context, a: AppInfo, v: View?) {
        try {
            val la = c.getSystemService(LauncherApps::class.java)
            var r: Rect? = null
            var opts: android.os.Bundle? = null
            if (v != null) {
                val p = IntArray(2)
                v.getLocationOnScreen(p)
                r = Rect(p[0], p[1], p[0] + v.width, p[1] + v.height)
                opts = when (Prefs.appAnim) {
                    1 -> android.app.ActivityOptions.makeScaleUpAnimation(v, 0, 0, v.width, v.height).toBundle()
                    2 -> android.app.ActivityOptions.makeCustomAnimation(c, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
                    3 -> null
                    4 -> android.app.ActivityOptions.makeCustomAnimation(c, 0, 0).toBundle()
                    else -> android.app.ActivityOptions.makeClipRevealAnimation(v, 0, 0, v.width, v.height).toBundle()
                }
            }
            la.startMainActivity(a.comp, a.user, r, opts)
            uses[a.key] = (uses[a.key] ?: 0) + 1
            saveUses()
        } catch (_: Exception) {
            Toast.makeText(c, L("Imeshindikana kufungua") + ": " + a.label, Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadUses() {
        if (uses.isNotEmpty()) return
        try {
            val o = JSONObject(Prefs.s("uses", "{}"))
            for (k in o.keys()) uses[k] = o.getInt(k)
        } catch (_: Exception) {}
    }

    private fun saveUses() {
        val o = JSONObject()
        for ((k, n) in uses) o.put(k, n)
        val v = Prefs.version
        Prefs.put("uses", o.toString())
        Prefs.version = v
    }

    /** Mpangilio wa orodha ya app zote: A hadi Z, zinazotumika zaidi, au mpya kwanza. */
    fun sorted(): List<AppInfo> = when (Prefs.drawerSort) {
        1 -> visible.sortedByDescending { uses[it.key] ?: 0 }
        2 -> visible.sortedByDescending { it.installed }
        else -> visible
    }

    fun top(n: Int): List<AppInfo> = visible.sortedByDescending { uses[it.key] ?: 0 }.take(n)

    private fun String.any(vararg w: String) = w.any { this.contains(it) }

    private fun category(pkg: String, cat: Int): String {
        val p = pkg.lowercase(Locale.ROOT)
        return when {
            p.startsWith("tz.mac") || p.contains("machembe") -> "Machembe"
            p.any("pesa", "bank", "wallet", "mpesa", "nmb", "crdb", "selcom", "paypal", "tigo", "mixx", "loan", "mkopo") -> "Fedha"
            p.any("whatsapp", "telegram", "messag", "dialer", "contacts", "facebook", "instagram", "twitter", "snapchat", "imo", "tiktok", "musically", "linkedin", "skype", "discord", "threads") -> "Mawasiliano"
            p.any("youtube", "netflix", "spotify", "music", "boomplay", "audiomack", "video", "player", "azam", "radio") -> "Burudani"
            cat == ApplicationInfo.CATEGORY_GAME || p.contains("game") -> "Michezo"
            p.any("camera", "gallery", "photo", "capcut", "canva", "snapseed", "picsart") -> "Picha na Video"
            p.any("jumia", "shop", "store", "vending", "alibaba", "aliexpress", "kikuu", "jiji", "amazon") -> "Manunuzi"
            p.any("maps", "bolt", "uber", "travel", "booking", "weather") -> "Safari"
            p.any("news", "habari", "mwananchi", "bbc", "opera.news") -> "Habari"
            cat == ApplicationInfo.CATEGORY_SOCIAL -> "Mawasiliano"
            cat == ApplicationInfo.CATEGORY_AUDIO || cat == ApplicationInfo.CATEGORY_VIDEO -> "Burudani"
            cat == ApplicationInfo.CATEGORY_IMAGE -> "Picha na Video"
            cat == ApplicationInfo.CATEGORY_NEWS -> "Habari"
            cat == ApplicationInfo.CATEGORY_MAPS -> "Safari"
            cat == ApplicationInfo.CATEGORY_PRODUCTIVITY ||
                p.any("office", "docs", "sheets", "drive", "gmail", "mail", "calendar", "notes", "keep", "pdf", "claude", "chatgpt", "openai", "anthropic", "github") -> "Kazi"
            else -> "Zana"
        }
    }

    val GROUPS = listOf("Machembe", "Mawasiliano", "Fedha", "Kazi", "Burudani", "Picha na Video", "Michezo", "Manunuzi", "Safari", "Habari", "Zana")
    fun groups(): List<Pair<String, List<AppInfo>>> {
        val by = visible.groupBy { it.category }
        return GROUPS.mapNotNull { g -> by[g]?.let { Pair(g, it) } }
    }

    /** Mpangilio wa mara ya kwanza: dock, kadi mbili juu, kisha app muhimu. */
    fun firstLayout(c: Context) {
        Layout.pages.clear()
        Layout.dock.clear()
        Layout.pages.add(ArrayList())
        val pm = c.packageManager
        fun find(i: Intent): AppInfo? {
            val p = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            return visible.firstOrNull { it.pkg == p }
        }
        val sms = Telephony.Sms.getDefaultSmsPackage(c)
        val dock = listOf(
            find(Intent(Intent.ACTION_DIAL)),
            visible.firstOrNull { it.pkg == sms },
            find(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com"))),
            find(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        ).filterNotNull().distinctBy { it.key }
        for (a in dock.take(Prefs.dockMax)) Layout.dock.add(Item(Item.APP, a.key))
        Layout.renumberDock()
        Layout.add(Item(Item.CARD, "clock", w = 2, h = 2))
        Layout.add(Item(Item.CARD, "cal", w = 2, h = 2))
        val first = listOf("Machembe", "Mawasiliano", "Fedha", "Picha na Video", "Burudani", "Kazi")
        val rest = visible.filter { !Layout.has(it.key) && it.pkg != c.packageName }
            .sortedBy { val n = first.indexOf(it.category); if (n < 0) 9 else n }
        val room = (Prefs.cols * Prefs.rows - 8) + Prefs.cols * Prefs.rows
        for (a in rest.take(room)) Layout.add(Item(Item.APP, a.key))
        Layout.save()
        Prefs.putSet("known", all.map { it.key })
    }

    /** App mpya zilizowekwa baada ya mara ya mwisho. */
    fun addNew() {
        val known = Prefs.set("known")
        val fresh = all.filter { it.key !in known }
        if (Prefs.autoAdd && known.isNotEmpty())
            for (a in fresh) if (a.key !in hidden && !Layout.has(a.key)) Layout.add(Item(Item.APP, a.key))
        val now = all.map { it.key }
        if (fresh.isNotEmpty() || known.size != now.size) {
            val v = Prefs.version
            Prefs.putSet("known", now)
            Prefs.version = v
        }
    }

    fun open(c: Context, i: Intent) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(c, L("Hakuna app ya kufungua hii"), Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(c, L("Simu haijaruhusu kufungua hii"), Toast.LENGTH_SHORT).show()
        }
    }
}

/** Huchora ikoni zote kwa umbo moja. */
object Icons {
    val size: Int get() = 76.dp

    fun shape(s: Float, kind: Int): Path {
        val p = Path()
        when (kind) {
            1 -> p.addCircle(s / 2, s / 2, s / 2, Path.Direction.CW)
            2 -> p.addRoundRect(RectF(0f, 0f, s, s), s * .16f, s * .16f, Path.Direction.CW)
            else -> {
                // squircle (superellipse)
                val n = 2.0 / 5.0
                for (d in 0 until 360 step 2) {
                    val t = Math.toRadians(d.toDouble())
                    val x = (s / 2 + s / 2 * sign(cos(t)) * abs(cos(t)).pow(n)).toFloat()
                    val y = (s / 2 + s / 2 * sign(sin(t)) * abs(sin(t)).pow(n)).toFloat()
                    if (d == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
        }
        return p
    }

    fun render(d: Drawable, packed: Boolean): Bitmap {
        val s = size
        val kind = Prefs.shape
        val raw = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(raw)
        val masked = kind != 3 && !packed
        if (!masked) {
            d.setBounds(0, 0, s, s)
            d.draw(c)
        } else if (d is AdaptiveIconDrawable) {
            val e = s / 4
            for (l in arrayOf(d.background, d.foreground)) {
                if (l == null) continue
                l.setBounds(-e, -e, s + e, s + e)
                l.draw(c)
            }
        } else {
            d.setBounds(0, 0, s, s)
            val test = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            d.draw(Canvas(test))
            val m = s / 12
            val full = listOf(test.getPixel(m, m), test.getPixel(s - m, m), test.getPixel(m, s - m), test.getPixel(s - m, s - m))
                .all { Color.alpha(it) > 200 }
            c.drawColor(Color.WHITE)
            if (full) c.drawBitmap(test, 0f, 0f, null)
            else {
                val g = s * .13f
                c.drawBitmap(test, null, RectF(g, g, s - g, s - g), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        tint()?.let { paint.colorFilter = it }
        if (masked) {
            paint.shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            oc.drawPath(shape(s.toFloat(), kind), paint)
        } else oc.drawBitmap(raw, 0f, 0f, paint)
        return out
    }

    private fun tint(): ColorMatrixColorFilter? {
        if (Prefs.iconStyle == 0) return null
        val m = ColorMatrix()
        m.setSaturation(0f)
        if (Prefs.iconStyle == 1) {
            val a = Prefs.accent
            // giza hubaki giza, mwanga huchukua rangi ya mandhari iliyong'arishwa
            fun f(v: Int) = .45f + .75f * v / 255f
            m.postConcat(ColorMatrix(floatArrayOf(
                f(Color.red(a)), 0f, 0f, 0f, 0f,
                0f, f(Color.green(a)), 0f, 0f, 0f,
                0f, 0f, f(Color.blue(a)), 0f, 0f,
                0f, 0f, 0f, 1f, 0f)))
        }
        return ColorMatrixColorFilter(m)
    }

    /** Ikoni ya folda: kioo chenye ikoni ndogo 9. */
    fun folder(keys: List<String>): Bitmap {
        val s = size
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color = 0x66FFFFFF
        c.drawPath(shape(s.toFloat(), if (Prefs.shape == 3) 0 else Prefs.shape), p)
        p.color = Color.WHITE
        val round = Prefs.shape == 1
        if (Prefs.folderIcon == 2) {
            // rundo: ikoni tatu zilizopandana
            val l = keys.mapNotNull { Apps[it] }.take(3)
            for (n in l.indices.reversed()) {
                val w = s * (.58f - .09f * n)
                val x = s * (.14f + .19f * n)
                val y = s * (.25f - .05f * n)
                c.drawBitmap(l[n].icon, null, RectF(x, y, x + w, y + w), p)
            }
            return out
        }
        val per = if (Prefs.folderIcon == 1) 2 else 3
        val pad = s * (if (round) .2f else .13f)
        val gap = s * .05f
        val w = (s - 2 * pad - (per - 1) * gap) / per
        var n = 0
        for (k in keys) {
            val a = Apps[k] ?: continue
            val x = pad + (n % per) * (w + gap)
            val y = pad + (n / per) * (w + gap)
            c.drawBitmap(a.icon, null, RectF(x, y, x + w, y + w), p)
            if (++n == per * per) break
        }
        return out
    }
}

/** Icon packs za kawaida za Android (zile zile zinazokubali Nova). */
class IconPack private constructor(private val res: android.content.res.Resources, private val pkg: String) {
    private val map = HashMap<String, String>()

    fun icon(c: ComponentName): Drawable? {
        val name = map[c.flattenToString()] ?: return null
        val id = res.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try { res.getDrawable(id, null) } catch (_: Exception) { null }
    }

    companion object {
        fun list(c: Context): List<Pair<String, String>> {
            val out = LinkedHashMap<String, String>()
            for (a in arrayOf("org.adw.launcher.THEMES", "com.gau.go.launcherex.theme", "com.novalauncher.THEME"))
                for (r in c.packageManager.queryIntentActivities(Intent(a), 0))
                    out[r.activityInfo.packageName] = r.loadLabel(c.packageManager).toString()
            return out.map { Pair(it.key, it.value) }
        }

        fun load(c: Context, pkg: String): IconPack? {
            if (pkg == "") return null
            return try {
                val res = c.packageManager.getResourcesForApplication(pkg)
                val p = IconPack(res, pkg)
                val id = res.getIdentifier("appfilter", "xml", pkg)
                val x: XmlPullParser = if (id != 0) res.getXml(id) else {
                    val f = XmlPullParserFactory.newInstance().newPullParser()
                    f.setInput(res.assets.open("appfilter.xml"), "utf-8")
                    f
                }
                var e = x.eventType
                while (e != XmlPullParser.END_DOCUMENT) {
                    if (e == XmlPullParser.START_TAG && x.name == "item") {
                        val comp = x.getAttributeValue(null, "component")
                        val dr = x.getAttributeValue(null, "drawable")
                        if (comp != null && dr != null) {
                            val cn = ComponentName.unflattenFromString(comp.removePrefix("ComponentInfo{").removeSuffix("}"))
                            if (cn != null) p.map[cn.flattenToString()] = dr
                        }
                    }
                    e = x.next()
                }
                p
            } catch (_: Exception) { null }
        }
    }
}
