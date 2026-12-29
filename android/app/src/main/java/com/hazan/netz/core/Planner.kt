package com.hazan.netz.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** כלל שלא ניתן לקיים במלואו. got - כמה שניות יצאו בפועל. */
data class RuleMiss(val rule: Rule, val got: Double)

/**
 * תוצאת החלוקה. לכל קטע זמן שקט וזמן בקול בשניות.
 * late > 0: גם בדחיסה הגדולה ביותר מגיעים אחרי הנץ. early > 0: גם בקצב האיטי ביותר מגיעים לפניו.
 * rush < 1: הגבולות המהירים לא הספיקו, וכל הקטעים קוצרו מתחתם ביחס הזה כדי להגיע בנץ.
 */
class Plan(
    val quiet: DoubleArray,
    val aloud: DoubleArray,
    val late: Double,
    val early: Double,
    val misses: List<RuleMiss>,
    val rush: Double = 1.0,
) {
    val total: Double get() = quiet.sum() + aloud.sum()
}

/**
 * מחלק את הזמן שנותר בין הקטעים.
 * סדר הקדימויות: ההגעה בנץ בתוך גבולות הקצב, ואחריה כללי בית הכנסת לפי סדרם.
 * כשהגבול המהיר לא מספיק (איחרו הרבה), כל הקטעים מתקצרים מתחתיו באותו יחס, עד RUSH.
 * בתוך המגבלות האלה כל קטע זז מהזמן הטבעי שלו כמה שפחות, ביחס לאורכו ולגמישות שלו.
 */
object Planner {
    /** כמה מותר לרדת מתחת לגבול המהיר כדי להגיע בנץ. מעבר לזה כבר מודיעים על איחור. */
    const val RUSH = 0.6

    private class Part(val base: Double, val lo: Double, val hi: Double, val weight: Double)
    private class Span(val a: Int, val b: Int, val lo: Double, val hi: Double) { var mu = 0.0 }

