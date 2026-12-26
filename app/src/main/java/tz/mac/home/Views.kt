package tz.mac.home

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.view.*
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.OverScroller
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val density: Float get() = Resources.getSystem().displayMetrics.density
val Int.dp: Int get() = (this * density).roundToInt()
val Float.dp: Float get() = this * density

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun rounded(color: Int, radius: Float, stroke: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = radius.dp
    if (stroke != 0) g.setStroke(1.dp, stroke)
    return g
}

/** Kioo: rangi nyepesi inayopitisha mwanga na mstari mwembamba wa pembeni. */
fun glass(radius: Float, alpha: Int = 0x40): GradientDrawable = rounded((alpha shl 24) or 0xFFFFFF, radius, 0x30FFFFFF)

fun text(c: Context, s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView {
    val t = TextView(c)
    t.text = s
    t.textSize = size
    t.setTextColor(color)
    t.typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    return t
}

fun column(c: Context): LinearLayout { val l = LinearLayout(c); l.orientation = LinearLayout.VERTICAL; return l }
fun row(c: Context): LinearLayout { val l = LinearLayout(c); l.gravity = Gravity.CENTER_VERTICAL; return l }

fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams {
    val p = LinearLayout.LayoutParams(w, h, weight)
    p.setMargins(l, t, r, b)
    return p
}

fun fp(w: Int, h: Int, g: Int = Gravity.TOP or Gravity.LEFT, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): FrameLayout.LayoutParams {
    val p = FrameLayout.LayoutParams(w, h, g)
    p.setMargins(l, t, r, b)
    return p
}

val iconPx: Int get() = (60.dp * Prefs.iconPct / 100f).toInt()
val dockPx: Int get() = if (Prefs.dockMatch) iconPx else (60.dp * Prefs.dockPct / 100f).toInt()
val drawerPx: Int get() = if (Prefs.drawerMatch) iconPx else (60.dp * Prefs.drawerPct / 100f).toInt()
val folderPx: Int get() = if (Prefs.folderMatch) iconPx else (60.dp * Prefs.folderPct / 100f).toInt()
/** Nafasi ya jina chini ya ikoni kwa ukubwa wa maandishi uliochaguliwa. */
fun labelH(sp: Int): Int = (sp * 1.25f * Resources.getSystem().displayMetrics.scaledDensity).toInt() + 5.dp
val drawerCell: Int get() = drawerPx + (if (Prefs.drawerLabels) labelH(Prefs.drawerText) else 2.dp) + Prefs.drawerGap.dp
val drawerBack: Int get() = ((Prefs.drawerDark * 255 / 100) shl 24) or when (Prefs.drawerColor) { 1 -> Prefs.accent and 0xFFFFFF; 2 -> 0xEEF3FC; else -> 0x000B26 }
/** Urefu wa dock yote: ikoni, jina kama lipo, na nafasi ya juu na chini. */
val dockHeight: Int get() = if (!Prefs.dockOn) 0 else dockPx + (if (Prefs.dockLabels) labelH(Prefs.dockText) else 0) + 2 * Prefs.dockPad.dp
fun dockBack() = rounded(((Prefs.dockAlpha * 255 / 100) shl 24) or (Prefs.dockColor and 0xFFFFFF), Prefs.dockRadius.toFloat(), 0x30FFFFFF)

/** Ikoni moja (app au folda) pamoja na jina, namba ya arifa na kitufe cha kuondoa. */
@SuppressLint("ViewConstructor")
class CellView(c: Context, var icon: Bitmap?, val label: String, val showLabel: Boolean, val px: Int = iconPx, private val dark: Boolean = false, private val sp: Int = 12, slide: Int = 0) : View(c) {
    private val slide = if (Prefs.noAnim) 0 else slide
    private var fadeW = 0
    var badge = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var editing = false
        set(v) { field = v; invalidate() }
    var onMinus: (() -> Unit)? = null
    private var hover = false
    private var downX = 0f
    private var downY = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()

    init {
        contentDescription = label
        tp.textAlign = Paint.Align.CENTER
        tp.textSize = sp * resources.displayMetrics.scaledDensity
        tp.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        if (dark) tp.color = 0xFF1A1A1A.toInt()
        else {
            tp.color = Color.WHITE
            tp.setShadowLayer(3f.dp, 0f, 1f.dp, 0x80000000.toInt())
        }
    }

    val iconRect: RectF
        get() {
            // ikoni isizidi nafasi yake hata ukubwa ukiwa mkubwa na safu zikiwa nyingi
            val lab = if (showLabel) labelH(sp) else 0
            val s = minOf(px, width - 6.dp, height - lab).coerceAtLeast(1)
            val x = (width - s) / 2f
            val y = ((height - s - lab) / 2f).coerceAtLeast(0f)
            dst.set(x, y, x + s, y + s)
            return dst
        }

    fun hover(on: Boolean) { if (hover != on) { hover = on; animate().scaleX(if (on) 1.12f else 1f).scaleY(if (on) 1.12f else 1f).setDuration(120).start() } }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        paint.colorFilter = if (isPressed) PorterDuffColorFilter(0x55000000, PorterDuff.Mode.SRC_ATOP) else null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val r = iconRect
        icon?.let { canvas.drawBitmap(it, null, r, paint) }
        if (showLabel) {
            val max = width - 4f.dp
            val tw = tp.measureText(label)
            if (slide == 2 || slide == 1 && tw > max) {
                slideLabel(canvas, tw, max, r.bottom + tp.textSize + 4f.dp)
                if (badge > 0 && !editing) drawBadge(canvas, r)
                if (editing && onMinus != null) drawMinus(canvas, r.left + 2f.dp, r.top + 2f.dp)
                return
            }
            var s = label
            if (tp.measureText(s) > max) {
                val n = tp.breakText(s, true, max - tp.measureText("…"), null)
                s = s.substring(0, n).trimEnd() + "…"
            }
            canvas.drawText(s, width / 2f, r.bottom + tp.textSize + 4f.dp, tp)
        }
        if (badge > 0 && !editing) drawBadge(canvas, r)
        if (editing && onMinus != null) drawMinus(canvas, r.left + 2f.dp, r.top + 2f.dp)
    }

    /** Jina linateleza kushoto bila kuisha: nakala ya pili huingia kulia ya kwanza ikitoka. */
    private fun slideLabel(canvas: Canvas, tw: Float, box: Float, y: Float) {
        val left = (width - box) / 2
        if (fadeW != width) {
            fadeW = width
            val c = tp.color
            val clear = c and 0xFFFFFF
            tp.shader = LinearGradient(left, 0f, left + box, 0f, intArrayOf(clear, c, c, clear), floatArrayOf(0f, .1f, .9f, 1f), Shader.TileMode.CLAMP)
        }
        val unit = maxOf(tw + 26f.dp, box)
        val first = if (tw < box) (box - tw) / 2 else box * .1f
        val off = Slide.travel() % unit
        tp.textAlign = Paint.Align.LEFT
        canvas.save()
        canvas.clipRect(left, 0f, left + box, height.toFloat())
        var x = left + first - off
        while (x < left + box) {
            if (x + tw > left) canvas.drawText(label, x, y, tp)
            x += unit
        }
        canvas.restore()
        tp.textAlign = Paint.Align.CENTER
        if (Slide.hold) postInvalidateDelayed(300) else postInvalidateOnAnimation()
    }

    private fun drawBadge(canvas: Canvas, r: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFD92D20.toInt()
        if (Prefs.badges == 2) {
            canvas.drawCircle(r.right - 3f.dp, r.top + 3f.dp, 6f.dp, p)
            return
        }
        val s = if (badge > 99) "99+" else badge.toString()
        p.textSize = 12f.dp
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val h = 20f.dp
        val w = maxOf(h, p.measureText(s) + 11f.dp)
        val right = minOf(r.right + 7f.dp, width.toFloat())
        val top = maxOf(r.top - 7f.dp, 0f)
        canvas.drawRoundRect(right - w, top, right, top + h, h / 2, h / 2, p)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        canvas.drawText(s, right - w / 2, top + 14.3f.dp, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean {
        val r = iconRect
        if (editing && onMinus != null && downX < r.left + 22.dp && downY < r.top + 22.dp) {
            onMinus?.invoke()
            return true
        }
        return super.performClick()
    }
}

fun drawMinus(canvas: Canvas, x: Float, y: Float) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = maxOf(x, 11f.dp)
    val cy = maxOf(y, 11f.dp)
    p.color = 0xF2E4E4E8.toInt()
    canvas.drawCircle(cx, cy, 11f.dp, p)
    p.color = 0xFF222222.toInt()
    p.strokeWidth = 2f.dp
    p.strokeCap = Paint.Cap.ROUND
    canvas.drawLine(cx - 5f.dp, cy, cx + 5f.dp, cy, p)
}

/** Fremu ya widget au kadi: hukata kona, hutambua kubonyeza kwa muda, na huzuia widget wakati wa kuhariri. */
@SuppressLint("ViewConstructor")
class Boxed(c: Context, val inner: View, val clip: Boolean) : FrameLayout(c) {
    var editing = false
        set(v) { field = v; invalidate() }
    var onMinus: (() -> Unit)? = null
    var onHold: (() -> Unit)? = null
    var onTap: (() -> Unit)? = null
    private var downX = 0f
    private var downY = 0f
    private var held = false
    private val hold = Runnable { held = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHold?.invoke() }

    init {
        setPadding(7.dp, 7.dp, 7.dp, 7.dp)
        clipToPadding = false
        (inner.parent as? ViewGroup)?.removeView(inner)
        if (clip) {
            inner.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, Prefs.widgetRadius * density) }
            }
            inner.clipToOutline = true
        }
        addView(inner, LayoutParams(MATCH, MATCH))
        setWillNotDraw(false)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (editing) drawMinus(canvas, 11f.dp, 11f.dp)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; held = false
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(e.x - downX) > 10.dp || abs(e.y - downY) > 10.dp) removeCallbacks(hold)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(hold)
        }
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = editing || held

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP && !held && abs(e.x - downX) < 10.dp && abs(e.y - downY) < 10.dp) {
            if (editing) { if (downX < 32.dp && downY < 32.dp) onMinus?.invoke() }
            else onTap?.invoke()
        }
        return true
    }

    override fun onDetachedFromWindow() { removeCallbacks(hold); super.onDetachedFromWindow() }
}

