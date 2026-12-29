package com.hazan.netz

import com.hazan.netz.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

class CoreTest {
    private val profile = Templates.profile("p", "בדיקה", Nusach.ASHKENAZ)
    private val order = profile.segments.map { it.id }
    private val segs = profile.active(shabbat = false, tenDays = false)
    private fun res(n: String) = javaClass.classLoader!!.getResource(n)!!.readText().trim().lines()
    private fun i(id: String) = segs.indexOfFirst { it.id == id }
    private fun Plan.of(id: String) = quiet[i(id)] + aloud[i(id)]

    // ---- לוח ונץ
    @Test fun hebrewCalendar() {
        for (l in res("hebrew.txt")) {
            val (d, y, m, dd) = l.split(' ').map { it.toInt() }
            val h = Heb.fromDays(d.toLong())
            assertEquals(l, HebDate(y, m, dd), h); assertEquals(d.toLong(), Heb.toDays(h))
        }
        assertEquals("י\"ח טבת תשפ\"ז", Heb.fromDays(Greg.toDays(2026, 12, 28)).toString())
        assertEquals("ט\"ו", Heb.gematria(15)); assertEquals("ט\"ז", Heb.gematria(16)); assertEquals(5787, Heb.year("תשפ\"ז")); assertEquals(5787, Heb.year("התשפ״ז"))
        assertNull(Heb.day("יום"))
    }

    @Test fun gregorian() {
        for (d in 0L..40000L step 7) { val (y, m, dd) = Greg.fromDays(d); assertEquals(d, Greg.toDays(y, m, dd)); assertEquals(java.time.LocalDate.ofEpochDay(d), java.time.LocalDate.of(y, m, dd)) }
        assertEquals(1, Greg.weekday(Greg.toDays(2026, 12, 28)))   // יום שני
    }

    @Test fun sunrise() {
        var worst = 0L
        for (l in res("sunrise.txt")) {
            val p = l.split(' ')
            val s = Sun.sunrise(p[0].toInt(), p[1].toInt(), p[2].toInt(), p[3].toDouble(), p[4].toDouble())!!
            worst = maxOf(worst, abs(s / 1000 - p[5].toLong()))
        }
        println("פער מרבי בנץ: $worst שניות"); assertTrue("$worst", worst <= 15)
        assertNull(Sun.sunrise(2026, 12, 21, 75.0, 20.0))
    }

    // ---- חלוקת הזמן
    @Test fun naturalIsUnchanged() {
        val p = Planner.plan(segs, emptyList(), null)
        segs.forEachIndexed { k, s -> assertEquals(s.quiet, p.quiet[k], 0.01); assertEquals(s.aloud, p.aloud[k], 0.01) }
    }

    @Test fun stretchIsUneven() {
        val nat = segs.sumOf { it.total }
        val p = Planner.plan(segs, emptyList(), nat + 120)
        assertEquals(nat + 120, p.total, 0.1); assertEquals(0.0, p.late, 0.0); assertEquals(0.0, p.early, 0.0)
        val kad = p.of("kaddish") / 26; val shema = p.of("shema") / 33; val ahava = p.quiet[i("ahava")] / segs[i("ahava")].quiet
        assertTrue("$kad $shema $ahava", kad < 1.1 && shema < 1.1 && ahava > 1.2)
        assertTrue(p.of("parashot") / segs[i("parashot")].total < ahava)
    }

    @Test fun limits() {
        val nat = segs.sumOf { it.total }
        val slow = Planner.plan(segs, emptyList(), nat * 3); assertTrue(slow.early > 60); assertEquals(nat * 3, slow.total + slow.early, 0.5)
        val fast = Planner.plan(segs, emptyList(), 60.0); assertTrue(fast.late > 60); assertEquals(60.0, fast.total - fast.late, 0.5)
        segs.forEachIndexed { k, s -> assertTrue(fast.quiet[k] >= s.quiet * s.minPct / 100 * Planner.RUSH - 0.05); assertTrue(slow.quiet[k] <= s.quiet * s.maxPct / 100 + 0.05) }
    }

