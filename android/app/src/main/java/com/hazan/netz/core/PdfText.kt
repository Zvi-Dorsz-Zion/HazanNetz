package com.hazan.netz.core

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.hypot

/** תא טקסט בעמוד: x הוא מרכז התא. */
class PdfCell(val x: Double, val text: String)

/**
 * קורא טקסט מ-PDF לפי המיקום בעמוד, בלי ספרייה חיצונית.
 * מיועד ללוחות שמופקים מדפדפן (כמו "עתים לבינה"): טקסט אמיתי עם טבלת ToUnicode. קובץ סרוק או מוצפן לא נקרא.
 */
class PdfText(private val b: ByteArray) {
    private data class Name(val s: String)
    private data class Ref(val n: Int)
    private class Op(val s: String)
    private class Stream(val dict: Map<*, *>, val raw: ByteArray)
    private object End

    private val objs = HashMap<Int, Any?>()

    // ---- קריאת ערכים
    private inner class Lex(val d: ByteArray, var p: Int = 0, val refs: Boolean = true) {
        fun white(c: Int) = c == 32 || c == 10 || c == 13 || c == 9 || c == 12 || c == 0
        fun delim(c: Int) = c.toChar() in "()<>[]{}/%"
        fun at(i: Int) = if (i < d.size) d[i].toInt() and 255 else -1
        fun skip() {
            while (p < d.size) {
                val c = at(p)
                if (white(c)) p++ else if (c == '%'.code) { while (p < d.size && at(p) != 10 && at(p) != 13) p++ } else return
            }
        }

        fun next(depth: Int = 0): Any? {
            skip(); if (p >= d.size || depth > 60) return End
            val c = at(p).toChar()
            when {
                c == '/' -> { p++; val s = p; while (p < d.size && !white(at(p)) && !delim(at(p))) p++; return Name(name(String(d, s, p - s, Charsets.ISO_8859_1))) }
                c == '(' -> return literal()
                c == '<' && at(p + 1) == '<'.code -> {
                    p += 2; val m = HashMap<String, Any?>()
                    while (true) {
                        val k = next(depth + 1)
                        if (k === End || k is Op) { if (k is Op && k.s == ">>" || k === End) return m else continue }
                        val v = next(depth + 1); if (v === End || v is Op && v.s == ">>") return m
                        if (k is Name) m[k.s] = v
                    }
                }
                c == '>' && at(p + 1) == '>'.code -> { p += 2; return Op(">>") }
                c == '<' -> {
                    p++; val o = ByteArrayOutputStream(); var hi = -1
                    while (p < d.size && at(p) != '>'.code) { val v = Character.digit(at(p), 16); if (v >= 0) { if (hi < 0) hi = v else { o.write(hi * 16 + v); hi = -1 } }; p++ }
                    if (hi >= 0) o.write(hi * 16); p++; return o.toByteArray()
                }
                c == '[' -> { p++; val l = ArrayList<Any?>(); while (true) { val v = next(depth + 1); if (v === End || v is Op && v.s == "]") return l; l += v } }
                c == ']' || c == '{' || c == '}' || c == ')' || c == '>' -> { p++; return Op(c.toString()) }
            }
            val s = p; while (p < d.size && !white(at(p)) && !delim(at(p))) p++
            val t = String(d, s, p - s, Charsets.ISO_8859_1)
            val num = t.toDoubleOrNull()
            if (num != null) {
                if (refs && t.all { it.isDigit() }) {                 // הפניה: "12 0 R"
                    val save = p; skip(); val g = p; while (at(p) in 48..57) p++
                    if (p > g) { skip(); if (at(p) == 'R'.code && (at(p + 1) == -1 || white(at(p + 1)) || delim(at(p + 1)))) { p++; return Ref(num.toInt()) } }
                    p = save
                }
                return num
            }
            return when (t) { "true" -> true; "false" -> false; "null" -> null; else -> Op(t) }
        }

        private fun name(s: String) = if ('#' !in s) s else Regex("#([0-9A-Fa-f]{2})").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }

