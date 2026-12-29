package com.hazan.netz

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import kotlin.math.abs
import kotlin.math.min

object C {
    const val NIGHT = 0xFF10141C.toInt()
    const val PANEL = 0xFF1A202B.toInt()
    const val LINE = 0xFF313A49.toInt()
    const val TEXT = 0xFFF2EDE3.toInt()
    const val SOFT = 0xFFA3AAB8.toInt()
    const val DAWN = 0xFFF2A65A.toInt()
    const val WARN = 0xFFF08A73.toInt()
}

val Context.density get() = resources.displayMetrics.density
fun View.dp(v: Number): Int = (v.toFloat() * context.density + 0.5f).toInt()

/** רקע עם מסגרת בולטת בפוקוס, לטלפונים שעובדים עם מקשים. */
fun box(c: Context, fill: Int, radius: Int = 10, stroke: Int = 0): android.graphics.drawable.Drawable {
    fun shape(line: Int, w: Float) = GradientDrawable().apply {
        setColor(fill); cornerRadius = radius * c.density
        if (line != 0) setStroke((w * c.density + 0.5f).toInt(), line)
    }
    val focus = if (fill == C.DAWN) C.TEXT else C.DAWN
    val st = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(focus, 3f))
        addState(intArrayOf(), shape(stroke, 1f))
    }
    return RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), st, shape(0, 0f))
}

fun Context.text(s: CharSequence, size: Float = 16f, color: Int = C.TEXT, bold: Boolean = false) = TextView(this).apply {
    text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); textDirection = View.TEXT_DIRECTION_RTL
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

/** מחליף טקסט רק אם השתנה: כל החלפה מחשבת מחדש את פריסת המסך. */
var TextView.show: CharSequence
    get() = text
    set(v) { if (!TextUtils.equals(text, v)) text = v }

fun Context.button(s: CharSequence, primary: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
    text = s; gravity = Gravity.CENTER; textDirection = View.TEXT_DIRECTION_RTL
    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (primary) 19f else 16f)
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setTextColor(if (primary) C.NIGHT else C.TEXT)
    background = box(context, if (primary) C.DAWN else C.PANEL, stroke = if (primary) 0 else C.LINE)
    setPadding(dp(12), dp(if (primary) 14 else 11), dp(12), dp(if (primary) 14 else 11))
    minHeight = dp(48); isClickable = true; isFocusable = true
    setOnClickListener { onClick() }
}

fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

fun Context.column(pad: Int = 0, f: LinearLayout.() -> Unit) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setPadding(dp(pad), dp(pad), dp(pad), dp(pad)); f()
}
fun Context.line(f: LinearLayout.() -> Unit) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; f() }

fun <V : View> LinearLayout.add(v: V, top: Int = 0, w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, weight: Float = 0f, start: Int = 0): V {
    addView(v, lp(w, h, weight).apply { topMargin = dp(top); marginStart = dp(start) }); return v
}

/** שורה ברשימה: כותרת, הסבר, וערך בצד. */
fun Context.item(title: CharSequence, sub: CharSequence? = null, value: CharSequence? = null, on: Boolean = true, onClick: (() -> Unit)? = null) = line {
    setPadding(dp(12), dp(10), dp(12), dp(10)); minimumHeight = dp(52)
    background = box(context, C.PANEL)
    addView(column {
        add(text(title, 17f, if (on) C.TEXT else C.SOFT))
        if (!sub.isNullOrEmpty()) add(text(sub, 14f, C.SOFT), 2)
    }, lp(0, WRAP_CONTENT, 1f))
    if (value != null) add(text(value, 16f, if (on) C.DAWN else C.SOFT), w = WRAP_CONTENT, start = 8)
    if (onClick != null) { isClickable = true; isFocusable = true; setOnClickListener { onClick() } }
}

/** בחירה אחת מתוך כמה. על רוחב צר האפשרויות יורדות זו תחת זו. */
fun Context.choice(options: List<String>, selected: Int, onPick: (Int) -> Unit) = column {
    options.forEachIndexed { i, o -> add(option(o, i == selected) { onPick(i) }, if (i == 0) 0 else 6) }
}

/** שורה שאפשר לסמן. */
fun Context.option(label: String, on: Boolean, value: String? = null, onClick: () -> Unit) = line {
    setPadding(dp(12), dp(8), dp(12), dp(8)); minimumHeight = dp(48)
    background = box(context, C.PANEL, stroke = if (on) C.DAWN else 0)
    addView(Dot(context, on), LinearLayout.LayoutParams(dp(18), dp(18)))
    add(text(label, 16f), w = 0, weight = 1f, start = 10)
    if (value != null) add(text(value, 15f, C.SOFT), w = WRAP_CONTENT, start = 8)
    isClickable = true; isFocusable = true; contentDescription = label + if (on) ", נבחר" else ""
    setOnClickListener { onClick() }
}

/** כותרת של קבוצה במסך ארוך. */
fun LinearLayout.head(s: String) { add(context.text(s, 18f, C.DAWN, true).apply { if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }, 22) }

