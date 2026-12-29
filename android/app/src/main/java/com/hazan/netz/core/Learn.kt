package com.hazan.netz.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** מדידה של קטע אחד. planned - כמה תוכנן לו (רק בתפילה עם ניווט). quiet - אם סומן הסיום בקול. */
data class Sample(
    val seg: String, val total: Double, val quiet: Double? = null, val planned: Double? = null,
    /** בקטע מחובר: אילו קטעים נאמרו בו באותו יום. */
    val parts: List<String> = emptyList(),
)

data class Session(
    val id: Long,
    val profile: String,
    val learning: Boolean,
    val target: Long,
    /** מתי נלחץ "התחלנו שמונה עשרה", או null אם לא נלחץ. */
    val end: Long?,
    val samples: List<Sample>,
    val include: Boolean = true,
    val practice: Boolean = false,
)

object Learn {
    private const val KEEP = 15

    /** מדידות רק בין שתי לחיצות סמוכות. קטע שדילגו עליו אינו נמדד. */
    fun samples(run: Run): List<Sample> {
        val out = ArrayList<Sample>()
        val st = run.marks.filter { it.kind == MarkKind.START }
        for (i in 0 until st.size - 1) {
            val a = st[i]; val b = st[i + 1]
            if (b.seg != a.seg + 1) continue
            val total = (b.at - a.at) / 1000.0
            if (total < 1) continue
            val al = run.marks.firstOrNull { it.kind == MarkKind.ALOUD && it.seg == a.seg }
            out += Sample(
                run.segs[a.seg].id, total, al?.let { (it.at - a.at) / 1000.0 },
                if (run.learning) null else (run.plannedEnd[a.seg] - a.at) / 1000.0,
                run.segs[a.seg].parts.map { it.id }
            )
        }
        return out
    }

    fun median(v: List<Double>): Double {
        val s = v.sorted(); val k = s.size / 2
        return if (s.size % 2 == 1) s[k] else (s[k - 1] + s[k]) / 2
    }

    /** חציון, אחרי השמטת ימים חריגים (מארבע מדידות ומעלה). */
    fun typical(v: List<Double>): Double {
        val m = median(v)
        if (v.size < 4) return m
        val spread = max(3 * 1.4826 * median(v.map { abs(it - m) }), 0.25 * m)
        return median(v.filter { abs(it - m) <= spread })
    }

    /** המדידה של קטע בתפילה אחת. קטע מחובר נמדד גם מתפילה ישנה שבה נמדדו כל חלקיו לחוד. */
    private fun find(s: Segment, ss: Session): Sample? {
        ss.samples.firstOrNull { it.seg == s.id }?.let { g ->
            if (!s.merged || g.parts.isEmpty()) return g
            // ביום אחר נאמרו קטעים אחרים: מתרגמים לפי היחס ליום רגיל
            val now = s.regular.sumOf { it.total }; val then = s.parts.filter { it.id in g.parts }.sumOf { it.total }
            return if (then <= 0 || abs(now - then) < 0.01) g else g.copy(total = g.total * now / then, quiet = null)
        }
        if (!s.merged) return null
        val l = s.regular.map { r -> ss.samples.firstOrNull { it.seg == r.id } ?: return null }
        val total = l.sumOf { it.total }
        return Sample(s.id, total, l.last().let { e -> e.quiet?.let { total - (e.total - it) } })
    }

    /** הקצב לפי תפילות הלימוד. קטע שלא נמדד נשאר כמו שהוא. */
    fun fromLearning(p: Profile, sessions: List<Session>): Profile {
        val mine = sessions.filter { it.learning && it.include && !it.practice && it.profile == p.id }.sortedByDescending { it.id }
        return p.copy(segments = p.segments.map { s ->
            val got = mine.mapNotNull { find(s, it) }.take(KEEP)
            if (got.isEmpty()) return@map s
            val total = typical(got.map { it.total })
            val al = got.mapNotNull { g -> g.quiet?.let { g.total - it } }
            val aloud = when {
                s.quiet <= 0 -> total
                al.isNotEmpty() -> min(typical(al), total)
                else -> min(s.aloud, total * 0.6)
            }
            Merge.times(s, round1(total - aloud), round1(aloud)).copy(learned = got.size)
        })
    }

    data class Suggestion(val seg: String, val old: Double, val new: Double)

    /**
     * אחרי תפילה עם ניווט: קטע שארך בפועל אחרת מהמתוכנן, אף שהתכנון כבר התחשב בזמן שנותר,
     * כנראה מוערך לא נכון. מתקרבים אליו בזהירות, שליש מהפער בכל פעם.
     */
    fun suggest(p: Profile, s: Session): List<Suggestion> = s.samples.mapNotNull { g ->
        val seg = p.segments.firstOrNull { it.id == g.seg } ?: return@mapNotNull null
        val planned = g.planned ?: return@mapNotNull null
        if (planned < 3 || abs(g.total - planned) < max(4.0, planned * 0.1)) return@mapNotNull null
        val r = (g.total / planned).coerceIn(0.5, 2.0)
        val new = round1(seg.total * (1 + (r - 1) / 3))
        if (abs(new - seg.total) < 1) null else Suggestion(seg.id, seg.total, new)
    }

    fun applySuggestions(p: Profile, list: List<Suggestion>): Profile = p.copy(segments = p.segments.map { s ->
        val g = list.firstOrNull { it.seg == s.id } ?: return@map s
        withTotal(s, g.new)
    })

    /** משנה את אורך הקטע ושומר על היחס בין השקט לבקול. */
    fun withTotal(s: Segment, total: Double): Segment {
        if (s.total <= 0) return if (s.kind == Kind.CHAZAN) s.copy(aloud = total) else s.copy(quiet = total)
        val f = total / s.total
        return Merge.times(s, round1(s.quiet * f), round1(s.aloud * f))
    }

    private fun round1(v: Double) = (v * 10).roundToInt() / 10.0
}