/** Ukurasa wenye gridi. Kila mtoto ana Item kwenye `tag`. */
@SuppressLint("ViewConstructor")
class CellPage(c: Context, val cols: Int, val rows: Int, val center: Boolean = false) : ViewGroup(c) {
    var padX = 0
    var padTop = 0
    var padBottom = 0
    init { clipChildren = false; clipToPadding = false }

    val cw: Float get() = (width - 2 * padX) / cols.toFloat()
    val ch: Float get() = (height - padTop - padBottom) / rows.toFloat()
    private val shift: Float get() = if (center) (cols - childCount).coerceAtLeast(0) * cw / 2 else 0f

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        val a = (w - 2 * padX) / cols.toFloat()
        val b = (h - padTop - padBottom) / rows.toFloat()
        for (n in 0 until childCount) {
            val v = getChildAt(n)
            val it = v.tag as Item
            v.measure(
                MeasureSpec.makeMeasureSpec((a * it.w).toInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((b * it.h).toInt(), MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(ch0: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (n in 0 until childCount) {
            val v = getChildAt(n)
            val it = v.tag as Item
            val x = (padX + shift + it.x * cw).toInt()
            val y = (padTop + it.y * ch).toInt()
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
        }
    }

    fun col(x: Float) = ((x - padX - shift) / cw)
    fun rowAt(y: Float) = ((y - padTop) / ch)

    fun viewOf(i: Item): View? { for (n in 0 until childCount) if (getChildAt(n).tag === i) return getChildAt(n); return null }
}

/** Kurasa za kutelezesha kushoto/kulia, na ishara za juu/chini kwenye nafasi tupu na ikoni. */
class Pager(c: Context) : ViewGroup(c) {
    var current = 0
    var onScroll: (Float) -> Unit = {}
    var onPage: (Int) -> Unit = {}
    var onSwipe: (Boolean) -> Unit = {}
    var onDouble: () -> Unit = {}
    var onHold: () -> Unit = {}
    var onTap: () -> Unit = {}
    var onDoubleSwipe: (Boolean) -> Unit = {}
    /** Ishara za vidole viwili: "gTwoUp", "gTwoDown", "gPinchIn", "gPinchOut", "gTurnLeft", "gTurnRight" */
    var onMulti: ((String) -> Unit)? = null
    var loop = false
    private var second = false
    private var d0 = 0f
    private var a0 = 0f
    private var y0 = 0f
    private var multi = ""
    private val scroller = OverScroller(c)
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private val vt: VelocityTracker = VelocityTracker.obtain()
    private var from = 0
    private var sx = 0f
    private var sy = 0f
    private var lastX = 0f
    private var mode = 0 // 0 bado, 1 mlalo, 2 wima
    private var own = false
    private var overList = false

    private val taps = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onDoubleTap(e: MotionEvent): Boolean { second = true; return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean { onTap(); return true }
        override fun onLongPress(e: MotionEvent) { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHold() }
    })

    init { clipChildren = false; isFocusable = true; isFocusableInTouchMode = true; if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        for (n in 0 until childCount) getChildAt(n).measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        for (n in 0 until childCount) getChildAt(n).layout(n * w, 0, (n + 1) * w, b - t)
        if (ch || (scroller.isFinished && mode != 1)) jump(current)
    }

    fun jump(n: Int) {
        current = n.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        scroller.forceFinished(true)
        scrollTo(current * width, 0)
        report()
    }

    fun snap(n: Int) {
        if (Prefs.noAnim) {
            val c = n.coerceIn(0, (childCount - 1).coerceAtLeast(0)) != current
            jump(n)
            if (c) onPage(current)
            return
        }
        val to = n.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        val dx = to * width - scrollX
        scroller.startScroll(scrollX, 0, dx, 0, (240 + 160 * abs(dx) / width.coerceAtLeast(1)).coerceAtMost(520))
        val changed = to != current
        current = to
        if (changed) onPage(to)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            report()
            postInvalidateOnAnimation()
        }
    }

    private fun report() {
        if (width == 0) return
        val pos = scrollX / width.toFloat()
        for (n in 0 until childCount) effect(getChildAt(n), n - pos)
        onScroll(pos)
    }

    /** Miondoko ya kubadili ukurasa. */
    private fun effect(v: View, o: Float) {
        val a = abs(o).coerceAtMost(1f)
        var alpha = 1f; var scale = 1f; var rot = 0f; var tx = 0f
        v.pivotX = width / 2f
        v.pivotY = height / 2f
        when (Prefs.effect) {
            1 -> { v.pivotX = if (o < 0) width.toFloat() else 0f; rot = o.coerceIn(-1f, 1f) * 80f; v.cameraDistance = 12000 * density }
            2 -> alpha = 1f - a
            3 -> { scale = 1f - .3f * a; alpha = 1f - .5f * a }
            4 -> if (o > 0) { tx = -o * width; scale = 1f - .25f * a; alpha = 1f - a }
        }
        v.alpha = alpha; v.scaleX = scale; v.scaleY = scale; v.rotationY = rot; v.translationX = tx
        v.visibility = if (abs(o) >= 1f) View.INVISIBLE else View.VISIBLE
    }

    private fun listUnder(v: View, x: Float, y: Float): Boolean {
        if (v is AbsListView || v is ScrollView) return true
        if (v is HorizontalScrollView) return false
        if (v is ViewGroup) for (n in v.childCount - 1 downTo 0) {
            val k = v.getChildAt(n)
            val lx = x + v.scrollX - k.left
            val ly = y + v.scrollY - k.top
            if (k.visibility == View.VISIBLE && lx >= 0 && ly >= 0 && lx < k.width && ly < k.height && listUnder(k, lx, ly)) return true
        }
        return false
    }

    private fun begin(e: MotionEvent) {
        sx = e.x; sy = e.y; lastX = e.x; mode = 0
        from = current
        vt.clear()
        overList = listUnder(this, e.x, e.y)
    }

    private fun span(e: MotionEvent) = kotlin.math.hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
    private fun angle(e: MotionEvent) = Math.toDegrees(kotlin.math.atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())).toFloat()

    private fun fingers(e: MotionEvent) {
        if (e.pointerCount < 2 || onMulti == null) return
        val mid = (e.getY(0) + e.getY(1)) / 2
        if (mode != 3) { mode = 3; d0 = span(e); a0 = angle(e); y0 = mid; multi = ""; return }
        var turn = angle(e) - a0
        if (turn > 180) turn -= 360f
        if (turn < -180) turn += 360f
        val k = span(e) / d0.coerceAtLeast(1f)
        val dy = mid - y0
        multi = when {
            k < .72f -> "gPinchIn"
            k > 1.4f -> "gPinchOut"
            abs(turn) > 28 -> if (turn > 0) "gTurnRight" else "gTurnLeft"
            dy < -60.dp -> "gTwoUp"
            dy > 60.dp -> "gTwoDown"
            else -> ""
        }
    }

    private fun detect(e: MotionEvent) {
        if (e.pointerCount > 1) { fingers(e); if (mode == 3) return }
        if (mode != 0) return
        val dx = abs(e.x - sx)
        val dy = abs(e.y - sy)
        if (dx > slop && dx > dy) { mode = 1; lastX = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
        else if (dy > slop * 1.5f && dy > dx * 1.3f && !overList && getChildAt(current) is CellPage) mode = 2
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                own = false
                begin(e)
                if (!scroller.isFinished && abs(scroller.finalX - scroller.currX) > 8.dp) {
                    scroller.forceFinished(true)
                    mode = 1
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE -> detect(e)
        }
        vt.addMovement(e)
        return mode != 0
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && mode == 0) { own = true; second = false; begin(e) }
        if (own && mode != 3) taps.onTouchEvent(e)
        vt.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> fingers(e)
            MotionEvent.ACTION_MOVE -> {
                if (mode == 3) fingers(e) else detect(e)
                if (mode == 1) {
                    var dx = lastX - e.x
                    val max = (childCount - 1) * width
                    if ((scrollX <= 0 && dx < 0) || (scrollX >= max && dx > 0)) dx /= 3
                    scrollBy(dx.toInt(), 0)
                    lastX = e.x
                    report()
                }
            }
            MotionEvent.ACTION_UP -> {
                vt.computeCurrentVelocity(1000)
                val m = mode
                mode = 0
                val again = second
                second = false
                if (m == 3) {
                    if (abs(scrollX - current * width) > 1) snap(current)
                    if (multi != "") onMulti?.invoke(multi)
                    return true
                }
                if (again && m == 0) { onDouble(); return true }
                if (m == 1) {
                    val v = vt.xVelocity
                    val moved = e.x - sx
                    val far = abs(moved) > width * .22f
                    // kasi au umbali wa kidole huamua; simu ikichelewa kuchora, ukurasa bado hubadilika
                    val to = when {
                        v < -250.dp && moved < 0 || far && moved < 0 && v < 250.dp -> from + 1
                        v > 250.dp && moved > 0 || far && moved > 0 && v > -250.dp -> from - 1
                        else -> from
                    }
                    snap(if (!loop || childCount < 2) to else if (to >= childCount) 0 else if (to < 0) childCount - 1 else to)
                } else if (m == 2 && abs(e.y - sy) > 40.dp) { if (again) onDoubleSwipe(e.y < sy) else onSwipe(e.y < sy) }
            }
            MotionEvent.ACTION_CANCEL -> { if (mode == 1) snap((scrollX / width.toFloat()).roundToInt()); mode = 0 }
        }
        return true
    }
}