    @Test fun rulesAndConflicts() {
        val nat = segs.sumOf { it.total }
        val shema = Rule("r", "shema", "parashot", RuleKind.EXACT, 210)
        val until = Rule("u", "yishtabach", "ahava", RuleKind.AT_MOST, 250)
        val p = Planner.plan(segs, listOf(shema, until), nat + 30, order)
        assertEquals(nat + 30, p.total, 0.1)
        assertEquals(210.0, listOf("shema", "parashot").sumOf { p.of(it) }, 0.5)
        assertTrue(p.misses.isEmpty())
        assertTrue((0..i("ahava")).sumOf { p.quiet[it] + p.aloud[it] } <= 250.5)
        // כלל בלתי אפשרי: מדווח, והנץ עדיין מדויק
        val bad = Planner.plan(segs, listOf(Rule("b", "shema", "parashot", RuleKind.EXACT, 900)), nat, order)
        assertEquals(nat, bad.total, 0.2); assertEquals(1, bad.misses.size); assertTrue(bad.misses[0].got < 900)
        // כלל שמתחיל בקטע שלא נאמר היום
        val gone = Planner.plan(segs, listOf(Rule("g", "maamakim", "barchu", RuleKind.EXACT, 38)), nat, order)
        assertEquals(38.0, gone.of("kaddish") + gone.of("barchu"), 0.5)
    }

    @Test fun randomPlansAlwaysHold() {
        val r = java.util.Random(5)
        repeat(400) {
            val rules = (0 until r.nextInt(5)).map { k ->
                val a = r.nextInt(order.size); val b = a + r.nextInt(order.size - a)
                Rule("$k", order[a], order[b], RuleKind.entries[r.nextInt(3)], r.nextInt(700))
            }
            val total = 300.0 + r.nextInt(1000)
            val p = Planner.plan(segs, rules, total, order)
            assertEquals("סך $total", total, p.total - p.late + p.early, 0.6)
            segs.forEachIndexed { k, s -> assertTrue(p.quiet[k] >= s.quiet * s.minPct / 100 * p.rush - 0.3 && p.quiet[k] <= s.quiet * s.maxPct / 100 + 0.3) }
        }
    }

    /** ברירת המחדל היא התפילה שנמדדה (9:08) ועוד 8 שניות מאמת ויציב, וישתבח 10 דקות לפני הנץ. */
    @Test fun defaultsFollowTheMeasuredPrayer() {
        val measured = listOf("yishtabach" to 19, "kaddish" to 26, "barchu" to 8, "yotzer" to 5, "hameir" to 39, "titbarach" to 44, "kedusha" to 18, "lakel" to 29,
            "ahava" to 61, "shema" to 33, "parashot" to 34 + 77 + 44, "emet" to 48, "ezrat" to 53, "mikamocha" to 18)
        assertEquals(measured, segs.map { it.id to it.total.toInt() }); assertEquals(548.0 + 8, segs.sumOf { it.total }, 0.0)
        assertEquals(StartMode.FIXED, profile.startMode); assertEquals(600, profile.fixedStart)
        for (n in Nusach.entries) Templates.segments(n).forEach { assertTrue("$n ${it.id}", it.total > 0) }
    }

    /** איחור גדול מהגבול המהיר: כולם מתקצרים, ועדיין מגיעים בנץ. */
    @Test fun rushStillEndsAtNetz() {
        val floor = segs.sumOf { it.quiet * it.minPct / 100 + it.aloud * 0.85 }
        val p = Planner.plan(segs, emptyList(), floor * 0.8)
        assertEquals(floor * 0.8, p.total, 0.01); assertEquals(0.0, p.late, 0.0); assertEquals(0.8, p.rush, 0.001)
        segs.forEachIndexed { k, s -> assertTrue(s.id, p.quiet[k] + p.aloud[k] < s.total * 0.8) }
        assertTrue(Planner.plan(segs, emptyList(), floor * 0.5).late > 0)
        assertEquals(1.0, Planner.plan(segs, emptyList(), segs.sumOf { it.total }).rush, 0.0)
    }

