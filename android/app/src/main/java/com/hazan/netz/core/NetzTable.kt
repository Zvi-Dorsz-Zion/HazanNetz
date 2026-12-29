package com.hazan.netz.core

import kotlin.math.abs

/**
 * לוח זמני נץ שהמשתמש הביא. המפתחות:
 * G2026-12-28 לועזי עם שנה, g12-28 לועזי לכל שנה, H5787-4-18 עברי עם שנה, h4-18 עברי לכל שנה.
 * הערך: שניות מחצות.
 */
class NetzTable(val times: Map<String, Int>) {
    fun find(days: Long): Int? {
        val (y, m, d) = Greg.fromDays(days)
        val h = Heb.fromDays(days)
        return times[greg(y, m, d)] ?: times[heb(h.year, h.month, h.day)]
            ?: times[hebAny(h.month, h.day, h.leap && h.month == 12)] ?: times[greg(null, m, d)]
    }

    fun encode(): String = times.entries.joinToString("\n") { "${it.key}=${it.value}" }

    companion object {
        fun decode(s: String) = NetzTable(LinkedHashMap<String, Int>().apply {
            s.lineSequence().forEach { l ->
                val i = l.indexOf('='); if (i > 0) l.substring(i + 1).trim().toIntOrNull()?.let { put(l.substring(0, i), it) }
            }
        })
        fun greg(y: Int?, m: Int, d: Int) = if (y != null) "G$y-$m-$d" else "g$m-$d"
        fun heb(y: Int, m: Int, d: Int) = "H$y-$m-$d"
        /** אדר א' מסומן L, כדי שלא יתערבב עם אדר של שנה פשוטה. */
        fun hebAny(m: Int, d: Int, adarA: Boolean) = "h$m${if (adarA) "L" else ""}-$d"
    }
}

/**
 * @property columns שמות עמודות השעה, כשיש יותר מאחת.
 * @property column העמודה שנבחרה.
 * @property skipped שורות שיש בהן שעה אבל לא הובן מהן תאריך.
 */
class Parsed(val table: NetzTable, val columns: List<String>, val column: Int, val skipped: List<String>)

/** קורא לוח נץ מטקסט, CSV, אקסל או HTML: תאריך ושעה בכל שורה, או טבלה של ימים מול חודשים. */
object NetzReader {
    private val TIME = Regex("""(?<![\d:.])(\d{1,2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?(?![\d:])""")
    private val GMONTHS = listOf(
        listOf("ינואר"), listOf("פברואר"), listOf("מרץ", "מרס"), listOf("אפריל"), listOf("מאי"), listOf("יוני"),
        listOf("יולי"), listOf("אוגוסט"), listOf("ספטמבר"), listOf("אוקטובר"), listOf("נובמבר"), listOf("דצמבר"))
    private val HMONTHS = listOf(
        1 to listOf("ניסן"), 2 to listOf("אייר", "איר"), 3 to listOf("סיון", "סיוון"), 4 to listOf("תמוז"),
        5 to listOf("מנחם אב", "אב"), 6 to listOf("אלול"), 7 to listOf("תשרי"), 8 to listOf("מרחשון", "מרחשוון", "חשון", "חשוון"),
        9 to listOf("כסלו", "כסליו"), 10 to listOf("טבת"), 11 to listOf("שבט"))

    /** חודש: לועזי, או עברי. adarA/adarB - אדר ראשון ושני. */
    private data class Mon(val greg: Boolean, val m: Int, val adarA: Boolean = false, val adarB: Boolean = false)
    /** שנה: עברית או לועזית. */
    private data class Year(val greg: Boolean, val y: Int)

    fun decodeText(b: ByteArray): String {
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        val s = String(b, Charsets.UTF_8)
        return if ('\uFFFD' in s) String(b, charset("windows-1255")) else s.removePrefix("\uFEFF")
    }

    fun rows(b: ByteArray): List<List<String>> {
        fun starts(vararg x: Int) = b.size >= x.size && x.indices.all { b[it] == x[it].toByte() }
        if (starts(0x50, 0x4B)) return Xlsx.read(b)
        if (starts(0xD0, 0xCF, 0x11, 0xE0)) throw IllegalArgumentException("זה קובץ אקסל בתבנית ישנה. יש לשמור אותו כ-xlsx או כ-CSV ולנסות שוב.")
        if (starts(0x25, 0x50, 0x44, 0x46)) return pdf(b)
        return rows(decodeText(b))
    }

