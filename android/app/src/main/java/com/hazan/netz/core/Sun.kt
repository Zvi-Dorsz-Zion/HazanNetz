package com.hazan.netz.core

import kotlin.math.*

/** זריחה לפי נוסחאות NOAA. מישורי: מרכז השמש 0.833 מעלות מתחת לאופק. */
object Sun {
    /**
     * @return שעת הזריחה באלפיות שנייה (UTC), או null כשאין זריחה.
     * @param elevation גובה במטרים מעל האופק שממזרח; 0 = מישורי.
     */
    fun sunrise(y: Int, m: Int, d: Int, lat: Double, lon: Double, elevation: Double = 0.0): Long? {
        val day = Greg.toDays(y, m, d)                       // ימים מ-1970
        val zenith = 90.833 + 0.0347 * sqrt(max(0.0, elevation))
        var minutes = 360.0 - 4 * lon                         // דקות UTC, ניחוש ראשון
        repeat(4) {
            val t = (day + 2440587.5 + minutes / 1440 - 2451545.0) / 36525
            val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)).mod(360.0)
            val ma = 357.52911 + t * (35999.05029 - 0.0001537 * t)
            val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
            val c = sin(rad(ma)) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
                sin(rad(2 * ma)) * (0.019993 - 0.000101 * t) + sin(rad(3 * ma)) * 0.000289
            val om = rad(125.04 - 1934.136 * t)
            val lambda = rad(l0 + c - 0.00569 - 0.00478 * sin(om))
            val eps = rad(23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60 + 0.00256 * cos(om))
            val decl = asin(sin(eps) * sin(lambda))
            val yy = tan(eps / 2).pow(2)
            val l = rad(l0); val mm = rad(ma)
            val eq = 4 * deg(yy * sin(2 * l) - 2 * e * sin(mm) + 4 * e * yy * sin(mm) * cos(2 * l) -
                0.5 * yy * yy * sin(4 * l) - 1.25 * e * e * sin(2 * mm))
            val ch = cos(rad(zenith)) / (cos(rad(lat)) * cos(decl)) - tan(rad(lat)) * tan(decl)
            if (ch < -1 || ch > 1) return null
            minutes = 720 - 4 * (lon + deg(acos(ch))) - eq
        }
        return day * 86400000L + (minutes * 60000).roundToLong()
    }

    private fun rad(x: Double) = x * PI / 180
    private fun deg(x: Double) = x * 180 / PI
}

class City(val name: String, val lat: Double, val lon: Double, val elevation: Int)

val CITIES = listOf(
    City("ירושלים", 31.778, 35.235, 750),
    City("בני ברק", 32.084, 34.835, 30),
    City("אופקים", 31.314, 34.620, 130),
    City("אלעד", 32.052, 34.951, 130),
    City("אשדוד", 31.804, 34.655, 20),
    City("באר שבע", 31.252, 34.791, 280),
    City("בית שמש", 31.745, 34.987, 300),
    City("ביתר עילית", 31.698, 35.116, 700),
    City("חיפה", 32.794, 34.990, 200),
    City("טבריה", 32.794, 35.531, 0),
    City("כרמיאל", 32.919, 35.296, 250),
    City("מודיעין עילית", 31.933, 35.042, 280),
    City("נתיבות", 31.423, 34.589, 150),
    City("נתניה", 32.321, 34.853, 30),
    City("עמנואל", 32.161, 35.135, 400),
    City("ערד", 31.259, 35.213, 570),
    City("פתח תקווה", 32.087, 34.888, 50),
    City("צפת", 32.966, 35.496, 830),
    City("קרית גת", 31.610, 34.764, 120),
    City("רחובות", 31.894, 34.811, 50),
    City("רכסים", 32.749, 35.099, 200),
)
