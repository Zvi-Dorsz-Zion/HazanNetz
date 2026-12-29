package com.hazan.netz

import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import com.hazan.netz.core.*
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------- קטעים

class SegmentsScreen(a: MainActivity) : Screen(a) {
    override fun build(): View0 {
        val p = store.current!!; val day = DayInfo(store.nextNetz()?.days ?: store.today())
        return page("קטעים וזמנים", "הזמנים הם הקצב הרגיל שלכם. בתפילה עצמה הם נמתחים או מתקצרים לפי הזמן שעד הנץ. לחיצה על קטע פותחת אותו לשינוי, לפירוק או להורדה.") {
            add(a.button("חיבור קטעים") { a.open(MergeScreen(a)) }, 14)
            add(a.button("הוספת קטע") { addSegment(p) }, 6)
            p.segments.forEachIndexed { i, s ->
                val sub = listOfNotNull(
                    if (!s.enabled) "לא נכלל בתפילה" else null,
                    if (s.merged) "מחובר מ־${s.parts.size} קטעים" else null,
                    if (s.days != Days.ALL) s.days.label else null,
                    when (s.learned) { 0 -> "ברירת מחדל"; 1 -> "נלמד מתפילה אחת"; else -> "נלמד מ־${s.learned} תפילות" },
                ).joinToString(" · ")
                add(a.item(s.name, sub, Fmt.span(s.total), s.enabled) { a.open(SegmentEdit(a, i)) }, if (i == 0) 14 else 6)
            }
            add(a.text("סך הכול ביום הקרוב: ${Fmt.span(day.segments(p).sumOf { it.total })}", 16f), 14)
            add(a.button("חזרה לקטעים ולזמנים של ברירת המחדל") {
                a.ask("לחזור לברירת המחדל?", "כל הקטעים והזמנים בפרופיל ״${p.name}״ יחזרו לברירת המחדל. התפילות שנמדדו נשארות, ואפשר לחשב מהן שוב.", "לחזור") {
                    store.save(Merge.reset(p)); a.refresh()
                }
            }, 14)
        }
    }

    /** קטע חדש, או קטע מהסדר הרגיל שנמחק. */
    private fun addSegment(p: Profile) {
        val gone = Merge.missing(p)
        if (gone.isEmpty()) a.open(SegmentEdit(a, -1))
        else a.pick("הוספת קטע", listOf("קטע חדש") + gone.map { "החזרת ״${it.name}״" }) { i ->
            if (i == 0) a.open(SegmentEdit(a, -1)) else { store.save(Merge.restore(store.current!!, gone[i - 1])); a.refresh(); a.toast("הקטע חזר למקומו.") }
        }
    }
}

private typealias View0 = android.view.View

/** בוחרים קטע ראשון ואחרון, וכל מה שביניהם הופך לקטע אחד. */
class MergeScreen(a: MainActivity) : Screen(a) {
    private var from = -1
    private var to = -1
    private var typed: String? = null

    override fun build(): View0 {
        val p = store.current!!
        return page("חיבור קטעים", "מסמנים את הקטע הראשון ואת האחרון, וכל מה שביניהם יהיה קטע אחד. אפשר לפרק אותו בחזרה בכל עת.") {
            p.segments.forEachIndexed { i, s ->
                add(a.option(s.name, i in from..to && from >= 0, Fmt.span(s.total)) { pick(i); a.refresh() }, if (i == 0) 14 else 6)
                // הלחצן מיד מתחת לקטע האחרון שסומן, כדי שלא יצטרכו לחפש אותו בסוף הרשימה
                if (i == to) if (from == to) add(a.text("עכשיו מסמנים את הקטע האחרון, או את הראשון.", 15f, C.DAWN), 6) else confirm(p)
            }
        }
    }

