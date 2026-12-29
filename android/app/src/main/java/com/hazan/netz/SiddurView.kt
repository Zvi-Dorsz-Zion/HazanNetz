package com.hazan.netz

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.hazan.netz.core.Segment
import com.hazan.netz.core.SiddurText

/**
 * כל נוסח התפילה ברצף. נגלל לבד כך שהשורה המשוערת נשארת בשליש העליון.
 * גלילה ביד עוצרת את הגלילה האוטומטית לכמה שניות.
 */
@SuppressLint("ViewConstructor")
class SiddurView(private val a: MainActivity, segs: List<Segment>, text: Map<String, List<List<SiddurText.Bit>>>, sp: Float, onJump: (Int) -> Unit) : ScrollView(a) {
    companion object {
        val SIZES = floatArrayOf(18f, 22f, 28f, 36f)
        const val PASSED = 0xFF737B8A.toInt()

        fun styled(lines: List<List<SiddurText.Bit>>): CharSequence = SpannableStringBuilder().apply {
            lines.forEachIndexed { i, l ->
                if (i > 0) append("\n")
                for (b in l) {
                    val s = length; append(b.text)
                    if (b.bold) setSpan(StyleSpan(Typeface.BOLD), s, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (b.note) { setSpan(RelativeSizeSpan(0.68f), s, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); setSpan(ForegroundColorSpan(C.SOFT), s, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                }
            }
        }
    }

    private val heads = ArrayList<TextView>()
    private val bodies = ArrayList<TextView?>()
    private var seg = -1; private var line = -1; private var end = false
    private var hold = 0L
    private val read = ForegroundColorSpan(PASSED); private val loud = ForegroundColorSpan(C.DAWN)

    init {
        isFillViewport = true; isFocusable = false
        addView(a.column {
            (segs.map { it.name } + com.hazan.netz.core.AMIDA).forEachIndexed { i, n ->
                heads += add(a.text(n, 14f, C.SOFT).apply {
                    setPadding(0, dp(8), 0, dp(4)); setOnClickListener { onJump(i) }; isFocusable = false
                }, if (i == 0) 0 else 6)
                val t = segs.getOrNull(i)?.atoms?.mapNotNull { text[it] }?.flatten()?.takeIf { it.isNotEmpty() }
                bodies += if (t == null) null else add(a.text("", sp).apply {
                    setText(styled(t), TextView.BufferType.SPANNABLE); setLineSpacing(0f, 1.2f); typeface = Typeface.SERIF
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                })
            }
            // מקום ריק בסוף, כדי שגם הקטע האחרון יוכל לעלות לשליש העליון
            addView(android.view.View(a), LinearLayout.LayoutParams(1, dp(160)))
        })
    }

    /** @param part כמה מהקטע כבר עבר, מ-0 עד 1. aloud - החזן מסיים עכשיו בקול. */
    fun update(i: Int, part: Float, aloud: Boolean) {
        if (height == 0) return
        val body = bodies.getOrNull(i); val lay = body?.layout
        if (body != null && lay == null) return
        val last = (lay?.lineCount ?: 1) - 1
        val ln = if (lay == null) 0 else if (aloud) maxOf(0, last - 1) else lay.getLineForOffset((body!!.length() * part.coerceIn(0f, 1f)).toInt().coerceAtMost(body.length()))
        if (i != seg) {
            bodies.forEachIndexed { k, b ->
                heads[k].setTextColor(if (k == i) C.DAWN else C.SOFT)
                b?.let { clear(it); it.setTextColor(if (k < i) PASSED else C.TEXT) }
            }
            heads.last().setTextColor(if (i == heads.size - 1) C.DAWN else C.SOFT)
        }
        if (i != seg || ln != line || aloud != end) {
            if (body != null && lay != null) {
                clear(body); val sp = body.text as android.text.Spannable; val s = lay.getLineStart(ln)
                if (s > 0) sp.setSpan(read, 0, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (aloud) sp.setSpan(loud, s, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            seg = i; line = ln; end = aloud; follow()
        } else if (hold != 0L && now() > hold) { hold = 0L; follow() }
    }

    private fun clear(t: TextView) { (t.text as? android.text.Spannable)?.let { it.removeSpan(read); it.removeSpan(loud) } }
    private fun now() = android.os.SystemClock.elapsedRealtime()

    private fun follow() {
        if (now() < hold) return
        val b = bodies.getOrNull(seg)
        val y = if (b == null || line <= 0) heads[seg.coerceIn(heads.indices)].top else b.top + b.layout.getLineTop(line) - (height * 0.3f).toInt()
        smoothScrollTo(0, maxOf(0, y))
    }

    /** גלילה ביד או במקשים: ממתינים שש שניות לפני שחוזרים למקום. */
    fun nudge(d: Int) { hold = now() + 6000; smoothScrollBy(0, (height * 0.5f * d).toInt()) }

    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_MOVE || e.actionMasked == MotionEvent.ACTION_DOWN) hold = now() + 6000
        return super.dispatchTouchEvent(e)
    }
}