fun Context.check(label: String, value: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
    text = label; isChecked = value; setTextColor(C.TEXT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(C.DAWN, C.SOFT))
    background = box(context, C.NIGHT); minHeight = dp(48); setPadding(dp(6), 0, dp(6), 0)
    setOnCheckedChangeListener { _, b -> onChange(b) }
}

fun Context.field(value: String, hint: String = "", numeric: Boolean = false) = EditText(this).apply {
    setText(value); this.hint = hint; setTextColor(C.TEXT); setHintTextColor(C.SOFT)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); background = box(context, C.PANEL, stroke = C.LINE)
    setPadding(dp(12), dp(10), dp(12), dp(10)); minHeight = dp(48); setSingleLine(true); ellipsize = TextUtils.TruncateAt.END
    if (numeric) { inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME; textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_END }
    else textDirection = View.TEXT_DIRECTION_RTL
}

class Dot(c: Context, private val on: Boolean) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(g: Canvas) {
        val r = min(width, height) / 2f
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(2).toFloat(); p.color = if (on) C.DAWN else C.SOFT
        g.drawCircle(width / 2f, height / 2f, r - dp(1), p)
        if (on) { p.style = Paint.Style.FILL; g.drawCircle(width / 2f, height / 2f, r * 0.5f, p) }
    }
}

/** ספירה לאחור גדולה שממלאת את המקום הפנוי, בלי לקפוץ כשהספרות מתחלפות. */
class BigTime(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER; fontFeatureSettings = "tnum"
    }
    private val b = Rect()
    var value = ""; set(v) { if (v != field) { field = v; contentDescription = v; invalidate() } }
    var color = C.TEXT; set(v) { if (v != field) { field = v; invalidate() } }
    override fun onDraw(g: Canvas) {
        if (width == 0 || height == 0) return
        val sample = value.map { if (it.isDigit()) '0' else it }.joinToString("").padStart(4, '0')
        p.textSize = 200f; p.getTextBounds("0", 0, 1, b)
        val byW = 200f * width * 0.94f / p.measureText(sample)
        val byH = 200f * height * 0.86f / b.height()
        p.textSize = minOf(byW, byH, 150 * context.density); p.color = color
        p.getTextBounds("0", 0, 1, b)
        g.drawText(value, width / 2f, height / 2f - b.exactCenterY(), p)
    }
}

/**
 * קו האופק: כל התפילה מימין לשמאל, וכל קטע ברוחב הזמן שלו.
 * החלק שעבר מואר, והשמש בקצה עולה ככל שמתקרבים לנץ.
 */
class Horizon(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cuts = FloatArray(0)
    private var at = 0f
    fun set(cuts: FloatArray, at: Float) {
        val v = at.coerceIn(0f, 1f)
        if (cuts.contentEquals(this.cuts) && abs(v - this.at) * width < 1f) return
        this.cuts = cuts; this.at = v; invalidate()
    }
    override fun onDraw(g: Canvas) {
        val r = height * 0.42f; val y = height * 0.78f; val left = r * 2 + dp(8); val w = width - left
        fun x(f: Float) = left + w * (1 - f)
        p.style = Paint.Style.FILL
        g.save(); g.clipRect(0f, 0f, width.toFloat(), y)
        p.color = C.LINE; g.drawCircle(r, y, r, p)
        p.color = C.DAWN; g.drawCircle(r, y + r * 2 * (1 - at), r, p)
        g.restore()
        p.strokeWidth = dp(1).toFloat(); p.color = C.SOFT; g.drawLine(0f, y, r * 2, y, p)
        p.strokeWidth = dp(6).toFloat(); p.color = C.LINE; g.drawLine(x(0f), y, x(1f), y, p)
        p.color = C.DAWN; g.drawLine(x(0f), y, x(at), y, p)
        p.color = C.NIGHT; p.strokeWidth = dp(2).toFloat()
        for (c in cuts) if (c > 0f && c < 1f) g.drawLine(x(c), y - dp(4), x(c), y + dp(4), p)
    }
}

/** סרגל ההתקדמות בתוך הקטע. mark - איפה מתחיל הסיום בקול. */
class SegBar(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var at = 0f; private var mark = -1f
    fun set(at: Float, mark: Float) {
        val v = at.coerceIn(0f, 1f)
        if (mark == this.mark && abs(v - this.at) * width < 1f && v >= this.at) return
        this.at = v; this.mark = mark; invalidate()
    }
    override fun onDraw(g: Canvas) {
        val h = height.toFloat(); val w = width.toFloat(); val r = h / 2
        p.color = C.PANEL; g.drawRoundRect(0f, 0f, w, h, r, r, p)
        p.color = C.DAWN; if (at > 0) g.drawRoundRect(w * (1 - at), 0f, w, h, r, r, p)
        if (mark > 0f && mark < 1f) { p.color = C.TEXT; val x = w * (1 - mark); g.drawRect(x - dp(1), 0f, x + dp(1), h, p) }
    }
}
