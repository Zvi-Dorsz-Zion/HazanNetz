package com.hazan.netz.core

/** נוסח התפילה לפי קטעים. הקבצים נוצרים מוויקיטקסט ב-tools/siddur.mjs. */
object SiddurText {
    /** קטע של טקסט אחיד. bold - פתיחה מודגשת; note - הוראה. */
    data class Bit(val text: String, val bold: Boolean, val note: Boolean)

    fun file(n: Nusach) = when (n) { Nusach.ASHKENAZ -> "ashkenaz.txt"; Nusach.SEFARD -> "sefard.txt"; Nusach.MIZRACH -> "mizrach.txt" }

    /** "= id" פותח קטע, ואחריו השורות שלו. */
    fun parse(s: String): Map<String, List<List<Bit>>> {
        val out = LinkedHashMap<String, ArrayList<List<Bit>>>(); var cur: ArrayList<List<Bit>>? = null
        for (l in s.lineSequence()) when {
            l.isBlank() || l.startsWith("#") -> {}
            l.startsWith("= ") -> cur = ArrayList<List<Bit>>().also { out[l.substring(2).trim()] = it }
            else -> cur?.add(bits(l))
        }
        return out
    }

    private val TAG = Regex("</?[bs]>")
    private fun bits(l: String): List<Bit> {
        val out = ArrayList<Bit>(); var b = false; var n = false; var at = 0
        fun put(t: String) { if (t.isNotEmpty()) out += Bit(t, b, n) }
        for (m in TAG.findAll(l)) {
            put(l.substring(at, m.range.first)); at = m.range.last + 1
            when (m.value) { "<b>" -> b = true; "</b>" -> b = false; "<s>" -> n = true; "</s>" -> n = false }
        }
        put(l.substring(at)); return out
    }
}