    /**
     * @param total השניות עד הנץ, או null לקצב הטבעי (רק עם הכללים).
     * @param elapsed לכללים שהתחילו לפני הקטע הראשון ברשימה: כמה שניות כבר עברו מתחילת הטווח שלהם.
     */
    fun plan(
        segs: List<Segment>, rules: List<Rule>, total: Double?,
        allOrder: List<String> = segs.map { it.id },
        elapsed: (String) -> Double? = { null },
    ): Plan {
        val n = segs.size
        val parts = ArrayList<Part>(2 * n)
        for (s in segs) {
            val lo = min(s.minPct, 100) / 100.0
            val hi = max(s.maxPct, 100) / 100.0
            parts += Part(s.quiet, s.quiet * lo, s.quiet * hi, max(1e-6, s.quiet * s.kind.elasticity))
            val c = Kind.CHAZAN
            val aLo = if (s.quiet > 0) c.min else lo
            val aHi = if (s.quiet > 0) c.max else hi
            parts += Part(s.aloud, s.aloud * aLo, s.aloud * aHi, max(1e-6, s.aloud * c.elasticity))
        }
        val m = parts.size
        val floor = parts.sumOf { it.lo }
        val rush = if (total != null && floor > 0 && total < floor) max(RUSH, total / floor) else 1.0
        if (rush < 1) for (i in 0 until m) parts[i] = parts[i].let { Part(it.base, it.lo * rush, it.hi, it.weight) }
        // reach[i][j]: הגבול העליון על הזמן מנקודה i לנקודה j (מרחקים קצרים בגרף אילוצי הפרשים)
        val reach = Array(m + 1) { i -> DoubleArray(m + 1) { j -> if (i == j) 0.0 else Double.POSITIVE_INFINITY } }
        for (i in 0..m) {
            var hi = 0.0; var lo = 0.0
            for (j in i + 1..m) {
                hi += parts[j - 1].hi; lo += parts[j - 1].lo
                reach[i][j] = hi; reach[j][i] = -lo
            }
        }
        fun edge(a: Int, b: Int, w: Double) {
            if (w >= reach[a][b]) return
            val toA = DoubleArray(m + 1) { reach[it][a] }
            val fromB = reach[b].copyOf()
            for (i in 0..m) for (j in 0..m) {
                val v = toA[i] + w + fromB[j]
                if (v < reach[i][j]) reach[i][j] = v
            }
        }
        val spans = ArrayList<Span>()
        /** מוסיף אילוץ אחרי צמצום למה שאפשרי. מחזיר את הטווח שנקבע בפועל. */
        fun add(a: Int, b: Int, lo: Double, hi: Double): Pair<Double, Double> {
            val mx = reach[a][b]; val mn = -reach[b][a]
            val l = lo.coerceIn(mn, max(mn, mx)); val h = hi.coerceIn(mn, max(mn, mx))
            edge(a, b, h); edge(b, a, -l)
            spans += Span(a, b, l, h)
            return l to h
        }

        var late = 0.0; var early = 0.0
        if (total != null && m > 0) {
            val (l, _) = add(0, m, total, total)
            if (l > total + 0.5) late = l - total
            if (l < total - 0.5) early = total - l
        }
        val pos = HashMap<String, Int>().apply { allOrder.forEachIndexed { i, id -> put(id, i) } }
        val index = HashMap<String, Int>().apply { segs.forEachIndexed { i, s -> put(s.id, i) } }
        class Applied(val rule: Rule, val a: Int, val b: Int, val used: Double)
        val applied = ArrayList<Applied>()
        for (r in rules) {
            if (!r.enabled) continue
            val pf = pos[r.from] ?: continue
            val pt = pos[r.to] ?: continue
            if (pt < pf) continue
            // קטע שלא נאמר היום: הטווח מתכווץ לקטעים שכן נאמרים
            val inside = allOrder.subList(pf, pt + 1).mapNotNull { index[it] }
            if (inside.isEmpty()) continue
            val a = inside.first(); val b = inside.last()
            var used = 0.0
            if (a == 0) used = elapsed(r.from) ?: 0.0
            val want = max(0.0, r.seconds - used)
            val lo = if (r.kind == RuleKind.AT_MOST) 0.0 else want
            val hi = if (r.kind == RuleKind.AT_LEAST) 1e9 else want
            add(2 * a, 2 * b + 2, lo, hi)
            applied += Applied(r, 2 * a, 2 * b + 2, used)
        }

        // הקירוב הטוב ביותר: עלייה דואלית לפי אילוץ אחר אילוץ
        // (כשהכול דחוס יש רק פתרון אחד: כל קטע בגבול)
        val x = DoubleArray(m) { if (rush < 1) parts[it].lo else parts[it].base }
        val box = Array(m) { Span(it, it + 1, parts[it].lo, parts[it].hi) }
        val all = spans + box
        if (rush >= 1) for (sweep in 0 until 4000) {
            var worst = 0.0
            for (c in all) {
                var sum = 0.0; var den = 0.0
                for (i in c.a until c.b) { sum += x[i]; den += parts[i].weight }
                val free = sum - den * c.mu
                val mu = when {
                    free < c.lo -> (c.lo - free) / den
                    free > c.hi -> (c.hi - free) / den
                    else -> 0.0
                }
                val d = mu - c.mu
                if (d != 0.0) {
                    for (i in c.a until c.b) x[i] += d * parts[i].weight
                    c.mu = mu
                    worst = max(worst, abs(d) * den)
                }
            }
            if (worst < 1e-4) break
        }
        for (i in 0 until m) x[i] = max(0.0, x[i])

        val misses = applied.mapNotNull { ap ->
            var got = ap.used
            for (i in ap.a until ap.b) got += x[i]
            val s = ap.rule.seconds
            val bad = when (ap.rule.kind) {
                RuleKind.EXACT -> abs(got - s) > 2
                RuleKind.AT_LEAST -> got < s - 2
                RuleKind.AT_MOST -> got > s + 2
            }
            if (bad) RuleMiss(ap.rule, got) else null
        }
        return Plan(DoubleArray(n) { x[2 * it] }, DoubleArray(n) { x[2 * it + 1] }, late, early, misses, rush)
    }

    /** משך התפילה בקצב הטבעי, עם כללי בית הכנסת. */
    fun natural(segs: List<Segment>, rules: List<Rule>, order: List<String> = segs.map { it.id }): Double =
        plan(segs, rules, null, order).total
}