    /** בטבלה של ימים מול חודשים תא ריק לא קיים בקובץ, ולכן משייכים כל שעה לעמודה לפי מקומה בעמוד. */
    private fun pdf(b: ByteArray): List<List<String>> {
        val pages = PdfText(b).pages()
        if (pages.all { it.isEmpty() }) throw IllegalArgumentException("אין בקובץ טקסט. כנראה הוא סרוק כתמונה.")
        return pages.flatMap { page ->
            var head: List<PdfCell>? = null
            page.map { row ->
                if (row.count { month(it.text) != null } >= 3) head = row
                val h = head
                if (h == null || h === row || row.none { TIME.containsMatchIn(it.text) }) row.map { it.text }
                else {
                    val near = h.sortedBy { it.x }.zipWithNext { p, q -> q.x - p.x }.minOrNull() ?: 0.0
                    val out = Array(h.size) { "" }
                    for (c in row) {
                        val i = h.indices.minByOrNull { abs(h[it].x - c.x) }!!
                        if (abs(h[i].x - c.x) <= near * 0.6) out[i] = (out[i] + " " + c.text).trim()
                    }
                    out.toList()
                }
            }
        }
    }

    fun rows(text: String): List<List<String>> {
        var t = text
        if (t.contains("<tr", true)) {
            t = t.replace(Regex("""(?is)<(script|style).*?</\1>"""), "").replace(Regex("[\r\n\t]+"), " ")
                .replace(Regex("(?i)</tr>|<tr[^>]*>|</p>"), "\n").replace(Regex("(?i)</t[dh]>"), "\t")
                .replace(Regex("(?i)<br[^>]*>"), " ").replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        }
        // סימני כיווניות שנדבקים לטקסט עברי
        t = t.replace(Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]"), "").replace('\u00A0', ' ')
        return t.split('\n').map { line ->
            val l = line.trimEnd('\r')
            val sep = listOf('\t', ';', '|', ',').firstOrNull { it in l }
            if (sep != null) l.split(sep).map { it.trim().removeSurrounding("\"").replace("\"\"", "\"").trim() }
            else l.trim().split(Regex(" {2,}")).map { it.trim() }
        }.filter { r -> r.any { it.isNotEmpty() } }
    }

    private fun secs(m: MatchResult): Int? {
        val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt(); val s = m.groupValues[3].ifEmpty { "0" }.toInt()
        return if (h < 24 && mi < 60 && s < 60) h * 3600 + mi * 60 + s else null
    }

    private fun month(raw: String): Mon? {
        val s = raw.trim().replace('׳', '\'').replace('’', '\'').replace('`', '\'').replace('״', '"')
        fun hit(n: String) = s == n || s == "ב$n"
        GMONTHS.forEachIndexed { i, l -> if (l.any(::hit)) return Mon(true, i + 1) }
        for ((m, l) in HMONTHS) if (l.any(::hit)) return Mon(false, m)
        val a = s.removePrefix("ב")
        return when (a) {
            "אדר" -> Mon(false, 12)
            "אדר א", "אדר א'", "אדר ראשון" -> Mon(false, 12, adarA = true)
            "אדר ב", "אדר ב'", "אדר שני" -> Mon(false, 13, adarB = true)
            else -> null
        }
    }

    private fun year(tok: String): Year? {
        tok.toIntOrNull()?.let { return when (it) { in 1950..2200 -> Year(true, it); in 5700..5960 -> Year(false, it); else -> null } }
        return Heb.year(tok)?.let { Year(false, it) }
    }

    private fun key(mon: Mon, day: Int, yr: Year?): String? {
        if (mon.greg) {
            val y = yr?.takeIf { it.greg }?.y
            return if (Greg.valid(y ?: 2024, mon.m, day)) NetzTable.greg(y, mon.m, day) else null
        }
        if (day !in 1..30) return null
        val y = yr?.takeIf { !it.greg }?.y ?: return NetzTable.hebAny(mon.m, day, mon.adarA)
        val leap = Heb.leap(y)
        val m = when {
            mon.m < 12 -> mon.m
            mon.adarA || mon.adarB -> if (leap) mon.m else return null
            else -> if (leap) return null else 12      // "אדר" סתם בשנה מעוברת אינו ברור
        }
        return if (day <= Heb.monthDays(y, m)) NetzTable.heb(y, m, day) else null
    }

    private val YMD = Regex("""(?<!\d)(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?!\d)""")
    private val DMY = Regex("""(?<!\d)(\d{1,2})[-/. ](\d{1,2})[-/. ](\d{4}|\d{2})(?!\d)""")
    private val DM = Regex("""(?<!\d)(\d{1,2})[-/.](\d{1,2})(?![\d])""")