/** Vidoti vya kurasa. */
class Dots(c: Context) : View(c) {
    var count = 1
    var pos = 0f
    private val style get() = Prefs.dots
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(n: Int, at: Float) { count = n; pos = at; invalidate() }
    override fun onDraw(canvas: Canvas) {
        if (style == 2) return
        if (style == 1) {
            val c = if (Prefs.darkText) 0x000000 else 0xFFFFFF
            val w = 96f.dp
            val x = width / 2f - w / 2
            val y = height / 2f
            p.color = (0x55 shl 24) or c
            canvas.drawRoundRect(x, y - 1.5f.dp, x + w, y + 1.5f.dp, 2f.dp, 2f.dp, p)
            val s = w / count.coerceAtLeast(1)
            val at = x + s * pos.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
            p.color = (0xFF shl 24) or c
            canvas.drawRoundRect(at, y - 1.5f.dp, at + s, y + 1.5f.dp, 2f.dp, 2f.dp, p)
            return
        }
        val gap = 15f.dp
        val x0 = width / 2f - (count - 1) * gap / 2
        val rgb = if (Prefs.darkText) 0x000000 else 0xFFFFFF
        for (n in 0 until count) {
            val near = (1f - abs(pos - n)).coerceIn(0f, 1f)
            p.color = ((90 + 165 * near).toInt() shl 24) or rgb
            canvas.drawCircle(x0 + n * gap, height / 2f, 3.6f.dp, p)
        }
    }
}

