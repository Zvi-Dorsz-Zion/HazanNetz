package com.hazan.netz.core

/** סוג הקטע קובע כמה הוא גמיש כשצריך להאט או להזדרז. */
enum class Kind(val label: String, val elasticity: Double, val min: Double, val max: Double) {
    NORMAL("רגיל", 1.0, 0.70, 1.60),
    SHEMA("קריאת שמע", 0.6, 0.85, 1.50),
    FIRST("פסוק ראשון", 0.15, 0.90, 1.30),
    CHAZAN("חזן או קהל בקול", 0.15, 0.85, 1.30);
}

/** באילו ימים הקטע נאמר. */
enum class Days(val label: String) {
    ALL("תמיד"), WEEKDAY("רק בחול"), SHABBAT("רק בשבת"), TEN_DAYS("רק בעשרת ימי תשובה");

    fun fits(shabbat: Boolean, tenDays: Boolean) = when (this) { ALL -> true; WEEKDAY -> !shabbat; SHABBAT -> shabbat; TEN_DAYS -> tenDays }
}

/**
 * קטע אחד בתפילה, בשניות.
 * quiet - מה שכל אחד אומר לעצמו; aloud - מה שהחזן אומר בקול בסוף הקטע (עם ההמתנה לציבור).
 * learned - מכמה תפילות נלמד הזמן. 0 פירושו ברירת מחדל שעוד לא נלמדה.
 * parts - בקטע מחובר, הקטעים שבתוכו. הזמנים של הקטע המחובר הם לפי מה שנאמר מתוכו ביום חול רגיל.
 */
data class Segment(
    val id: String,
    val name: String,
    val kind: Kind,
    val quiet: Double,
    val aloud: Double,
    val days: Days = Days.ALL,
    val cue: String = "",
    val enabled: Boolean = true,
    val learned: Int = 0,
    val minPct: Int = (kind.min * 100).toInt(),
    val maxPct: Int = (kind.max * 100).toInt(),
    val parts: List<Segment> = emptyList(),
) {
    val total: Double get() = quiet + aloud
    val merged: Boolean get() = parts.isNotEmpty()
    /** קטעי הבסיס, שלפיהם נשמרים הנוסח והמדידות. */
    val atoms: List<String> get() = if (merged) parts.map { it.id } else listOf(id)
    val regular: List<Segment> get() = Merge.regular(parts)

    /** הקטע כפי שהוא ביום מסוים, או null אם לא נאמר בו. */
    fun on(shabbat: Boolean, tenDays: Boolean): Segment? {
        if (!enabled) return null
        if (!merged) return takeIf { total > 0 && days.fits(shabbat, tenDays) }
        val now = parts.filter { it.enabled && it.total > 0 && it.days.fits(shabbat, tenDays) }
        if (now.isEmpty()) return null
        val (q, al) = Merge.fold(now)
        return copy(quiet = q, aloud = al, parts = now)
    }
}

enum class RuleKind(val label: String) { EXACT("בדיוק"), AT_LEAST("לפחות"), AT_MOST("לכל היותר") }

/** כלל של בית הכנסת: מתחילת הקטע from ועד סוף הקטע to (כולל) - כך וכך שניות. */
data class Rule(
    val id: String,
    val from: String,
    val to: String,
    val kind: RuleKind,
    val seconds: Int,
    val enabled: Boolean = true,
    val days: Days = Days.ALL,
)

enum class Nusach(val label: String) { ASHKENAZ("אשכנז"), SEFARD("ספרד"), MIZRACH("עדות המזרח") }

/** איך נקבע הזמן שבו מתחילים ישתבח. */
enum class StartMode { RECOMMENDED, FIXED }

data class Profile(
    val id: String,
    val name: String,
    val nusach: Nusach,
    val segments: List<Segment>,
    val rules: List<Rule> = emptyList(),
    val startMode: StartMode = StartMode.RECOMMENDED,
    /** כמה שניות לפני הנץ מתחילים ישתבח, כשנבחר זמן קבוע. */
    val fixedStart: Int = 10 * 60,
    /** אותו דבר לשבת, שתפילתה ארוכה יותר. null = בשבת הזמן המומלץ. */
    val fixedShabbat: Int? = null,
    /** בזמן קבוע: להתחיל לספור לבד כשמגיע הזמן, בלי לחיצה. */
    val autoStart: Boolean = false,
    /** לפי איזו גרסה של ברירות המחדל נבנה הפרופיל. */
    val base: Int = 1,
) {
    fun active(shabbat: Boolean, tenDays: Boolean): List<Segment> = segments.mapNotNull { it.on(shabbat, tenDays) }
    /** שם של קטע, גם כשהוא בתוך קטע מחובר או כבר לא בפרופיל. */
    fun nameOf(id: String): String? = (segments.firstOrNull { it.id == id } ?: segments.firstNotNullOfOrNull { s -> s.parts.firstOrNull { it.id == id } }
        ?: Templates.atoms(nusach).firstOrNull { it.id == id })?.name
    fun activeRules(shabbat: Boolean, tenDays: Boolean): List<Rule> = rules.filter { it.enabled && it.days.fits(shabbat, tenDays) }
}