    private fun dateKey(text: String, monthFirst: Boolean): String? {
        YMD.find(text)?.let { r ->
            val (y, m, d) = r.destructured
            if (Greg.valid(y.toInt(), m.toInt(), d.toInt())) return NetzTable.greg(y.toInt(), m.toInt(), d.toInt())
        }
        DMY.find(text)?.let { r ->
            val a = r.groupValues[1].toInt(); val b = r.groupValues[2].toInt()
            val y = r.groupValues[3].toInt().let { if (it < 100) it + 2000 else it }
            val d = if (monthFirst) b else a; val m = if (monthFirst) a else b
            if (Greg.valid(y, m, d)) return NetzTable.greg(y, m, d)
        }
        // יום + שם חודש + שנה (לא חובה). אם יש גם לועזי וגם עברי - עדיף מי שיש לו שנה.
        val tk = text.split(Regex("[\\s,/|]+")).filter { it.isNotEmpty() }
        val found = ArrayList<Pair<String, Boolean>>()
        var i = 0
        while (i < tk.size) {
            val two = if (i + 1 < tk.size) month(tk[i] + " " + tk[i + 1]) else null
            val mon = two ?: month(tk[i])
            val len = if (two != null) 2 else 1
            if (mon != null && i > 0) {
                val d = tk[i - 1].toIntOrNull() ?: if (mon.greg) null else Heb.day(tk[i - 1])
                val yr = tk.getOrNull(i + len)?.let { year(it) ?: year(it.removePrefix("ב")) }?.takeIf { it.greg == mon.greg }
                if (d != null) key(mon, d, yr)?.let { found += it to (yr != null) }
            }
            i += len
        }
        (found.firstOrNull { it.second } ?: found.firstOrNull())?.let { return it.first }
        DM.find(text)?.let { r ->
            val a = r.groupValues[1].toInt(); val b = r.groupValues[2].toInt()
            val d = if (monthFirst) b else a; val m = if (monthFirst) a else b
            if (Greg.valid(2024, m, d)) return NetzTable.greg(null, m, d)
        }
        return null
    }

    /**
     * @param column איזו עמודת שעה היא הנץ, או null לבחירה אוטומטית (לפי הכותרת, ואחריה לפי הקרבה ל-expected).
     * @param expected השעה המחושבת למפתח, אם ידוע מיקום.
     */
    fun parse(rows: List<List<String>>, column: Int? = null, expected: (String) -> Int? = { null }): Parsed {
        matrix(rows)?.let { return it }

        class Row(val src: String, val date: String, val times: List<Pair<Int, Int>>)   // (תא, שניות)
        val header = ArrayList<List<String>>()
        val list = ArrayList<Row>()
        for (r in rows) {
            val times = ArrayList<Pair<Int, Int>>()
            r.forEachIndexed { c, cell -> TIME.findAll(cell).forEach { m -> secs(m)?.let { times += c to it } } }
            if (times.isEmpty()) { if (list.isEmpty()) header += r; continue }
            list += Row(r.joinToString(" ").trim(), r.joinToString(" ") { TIME.replace(it, " ") }, times)
        }
        val pairs = list.mapNotNull { (DMY.find(it.date) ?: DM.find(it.date))?.takeIf { _ -> YMD.find(it.date) == null } }
        val monthFirst = pairs.any { it.groupValues[2].toInt() > 12 } && pairs.none { it.groupValues[1].toInt() > 12 }

        val nCols = list.maxOfOrNull { it.times.size } ?: 0
        val names = (0 until nCols).map { i ->
            val row = list.first { it.times.size > i }
            val cell = row.times[i].first
            val oneEach = row.times.map { it.first }.distinct().size == row.times.size
            val h = if (oneEach) header.asReversed().mapNotNull { it.getOrNull(cell)?.takeIf(String::isNotBlank) }.firstOrNull() else null
            (h ?: "עמודה ${i + 1}") + " (${Fmt.clock(row.times[i].second)})"
        }
        fun table(col: Int): Pair<LinkedHashMap<String, Int>, List<String>> {
            val out = LinkedHashMap<String, Int>(); val bad = ArrayList<String>()
            for (r in list) {
                val t = r.times.getOrNull(col)?.second
                val k = dateKey(r.date, monthFirst)
                if (t == null || k == null || !weekdayFits(r.date, k)) bad += r.src else out[k] = t
            }
            return out to bad
        }
        val byName = names.indexOfFirst { n -> n.contains("נץ") || n.contains("זריחה") || n.contains("sunrise", true) }
        val pick = column ?: when {
            nCols <= 1 -> 0
            byName >= 0 -> byName
            else -> (0 until nCols).minByOrNull { gap(NetzTable(table(it).first), expected) ?: 1e9 } ?: 0
        }
        val (t, bad) = table(pick)
        return Parsed(NetzTable(t), if (nCols > 1) names else emptyList(), pick, bad)
    }