private val MONTHS_SW = arrayOf("Januari", "Februari", "Machi", "Aprili", "Mei", "Juni", "Julai", "Agosti", "Septemba", "Oktoba", "Novemba", "Desemba")
private val MONTHS_EN = arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
private val DAYS_SW = arrayOf("Jumapili", "Jumatatu", "Jumanne", "Jumatano", "Alhamisi", "Ijumaa", "Jumamosi")
private val DAYS_EN = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
val MONTHS get() = if (Prefs.lang == 1) MONTHS_EN else MONTHS_SW
val DAYS get() = if (Prefs.lang == 1) DAYS_EN else DAYS_SW

fun clockText(c: Context): String {
    val n = Calendar.getInstance()
    val h = n.get(Calendar.HOUR_OF_DAY)
    val m = n.get(Calendar.MINUTE).toString().padStart(2, '0')
    return if (android.text.format.DateFormat.is24HourFormat(c)) h.toString().padStart(2, '0') + ":" + m
    else (if (h % 12 == 0) 12 else h % 12).toString() + ":" + m
}

fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..11 -> L("Habari za asubuhi")
    in 12..15 -> L("Habari za mchana")
    in 16..18 -> L("Habari za jioni")
    else -> L("Habari za usiku")
}

/** Kadi za Mac Home: clock, cal, date, battery, digital. */
@SuppressLint("ViewConstructor")
class InfoCard(c: Context, val kind: String) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val reg = Typeface.create("sans-serif", Typeface.NORMAL)
    private val med = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val thin = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val red = 0xFFD92D20.toInt()
    private val green = 0xFF0B7A35.toInt()
    private val ink = 0xFF001B57.toInt()

    init { contentDescription = L(NAMES[kind] ?: "") }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); live.add(this) }
    override fun onDetachedFromWindow() { live.remove(this); super.onDetachedFromWindow() }

    private fun t(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = reg, al: Paint.Align = Paint.Align.LEFT) {
        p.shader = null; p.style = Paint.Style.FILL
        p.textSize = size; p.color = color; p.typeface = face; p.textAlign = al
        c.drawText(s, x, y, p)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val u = minOf(w, h) / 100f
        val now = Calendar.getInstance()
        val dow = now.get(Calendar.DAY_OF_WEEK) - 1
        when (kind) {
            "clock" -> {
                c.drawColor(ink)
                val cx = w / 2; val cy = h / 2; val r = 43 * u
                p.shader = null; p.style = Paint.Style.FILL; p.color = Color.WHITE
                c.drawCircle(cx, cy, r, p)
                for (n in 1..12) {
                    val a = Math.toRadians(n * 30.0 - 90)
                    t(c, n.toString(), cx + (cos(a) * r * .8).toFloat(), cy + (sin(a) * r * .8).toFloat() + 3.3f * u, 9 * u, ink, med, Paint.Align.CENTER)
                }
                val m = now.get(Calendar.MINUTE)
                hand(c, cx, cy, (now.get(Calendar.HOUR) + m / 60f) * 30, r * .5f, 4.2f * u, ink)
                hand(c, cx, cy, m * 6f, r * .74f, 3.2f * u, ink)
                p.color = green
                c.drawCircle(cx, cy, 3 * u, p)
            }
            "cal" -> {
                c.drawColor(Color.WHITE)
                t(c, MONTHS[now.get(Calendar.MONTH)].uppercase(), 11 * u, 18 * u, 9.5f * u, green, med)
                val cw = (w - 16 * u) / 7
                val first = now.clone() as Calendar
                first.set(Calendar.DAY_OF_MONTH, 1)
                val off = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7 // wiki huanza Jumatatu
                val days = now.getActualMaximum(Calendar.DAY_OF_MONTH)
                val weeks = (off + days + 6) / 7
                val rh = (h - 36 * u) / weeks
                val heads = if (Prefs.lang == 1) arrayOf("M", "T", "W", "T", "F", "S", "S") else arrayOf("J", "J", "J", "A", "I", "J", "J")
                for (n in 0 until 7) t(c, heads[n], 8 * u + cw * (n + .5f), 29 * u, 7 * u, 0xFF7A86A3.toInt(), med, Paint.Align.CENTER)
                for (d in 1..days) {
                    val i = off + d - 1
                    val x = 8 * u + cw * (i % 7 + .5f)
                    val y = 33 * u + rh * (i / 7 + .5f)
                    val today = d == now.get(Calendar.DAY_OF_MONTH)
                    if (today) { p.color = green; c.drawCircle(x, y, 6 * u, p) }
                    t(c, d.toString(), x, y + 2.8f * u, 7.8f * u, if (today) Color.WHITE else if (i % 7 > 4) 0xFF7A86A3.toInt() else ink, med, Paint.Align.CENTER)
                }
            }
            "date" -> {
                c.drawColor(Color.WHITE)
                t(c, DAYS[dow].uppercase(), 13 * u, 24 * u, 11 * u, green, med)
                t(c, now.get(Calendar.DAY_OF_MONTH).toString(), 11 * u, 66 * u, 46 * u, ink, thin)
                t(c, MONTHS[now.get(Calendar.MONTH)] + " " + now.get(Calendar.YEAR), 13 * u, 86 * u, 10 * u, 0xFF5B6785.toInt())
            }
            "battery" -> {
                c.drawColor(ink)
                val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val lv = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val pct = lv * 100 / (i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
                val plug = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                val r = 32 * u
                val o = RectF(w / 2 - r, h / 2 - r, w / 2 + r, h / 2 + r)
                p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 8 * u; p.strokeCap = Paint.Cap.ROUND
                p.color = 0x33FFFFFF
                c.drawArc(o, 0f, 360f, false, p)
                p.color = if (pct <= 20 && !plug) red else 0xFF16C955.toInt()
                c.drawArc(o, -90f, 3.6f * pct, false, p)
                t(c, "$pct%", w / 2, h / 2 + 5 * u, 18 * u, Color.WHITE, med, Paint.Align.CENTER)
                t(c, if (plug) L("Inachaji") else L("Betri"), w / 2, h / 2 + 16 * u, 8 * u, 0xFFA5B3D3.toInt(), reg, Paint.Align.CENTER)
            }
            else -> {
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                p.shader = LinearGradient(0f, 0f, w, h, lighten(Prefs.accent), Prefs.accent, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
                p.shader = null
                t(c, greeting(), 13 * u, 24 * u, 11 * u, 0xE6FFFFFF.toInt(), med)
                t(c, clockText(context), 11 * u, 66 * u, 42 * u, Color.WHITE, thin)
                t(c, DAYS[dow] + ", " + now.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[now.get(Calendar.MONTH)], 13 * u, 86 * u, 11 * u, 0xE6FFFFFF.toInt())
            }
        }
    }

    private fun hand(c: Canvas, x: Float, y: Float, deg: Float, len: Float, wd: Float, color: Int) {
        val a = Math.toRadians(deg - 90.0)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = wd; p.strokeCap = Paint.Cap.ROUND; p.color = color
        c.drawLine(x, y, x + (cos(a) * len).toFloat(), y + (sin(a) * len).toFloat(), p)
        p.style = Paint.Style.FILL
    }

    fun tapped() {
        when (kind) {
            "clock", "digital" -> Apps.open(context, Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))
            "battery" -> Apps.open(context, Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            else -> Apps.open(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR))
        }
    }

    companion object {
        val live = HashSet<InfoCard>()
        val NAMES = linkedMapOf("clock" to "Saa", "cal" to "Kalenda ya mwezi", "date" to "Tarehe", "battery" to "Betri", "digital" to "Saa na salamu")
        fun spanW(k: String) = if (k == "digital") 4 else 2
    }
}

