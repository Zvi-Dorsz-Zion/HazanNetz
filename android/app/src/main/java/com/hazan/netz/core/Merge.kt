package com.hazan.netz.core

import kotlin.math.roundToInt

/**
 * חיבור כמה קטעים סמוכים לקטע אחד, ופירוק בחזרה.
 * קטע מחובר זוכר את הקטעים שבתוכו, ולכן הנוסח, הימים והפירוק נשמרים.
 */
object Merge {
    /** הזמן השקט והסיום בקול של קטעים ברצף. בקול נחשב רק מה שבסוף הרצף. */
    fun fold(parts: List<Segment>): Pair<Double, Double> {
        val aloud = tail(parts).let { t -> parts.drop(t).sumOf { it.aloud } }
        return parts.sumOf { it.total } - aloud to aloud
    }

    /** הקטע הראשון שהסיום שלו בקול שייך לסיום של כל הרצף: אחורה מהסוף, עד קטע שיש בו חלק שקט. */
    private fun tail(parts: List<Segment>): Int = parts.indexOfLast { it.quiet > 0 }.coerceAtLeast(0)

    /** מחלק זמן חדש בין הקטעים, ביחס למה שהיה לכל אחד. */
    private fun spread(parts: List<Segment>, quiet: Double, aloud: Double): List<Segment> {
        if (parts.isEmpty()) return parts
        val (q, al) = fold(parts); val t = tail(parts)
        val fq = if (q > 0) quiet / q else 1.0; val fa = if (al > 0) aloud / al else 1.0
        return parts.mapIndexed { i, s ->
            var nq = s.quiet * fq; var na = s.aloud * if (i >= t) fa else fq
            if (q <= 0 && i == 0) nq = quiet
            if (al <= 0 && i == parts.size - 1) na = aloud
            s.copy(quiet = nq, aloud = na)
        }
    }

    /** קובע זמנים לקטע. בקטע מחובר גם הקטעים שבתוכו מתעדכנים. */
    fun times(s: Segment, quiet: Double, aloud: Double): Segment {
        if (s.parts.isEmpty()) return s.copy(quiet = quiet, aloud = aloud)
        val new = spread(s.regular, quiet, aloud).associateBy { it.id }
        return s.copy(quiet = quiet, aloud = aloud, parts = s.parts.map { new[it.id] ?: it })
    }

    fun join(list: List<Segment>, id: String, name: String): Segment {
        val parts = list.flatMap { s ->
            if (s.parts.isEmpty()) listOf(s)
            else s.parts.map { it.copy(enabled = it.enabled && s.enabled, days = if (s.days != Days.ALL) s.days else it.days) }
        }
        val reg = regular(parts); val (q, al) = fold(reg)
        // הגמישות והגבולות: לפי מה שתופס את רוב הזמן, ובממוצע לפי האורך
        val w: (Segment) -> Double = if (q > 0) { s -> s.quiet } else { s -> s.aloud }
        val sum = reg.sumOf(w)
        fun avg(f: (Segment) -> Int) = if (sum > 0) (reg.sumOf { w(it) * f(it) } / sum).roundToInt() else f(reg.first())
        val kind = if (q <= 0) Kind.CHAZAN else reg.groupBy { it.kind }.maxByOrNull { (_, l) -> l.sumOf(w) }!!.key
        return Segment(id, name, kind, q, al, parts.map { it.days }.distinct().singleOrNull() ?: Days.ALL, reg.last().cue,
            list.any { it.enabled }, reg.minOf { it.learned }, avg { it.minPct }, avg { it.maxPct }, parts)
    }

    /** מה שנאמר ביום חול רגיל. אם אין כזה (קטעי שבת), כל הפעילים. */
    fun regular(parts: List<Segment>): List<Segment> = parts.filter { it.enabled && it.days.fits(shabbat = false, tenDays = false) }
        .ifEmpty { parts.filter { it.enabled } }.ifEmpty { parts }

    /** כללים שנשענים על גבול שנמצא באמצע החיבור, ולכן לא יוכלו להתקיים. */
    fun lost(p: Profile, from: Int, to: Int): List<Rule> {
        val ids = p.segments.subList(from, to + 1).map { it.id }
        return p.rules.filter { r -> r.from in ids && r.from != ids.first() || r.to in ids && r.to != ids.last() }
    }

    fun join(p: Profile, from: Int, to: Int, id: String, name: String): Profile {
        val list = p.segments.subList(from, to + 1).toList(); val ids = list.map { it.id }; val lost = lost(p, from, to)
        return p.copy(
            segments = p.segments.take(from) + join(list, id, name) + p.segments.drop(to + 1),
            rules = p.rules.map { r -> r.copy(from = if (r.from in ids) id else r.from, to = if (r.to in ids) id else r.to, enabled = r.enabled && r !in lost) },
        )
    }

    fun split(p: Profile, id: String): Profile {
        val s = p.segments.first { it.id == id }
        if (s.parts.isEmpty()) return p
        return p.copy(
            segments = p.segments.flatMap { x -> if (x.id == id) s.parts.map { it.copy(enabled = it.enabled && s.enabled) } else listOf(x) },
            rules = p.rules.map { r -> r.copy(from = if (r.from == id) s.parts.first().id else r.from, to = if (r.to == id) s.parts.last().id else r.to) },
        )
    }

    /** חזרה לסדר ולזמנים ההתחלתיים. כלל שאפשר נשמר; כלל שהגבול שלו כבר לא קיים נכבה, וכלל על קטע שאינו קיים נמחק. */
    fun reset(p: Profile): Profile {
        val new = Templates.segments(p.nusach)
        fun find(id: String, first: Boolean): Pair<String, Boolean>? {
            new.firstOrNull { it.id == id }?.let { return id to true }
            fun edge(l: List<String>) = if (first) l.first() else l.last()
            val atom = p.segments.firstOrNull { it.id == id }?.let { edge(it.atoms) } ?: id
            val s = new.firstOrNull { atom in it.atoms } ?: return null
            return s.id to (edge(s.atoms) == atom)
        }
        return p.copy(segments = new, base = Templates.VERSION, rules = p.rules.mapNotNull { r ->
            val a = find(r.from, true) ?: return@mapNotNull null; val b = find(r.to, false) ?: return@mapNotNull null
            r.copy(from = a.first, to = b.first, enabled = r.enabled && a.second && b.second)
        })
    }

    /** קטעים מהסדר ההתחלתי שנמחקו, ואפשר להחזיר. */
    fun missing(p: Profile): List<Segment> {
        val have = p.segments.flatMap { it.atoms + it.id }.toSet()
        return Templates.atoms(p.nusach).filter { it.id !in have }
    }

    /** מחזיר קטע שנמחק למקומו: אחרי הקטע הקרוב שלפניו בסדר ההתחלתי. */
    fun restore(p: Profile, s: Segment): Profile {
        val before = Templates.atoms(p.nusach).map { it.id }.let { it.take(it.indexOf(s.id)) }
        val at = p.segments.indexOfLast { x -> x.atoms.any { it in before } } + 1
        return p.copy(segments = p.segments.take(at) + s + p.segments.drop(at))
    }
}
