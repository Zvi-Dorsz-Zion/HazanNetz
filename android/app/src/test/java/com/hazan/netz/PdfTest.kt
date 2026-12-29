package com.hazan.netz

import com.hazan.netz.core.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** לוחות אמיתיים של "עתים לבינה" מול תוצאות הייחוס. התיקייה ניתנת ב-KN_PDF; בלעדיה הבדיקה מדולגת. */
class PdfTest {
    @Test fun realCalendars() {
        val dir = System.getenv("KN_PDF"); assumeTrue(dir != null)
        val files = File(dir!!).listFiles()!!.filter { it.name.endsWith(".pdf") }.sorted()
        val fails = ArrayList<String>()
        for (f in files) {
            val t0 = System.nanoTime()
            val rows = NetzReader.rows(f.readBytes()); val r = NetzReader.parse(rows)
            val got = r.table; val ref = File(f.path.removeSuffix(".pdf") + ".csv")
            println("${f.name}: ${got.times.size} ימים, ${r.skipped.size} לא הובנו, עמודות ${r.columns}, ${(System.nanoTime() - t0) / 1_000_000} אלפיות")
            r.skipped.take(3).forEach { println("   דילוג: $it") }
            if (!ref.exists()) { rows.take(16).forEach { println("   $it") }; continue }
            var bad = 0; var n = 0
            for (l in ref.readLines().filter { it.isNotBlank() }) {
                val (d, t) = l.split(','); val (dd, m, y) = d.split('/').map { it.toInt() }; n++
                if (got.find(Greg.toDays(y, m, dd)) != Fmt.parseClock(t)) { if (bad++ < 3) println("   שונה: $l מול ${got.find(Greg.toDays(y, m, dd))}") }
            }
            if (bad > 0 || got.times.size != n) { fails += "${f.name}: $bad שונים, ${got.times.size} מול $n"; rows.take(20).forEach { println("   $it") } }
        }
        assertTrue(fails.toString(), fails.isEmpty())
    }
}