    // ---- חיבור ופירוק
    @Test fun mergeAndSplit() {
        val rules = listOf(Rule("a", "yishtabach", "barchu", RuleKind.EXACT, 60), Rule("b", "kaddish", "ahava", RuleKind.EXACT, 200), Rule("c", "shema", "parashot", RuleKind.EXACT, 180))
        val p = profile.copy(rules = rules); val to = order.indexOf("yotzer")
        assertEquals(listOf("a", "b"), Merge.lost(p, 0, to).map { it.id })
        val m = Merge.join(p, 0, to, "m1", "פתיחה"); val s = m.segments[0]
        // ממעמקים בתוך החיבור נספר רק בעשרת ימי תשובה
        assertEquals(58.0, s.total, 1e-9); assertEquals(0.0, s.aloud, 1e-9); assertEquals(118.0, s.on(shabbat = false, tenDays = true)!!.total, 1e-9)
        assertEquals(listOf(false, false, true), m.rules.map { it.enabled }); assertEquals("m1", m.rules[0].from)
        assertEquals(m, Codec.profile(org.json.JSONObject(Codec.profile(m).toString())))
        val w = m.active(shabbat = false, tenDays = false); assertEquals(segs.sumOf { it.total }, w.sumOf { it.total }, 1e-9)
        // שינוי האורך עובר לחלקים, ופירוק מחזיר את הסדר
        val half = Learn.withTotal(s, 29.0); assertEquals(29.0, half.regular.sumOf { it.total }, 1e-9); assertEquals(60.0, half.parts.first { it.id == "maamakim" }.total, 0.0)
        val back = Merge.split(m, "m1"); assertEquals(p.segments, back.segments); assertEquals("yotzer", back.rules[0].to)
        // הסיום בקול: רק מה שבסוף הרצף
        val k = Merge.join(p, 0, order.indexOf("barchu"), "m2", "").segments[0]; assertEquals(13.0, k.quiet, 1e-9); assertEquals(40.0, k.aloud, 1e-9)
        val c = Merge.join(p, order.indexOf("kaddish"), order.indexOf("barchu"), "m3", "").segments.first { it.id == "m3" }; assertEquals(Kind.CHAZAN, c.kind); assertEquals(34.0, c.aloud, 1e-9)
        // חיבור של קטע שכבר מחובר
        val n = Merge.join(p, order.indexOf("shema"), order.indexOf("parashot"), "m4", "שמע"); assertEquals(listOf("shema", "veahavta", "vehaya", "vayomer"), n.segments.first { it.id == "m4" }.atoms)
        assertEquals(p.segments, Merge.reset(n).segments)
    }

    @Test fun mergeTimesAlwaysAgree() {
        val r = java.util.Random(7)
        repeat(500) {
            val a = r.nextInt(order.size); val b = a + r.nextInt(order.size - a); val m = Merge.join(profile, a, b, "m", "").segments[a]
            val al = if (r.nextInt(4) == 0) 0.0 else r.nextInt(60).toDouble(); val q = if (r.nextInt(4) == 0 && al > 0) 0.0 else 1.0 + r.nextInt(200)
            val t = Merge.times(m, q, al); val (fq, fa) = Merge.fold(t.regular)
            assertEquals("$a $b $q $al", q, fq, 1e-6); assertEquals("$a $b $q $al", al, fa, 1e-6)
        }
    }

    /** פרופיל מהגרסה הקודמת, עם שלוש פרשיות נפרדות וכלל על כולן. */
    @Test fun upgradeOldProfile() {
        val old = Profile("o", "ישן", Nusach.ASHKENAZ, Templates.atoms(Nusach.ASHKENAZ), listOf(Rule("a", "shema", "vayomer", RuleKind.EXACT, 200), Rule("b", "shema", "veahavta", RuleKind.EXACT, 60), Rule("c", "zzz", "shema", RuleKind.EXACT, 60)))
        val json = Codec.profile(old).apply { remove("base") }; assertEquals(1, Codec.profile(org.json.JSONObject(json.toString())).base)
        val n = Merge.reset(old); assertEquals(Templates.VERSION, n.base); assertEquals(profile.segments, n.segments)
        assertEquals(listOf("shema" to "parashot", "shema" to "parashot"), n.rules.map { it.from to it.to }); assertEquals(listOf(true, false), n.rules.map { it.enabled })
        // תפילת לימוד ישנה, שבה הפרשיות נמדדו לחוד, מלמדת את הקטע המחובר
        val s = Session(1, "o", true, 0, 1, listOf(Sample("veahavta", 40.0), Sample("vehaya", 80.0), Sample("vayomer", 50.0, 42.0)))
        val g = Learn.fromLearning(n, listOf(s)).segments.first { it.id == "parashot" }
        assertEquals(170.0, g.total, 0.01); assertEquals(8.0, g.aloud, 0.01); assertEquals(170.0, g.parts.sumOf { it.total }, 0.01); assertEquals("ויאמר", n.nameOf("vayomer"))
        val cut = n.copy(segments = n.segments.filter { it.id != "barchu" }); assertEquals(listOf("barchu"), Merge.missing(cut).map { it.id })
        assertEquals(n.segments, Merge.restore(cut, Merge.missing(cut)[0]).segments)
    }