    private fun android.widget.LinearLayout.confirm(p: Profile) {
        val list = p.segments.subList(from, to + 1); val auto = "${list.first().name} עד ${list.last().name}"
        add(a.text("${list.size} קטעים, ${Fmt.span(Merge.join(list, "", "").total)} ביום רגיל", 18f, bold = true), 12)
        add(a.text("השם של הקטע המחובר", 16f), 10)
        val f = a.field(typed ?: auto); add(f, 4)
        f.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable) { typed = e.toString().takeIf { it.isNotBlank() && it != auto } }
            override fun beforeTextChanged(c: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(c: CharSequence?, x: Int, y: Int, z: Int) {}
        })
        add(a.button("חיבור", true) {
            val name = f.text.toString().trim().ifEmpty { auto }; val lost = Merge.lost(p, from, to).filter { it.enabled }
            fun go() { store.save(Merge.join(p, from, to, "m${System.currentTimeMillis()}", name)); a.hideKeyboard(); a.back(); a.toast("הקטעים חוברו.") }
            if (lost.isEmpty()) go()
            else a.ask("לחבר?", "הכללים האלה תלויים בגבול שייעלם, ולכן יכובו:\n" + lost.joinToString("\n") { ruleText(p, it) }, "לחבר") { go() }
        }, 14)
    }

    private fun pick(i: Int) {
        when { from < 0 || i in from..to && from != to -> { from = i; to = i }; i < from -> from = i; else -> to = i }
    }
}

class SegmentEdit(a: MainActivity, private val index: Int) : Screen(a) {
    private val old: Segment? = store.current!!.segments.getOrNull(index)
    private var kind = old?.kind ?: Kind.NORMAL
    private var days = old?.days ?: Days.ALL
    private var enabled = old?.enabled ?: true
    private var name = old?.name ?: ""
    private var total = Fmt.span(old?.total ?: 30.0)
    private var aloud = Fmt.span(old?.aloud ?: 0.0)
    private var cue = old?.cue ?: ""
    private var min = (old?.minPct ?: 70).toString()
    private var max = (old?.maxPct ?: 160).toString()
    /** לקטע חדש: אחרי איזה קטע הוא נכנס. */
    private var after = store.current!!.segments.size - 1
    private var more = false
    private var collect: () -> Unit = {}

    /** בונה מחדש בלי לאבד מה שכבר הוקלד. */
    private fun redraw() { collect(); a.refresh() }

    override fun build(): View0 = page(old?.name ?: "קטע חדש", if (old?.merged == true) "קטע מחובר: ${old.parts.joinToString(", ") { it.name }}." else null) {
        val p = store.current!!
        add(a.text("שם", 16f), 14); val fName = a.field(name); add(fName, 4)
        if (old == null) {
            val places = listOf("בתחילת התפילה") + p.segments.map { "אחרי ״${it.name}״" }
            add(a.text("מקום", 16f), 14)
            add(a.button(places[after + 1]) { a.pick("איפה הקטע?", places) { i -> after = i - 1; redraw() } }, 4)
        }
        add(a.text("משך הקטע (דקות:שניות)", 16f), 14); val fTotal = a.field(total, "0:45", true); add(fTotal, 4)
        add(a.text("מתוכו, הסיום של החזן בקול", 16f), 14); val fAloud = a.field(aloud, "0:10", true); add(fAloud, 4)
        add(a.text("כולל ההמתנה לציבור. בקטע שכולו בקול כותבים כאן את כל המשך.", 14f, C.SOFT), 2)
        if (old != null) add(a.check("הקטע נכלל בתפילה", enabled) { enabled = it }, 10)

        var fCue: android.widget.EditText? = null; var fMin: android.widget.EditText? = null; var fMax: android.widget.EditText? = null
        add(a.button(if (more) "פחות אפשרויות" else "עוד אפשרויות") { more = !more; redraw() }, 10)
        if (more) {
            if (old?.merged != true) {
                add(a.text("מתי אומרים", 16f), 14)
                add(a.choice(Days.entries.map { it.label }, days.ordinal) { days = Days.entries[it]; redraw() }, 4)
            }
            add(a.text("כמה הקטע גמיש כשצריך להאט או להזדרז", 16f), 14)
            add(a.choice(Kind.entries.map { it.label + when (it) { Kind.NORMAL -> ": גמיש"; Kind.SHEMA -> ": גמיש פחות"; else -> ": כמעט לא משתנה" } }, kind.ordinal) {
                collect(); kind = Kind.entries[it]; min = (kind.min * 100).roundToInt().toString(); max = (kind.max * 100).roundToInt().toString(); a.refresh()
            }, 4)
            add(a.text("הכי מהר והכי לאט, באחוזים מהמשך הרגיל", 16f), 14)
            fMin = a.field(min, "70", true); fMax = a.field(max, "160", true)
            add(a.line { add(fMin, w = 0, weight = 1f); add(a.text("עד", 16f), w = WRAP_CONTENT, start = 8); add(fMax, w = 0, weight = 1f, start = 8) }, 4)
            add(a.text("למשל 70 עד 160: קטע של דקה יימשך בין 0:42 ל־1:36. אחרי איחור גדול מקצרים גם מתחת לזה.", 14f, C.SOFT), 2)
            add(a.text("מילות הסיום של החזן, לתזכורת (לא חובה)", 16f), 14); fCue = a.field(cue); add(fCue, 4)
        }
        collect = {
            name = fName.text.toString().trim(); total = fTotal.text.toString(); aloud = fAloud.text.toString()
            fCue?.let { cue = it.text.toString().trim() }; fMin?.let { min = it.text.toString() }; fMax?.let { max = it.text.toString() }
        }
        add(a.button("שמירה", true) { collect(); save() }, 16)
        if (old != null) {
            if (old.merged) add(a.button("פירוק לקטעים נפרדים") {
                a.ask("לפרק את ״${old.name}״?", "הוא יחזור להיות ${old.parts.size} קטעים: ${old.parts.joinToString(", ") { it.name }}.", "לפרק") { store.save(Merge.split(store.current!!, old.id)); a.back() }
            }, 10)
            add(a.line {
                add(a.button("הזזה למעלה") { move(-1) }, w = 0, weight = 1f)
                add(a.button("הזזה למטה") { move(1) }, w = 0, weight = 1f, start = 8)
            }, 10)
            add(a.button("מחיקת הקטע") {
                a.ask("למחוק את ״${old.name}״?", "אפשר גם רק להוריד את הסימון ״הקטע נכלל בתפילה״, ואז הזמן שלו נשמר.", "מחיקה") {
                    val c = store.current!!
                    if (c.segments.size < 2) a.toast("חייב להישאר קטע אחד לפחות.")
                    else { store.save(c.copy(segments = c.segments.filter { it.id != old.id }, rules = c.rules.filter { it.from != old.id && it.to != old.id })); a.back() }
                }
            }, 8)
        }
    }