fun lighten(c: Int): Int {
    fun f(v: Int) = (v + (255 - v) * .32f).toInt()
    return Color.rgb(f(Color.red(c)), f(Color.green(c)), f(Color.blue(c)))
}

/** Mtikisiko wa ikoni wakati wa kuhariri. */
fun jiggle(v: View, on: Boolean) {
    (v.getTag(R.id.jiggle) as? ObjectAnimator)?.cancel()
    v.setTag(R.id.jiggle, null)
    v.rotation = 0f
    if (!on || Prefs.noAnim) return
    val big = (v.tag as? Item)?.small == false
    val r = if (big) .5f else 1.6f
    val a = ObjectAnimator.ofFloat(v, View.ROTATION, -r, r)
    a.duration = (115..145).random().toLong()
    a.repeatCount = ValueAnimator.INFINITE
    a.repeatMode = ValueAnimator.REVERSE
    a.start()
    v.setTag(R.id.jiggle, a)
}

/** Mandhari kamili: picha ya nyuma, rangi na mtindo wa ikoni. */
class Look(val name: String, val top: Int, val bottom: Int, val a: Int, val b: Int, val accent: Int, val style: Int)

object Looks {
    private fun h(s: String) = Color.parseColor(s)
    val all = listOf(
        Look("Machembe", h("#002F94"), h("#001B57"), h("#2B5FD0"), h("#0E9A41"), h("#002F94"), 0),
        Look("Machweo", h("#3B1B5A"), h("#E8703A"), h("#F2A65A"), h("#C2306B"), h("#C2306B"), 0),
        Look("Bahari", h("#04324A"), h("#0B8C99"), h("#2FD0C5"), h("#0A4F8A"), h("#0B7E99"), 0),
        Look("Msitu", h("#0E2A1E"), h("#3E7C4A"), h("#A7C957"), h("#14553A"), h("#2F7A4B"), 0),
        Look("Usiku", h("#05060A"), h("#151A2B"), h("#2B3560"), h("#0D1020"), h("#5B6BC0"), 2),
        Look("Mawingu", h("#8FB4DE"), h("#E9EEF5"), h("#FFFFFF"), h("#B9A6DB"), h("#4F7CC4"), 0),
        Look("Dhahabu", h("#2A1D08"), h("#8A5A12"), h("#E2B04A"), h("#4A2C0A"), h("#C08A2A"), 1)
    )