    // ---- תפילה חיה
    private val t0 = 1_800_000_000_000L
    private fun run(secs: Int, rules: List<Rule> = emptyList()) = Run(segs, rules, t0 + secs * 1000L, order = order).apply { start(t0) }

    @Test fun autoAdvanceEndsAtNetz() {
        val r = run(10 * 60)
        assertEquals(t0 + 600_000, r.starts[r.n]); assertEquals(0, r.position(t0).seg)
        assertEquals(r.n, r.position(t0 + 600_000).seg); assertFalse(r.done)
        for (k in 0 until r.n) assertTrue(r.starts[k] < r.starts[k + 1])
    }

    private fun assertEquals(a: Long, b: Long) = assertTrue("$a $b", abs(a - b) <= 200)

    @Test fun lateTapReplansAndConfirms() {
        val r = run(600)
        val planned = r.starts[1]
        // האפליקציה כבר עברה לבד, הלחיצה המאוחרת מאשרת את אותו קטע
        assertEquals(1, r.position(planned + 5000).seg); assertEquals(1, r.candidate(planned - 5000)); assertEquals(1, r.candidate(planned + 5000))
        r.tap(planned + 5000)
        assertEquals(1, r.anchor); assertEquals(planned + 5000, r.starts[1]); assertEquals(t0 + 600_000, r.starts[r.n])
        r.undo(); assertEquals(0, r.anchor); assertEquals(planned, r.starts[1])
        r.jump(i("shema"), t0 + 300_000); assertEquals(t0 + 600_000, r.starts[r.n])
        r.jump(i("ahava"), t0 + 320_000); assertEquals(i("ahava"), r.anchor); assertEquals(2, r.marks.size)
        while (!r.done) r.tap(r.starts[r.anchor + 1])
        assertTrue(r.done)
    }

    /** התחילו קריאת שמע דקה מאוחר ולחצו: כל הקטעים מכאן והלאה מתקצרים, ושמונה עשרה נשארת בנץ. */
    @Test fun lateShemaShortensEverythingAfter() {
        for (late in listOf(20, 60, 100)) {
            val r = run(600); val k = i("shema"); val before = (k until r.n).map { r.starts[it + 1] - r.starts[it] }
            r.jump(k, r.starts[k] + late * 1000L)
            val after = (k until r.n).map { r.starts[it + 1] - r.starts[it] }
            assertEquals(r.target, r.starts[r.n]); assertEquals(0.0, r.plan.late, 0.0)
            before.zip(after).forEachIndexed { x, (b, a) -> assertTrue("איחור $late, ${segs[k + x].id}: $b $a", a < b) }
        }
    }

    @Test fun ruleKeepsCountingMidway() {
        val r = run(10 * 60, listOf(Rule("u", "yishtabach", "ahava", RuleKind.EXACT, 280)))
        assertEquals(t0 + 280_000, r.starts[i("shema")])
        r.tap(t0 + 30_000)
        assertEquals(t0 + 280_000, r.starts[i("shema")]); assertEquals(t0 + 600_000, r.starts[r.n])
        val copy = Run(segs, r.rules, r.target, order = order, marks = Codec.marks(Codec.marks(r.marks)))
        assertArrayEquals(r.starts, copy.starts)
    }

    // ---- לימוד
    @Test fun learning() {
        val ss = (1..5).map { d ->
            val r = Run(segs, emptyList(), t0, learning = true); r.start(t0)
            var t = t0
            segs.forEachIndexed { k, _ ->
                val len = if (d == 5) 200_000L else 30_000L + d * 1000     // יום אחד חריג
                if (k == 0) r.tapAloud(t + len - 10_000)
                t += len; r.tap(t)
            }
            assertTrue(r.done)
            Session(d.toLong(), "p", true, t0, t, Learn.samples(r))
        }
        val p = Learn.fromLearning(profile, ss)
        val y = p.segments.first { it.id == "yishtabach" }
        assertEquals(32.5, y.total, 0.2); assertEquals(10.0, y.aloud, 0.2); assertEquals(5, y.learned)
        val k = p.segments.first { it.id == "kaddish" }; assertEquals(0.0, k.quiet, 0.0)
        assertEquals(0, p.segments.first { it.id == "eladon" }.learned)
        // קטע שדילגו עליו לא נמדד
        val r = Run(segs, emptyList(), t0, learning = true); r.start(t0); r.jump(3, t0 + 90_000); r.tap(t0 + 100_000)
        assertEquals(listOf(segs[3].id), Learn.samples(r).map { it.seg })
    }

