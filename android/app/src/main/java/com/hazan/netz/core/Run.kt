package com.hazan.netz.core

enum class MarkKind { START, ALOUD }

/** לחיצה אחת: בזמן at הגענו לקטע seg (או לסיום שלו בקול). */
data class Mark(val seg: Int, val at: Long, val kind: MarkKind = MarkKind.START)

/** איפה אוחזים עכשיו. seg שווה למספר הקטעים כשהגענו לשמונה עשרה. */
class Position(val seg: Int, val aloud: Boolean, val from: Long, val until: Long)

/**
 * תפילה אחת בזמן אמת. כל המצב נגזר מרשימת הלחיצות, ולכן ביטול ושחזור הם רק שינוי ברשימה.
 * learning: רק מודדים, אין תכנון ואין מעבר לבד לקטע הבא.
 */
class Run(
    val segs: List<Segment>,
    val rules: List<Rule>,
    val target: Long,
    val learning: Boolean = false,
    /** סדר כל הקטעים בפרופיל, גם אלה שלא נאמרים היום (כללים יכולים להתייחס אליהם). */
    private val order: List<String> = segs.map { it.id },
    marks: List<Mark> = emptyList(),
) {
    private val list = ArrayList<Mark>()
    val marks: List<Mark> get() = list
    val n = segs.size

    /** תחילת כל קטע, ובמקום האחרון תחילת שמונה עשרה. */
    val starts = LongArray(n + 1)
    val aloudAt = LongArray(n)
    /** מתי הקטע הבא היה אמור להתחיל, לפי התכנון שהיה בתוקף כשהקטע התחיל. */
    val plannedEnd = LongArray(n)
    var plan: Plan = Plan(DoubleArray(0), DoubleArray(0), 0.0, 0.0, emptyList()); private set
    /** הקטע שממנו מתחיל התכנון הנוכחי. */
    var anchor = 0; private set

    init { marks.forEach { list += it }; rebuild() }

    val started: Boolean get() = list.isNotEmpty()
    /** נלחץ "התחלנו שמונה עשרה". */
    val done: Boolean get() = list.isNotEmpty() && list.last().seg == n

    fun start(at: Long) { list.clear(); list += Mark(0, at); rebuild() }

    fun jump(seg: Int, at: Long) {
        // קפיצה אחורה מבטלת לחיצות של קטעים מאוחרים יותר
        while (list.size > 1 && list.last().seg >= seg) list.removeAt(list.size - 1)
        list += Mark(seg, max(at, list.last().at)); rebuild()
    }

    fun tap(at: Long) { if (!done) jump(candidate(at), at) }

    fun tapAloud(at: Long) {
        if (done || list.last().kind == MarkKind.ALOUD) return
        list += Mark(list.last().seg, at, MarkKind.ALOUD)
    }

    fun undo() { if (list.size > 1) { list.removeAt(list.size - 1); rebuild() } }

    private fun max(a: Long, b: Long) = if (a > b) a else b

    private fun rebuild() {
        starts.fill(0); aloudAt.fill(0); plannedEnd.fill(0); anchor = 0
        for (m in list) if (m.kind == MarkKind.START) apply(m)
    }

    private fun apply(m: Mark) {
        val k = m.seg
        for (j in 0..k) if (starts[j] > m.at || starts[j] == 0L) starts[j] = m.at
        starts[k] = m.at
        anchor = k
        if (learning || k == n) return
        val ids = segs.map { it.id }
        plan = Planner.plan(segs.subList(k, n), rules, (target - m.at) / 1000.0, order) { from ->
            // כלל שמתחיל בקטע שלא נאמר היום נספר מהקטע הראשון שאחריו
            val f = order.drop(order.indexOf(from)).firstNotNullOfOrNull { id -> ids.indexOf(id).takeIf { it >= 0 } } ?: -1
            if (f in 0 until k) (m.at - starts[f]) / 1000.0 else null
        }
        var t = m.at.toDouble()
        for (i in k until n) {
            starts[i] = t.toLong()
            aloudAt[i] = (t + plan.quiet[i - k] * 1000).toLong()
            t += (plan.quiet[i - k] + plan.aloud[i - k]) * 1000
            if (i == k) plannedEnd[k] = t.toLong()
        }
        starts[n] = t.toLong()
    }

    fun position(now: Long): Position {
        if (done) return Position(n, false, starts[n], starts[n])
        if (learning) {
            val l = list.last()
            return Position(l.seg, l.kind == MarkKind.ALOUD, starts[l.seg], starts[l.seg])
        }
        var i = anchor
        while (i < n && now >= starts[i + 1]) i++
        if (i >= n) return Position(n, false, starts[n], starts[n])
        val s = segs[i]
        return if (s.aloud > 0 && now >= aloudAt[i]) Position(i, true, aloudAt[i], starts[i + 1])
        else Position(i, false, starts[i], if (s.aloud > 0) aloudAt[i] else starts[i + 1])
    }

    /**
     * איזה קטע הלחיצה הבאה תסמן. אחרי מעבר אוטומטי הלחיצה מאשרת את הקטע ולא מדלגת לבא אחריו:
     * עד מחצית הקטע, ולפחות GRACE - כדי שאיחור קטן אחרי קטע קצר (ברכו) לא ידלג עליו.
     */
    fun candidate(now: Long): Int {
        if (learning) return kotlin.math.min(n, list.last().seg + 1)
        val i = position(now).seg
        for (j in anchor + 1..kotlin.math.min(i, n - 1))
            if (now - starts[j] < max((starts[j + 1] - starts[j]) / 2, GRACE)) return j
        return kotlin.math.min(n, i + 1)
    }

    companion object { const val GRACE = 15_000L }

    /** היחס בין הקצב המתוכנן לקצב הטבעי, מהקטע הנוכחי והלאה. 1.1 פירושו לאט ב-10%. */
    fun pace(now: Long): Double {
        val i = position(now).seg
        if (learning || i >= n || n == anchor) return 1.0
        var a = 0.0; var b = 0.0
        for (j in i until n) if (segs[j].kind == Kind.NORMAL || segs[j].kind == Kind.SHEMA) {
            a += plan.quiet[j - anchor]; b += segs[j].quiet
        }
        return if (b > 0) a / b else 1.0
    }
}