    fun paint(l: Look, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val fw = w.toFloat()
        val fh = h.toFloat()
        p.shader = LinearGradient(0f, 0f, 0f, fh, l.top, l.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, fw, fh, p)
        fun blob(x: Float, y: Float, r: Float, col: Int, al: Int) {
            val k = (col and 0xFFFFFF) or (al shl 24)
            p.shader = RadialGradient(x * fw, y * fh, r * fh, intArrayOf(k, (col and 0xFFFFFF) or ((al / 2) shl 24), col and 0xFFFFFF), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, fw, fh, p)
        }
        blob(.95f, .18f, .48f, l.a, 210)
        blob(.02f, .62f, .42f, l.b, 190)
        blob(.85f, .98f, .36f, l.a, 120)
        // mawimbi laini ya chini
        p.shader = null
        for (n in 0..2) {
            val y = fh * (.70f + .10f * n)
            val path = Path()
            path.moveTo(0f, y)
            path.cubicTo(fw * .3f, y - fh * .09f, fw * .6f, y + fh * .08f, fw, y - fh * .05f)
            path.lineTo(fw, fh); path.lineTo(0f, fh); path.close()
            p.color = (l.top and 0xFFFFFF) or (0x2E shl 24)
            c.drawPath(path, p)
        }
        return out
    }
}