    private fun move(d: Int) {
        val p = store.current!!; val i = p.segments.indexOfFirst { it.id == old!!.id }; val j = i + d
        if (j !in p.segments.indices) return
        store.save(p.copy(segments = p.segments.toMutableList().apply { add(j, removeAt(i)) }))
        a.toast(if (j == 0) "עכשיו ראשון" else "עכשיו אחרי ״${store.current!!.segments[j - 1].name}״")
    }

    private fun save() {
        val t = Fmt.parseSpan(total); val al = Fmt.parseSpan(aloud); val lo = min.toIntOrNull(); val hi = max.toIntOrNull()
        val err = when {
            name.isEmpty() -> "חסר שם לקטע."
            t == null || t < 1 || t > 3600 -> "משך הקטע לא ברור. כותבים למשל 1:20."
            al == null || al > t -> "הסיום בקול לא יכול להיות ארוך מהקטע."
            lo == null || lo !in 30..100 -> "האחוז המהיר צריך להיות בין 30 ל־100."
            hi == null || hi !in 100..400 -> "האחוז האיטי צריך להיות בין 100 ל־400."
            else -> null
        }
        if (err != null) { a.toast(err); return }
        val p = store.current!!; val quiet = (t!! - al!!).toDouble()
        if (old == null) {
            val s = Segment("s${System.currentTimeMillis()}", name, kind, quiet, al.toDouble(), days, cue, enabled, 0, lo!!, hi!!)
            store.save(p.copy(segments = p.segments.take(after + 1) + s + p.segments.drop(after + 1)))
        } else {
            // בלי שינוי בזמנים שומרים על השברים שנלמדו
            val same = abs(old.total - t) < 0.6 && abs(old.aloud - al) < 0.6
            val s = (if (same) old else Merge.times(old, quiet, al.toDouble()).copy(learned = 0)).copy(name = name, kind = kind, days = days, cue = cue, enabled = enabled, minPct = lo!!, maxPct = hi!!)
            store.save(p.copy(segments = p.segments.map { if (it.id == s.id) s else it }))
        }
        a.hideKeyboard(); a.back()
    }
}

// ---------------------------------------------------------------- כללי בית הכנסת

fun ruleText(p: Profile, r: Rule): String {
    fun nm(id: String) = p.segments.firstOrNull { it.id == id }?.name ?: "?"
    val i = p.segments.indexOfFirst { it.id == r.to }
    val end = p.segments.getOrNull(i + 1)?.name ?: AMIDA
    val range = if (r.from == r.to) nm(r.from) else "מ${nm(r.from)} עד $end"
    return "$range: ${r.kind.label} ${Fmt.span(r.seconds.toDouble())}"
}

