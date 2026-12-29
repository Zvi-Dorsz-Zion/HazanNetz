package com.hazan.netz.core

/** תאריך לועזי ומספר ימים מ-1.1.1970, בלי תלות בגרסת אנדרואיד. */
object Greg {
    fun toDays(y: Int, m: Int, d: Int): Long {
        val yy = if (m <= 2) y - 1 else y
        val era = Math.floorDiv(yy, 400)
        val yoe = yy - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468
    }

    fun fromDays(days: Long): Triple<Int, Int, Int> {
        val z = days + 719468
        val era = Math.floorDiv(z, 146097L)
        val doe = (z - era * 146097)
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return Triple((yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt(), m, d)
    }

    /** 0 = ראשון ... 6 = שבת. */
    fun weekday(days: Long): Int = Math.floorMod(days + 4, 7L).toInt()
    fun valid(y: Int, m: Int, d: Int) = m in 1..12 && d in 1..31 && fromDays(toDays(y, m, d)) == Triple(y, m, d)
}

/** month: ניסן = 1 ... אדר = 12 (אדר א' בשנה מעוברת), אדר ב' = 13. */
data class HebDate(val year: Int, val month: Int, val day: Int) {
    val leap: Boolean get() = Heb.leap(year)
    override fun toString() = "${Heb.gematria(day)} ${Heb.monthName(month, leap)} ${Heb.yearName(year)}"
}

object Heb {
    // א' בתשרי של שנה 1, בימים מ-1970
    private const val EPOCH = -2092590L

    fun leap(y: Int) = (7 * y + 1) % 19 < 7

    private fun elapsed(y: Int): Long {
        val months = (235L * y - 234) / 19
        val parts = 12084 + 13753 * months
        var day = 29 * months + parts / 25920
        if (3 * (day + 1) % 7 < 3) day++
        return day
    }

    private fun newYear(y: Int): Long {
        val a = elapsed(y - 1); val b = elapsed(y); val c = elapsed(y + 1)
        val fix = if (c - b == 356L) 2 else if (b - a == 382L) 1 else 0
        return EPOCH + b + fix
    }

    private fun yearDays(y: Int) = (newYear(y + 1) - newYear(y)).toInt()

    fun monthDays(y: Int, m: Int): Int = when (m) {
        1, 3, 5, 7, 11 -> 30
        8 -> if (yearDays(y) % 10 == 5) 30 else 29
        9 -> if (yearDays(y) % 10 == 3) 29 else 30
        12 -> if (leap(y)) 30 else 29
        else -> 29
    }

    /** חודשי השנה מתשרי עד אלול. */
    fun order(y: Int): List<Int> = (7..(if (leap(y)) 13 else 12)) + (1..6)

    fun toDays(h: HebDate): Long {
        var t = newYear(h.year)
        for (m in order(h.year)) { if (m == h.month) break; t += monthDays(h.year, m) }
        return t + h.day - 1
    }

    fun fromDays(days: Long): HebDate {
        var y = ((days - EPOCH) / 366 + 1).toInt()
        while (newYear(y + 1) <= days) y++
        while (newYear(y) > days) y--
        var left = (days - newYear(y)).toInt()
        for (m in order(y)) { val l = monthDays(y, m); if (left < l) return HebDate(y, m, left + 1); left -= l }
        error("date")
    }

    private val NAMES = listOf("", "ניסן", "אייר", "סיון", "תמוז", "אב", "אלול", "תשרי", "חשון", "כסלו", "טבת", "שבט", "אדר", "אדר ב'")
    fun monthName(m: Int, leap: Boolean) = if (m == 12 && leap) "אדר א'" else NAMES[m]

    fun gematria(n: Int): String {
        var x = n; val sb = StringBuilder()
        for ((v, c) in listOf(400 to 'ת', 300 to 'ש', 200 to 'ר', 100 to 'ק')) while (x >= v) { sb.append(c); x -= v }
        if (x == 15) { sb.append("טו"); x = 0 } else if (x == 16) { sb.append("טז"); x = 0 }
        if (x >= 10) { sb.append("יכלמנסעפצ"[x / 10 - 1]); x %= 10 }
        if (x > 0) sb.append("אבגדהוזחט"[x - 1])
        return if (sb.length == 1) "$sb'" else sb.insert(sb.length - 1, '"').toString()
    }

    fun yearName(y: Int) = gematria(y % 1000)

    private val VALUES = HashMap<Char, Int>().apply {
        "אבגדהוזחט".forEachIndexed { i, c -> put(c, i + 1) }
        "יכלמנסעפצ".forEachIndexed { i, c -> put(c, (i + 1) * 10) }
        "קרשת".forEachIndexed { i, c -> put(c, (i + 1) * 100) }
        put('ך', 20); put('ם', 40); put('ן', 50); put('ף', 80); put('ץ', 90)
    }

    /** ערך של אותיות, או null כשזו לא צורה תקנית של מספר (כך "יום" לא נקרא כתאריך). */
    fun number(s: String): Int? {
        val t = s.filter { it !in "\"'״׳`’”" }
        if (t.isEmpty() || t.any { it !in VALUES }) return null
        val v = t.sumOf { VALUES[it]!! }
        val norm = t.replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ')
        return if (gematria(v).filter { it !in "\"'" } == norm) v else null
    }

    fun day(s: String): Int? = number(s)?.takeIf { it in 1..30 }
    fun year(s: String): Int? = number(s.trim().let { if (it.length > 3 && it.startsWith("ה") && it.contains("תש")) it.drop(1) else it })
        ?.takeIf { it in 700..899 }?.plus(5000)
}