/** Kivuli cha juu na chini, na mistari myeusi nyuma ya bar za simu kama mtumiaji amezima uwazi wake. */
class Shade(c: Context) : View(c) {
    var top0 = 0
    var bottom0 = 0
    private val p = Paint()
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (Prefs.homeShadow) {
            val a = 110f.dp
            p.color = Color.WHITE
            p.shader = LinearGradient(0f, 0f, 0f, a, 0x8C000000.toInt(), 0, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, a, p)
            p.shader = LinearGradient(0f, h - 1.6f * a, 0f, h, 0, 0x8C000000.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, h - 1.6f * a, w, h, p)
            p.shader = null
        }
        p.color = 0xFF000000.toInt()
        if (!Prefs.statusClear) canvas.drawRect(0f, 0f, w, top0.toFloat(), p)
        if (!Prefs.navClear) canvas.drawRect(0f, h - bottom0, w, h, p)
    }
}

/** Saa moja ya vitu vyote vinavyoteleza, ili viende pamoja. */
object Slide {
    /** true wakati folda au kitu kingine kimefunika orodha: hakuna haja ya kuendelea kuchora. */
    var hold = false
    private var t0 = 0L
    fun start() { t0 = android.os.SystemClock.uptimeMillis() + 900 }
    fun travel(): Float = (android.os.SystemClock.uptimeMillis() - t0).coerceAtLeast(0) / 1000f * Prefs.slideSpeed * density
}