class RulesScreen(a: MainActivity) : Screen(a) {
    override fun build(): View0 {
        val p = store.current!!
        return page("כללי בית הכנסת", "כמה זמן מקדישים לכל חלק. אם כלל לא מסתדר עם הזמן שעד הנץ, הנץ קודם, והאפליקציה מודיעה.") {
            p.rules.forEachIndexed { i, r ->
                add(a.item(ruleText(p, r), if (r.enabled) r.days.label else "כבוי", on = r.enabled) { a.open(RuleEdit(a, r, false)) }, if (i == 0) 14 else 6)
            }
            if (p.rules.isEmpty()) add(a.text("עוד אין כללים. בלי כללים הזמן מתחלק לפי הקצב הרגיל.", 16f), 14)
            else {
                val day = DayInfo(store.nextNetz()?.days ?: store.today())
                val st = StartPlan.of(p, day, 0)
                add(a.text("עם הכללים, התפילה ביום הקרוב אורכת ${Fmt.span(st.natural)} דקות בקצב הרגיל.", 15f, C.SOFT), 12)
                HomeScreen.notes(st, p).forEach { add(a.text(it, 15f, C.WARN), 6) }
            }
            add(a.text("הוספת כלל", 18f, bold = true), 20)
            // הגבולות יכולים להיות גם קטעים מחוברים, ובלבד שהגבול עצמו קיים
            fun preset(label: String, from: String, to: String, top: Int) {
                val x = p.segments.firstOrNull { it.atoms.first() == from } ?: return; val y = p.segments.firstOrNull { it.atoms.last() == to } ?: return
                add(a.button(label) { new(x.id, y.id) }, top)
            }
            preset("כמה זמן עד קריאת שמע", "yishtabach", "ahava", 8)
            preset("כמה זמן לקריאת שמע", "shema", "vayomer", 6)
            preset("כמה זמן מקריאת שמע ועד שמונה עשרה", "shema", "mikamocha", 6)
            add(a.button("כלל אחר") { new(p.segments.first().id, p.segments.first().id) }, 6)
        }
    }

    private fun new(from: String, to: String) {
        val p = store.current!!; val o = p.segments.map { it.id }
        val day = DayInfo(store.nextNetz()?.days ?: store.today())
        val now = day.segments(p).filter { o.indexOf(it.id) in o.indexOf(from)..o.indexOf(to) }.sumOf { it.total }.roundToInt()
        a.open(RuleEdit(a, Rule("r${System.currentTimeMillis()}", from, to, RuleKind.EXACT, now, days = if (day.shabbat) Days.SHABBAT else Days.WEEKDAY), true))
    }
}

class RuleEdit(a: MainActivity, private var r: Rule, private val isNew: Boolean) : Screen(a) {
    private var time = Fmt.span(r.seconds.toDouble())
    override fun build(): View0 {
        val p = store.current!!; val names = p.segments.map { it.name }
        fun at(id: String) = p.segments.indexOfFirst { it.id == id }.coerceAtLeast(0)
        return page(if (isNew) "כלל חדש" else "עריכת כלל") {
            lateinit var f: android.widget.EditText
            fun redraw(n: Rule) { time = f.text.toString(); r = n; a.refresh() }
            add(a.text("מתחילת", 16f), 14)
            add(a.button(names[at(r.from)]) { a.pick("מתחילת", names) { i -> redraw(r.copy(from = p.segments[i].id, to = p.segments[maxOf(i, at(r.to))].id)) } }, 4)
            add(a.text("ועד תחילת", 16f), 14)
            val from = at(r.from); val ends = names.drop(from + 1) + AMIDA
            add(a.button(ends[(at(r.to) - from).coerceIn(ends.indices)]) { a.pick("ועד תחילת", ends) { i -> redraw(r.copy(to = p.segments[from + i].id)) } }, 4)
            val range = p.segments.subList(from, maxOf(from, at(r.to)) + 1).map { it.id }.toSet()
            val inside = DayInfo(store.nextNetz()?.days ?: store.today()).segments(p).filter { it.id in range }
            val nat = inside.sumOf { it.total }
            add(a.text("הזמן", 16f), 14)
            add(a.choice(RuleKind.entries.map { it.label }, r.kind.ordinal) { redraw(r.copy(kind = RuleKind.entries[it])) }, 4)
            f = a.field(time, "5:00", true); add(f, 8)
            add(a.text(if (inside.isEmpty()) "החלק הזה לא נאמר ביום הקרוב." else "בקצב הרגיל החלק הזה אורך ${Fmt.span(nat)}. אפשר בין ${Fmt.span(inside.sumOf { it.quiet * it.minPct / 100 + it.aloud * if (it.quiet > 0) 0.85 else it.minPct / 100.0 })} ל־${Fmt.span(inside.sumOf { it.quiet * it.maxPct / 100 + it.aloud * if (it.quiet > 0) 1.3 else it.maxPct / 100.0 })}.", 14f, C.SOFT), 4)
            add(a.text("מתי הכלל תקף", 16f), 14)
            add(a.choice(Days.entries.map { it.label }, r.days.ordinal) { redraw(r.copy(days = Days.entries[it])) }, 4)
            if (!isNew) add(a.check("הכלל פעיל", r.enabled) { r = r.copy(enabled = it) }, 10)
            add(a.button("שמירה", true) {
                val s = Fmt.parseSpan(f.text.toString())
                if (s == null || s !in 1..7200) a.toast("הזמן לא ברור. כותבים למשל 5:00.")
                else {
                    val n = r.copy(seconds = s); val c = store.current!!
                    store.save(c.copy(rules = if (isNew) c.rules + n else c.rules.map { if (it.id == n.id) n else it })); a.back()
                }
            }, 16)
            if (!isNew) add(a.button("מחיקת הכלל") {
                a.ask("למחוק את הכלל?", ruleText(p, r), "מחיקה") { val c = store.current!!; store.save(c.copy(rules = c.rules.filter { it.id != r.id })); a.back() }
            }, 8)
        }
    }
}