    private val WEEK = mapOf("ראשון" to 0, "שני" to 1, "שלישי" to 2, "רביעי" to 3, "חמישי" to 4, "ששי" to 5, "שישי" to 5, "שבת" to 6)

    /** כשכתוב בשורה גם היום בשבוע, הוא צריך להתאים לתאריך. כך נתפסת קריאה שגויה. */
    private fun weekdayFits(text: String, key: String): Boolean {
        val p = key.drop(1).split('-'); if (p.size != 3) return true
        val tk = text.replace(Regex("אדר (ראשון|שני)"), "אדר").split(Regex("[\\s,|]+"))
        val w = tk.filterIndexed { i, t -> t in WEEK && tk.getOrNull(i - 1) !in listOf("ערב", "מוצאי", "חודש") }
        if (w.size != 1) return true
        val (a, m, d) = p.map { it.toInt() }
        return Greg.weekday(if (key[0] == 'G') Greg.toDays(a, m, d) else Heb.toDays(HebDate(a, m, d))) == WEEK[w[0]]
    }

    /** הפער האופייני בשניות בין הלוח לחישוב, או null אם אין למה להשוות. */
    fun gap(t: NetzTable, expected: (String) -> Int?): Double? {
        val d = t.times.entries.mapNotNull { e -> expected(e.key)?.let { abs(it - e.value).toDouble() } }
        return if (d.isEmpty()) null else Learn.median(d)
    }

    /** טבלה שבה כל עמודה היא חודש וכל שורה היא יום. בקובץ יכולות להיות כמה טבלאות, כל אחת עם השנה שלה. */
    private fun matrix(rows: List<List<String>>): Parsed? {
        fun split(r: List<String>) = if (r.size > 2) r else r.joinToString(" ").replace(Regex("אדר ([אב])(?=['׳\\s]|$)"), "אדר_$1").split(Regex("\\s+")).map { it.replace('_', ' ') }
        fun isHead(r: List<String>) = r.none { TIME.containsMatchIn(it) } && split(r).count { month(it) != null } >= 3
        val out = LinkedHashMap<String, Int>(); val bad = ArrayList<String>()
        var cols: List<Pair<Int, Mon>>? = null; var delimited = false; var yr: Year? = null
        val title = ArrayList<String>()                      // הטקסט שמעל הטבלה, לחיפוש השנה
        for (r in rows) {
            if (isHead(r)) {
                val head = split(r); delimited = r.size > 2
                val c = head.mapIndexedNotNull { i, t -> month(t)?.let { i to it } }; cols = c
                val greg = c.first().second.greg
                yr = (title + r).joinToString(" ").split(Regex("[\\s,()\\-/]+")).firstNotNullOfOrNull { year(it)?.takeIf { y -> y.greg == greg } } ?: yr?.takeIf { it.greg == greg }
                title.clear(); continue
            }
            val c = split(r); val timed = c.withIndex().filter { TIME.containsMatchIn(it.value) }
            val cs = cols
            if (timed.isEmpty() || cs == null) { title += r; continue }
            val src = r.joinToString(" ").trim()
            val day = c.filterIndexed { i, _ -> timed.none { it.index == i } }.firstNotNullOfOrNull { it.toIntOrNull()?.takeIf { d -> d in 1..31 } ?: Heb.day(it) }
            if (day == null) { bad += src; continue }
            // בלי מפרידים ברורים, שורה שחסר בה חודש אינה ניתנת לשיוך בטוח
            val at: List<Pair<Mon, String>>? = when {
                delimited && r.size > 2 -> cs.mapNotNull { (i, m) -> c.getOrNull(i)?.let { m to it } }
                timed.size == cs.size -> cs.mapIndexed { i, (_, m) -> m to timed[i].value }
                else -> null
            }
            if (at == null) { bad += src; continue }
            for ((m, cell) in at) {
                val t = TIME.find(cell)?.let(::secs) ?: continue
                key(m, day, yr)?.let { out[it] = t }
            }
        }
        return if (out.isEmpty()) null else Parsed(NetzTable(out), emptyList(), 0, bad)
    }
}