        private fun literal(): ByteArray {
            p++; val o = ByteArrayOutputStream(); var depth = 1
            while (p < d.size) {
                var c = at(p++)
                when (c.toChar()) {
                    '(' -> { depth++; o.write(c) }
                    ')' -> { if (--depth == 0) break; o.write(c) }
                    '\\' -> {
                        c = at(p++)
                        when (c.toChar()) {
                            'n' -> o.write(10); 'r' -> o.write(13); 't' -> o.write(9); 'b' -> o.write(8); 'f' -> o.write(12)
                            '\r' -> if (at(p) == 10) p++
                            '\n' -> {}
                            in '0'..'7' -> { var v = c - 48; var n = 1; while (n < 3 && at(p) in 48..55) { v = v * 8 + at(p++) - 48; n++ }; o.write(v) }
                            else -> o.write(c)
                        }
                    }
                    else -> o.write(c)
                }
            }
            return o.toByteArray()
        }
    }

    private fun find(what: String, from: Int): Int {
        val w = what.toByteArray(Charsets.ISO_8859_1)
        var i = from
        while (i <= b.size - w.size) { var k = 0; while (k < w.size && b[i + k] == w[k]) k++; if (k == w.size) return i; i++ }
        return -1
    }

    /** סורק את כל האובייקטים בקובץ לפי הסדר, בלי להסתמך על טבלת המיקומים. */
    private fun scan() {
        val streams = ArrayList<Int>()
        var i = 0
        while (true) {
            val o = find("obj", i); if (o < 0) break
            i = o + 3
            var q = o - 1
            fun back(test: (Int) -> Boolean): Int { val e = q; while (q >= 0 && test(b[q].toInt() and 255)) q--; return e - q }
            val ws: (Int) -> Boolean = { it == 32 || it == 10 || it == 13 || it == 9 }; val dg: (Int) -> Boolean = { it in 48..57 }
            back(ws); if (back(dg) == 0 || back(ws) == 0) continue
            val e = q; if (back(dg) == 0) continue
            val num = String(b, q + 1, e - q, Charsets.ISO_8859_1).toIntOrNull() ?: continue
            val lx = Lex(b, o + 3); val v = lx.next(); i = maxOf(i, lx.p)
            lx.skip()
            if (v is Map<*, *> && lx.p + 6 <= b.size && String(b, lx.p, 6, Charsets.ISO_8859_1) == "stream") {
                var s = lx.p + 6; if (lx.at(s) == 13) s++; if (lx.at(s) == 10) s++
                val len = (v["Length"] as? Double)?.toInt()
                val end = if (len != null && s + len <= b.size && find("endstream", s + len).let { it >= 0 && it - (s + len) <= 4 }) s + len else find("endstream", s).let { if (it < 0) b.size else it }
                objs[num] = Stream(v, b.copyOfRange(s, end)); streams += num; i = end
            } else objs[num] = if (v === End || v is Op) null else v
        }
        for (n in streams) {
            val s = objs[n] as Stream
            if (s.dict["Type"] != Name("ObjStm")) continue
            val d = data(s); val first = num(s.dict["First"]).toInt(); val lx = Lex(d, 0, false)
            val index = (0 until num(s.dict["N"]).toInt()).map { num(lx.next()).toInt() to num(lx.next()).toInt() }
            for ((id, off) in index) if (id !in objs) objs[id] = Lex(d, first + off).next().let { if (it === End || it is Op) null else it }
        }
    }

    private fun get(v: Any?): Any? { var x = v; var n = 0; while (x is Ref && n++ < 20) x = objs[x.n]; return x }
    private fun num(v: Any?) = (get(v) as? Double) ?: 0.0
    private fun dict(v: Any?): Map<*, *> = get(v).let { (it as? Map<*, *>) ?: (it as? Stream)?.dict ?: emptyMap<Any, Any>() }
    private fun arr(v: Any?): List<*> = get(v) as? List<*> ?: emptyList<Any>()

    private fun data(s: Stream): ByteArray {
        val f = get(s.dict["Filter"]).let { if (it is List<*>) it.map(::get) else listOfNotNull(it) }
        if (f.isEmpty()) return s.raw
        if (f != listOf(Name("FlateDecode"))) return ByteArray(0)
        val inf = Inflater(); val o = ByteArrayOutputStream(); val buf = ByteArray(16384)
        try {
            inf.setInput(s.raw)
            while (!inf.finished()) { val n = inf.inflate(buf); if (n == 0) break; o.write(buf, 0, n); if (o.size() > 60_000_000) throw IllegalArgumentException("הקובץ גדול מדי") }
        } catch (e: java.util.zip.DataFormatException) { /* מה שנפרש עד כאן */ } finally { inf.end() }
        return o.toByteArray()
    }

    // ---- גופנים
    private inner class Font(d: Map<*, *>) {
        val wide = d["Subtype"] == Name("Type0")
        val uni = HashMap<Int, String>(); val widths = HashMap<Int, Double>(); var dw = if (wide) 1000.0 else 500.0
        init {
            (get(d["ToUnicode"]) as? Stream)?.let { cmap(data(it)) }
            if (wide) {
                val c = dict(arr(d["DescendantFonts"]).firstOrNull()); (get(c["DW"]) as? Double)?.let { dw = it }
                val w = arr(c["W"]); var i = 0
                while (i + 1 < w.size) {
                    val a = num(w[i]).toInt(); val x = get(w[i + 1])
                    if (x is List<*>) { x.forEachIndexed { k, v -> widths[a + k] = num(v) }; i += 2 }
                    else { if (i + 2 < w.size) for (k in a..minOf(num(x).toInt(), a + 70000)) widths[k] = num(w[i + 2]); i += 3 }
                }
            } else {
                val f = num(d["FirstChar"]).toInt(); arr(d["Widths"]).forEachIndexed { k, v -> widths[f + k] = num(v) }
                if (d["Subtype"] == Name("Type3")) { val s = abs(num(arr(d["FontMatrix"]).firstOrNull())) * 1000; if (s > 0) for (k in widths.keys.toList()) widths[k] = widths[k]!! * s }
            }
        }
        private fun code(x: ByteArray) = x.fold(0) { a, v -> a * 256 + (v.toInt() and 255) }
        private fun cmap(t: ByteArray) {
            val lx = Lex(t, 0, false); val st = ArrayList<Any?>()
            while (true) {
                val v = lx.next(); if (v === End) break
                if (v !is Op) { st += v; continue }
                if (v.s == "endbfchar") { var i = 0; val l = st.filter { it is ByteArray }; while (i + 1 < l.size) { uni[code(l[i] as ByteArray)] = String(l[i + 1] as ByteArray, Charsets.UTF_16BE); i += 2 } }
                if (v.s == "endbfrange") {
                    val l = st.filter { it is ByteArray || it is List<*> }; var i = 0
                    while (i + 2 < l.size) {
                        val a = code(l[i] as ByteArray); val z = code(l[i + 1] as ByteArray); val to = l[i + 2]
                        if (to is List<*>) to.forEachIndexed { k, x -> if (x is ByteArray) uni[a + k] = String(x, Charsets.UTF_16BE) }
                        else { val s = String(to as ByteArray, Charsets.UTF_16BE); if (s.isNotEmpty()) for (k in a..minOf(z, a + 65535)) uni[k] = s.dropLast(1) + (s.last() + (k - a)) }
                        i += 3
                    }
                }
                st.clear()
            }
        }
        fun text(c: Int): String = uni[c] ?: if (!wide && c in 32..126) c.toChar().toString() else ""
    }

    // ---- תוכן העמוד
    private class Glyph(val x: Double, val y: Double, val w: Double, val size: Double, val s: String)

    /** a b c d e f */
    private fun mul(m: DoubleArray, n: DoubleArray) = doubleArrayOf(
        m[0] * n[0] + m[1] * n[2], m[0] * n[1] + m[1] * n[3], m[2] * n[0] + m[3] * n[2], m[2] * n[1] + m[3] * n[3],
        m[4] * n[0] + m[5] * n[2] + n[4], m[4] * n[1] + m[5] * n[3] + n[5])

    private val fonts = HashMap<Any, Font>()

    private fun run(content: ByteArray, res: Map<*, *>, base: DoubleArray, out: ArrayList<Glyph>, depth: Int) {
        class St(val ctm: DoubleArray, val font: Font?, val size: Double, val tc: Double, val tw: Double, val tz: Double, val tl: Double, val rise: Double)
        var ctm = base; var font: Font? = null; var size = 1.0; var tc = 0.0; var tw = 0.0; var tz = 1.0; var tl = 0.0; var rise = 0.0
        val id = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0); var tm = id; var lm = id
        val stack = ArrayList<St>(); val a = ArrayList<Any?>(); val lx = Lex(content, 0, false)
        fun n(i: Int) = a.getOrNull(i) as? Double ?: 0.0
        fun mat() = DoubleArray(6) { n(it) }
        fun line(x: Double, y: Double) { lm = mul(doubleArrayOf(1.0, 0.0, 0.0, 1.0, x, y), lm); tm = lm }
        fun show(s: ByteArray) {
            val f = font ?: return; val step = if (f.wide) 2 else 1; var i = 0
            while (i + step <= s.size) {
                val c = if (step == 2) (s[i].toInt() and 255) * 256 + (s[i + 1].toInt() and 255) else s[i].toInt() and 255
                val w = (f.widths[c] ?: f.dw) / 1000 * size
                val m = mul(doubleArrayOf(tz, 0.0, 0.0, 1.0, 0.0, rise), mul(tm, ctm)); val t = f.text(c)
                if (t.isNotBlank()) out += Glyph(m[4], m[5], w * hypot(m[0], m[1]), size * hypot(m[2], m[3]), t)
                tm = mul(doubleArrayOf(1.0, 0.0, 0.0, 1.0, (w + tc + if (c == 32 && step == 1) tw else 0.0) * tz, 0.0), tm); i += step
            }
        }
        while (true) {
            val v = lx.next(); if (v === End) return
            if (v !is Op) { a += v; continue }
            when (v.s) {
                "q" -> stack += St(ctm, font, size, tc, tw, tz, tl, rise)
                "Q" -> stack.removeLastOrNull2()?.let { ctm = it.ctm; font = it.font; size = it.size; tc = it.tc; tw = it.tw; tz = it.tz; tl = it.tl; rise = it.rise }
                "cm" -> ctm = mul(mat(), ctm)
                "BT" -> { tm = id; lm = id }
                "Tf" -> { size = n(1); val r = dict(res["Font"])[(a.firstOrNull() as? Name)?.s]; val d = dict(r); font = if (d.isEmpty()) null else fonts.getOrPut(r as? Ref ?: d) { Font(d) } }
                "Td" -> line(n(0), n(1))
                "TD" -> { tl = -n(1); line(n(0), n(1)) }
                "Tm" -> { lm = mat(); tm = lm }
                "T*" -> line(0.0, -tl)
                "Tc" -> tc = n(0); "Tw" -> tw = n(0); "Tz" -> tz = n(0) / 100; "TL" -> tl = n(0); "Ts" -> rise = n(0)
                "Tj" -> (a.firstOrNull() as? ByteArray)?.let(::show)
                "'" -> { line(0.0, -tl); (a.firstOrNull() as? ByteArray)?.let(::show) }
                "\"" -> { tw = n(0); tc = n(1); line(0.0, -tl); (a.getOrNull(2) as? ByteArray)?.let(::show) }
                "TJ" -> (a.firstOrNull() as? List<*>)?.forEach { x -> if (x is ByteArray) show(x) else if (x is Double) tm = mul(doubleArrayOf(1.0, 0.0, 0.0, 1.0, -x / 1000 * size * tz, 0.0), tm) }
                "Do" -> {
                    val s = get(dict(res["XObject"])[(a.firstOrNull() as? Name)?.s]) as? Stream
                    if (s != null && s.dict["Subtype"] == Name("Form") && depth < 8) {
                        val m = arr(s.dict["Matrix"]).map(::num); val r = dict(s.dict["Resources"])
                        run(data(s), if (r.isEmpty()) res else r, if (m.size == 6) mul(m.toDoubleArray(), ctm) else ctm, out, depth + 1)
                    }
                }
                "BI" -> { // תמונה בתוך התוכן: מדלגים עד סופה
                    var p = lx.p; while (p + 3 < content.size && !(lx.white(lx.at(p)) && lx.at(p + 1) == 'E'.code && lx.at(p + 2) == 'I'.code && lx.white(lx.at(p + 3)))) p++
                    lx.p = p + 3
                }
            }
            a.clear()
        }
    }

    private fun <T> ArrayList<T>.removeLastOrNull2(): T? = if (isEmpty()) null else removeAt(size - 1)

    /** העמודים, ובכל עמוד השורות מלמעלה למטה, ובכל שורה התאים מימין לשמאל. */
    fun pages(): List<List<List<PdfCell>>> {
        scan()
        if (find("/Encrypt", 0) >= 0) throw IllegalArgumentException("הקובץ מוגן, ואי אפשר לקרוא ממנו טקסט.")
        val out = ArrayList<List<List<PdfCell>>>(); val seen = HashSet<Any?>()
        fun walk(ref: Any?, inherited: Any?) {
            if (!seen.add(ref)) return
            val d = dict(ref); val res = d["Resources"] ?: inherited
            if (d["Type"] == Name("Pages")) { arr(d["Kids"]).forEach { walk(it, res) }; return }
            if (d["Type"] != Name("Page")) return
            val c = get(d["Contents"]); val body = ByteArrayOutputStream()
            (if (c is List<*>) c.map(::get) else listOf(c)).forEach { s -> if (s is Stream) { body.write(data(s)); body.write(10) } }
            val g = ArrayList<Glyph>(); run(body.toByteArray(), dict(res), doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), g, 0)
            out += lines(g)
        }
        val root = objs.values.filterIsInstance<Map<*, *>>().firstOrNull { it["Type"] == Name("Catalog") } ?: throw IllegalArgumentException("קובץ ה-PDF פגום.")
        walk(root["Pages"], null)
        return out
    }

    private fun lines(g: List<Glyph>): List<List<PdfCell>> {
        val rows = ArrayList<ArrayList<Glyph>>()
        for (x in g.sortedByDescending { it.y }) {
            val r = rows.lastOrNull()
            if (r != null && abs(r[0].y - x.y) < 0.4 * maxOf(1.0, minOf(r[0].size, x.size))) r += x else rows += arrayListOf(x)
        }
        return rows.map { r ->
            r.sortBy { it.x }
            val cells = ArrayList<PdfCell>(); var i = 0
            while (i < r.size) {
                var j = i; val units = arrayListOf(r[i].s)
                while (j + 1 < r.size) {
                    val gap = r[j + 1].x - (r[j].x + r[j].w); val em = maxOf(1.0, r[j].size)
                    if (gap > 0.7 * em) break
                    if (gap > 0.15 * em) units += " "
                    units += r[++j].s
                }
                cells += PdfCell((r[i].x + r[j].x + r[j].w) / 2, logical(units)); i = j + 1
            }
            cells.asReversed().toList()
        }
    }

    /** מהסדר שרואים בעמוד לסדר הקריאה: עברית מימין לשמאל, ומספרים נשארים כסדרם. */
    private fun logical(u: List<String>): String {
        if (u.none { s -> s.any { it in '\u0590'..'\u05FF' } }) return u.joinToString("")
        return Regex("[0-9A-Za-z](?:[0-9A-Za-z.:/,-]*[0-9A-Za-z])?").replace(u.asReversed().joinToString("")) { it.value.reversed() }
    }
}