// ---------------------------------------------------------------- פרופילים

class ProfilesScreen(a: MainActivity) : Screen(a) {
    override fun build(): View0 {
        val cur = store.current!!
        return page("פרופילים", "לכל פרופיל קטעים, זמנים וכללים משלו: לפי חזן, נוסח או בית כנסת.") {
            add(a.choice(store.profiles.map { "${it.name} (${it.nusach.label})" }, store.profiles.indexOfFirst { it.id == cur.id }) { store.currentId = store.profiles[it].id; a.refresh() }, 14)
            add(a.text("הפרופיל הנבחר", 18f, bold = true), 18)
            val f = a.field(cur.name); add(f, 6)
            add(a.button("שמירת השם") {
                val n = f.text.toString().trim(); if (n.isEmpty()) a.toast("חסר שם.") else { store.save(cur.copy(name = n)); a.hideKeyboard(); a.refresh() }
            }, 6)
            add(a.button("שכפול") { val c = cur.copy(id = id(), name = "${cur.name}, עותק"); store.save(c); store.currentId = c.id; a.refresh() }, 6)
            add(a.button("שמירה לקובץ") {
                a.saveFile("קצב תפילה - ${cur.name.replace(Regex("[\\\\/:*?\"<>|]"), " ")}.json", "application/json", Codec.profile(cur).put("type", TYPE).toString(1).toByteArray())
            }, 6)
            if (store.profiles.size > 1) add(a.button("מחיקה") {
                a.ask("למחוק את ״${cur.name}״?", "גם התפילות שנמדדו בו יימחקו. אי אפשר לשחזר, אלא אם נשמר לקובץ.", "מחיקה") { store.delete(cur); store.currentId = store.profiles.first().id; a.refresh() }
            }, 6)
            add(a.text("פרופיל חדש", 18f, bold = true), 20)
            Nusach.entries.forEach { n -> add(a.button("נוסח ${n.label}") { val c = Templates.profile(id(), "נוסח ${n.label}", n); store.save(c); store.currentId = c.id; a.refresh() }, 6) }
            add(a.button("טעינה מקובץ") {
                a.openFile { b, _ ->
                    val p = runCatching { org.json.JSONObject(String(b, Charsets.UTF_8)).let { require(it.optString("type") == TYPE); Codec.profile(it) } }.getOrNull()
                    if (p == null) a.toast("זה לא קובץ פרופיל של חזן הנץ.")
                    else { val c = p.copy(id = id()); store.save(c); store.currentId = c.id; a.refresh(); a.toast("נטען: ${c.name}") }
                }
            }, 6)
        }
    }
    private fun id() = "p${System.currentTimeMillis()}"
    companion object { const val TYPE = "hazan-netz-profile" }
}

