package pk.shakeel.budget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object Ui {
    const val PRIMARY = 0xFF14806A.toInt()
    const val DARK = 0xFF0F5C4D.toInt()
    const val BG = 0xFFF6F7FB.toInt()
    const val TEXT = 0xFF111827.toInt()
    const val MUTED = 0xFF6B7280.toInt()
    const val RED = 0xFFD64545.toInt()
    const val GREEN = 0xFF0F8A5F.toInt()
    const val AMBER = 0xFFB7791F.toInt()
    const val ORANGE = 0xFFF0A73A.toInt()
    const val LINE = 0xFFF1F2F5.toInt()
    const val TRACK = 0xFFE5E7EB.toInt()
    const val NAVY = 0xFF23324D.toInt()
    val PALETTE = intArrayOf(
        0xFF14806A.toInt(), 0xFFF0A73A.toInt(), 0xFF4F7CFF.toInt(), 0xFFE25D7A.toInt(), 0xFF9B6BD6.toInt(),
        0xFF2BB3C0.toInt(), 0xFF8D6E63.toInt(), 0xFF7CB342.toInt(), 0xFFEF6C00.toInt(), 0xFF5C6BC0.toInt(), 0xFF90A4AE.toInt()
    )

    // the same digits and separators in every language
    private val fmt = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.ENGLISH))
    fun money(v: Double): String = Cur.format(Math.abs(v), if (round(v) < 0) "- " else "")
    /** The amount as shown: whole, or with the cents of the currency. */
    fun round(v: Double): Double { val p = Math.pow(10.0, Cur.digits.toDouble()); return Math.round(v * p) / p }
    /** An amount with a "+ " or "- " in front, kept in that order in right-to-left text too. */
    fun signed(sign: String, v: Double): String = Cur.format(Math.abs(v), sign)
    fun plain(v: Double): String {
        val r = round(v); val whole = Math.floor(Math.abs(r)).toLong()
        if (Math.abs(r) == whole.toDouble()) return fmt.format(r)
        val cents = Math.round((Math.abs(r) - whole) * Math.pow(10.0, Cur.digits.toDouble()))
        return (if (r < 0) "-" else "") + fmt.format(whole) + "." + cents.toString().padStart(Cur.digits, '0')
    }
    /** For an amount field. Three decimals only where the currency has them, or [String.num] would read them as thousands. */
    fun num(v: Double): String = if (v == Math.floor(v)) Math.round(v).toString() else java.math.BigDecimal(v).setScale(maxOf(2, Cur.digits), java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    val DAY: DateTimeFormatter get() = DateTimeFormatter.ofPattern("d MMM", Lang.locale)
    val DAYY: DateTimeFormatter get() = DateTimeFormatter.ofPattern("d MMM yyyy", Lang.locale)
    val MONTH: DateTimeFormatter get() = DateTimeFormatter.ofPattern("MMM yyyy", Lang.locale)
    /** Short month name for charts. */
    val MON: DateTimeFormatter get() = DateTimeFormatter.ofPattern("MMM", Lang.locale)
    fun parse(s: String): LocalDate? = try { LocalDate.parse(s) } catch (e: Exception) { null }
    fun nice(s: String): String {
        val d = parse(s) ?: return s
        val t = LocalDate.now()
        return when (d) { t -> tr("Today"); t.minusDays(1) -> tr("Yesterday"); else -> d.format(if (d.year == t.year) DAY else DAYY) }
    }

    /** light tint of a colour, for icon backgrounds */
    fun tint(c: Int): Int = Color.argb(36, Color.red(c), Color.green(c), Color.blue(c))
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color); g.cornerRadius = radius
    if (stroke > 0) g.setStroke(stroke, strokeColor)
    return g
}

/** Fixed app texts are translated here, so callers pass plain English. */
fun Context.tv(text: CharSequence, size: Float = 14f, color: Int = Ui.TEXT, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = tr(text.toString())
    if (Lang.rtl) t.gravity = Gravity.RIGHT  // also for Latin names, which would otherwise align left
    t.textSize = size; t.setTextColor(color)
    if (bold) t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    return t
}

