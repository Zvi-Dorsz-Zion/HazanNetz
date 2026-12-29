package com.hazan.netz.core

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object Fmt {
    private fun p2(n: Long) = if (n < 10) "0$n" else "$n"

    /** שניות מחצות כשעה: 6:38:12 */
    fun clock(secs: Int): String = "${secs / 3600}:${p2(secs / 60 % 60L)}:${p2(secs % 60L)}"

    /** משך: 0:35, 12:04, 1:02:10. שלילי עם מינוס. */
    fun span(seconds: Double): String {
        val s = abs(seconds).roundToLong()
        val t = if (s >= 3600) "${s / 3600}:${p2(s / 60 % 60)}:${p2(s % 60)}" else "${s / 60}:${p2(s % 60)}"
        return if (seconds < 0 && s > 0) "\u200E-$t" else t
    }

    /** ספירה לאחור: מעגלים למעלה, כדי שאפס יופיע בדיוק ברגע עצמו. */
    fun countdown(ms: Long): String = span(if (ms <= 0) 0.0 else ((ms + 999) / 1000).toDouble())

    fun words(seconds: Double): String {
        val s = abs(seconds).roundToInt()
        return when { s == 1 -> "שנייה"; s < 60 -> "$s שניות"; s == 60 -> "דקה"; s % 60 == 0 -> "${s / 60} דקות"; else -> "${span(s.toDouble())} דקות" }
    }

    fun pace(r: Double): String {
        val p = ((r - 1) * 100).roundToInt()
        return when { abs(p) <= 3 -> "קצב רגיל"; p > 0 -> "לאט ב־$p%"; else -> "מהר ב־${-p}%" }
    }

    /** "12:30" או "12" (דקות) או "12.5" לשניות. */
    fun parseSpan(s: String): Int? {
        val t = s.trim()
        if (':' in t) {
            val p = t.split(':').map { it.trim().toIntOrNull() ?: return null }
            if (p.any { it < 0 } || p.size !in 2..3 || p.drop(1).any { it > 59 }) return null
            return p.fold(0) { a, b -> a * 60 + b }
        }
        return t.toDoubleOrNull()?.takeIf { it in 0.0..600.0 }?.let { (it * 60).roundToInt() }
    }

    /** שעה: 6:38 או 6:38:12. גם בלי נקודתיים (638, ‏63812) או עם נקודה, למי שמקליד במקשים. */
    fun parseClock(s: String): Int? {
        var t = s.trim().replace(Regex("[.,*#\\s-]+"), ":")
        if (t.length in 3..6 && t.all { it.isDigit() }) t = (if (t.length % 2 == 1) "0$t" else t).chunked(2).joinToString(":")
        val p = t.split(':').map { it.trim().toIntOrNull() ?: return null }
        if (p.size !in 2..3 || p[0] !in 0..23 || p.drop(1).any { it !in 0..59 }) return null
        return p[0] * 3600 + p[1] * 60 + (p.getOrNull(2) ?: 0)
    }
}