// ---------------------------------------------------------------- תפילות שנמדדו

class HistoryScreen(a: MainActivity) : Screen(a) {
    override fun build(): View0 {
        val p = store.current!!; val l = store.sessions.filter { it.profile == p.id }
        return page("תפילות קודמות", p.name) {
            if (l.isEmpty()) add(a.text("עוד לא נמדדו תפילות.", 16f), 14)
            l.forEachIndexed { i, s ->
                add(a.item(DayInfo(store.daysOf(s.id)).label, SummaryScreen.kindOf(s) + if (s.learning && !s.include) ", לא נכלל בחישוב" else "", SummaryScreen.result(s)) { a.open(SummaryScreen(a, s.id)) }, if (i == 0) 14 else 6)
            }
        }
    }
}

class SummaryScreen(a: MainActivity, private val id: Long) : Screen(a) {
    companion object {
        fun kindOf(s: Session) = if (s.practice) "תרגול" else if (s.learning) "לימוד" else "תפילה"
        fun result(s: Session): String? {
            if (s.target == 0L) return null
            val d = ((s.end ?: return null) - s.target) / 1000.0
            return if (abs(d) < 1) "בדיוק" else if (d > 0) "איחור ${Fmt.span(d)}" else "הקדמה ${Fmt.span(-d)}"
        }
    }

    override fun build(): View0 {
        val s = store.sessions.first { it.id == id }; val p = store.profiles.first { it.id == s.profile }
        return page(kindOf(s), DayInfo(store.daysOf(s.id)).label) {
            val d = s.end?.let { (it - s.target) / 1000.0 }
            if (s.target != 0L) add(a.text(when {
                d == null -> "לא סומנה תחילת שמונה עשרה."
                abs(d) < 1 -> "שמונה עשרה התחילה בדיוק בנץ."
                d > 0 -> "שמונה עשרה התחילה ${Fmt.words(d)} אחרי הנץ."
                else -> "שמונה עשרה התחילה ${Fmt.words(d)} לפני הנץ."
            }, 20f, bold = true), 14)

            if (s.learning && !s.practice) {
                val used = store.sessions.filter { it.learning && it.include && !it.practice && it.profile == p.id && it.samples.isNotEmpty() }
                add(a.check("לכלול את התפילה הזו בחישוב הקצב", s.include) { store.save(s.copy(include = it)); a.refresh() }, 10)
                if (used.isNotEmpty()) add(a.button("עדכון הקצב לפי ${if (used.size == 1) "תפילת לימוד אחת" else "${used.size} תפילות לימוד"}", true) {
                    val n = Learn.fromLearning(p, store.sessions); store.save(n)
                    a.toast("הקצב עודכן. ${n.segments.count { it.learned > 0 }} קטעים נלמדו."); a.refresh()
                }, 8)
            }
            if (!s.learning && !s.practice && s.id > store.baseAt) {
                val g = Learn.suggest(p, s)
                if (g.isNotEmpty()) {
                    add(a.text("הצעה לעדכון הקצב", 18f, bold = true), 16)
                    g.forEach { x -> add(a.text("${p.segments.first { it.id == x.seg }.name}: מ־${Fmt.span(x.old)} ל־${Fmt.span(x.new)}", 16f), 4) }
                    add(a.button("עדכון", true) {
                        store.save(Learn.applySuggestions(p, g))
                        // כדי שאותה תפילה לא תציע שוב את אותו תיקון
                        store.save(s.copy(samples = s.samples.map { it.copy(planned = null) })); a.toast("הקצב עודכן."); a.refresh()
                    }, 8)
                }
            }
            add(a.text("הקטעים שנמדדו", 18f, bold = true), 18)
            if (s.samples.isEmpty()) add(a.text("לא נמדד שום קטע. קטע נמדד כשלוחצים גם בתחילתו וגם בתחילת הבא אחריו.", 16f, C.SOFT), 6)
            s.samples.forEach { x ->
                val sub = x.planned?.let { "תוכנן ${Fmt.span(it)}" } ?: x.quiet?.let { "מתוכו בקול ${Fmt.span(x.total - it)}" }
                add(a.item(p.nameOf(x.seg) ?: "קטע שנמחק", sub, Fmt.span(x.total)), 6)
            }
            add(a.button("מחיקת התפילה מהרשימה") { a.ask("למחוק את המדידה?", "אי אפשר לשחזר אותה.", "מחיקה") { store.delete(s); a.back() } }, 18)
        }
    }
}