/** Text size at which the longest of [texts] still fits on one line of [width] pixels, so long words in some languages aren't cut. */
fun Context.fitSize(texts: List<String>, size: Float, min: Float, width: Int): Float {
    val p = android.text.TextPaint().also { it.typeface = android.graphics.Typeface.DEFAULT_BOLD; it.textSize = 100f }
    val longest = texts.maxOf { p.measureText(tr(it)) } / 100f * resources.displayMetrics.density * resources.configuration.fontScale
    return (width / longest).coerceIn(min, size)
}

fun TextView.ellipsize1(): TextView { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; return this }

fun Context.vbox(): LinearLayout { val l = LinearLayout(this); l.orientation = LinearLayout.VERTICAL; return l }
fun Context.hbox(): LinearLayout {
    val l = LinearLayout(this); l.orientation = LinearLayout.HORIZONTAL; l.gravity = Gravity.CENTER_VERTICAL; return l
}

fun LinearLayout.add(
    v: View, w: Int = MATCH, h: Int = WRAP, weight: Float = 0f,
    l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0
): View {
    val p = LinearLayout.LayoutParams(w, h, weight)
    val c = context
    p.setMargins(0, c.dp(t), 0, c.dp(b))
    p.marginStart = c.dp(l); p.marginEnd = c.dp(r)
    addView(v, p)
    return v
}

fun Context.spacer(): View { val v = View(this); return v }

/** White rounded card section. */
fun Context.card(): LinearLayout {
    val c = vbox()
    c.background = rounded(Color.WHITE, dpf(18f))
    c.setPaddingRelative(dp(16), dp(14), dp(16), dp(14))
    c.elevation = dpf(1.5f)
    return c
}

fun LinearLayout.addCard(card: View): View = add(card, l = 14, t = 0, r = 14, b = 12)

/** Card title row: "Title ........ action ›" */
fun Context.titleRow(title: String, action: String? = null, onAction: (() -> Unit)? = null): LinearLayout {
    val r = hbox()
    r.add(tv(title, 15f, Ui.TEXT, true), w = 0, weight = 1f)
    if (action != null) {
        val a = tv(action, 13f, Ui.PRIMARY, true)
        a.setPaddingRelative(dp(8), dp(4), 0, dp(4))
        if (onAction != null) a.setOnClickListener { onAction() }
        r.add(a, w = WRAP)
    }
    return r
}

/** Square-ish tinted emoji icon. */
fun Context.iconBox(emoji: String, color: Int, size: Int = 38): TextView {
    val t = tv(emoji, (size * 0.45f), Ui.TEXT)
    t.gravity = Gravity.CENTER
    t.background = rounded(Ui.tint(color), dpf(12f))
    t.width = dp(size); t.height = dp(size)
    return t
}

fun Context.pill(text: String, fg: Int, bg: Int): TextView {
    val t = tv(text, 11f, fg, true)
    t.background = rounded(bg, dpf(10f))
    t.setPaddingRelative(dp(8), dp(2), dp(8), dp(2))
    return t
}

fun Context.divider(): View { val v = View(this); v.setBackgroundColor(Ui.LINE); return v }

/** A list row: icon | title+subtitle | right text. */
fun Context.listRow(icon: View?, title: String, sub: String?, right: View?): LinearLayout {
    val r = hbox()
    r.setPaddingRelative(0, dp(8), 0, dp(8))
    if (icon != null) r.add(icon, w = WRAP, r = 12)
    val mid = vbox()
    mid.add(tv(title, 14f).ellipsize1())
    if (!sub.isNullOrEmpty()) mid.add(tv(sub, 12f, Ui.MUTED), t = 2)
    r.add(mid, w = 0, weight = 1f)
    if (right != null) r.add(right, w = WRAP, l = 8)
    return r
}