/** Mstari usio na mwisho: hujisogeza kushoto, na unaweza kuuvuta kwa kidole upande wowote. */
class Ribbon(c: Context) : FrameLayout(c) {
    val row = row(c)
    var copies = 1
    /** Jaza urefu wote uliopo (kwa app), badala ya urefu wa yaliyomo (kwa vichupo). */
    var fill = false
    /** Kasi ya kujisogeza yenyewe kwa dp kwa sekunde. 0 = haijisogezi. */
    var speed: () -> Int = { if (Prefs.tabSlide) Prefs.slideSpeed else 0 }
    /** Kuvuta kidole chini. */
    var onPull: (() -> Unit)? = null
    private var downY = 0f
    var off = 0f
    private var push = 0f
    private var last = 0L
    private var downX = 0f
    private var lastX = 0f
    private var held = false
    private var drag = false
    private val vt: VelocityTracker = VelocityTracker.obtain()
    private val slop = ViewConfiguration.get(c).scaledTouchSlop

    init { addView(row, LayoutParams(WRAP, WRAP)) }

    override fun onMeasure(ws: Int, hs: Int) {
        row.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), hs)
        if (fill) row.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(hs), MeasureSpec.EXACTLY))
        setMeasuredDimension(MeasureSpec.getSize(ws), row.measuredHeight)
    }

    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) = row.layout(0, 0, row.measuredWidth, row.measuredHeight)

    private fun move(d: Float) {
        val unit = row.width / copies.toFloat()
        if (unit <= 0) return
        if (copies < 2) {
            // yenye mwisho: husimama mwanzoni na mwishoni
            off = (off + d).coerceIn(0f, (row.width - width).coerceAtLeast(0).toFloat())
            scrollTo(off.toInt(), 0)
            return
        }
        off = ((off + d) % unit + unit) % unit
        scrollTo(off.toInt(), 0)
    }

    private val step = object : Runnable {
        override fun run() {
            val now = android.os.SystemClock.uptimeMillis()
            val dt = ((now - last) / 1000f).coerceIn(0f, .05f)
            last = now
            if (!held && !Slide.hold) {
                push *= (1 - 3.5f * dt)
                if (abs(push) < 8.dp) push = 0f
                val auto = if (Prefs.noAnim) 0f else speed() * density
                move((auto + push) * dt)
            }
            postOnAnimation(this)
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = android.os.SystemClock.uptimeMillis(); postOnAnimation(step) }
    override fun onDetachedFromWindow() { removeCallbacks(step); super.onDetachedFromWindow() }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { held = true; drag = false; push = 0f; downX = e.x; downY = e.y; lastX = e.x; vt.clear() }
            MotionEvent.ACTION_UP -> {
                held = false
                val dy = e.y - downY
                if (onPull != null && !drag && dy > 90.dp && abs(e.x - downX) < dy / 2) {
                    val c = MotionEvent.obtain(e)
                    c.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(c)
                    c.recycle()
                    onPull?.invoke()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> held = false
        }
        vt.addMovement(e)
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_MOVE && abs(e.x - downX) > slop) { drag = true; lastX = e.x }
        return drag
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { move(lastX - e.x); lastX = e.x }
            MotionEvent.ACTION_UP -> { vt.computeCurrentVelocity(1000); push = -vt.xVelocity }
        }
        return true
    }
}