    @Test fun suggestions() {
        val r = run(600); r.tap(r.starts[1]); val st = r.starts[2]; assertEquals(2, r.candidate(st + 14_000)); r.tap(st + 14_000)
        val s = Session(1, "p", false, r.target, null, Learn.samples(r))
        val g = Learn.suggest(profile, s)
        assertEquals(1, g.size); assertTrue(g[0].new > g[0].old && g[0].new < g[0].old + 20)
    }

    @Test fun codec() {
        val p = profile.copy(rules = listOf(Rule("a", "shema", "parashot", RuleKind.AT_LEAST, 200, days = Days.SHABBAT)), startMode = StartMode.FIXED, fixedStart = 840, fixedShabbat = 1000, autoStart = true)
        assertEquals(p, Codec.profile(org.json.JSONObject(Codec.profile(p).toString())))
        val s = Session(5, "p", true, 9, null, listOf(Sample("x", 5.5, 3.0), Sample("y", 2.0, null, 4.0, listOf("a", "b"))))
        assertEquals(s, Codec.session(org.json.JSONObject(Codec.session(s).toString())))
    }

    @Test fun days() {
        val sh = profile.active(shabbat = true, tenDays = false).map { it.id }
        assertTrue("eladon" in sh && "hameir" !in sh && "maamakim" !in sh)
        val rp = profile.copy(rules = listOf(Rule("a", "shema", "shema", RuleKind.EXACT, 9, days = Days.WEEKDAY), Rule("b", "shema", "shema", RuleKind.EXACT, 9)))
        assertEquals(listOf("b"), rp.activeRules(shabbat = true, tenDays = false).map { it.id })
        assertTrue("maamakim" in profile.active(shabbat = false, tenDays = true).map { it.id })
    }

    // ---- קריאת קבצים
    private fun day(y: Int, m: Int, d: Int) = Greg.toDays(y, m, d)
    private fun parse(t: String, col: Int? = null, exp: (String) -> Int? = { null }) = NetzReader.parse(NetzReader.rows(t.toByteArray()), col, exp)
    private val t638 = 6 * 3600 + 38 * 60 + 12

    @Test fun listFormats() {
        for (l in listOf("28/12/2026,6:38:12", "28.12.26\t06:38:12", "2026-12-28;6:38:12", "28 בדצמבר 2026  6:38:12", "28/12 6:38:12",
            "י\"ח טבת תשפ\"ז  6:38:12", "יום שני יח בטבת תשפ״ז 6:38:12", "י\"ח בטבת | 6:38:12", "28,12,2026,6:38:12", "\"י\"\"ח טבת\",6:38:12")) {
            val p = parse("תאריך,הנץ\n$l\n"); assertEquals(l, t638, p.table.find(day(2026, 12, 28))); assertNull(l, p.table.find(day(2026, 12, 29)))
        }
        assertEquals(t638, parse("1/5/2027,5:00\n12/28/2026,6:38:12").table.find(day(2026, 12, 28)))     // חודש לפני יום
        assertEquals(t638, NetzReader.parse(NetzReader.rows("יח טבת,6:38:12".toByteArray(charset("windows-1255")))).table.find(day(2026, 12, 28)))
        assertEquals(1, parse("28/12/2026,6:38:12\nשורה לא ברורה 6:40").skipped.size)
    }

    @Test fun columns() {
        val t = "תאריך,עלות,הנץ החמה,שקיעה\n28/12/2026,5:12:00,6:38:12,16:43:00"
        assertEquals(t638, parse(t).table.find(day(2026, 12, 28))); assertEquals(3, parse(t).columns.size)
        assertEquals(16 * 3600 + 43 * 60, parse(t, 2).table.find(day(2026, 12, 28)))
        assertEquals(t638, parse("28/12/2026 5:12:00 6:38:12 16:43:00") { 6 * 3600 + 37 * 60 }.table.find(day(2026, 12, 28)))
    }

