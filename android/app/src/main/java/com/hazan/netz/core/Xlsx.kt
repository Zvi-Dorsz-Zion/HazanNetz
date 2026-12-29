package com.hazan.netz.core

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/** קורא מינימלי לגיליון הראשון בקובץ xlsx. תאריכים ושעות של אקסל הופכים לטקסט רגיל. */
object Xlsx {
    fun read(bytes: ByteArray): List<List<String>> {
        val want = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            var total = 0L
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet")) {
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = z.read(buf); if (n < 0) break
                        total += n; if (total > 40_000_000) throw IllegalArgumentException("הקובץ גדול מדי")
                        out.write(buf, 0, n)
                    }
                    want[e.name] = out.toByteArray()
                }
            }
        }
        val shared = ArrayList<String>()
        want["xl/sharedStrings.xml"]?.let { xml ->
            parse(xml, object : DefaultHandler() {
                val sb = StringBuilder(); var inT = false; var ph = false
                override fun startElement(u: String?, l: String?, q: String?, a: Attributes) {
                    when (tag(l, q)) { "si" -> sb.setLength(0); "t" -> inT = !ph; "rPh" -> ph = true }
                }
                override fun endElement(u: String?, l: String?, q: String?) {
                    when (tag(l, q)) { "si" -> shared += sb.toString(); "t" -> inT = false; "rPh" -> ph = false }
                }
                override fun characters(c: CharArray, s: Int, n: Int) { if (inT) sb.append(c, s, n) }
            })
        }
        val sheet = want.keys.filter { it.startsWith("xl/worksheets/") }
            .minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: 0 } ?: throw IllegalArgumentException("לא נמצא גיליון בקובץ")
        val rows = ArrayList<List<String>>()
        parse(want[sheet]!!, object : DefaultHandler() {
            var row = ArrayList<String>(); var col = 0; var type = ""; val sb = StringBuilder(); var read = false
            override fun startElement(u: String?, l: String?, q: String?, a: Attributes) {
                when (tag(l, q)) {
                    "row" -> row = ArrayList()
                    "c" -> {
                        type = a.getValue("t") ?: ""; sb.setLength(0)
                        val ref = (a.getValue("r") ?: "").takeWhile { it.isLetter() }
                        col = if (ref.isEmpty()) row.size else ref.fold(0) { x, c -> x * 26 + (c.uppercaseChar() - 'A' + 1) } - 1
                    }
                    "v", "t" -> read = true
                }
            }
            override fun endElement(u: String?, l: String?, q: String?) {
                when (tag(l, q)) {
                    "v", "t" -> read = false
                    "c" -> if (col < 500) {
                        while (row.size <= col) row += ""
                        val v = sb.toString()
                        row[col] = when (type) {
                            "s" -> v.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                            "str", "inlineStr" -> v
                            else -> number(v)
                        }
                    }
                    "row" -> rows += row
                }
            }
            override fun characters(c: CharArray, s: Int, n: Int) { if (read) sb.append(c, s, n) }
        })
        return rows
    }

    private fun number(v: String): String {
        val d = v.trim().toDoubleOrNull() ?: return v
        val day = Math.floor(d).toLong()
        val frac = d - day
        val secs = Math.round(frac * 86400)
        val time = "%d:%02d:%02d".format(java.util.Locale.ROOT, secs / 3600, secs / 60 % 60, secs % 60)
        return when {
            d > 0 && d < 1 && secs < 86400 -> time
            day in 30000..80000 -> {
                val (y, m, dd) = Greg.fromDays(day - 25569)
                "%04d-%02d-%02d".format(java.util.Locale.ROOT, y, m, dd) + if (secs in 1 until 86400) " $time" else ""
            }
            d == day.toDouble() -> day.toString()
            else -> v
        }
    }

    private fun tag(local: String?, q: String?) = (if (q.isNullOrEmpty()) local.orEmpty() else q).substringAfter(':')

    private fun parse(xml: ByteArray, h: DefaultHandler) =
        SAXParserFactory.newInstance().newSAXParser().parse(ByteArrayInputStream(xml), h)
}