fun Context.emptyNote(text: String): TextView {
    val t = tv(text, 13f, Ui.MUTED); t.setPaddingRelative(0, dp(6), 0, dp(6)); return t
}

fun Context.button(text: String, primary: Boolean = true, onClick: () -> Unit): TextView {
    val b = tv(text, 14f, if (primary) Color.WHITE else Ui.TEXT, true)
    b.gravity = Gravity.CENTER
    b.background = rounded(if (primary) Ui.PRIMARY else 0xFFEEF0F3.toInt(), dpf(12f))
    b.setPaddingRelative(dp(14), dp(11), dp(14), dp(11))
    b.setOnClickListener { onClick() }
    return b
}

// ------------------------- custom drawn views -------------------------

class ProgressBarView(ctx: Context, var fraction: Float, var color: Int, var track: Int = Ui.TRACK, val barHeight: Int = 8) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(View.MeasureSpec.getSize(w), barHeight)
    }
    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); val rad = h / 2
        if (layoutDirection == LAYOUT_DIRECTION_RTL) c.scale(-1f, 1f, width / 2f, 0f)
        p.color = track; r.set(0f, 0f, width.toFloat(), h); c.drawRoundRect(r, rad, rad, p)
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) { p.color = color; r.set(0f, 0f, Math.max(h, width * f), h); c.drawRoundRect(r, rad, rad, p) }
    }
}

fun Context.progress(fraction: Float, color: Int, height: Int = 8, track: Int = Ui.TRACK): View {
    return ProgressBarView(this, fraction, color, track, dp(height))
}

class DonutView(ctx: Context, val values: List<Pair<Double, Int>>, val center1: String, val center2: String) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun onDraw(c: Canvas) {
        val s = Math.min(width, height).toFloat()
        val stroke = s * 0.17f
        r.set(stroke / 2, stroke / 2, s - stroke / 2, s - stroke / 2)
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke
        val total = values.sumOf { it.first }
        if (total <= 0) { p.color = Ui.TRACK; c.drawArc(r, 0f, 360f, false, p) } else {
            var start = -90f
            for ((v, col) in values) {
                val sweep = (v / total * 360f).toFloat()
                p.color = col; c.drawArc(r, start, sweep, false, p); start += sweep
            }
        }
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
        p.color = Ui.MUTED; p.textSize = s * 0.085f
        c.drawText(tr(center1), s / 2, s / 2 - s * 0.02f, p)
        p.color = Ui.TEXT; p.textSize = s * 0.1f; p.isFakeBoldText = true
        c.drawText(center2, s / 2, s / 2 + s * 0.1f, p)
        p.isFakeBoldText = false
    }
}

/** Grouped vertical bars. groups: label -> values (one per series). */
class BarsView(ctx: Context, val labels: List<String>, val series: List<List<Double>>, val colors: List<Int>, val highlightLast: Boolean = false) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun onDraw(c: Canvas) {
        val n = labels.size
        if (n == 0) return
        val labelH = context.dpf(18f)
        val h = height - labelH
        val max = series.flatten().maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val slot = width.toFloat() / n
        val gap = slot * 0.18f
        val bw = (slot - gap * 2) / series.size
        for (i in 0 until n) {
            for (s in series.indices) {
                val v = series[s].getOrElse(i) { 0.0 }
                val bh = (v / max * (h - context.dpf(4f))).toFloat()
                val x = i * slot + gap + s * bw
                var col = colors[s]
                if (highlightLast && series.size == 1 && i != n - 1) col = Color.argb(110, Color.red(col), Color.green(col), Color.blue(col))
                p.color = col
                r.set(x + 1, h - bh, x + bw - 1, h)
                c.drawRoundRect(r, context.dpf(4f), context.dpf(4f), p)
            }
            p.color = Ui.MUTED; p.textSize = context.dpf(10.5f); p.textAlign = Paint.Align.CENTER
            c.drawText(labels[i], i * slot + slot / 2, height - context.dpf(4f), p)
        }
    }
}

fun Context.frame(): FrameLayout = FrameLayout(this)