const val AMIDA = "שמונה עשרה"

/**
 * סדרי הקטעים וזמני ברירת המחדל.
 * הזמנים לפי תפילה אמיתית שנמדדה בנוסח אשכנז (י"ט טבת תשפ"ז), ועוד 8 שניות מאמת ויציב עד שמונה עשרה, שנאמרו בה מהר מהרגיל.
 * נמדד האורך הכולל של כל קטע; החלוקה בין השקט לסיום בקול היא אומדן.
 */
object Templates {
    /** עולה כשברירות המחדל משתנות, כדי להציע אותן גם לפרופיל קיים. */
    const val VERSION = 2

    /** מספר המילים בכל קטע: אשכנז, ספרד, עדות המזרח. נספר בנוסח קודם; בנוסח הנוכחי ההפרש הוא מילה או שתיים. */
    private val WORDS = mapOf(
        "yishtabach" to intArrayOf(53, 68, 67),
        "hameir" to intArrayOf(84, 91, 91),
        "titbarach" to intArrayOf(87, 92, 91),
        "lakel" to intArrayOf(59, 67, 52),
        "ahava" to intArrayOf(103, 143, 140),
        "emet" to intArrayOf(98, 102, 100),
        "ezrat" to intArrayOf(129, 141, 143),
        "mikamocha" to intArrayOf(49, 50, 42),
    )
    /** הזמן השקט שנמדד באשכנז, ובנוסח אחר לפי היחס במספר המילים. */
    private fun est(id: String, n: Nusach, ashkenaz: Int): Double = WORDS.getValue(id).let { Math.round(ashkenaz.toDouble() * it[n.ordinal] / it[0]).toDouble() }

    /** כל הקטעים, כל אחד לבדו. */
    fun atoms(n: Nusach): List<Segment> {
        val ahava = if (n == Nusach.ASHKENAZ) "אהבה רבה" else "אהבת עולם"
        return listOf(
            Segment("yishtabach", "ישתבח", Kind.NORMAL, est("yishtabach", n, 13), 6.0),
            Segment("maamakim", "שיר המעלות ממעמקים", Kind.CHAZAN, 0.0, 60.0, Days.TEN_DAYS),
            Segment("kaddish", "חצי קדיש", Kind.CHAZAN, 0.0, 26.0),
            Segment("barchu", "ברכו", Kind.CHAZAN, 0.0, 8.0),
            Segment("yotzer", "יוצר אור", Kind.NORMAL, 5.0, 0.0),
            Segment("hameir", "המאיר לארץ", Kind.NORMAL, est("hameir", n, 33), 6.0, Days.WEEKDAY),
            Segment("hakol", "הכל יודוך", Kind.NORMAL, 55.0, 8.0, Days.SHABBAT),
            Segment("eladon", "א-ל אדון", Kind.CHAZAN, 0.0, 90.0, Days.SHABBAT),
            Segment("asher", "לא-ל אשר שבת", Kind.NORMAL, 55.0, 8.0, Days.SHABBAT),
            Segment("titbarach", "תתברך", Kind.NORMAL, est("titbarach", n, 37), 7.0),
            Segment("kedusha", "קדוש וברוך", Kind.NORMAL, 14.0, 4.0),
            Segment("lakel", "לא-ל ברוך", Kind.NORMAL, est("lakel", n, 21), 8.0, cue = "יוצר המאורות"),
            Segment("ahava", ahava, Kind.NORMAL, est("ahava", n, 50), 11.0),
            Segment("shema", "שמע - פסוק ראשון", Kind.FIRST, 33.0, 0.0),
            Segment("veahavta", "ואהבת", Kind.SHEMA, 34.0, 0.0),
            Segment("vehaya", "והיה אם שמוע", Kind.SHEMA, 77.0, 0.0),
            Segment("vayomer", "ויאמר", Kind.SHEMA, 39.0, 5.0),
            Segment("emet", "אמת ויציב", Kind.NORMAL, est("emet", n, 41), 7.0),
            Segment("ezrat", "עזרת אבותינו", Kind.NORMAL, est("ezrat", n, 47), 6.0),
            Segment("mikamocha", "מי כמוכה", Kind.NORMAL, est("mikamocha", n, 11), 7.0, cue = "גאל ישראל"),
        )
    }

    /** הסדר ההתחלתי: שלוש הפרשיות מחוברות לקטע אחד, "ואהבת" ועד "אמת ויציב". */
    fun segments(n: Nusach): List<Segment> {
        val l = atoms(n); val a = l.indexOfFirst { it.id == "veahavta" }; val b = l.indexOfFirst { it.id == "vayomer" }
        return l.take(a) + Merge.join(l.subList(a, b + 1), "parashot", "ואהבת") + l.drop(b + 1)
    }

    fun profile(id: String, name: String, n: Nusach) = Profile(id, name, n, segments(n), startMode = StartMode.FIXED, base = VERSION)
}