    @Test fun matrices() {
        val t = "זמני הנץ תשפ\"ז\nיום\tתשרי\tחשון\tכסלו\tטבת\tשבט\tאדר א'\tאדר ב'\nי\"ח\t6:20:00\t6:25:00\t6:30:00\t6:38:12\t6:35:00\t6:20:00\t5:50:00\nל'\t6:21:00\t6:26:00\t\t\t6:30:00\t6:10:00\t"
        val p = parse(t).table
        assertEquals(t638, p.find(day(2026, 12, 28))); assertEquals(6 * 3600 + 21 * 60, p.find(Heb.toDays(HebDate(5787, 7, 30))))
        assertEquals(5 * 3600 + 50 * 60, p.find(Heb.toDays(HebDate(5787, 13, 18)))); assertNull(p.find(day(2027, 12, 18)))
        assertEquals(t638, parse("יום,אוקטובר,נובמבר,דצמבר\n28,6:40,6:15,6:38:12").table.find(day(2026, 12, 28)))
        val sp = parse("יום תשרי חשון טבת\n18 6:20:00 6:25:00 6:38:12\n30 6:20:00 6:25:00")
        assertEquals(t638, sp.table.find(day(2026, 12, 28))); assertEquals(1, sp.skipped.size)
        assertEquals(t638, parse("<table><tr><th>יום</th><th>כסלו</th><th>טבת</th><th>שבט</th></tr><tr><td>יח</td><td></td><td>6:38:12</td><td>6:35</td></tr></table>").table.find(day(2026, 12, 28)))
    }

    @Test fun excel() {
        val o = ByteArrayOutputStream()
        ZipOutputStream(o).use { z ->
            z.putNextEntry(ZipEntry("xl/sharedStrings.xml")); z.write("<sst><si><t>תאריך</t></si><si><r><t>הנ</t></r><r><t>ץ</t></r></si></sst>".toByteArray())
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            z.write("""<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="s"><v>1</v></c></row><row r="2"><c r="A2"><v>${day(2026, 12, 28) + 25569}</v></c><c r="C2"><v>${t638 / 86400.0}</v></c></row></sheetData></worksheet>""".toByteArray())
        }
        assertEquals(t638, NetzReader.parse(NetzReader.rows(o.toByteArray())).table.find(day(2026, 12, 28)))
    }

    @Test fun badFiles() {
        assertTrue(runCatching { NetzReader.rows("%PDF-1.7".toByteArray()) }.exceptionOrNull()!!.message!!.contains("PDF"))
        assertEquals(1, parse("יום ראשון 28/12/2026 6:38:12\nיום שני 28/12/2026 6:38:12").skipped.size)
        assertTrue(parse("אין כאן כלום").table.times.isEmpty())
    }

    @Test fun formats() {
        assertEquals("0:35", Fmt.countdown(34_001)); assertEquals("0:00", Fmt.countdown(-5)); assertEquals(750, Fmt.parseSpan("12:30")); assertEquals(720, Fmt.parseSpan("12"))
        assertNull(Fmt.parseSpan("12:75")); assertEquals(t638, Fmt.parseClock("6:38:12")); assertNull(Fmt.parseClock("25:00"))
        for (x in listOf("63812", "063812", "6.38.12", "6 38 12", "6*38*12")) assertEquals(x, t638, Fmt.parseClock(x))
        assertEquals(6 * 3600 + 38 * 60, Fmt.parseClock("638")); assertNull(Fmt.parseClock("6")); assertNull(Fmt.parseClock("6399")); assertNull(Fmt.parseClock(""))
    }

    // ---- נוסח התפילה
    @Test fun siddurTexts() {
        for (n in Nusach.entries) {
            val t = SiddurText.parse(java.io.File("src/main/assets/" + SiddurText.file(n)).readText())
            val day = Templates.profile("p", "", n)
            for (id in day.active(shabbat = false, tenDays = true).flatMap { it.atoms }) {
                val l = t[id]; assertNotNull("$n $id", l); assertTrue(l!!.isNotEmpty())
                val all = l.joinToString(" ") { x -> x.joinToString("") { it.text } }
                assertFalse("$n $id", all.any { it in "<>|" } || all.contains("  "))
                assertTrue(all.filter { it in 'א'..'ת' }.length > 15)
            }
            assertEquals(day.active(shabbat = false, tenDays = true).flatMap { it.atoms }.size, t.size)
            fun words(id: String) = t.getValue(id).flatten().filter { !it.note }.joinToString(" ") { it.text }.replace('־', ' ').split(Regex("\\s+")).count { w -> w.any { it in 'א'..'ת' } }
            assertEquals(122, words("vehaya")); assertEquals(42, words("veahavta"))
        }
    }
}
