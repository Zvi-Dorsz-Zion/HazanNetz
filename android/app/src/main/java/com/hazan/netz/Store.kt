package com.hazan.netz

import android.content.Context
import com.hazan.netz.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** תפילה שהתחילה, עם כל מה שצריך כדי להמשיך אותה אם האפליקציה נסגרה. */
class LiveRun(val profile: Profile, val run: Run, val practice: Boolean)

/** זמן הנץ של יום אחד. source - מאיפה הגיע; warning - כשזה לא המקור שנבחר. */
class Netz(val days: Long, val at: Long, val secs: Int, val source: String, val warning: String? = null)

enum class ShowMode(val label: String) { CHAPTERS("ראשי פרקים"), SINGLE("קטע אחד עם סרגל"), TEXT("כל נוסח התפילה"), BAR("רק פס ההתקדמות") }

class Store(private val c: Context) {
    private val sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun file(n: String) = File(c.filesDir, n)

    /** כתיבה דרך קובץ זמני, כדי שכיבוי באמצע לא ישאיר קובץ חתוך. */
    private fun write(n: String, s: String) {
        val t = file("$n.tmp"); t.writeText(s)
        if (!t.renameTo(file(n))) { file(n).writeText(s); t.delete() }
    }
    private fun read(n: String): String? = file(n).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    // ---- פרופילים
    var profiles: List<Profile> = read("profiles.json")?.let { runCatching { Codec.each(JSONArray(it)) { o -> Codec.profile(o) } }.getOrNull() } ?: emptyList()
        private set
    var currentId: String? get() = sp.getString("profile", null); set(v) = sp.edit().putString("profile", v).apply()
    val current: Profile? get() = profiles.firstOrNull { it.id == currentId } ?: profiles.firstOrNull()

    fun save(p: Profile) {
        profiles = if (profiles.any { it.id == p.id }) profiles.map { if (it.id == p.id) p else it } else profiles + p
        saveProfiles()
    }
    fun delete(p: Profile) { profiles = profiles.filter { it.id != p.id }; saveProfiles(); sessions = sessions.filter { it.profile != p.id }; saveSessions() }
    private fun saveProfiles() = write("profiles.json", JSONArray().apply { profiles.forEach { put(Codec.profile(it)) } }.toString())

    // ---- תפילות שנמדדו
    var sessions: List<Session> = read("sessions.json")?.let { runCatching { Codec.each(JSONArray(it)) { o -> Codec.session(o) } }.getOrNull() } ?: emptyList()
        private set
    fun save(s: Session) {
        sessions = (sessions.filter { it.id != s.id } + s).sortedByDescending { it.id }.take(300); saveSessions()
    }
    fun delete(s: Session) { sessions = sessions.filter { it.id != s.id }; saveSessions() }
    private fun saveSessions() = write("sessions.json", JSONArray().apply { sessions.forEach { put(Codec.session(it)) } }.toString())

    // ---- תפילה פתוחה
    fun saveLive(l: LiveRun?) {
        if (l == null) { file("run.json").delete(); return }
        write("run.json", JSONObject().put("profile", Codec.profile(l.profile)).put("target", l.run.target).put("learning", l.run.learning)
            .put("practice", l.practice).put("segs", JSONArray(l.run.segs.map { it.id })).put("marks", Codec.marks(l.run.marks)).toString())
    }
    fun loadLive(): LiveRun? = runCatching {
        val o = JSONObject(read("run.json") ?: return null)
        val p = Codec.profile(o.getJSONObject("profile"))
        val ids = o.getJSONArray("segs").let { a -> (0 until a.length()).map { a.getString(it) } }
        val run = Run(ids.map { id -> p.segments.first { it.id == id } }, p.rules, o.getLong("target"), o.getBoolean("learning"),
            p.segments.map { it.id }, Codec.marks(o.getJSONArray("marks")))
        LiveRun(p, run, o.getBoolean("practice")).takeIf { run.started && now() < run.target + 30 * 60000L && now() > run.marks[0].at - 60000L }
    }.getOrNull()

    // ---- הגדרות
    private fun int(k: String, d: Int) = sp.getInt(k, d)
    private fun put(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    var show: ShowMode get() = ShowMode.entries[int("show", 0).coerceIn(ShowMode.entries.indices)]; set(v) = put("show", v.ordinal)
    /** 0 בלי, 1 בסיום בקול, 2 גם במעבר קטע. */
    var vibrate: Int get() = int("vibrate", 0); set(v) = put("vibrate", v)
    /** 0 כמו המכשיר, 1 נמוכה, 2 נמוכה מאוד. */
    var dim: Int get() = int("dim", 0); set(v) = put("dim", v)
    /** גודל האותיות בנוסח התפילה: 0 קטן עד 3 גדול מאוד. */
    var textSize: Int get() = int("textSize", 1).coerceIn(0, 3); set(v) = put("textSize", v)
    private val texts = HashMap<Nusach, Map<String, List<List<SiddurText.Bit>>>>()
    fun text(n: Nusach) = texts.getOrPut(n) { SiddurText.parse(c.assets.open(SiddurText.file(n)).use { String(it.readBytes(), Charsets.UTF_8) }) }

    var volumeKeys: Boolean get() = sp.getBoolean("volume", false); set(v) = sp.edit().putBoolean("volume", v).apply()
    /** תיקון לשעון המכשיר: חיובי כשהשעון מפגר. */
    var clockFix: Int get() = int("clockFix", 0); set(v) = put("clockFix", v)
    /** כמה שניות אחרי הנץ מתחילים שמונה עשרה (0 = בדיוק בנץ). */
    var targetFix: Int get() = int("targetFix", 0); set(v) = put("targetFix", v)

    fun now(): Long = System.currentTimeMillis() + clockFix * 1000L

    /** מתי הוחלפו הזמנים לברירת מחדל חדשה. תפילות קודמות לא מציעות עדכון, כי הן נמדדו מול הזמנים הישנים. */
    var baseAt: Long get() = sp.getLong("baseAt", 0); set(v) = sp.edit().putLong("baseAt", v).apply()

    // ---- נץ
    var useFile: Boolean get() = sp.getBoolean("useFile", false); set(v) = sp.edit().putBoolean("useFile", v).apply()
    var fileName: String get() = sp.getString("fileName", "")!!; set(v) = sp.edit().putString("fileName", v).apply()
    /** השעות בקובץ כתובות תמיד בשעון חורף. */
    var fileWinter: Boolean get() = sp.getBoolean("fileWinter", false); set(v) = sp.edit().putBoolean("fileWinter", v).apply()
    var table: NetzTable = read("netz.txt")?.let { NetzTable.decode(it) } ?: NetzTable(emptyMap()); private set
    fun saveTable(t: NetzTable, name: String) { table = t; fileName = name; write("netz.txt", t.encode()) }

    var placeName: String get() = sp.getString("place", "")!!; private set(v) = sp.edit().putString("place", v).apply()
    val lat get() = sp.getString("lat", null)?.toDoubleOrNull()
    val lon get() = sp.getString("lon", null)?.toDoubleOrNull()
    val elevation get() = int("elev", 0)
    var useElevation: Boolean get() = sp.getBoolean("useElev", false); set(v) = sp.edit().putBoolean("useElev", v).apply()
    fun setPlace(name: String, la: Double, lo: Double, el: Int) {
        placeName = name; sp.edit().putString("lat", la.toString()).putString("lon", lo.toString()).putInt("elev", el).apply()
    }

    private val manual get() = NetzTable.decode(sp.getString("manual", "")!!)
    fun manualFor(days: Long): Int? = manual.times[gkey(days)]
    fun setManual(days: Long, secs: Int?) {
        val today = today()
        val m = LinkedHashMap(manual.times.filterKeys { k -> k.drop(1).split('-').map { it.toInt() }.let { Greg.toDays(it[0], it[1], it[2]) } >= today - 7 })
        if (secs == null) m.remove(gkey(days)) else m[gkey(days)] = secs
        sp.edit().putString("manual", NetzTable(m).encode()).apply()
    }
    private fun gkey(days: Long) = Greg.fromDays(days).let { (y, m, d) -> NetzTable.greg(y, m, d) }

    fun today(): Long = daysOf(now())
    fun daysOf(ms: Long): Long = Calendar.getInstance().run { timeInMillis = ms; Greg.toDays(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH)) }
    fun secsOf(ms: Long): Int = Calendar.getInstance().run { timeInMillis = ms; get(Calendar.HOUR_OF_DAY) * 3600 + get(Calendar.MINUTE) * 60 + get(Calendar.SECOND) }
    fun clock(ms: Long) = Fmt.clock(secsOf(ms))
    fun millis(days: Long, secs: Int): Long = Calendar.getInstance().run {
        val (y, m, d) = Greg.fromDays(days)
        clear(); set(y, m - 1, d, secs / 3600, secs / 60 % 60, secs % 60); timeInMillis
    }

    fun computed(days: Long): Long? {
        val la = lat ?: return null; val lo = lon ?: return null
        val (y, m, d) = Greg.fromDays(days)
        return Sun.sunrise(y, m, d, la, lo, if (useElevation) elevation.toDouble() else 0.0)
    }

    private fun fromFile(days: Long): Long? {
        val s = table.find(days) ?: return null
        val t = millis(days, s)
        return if (fileWinter && TimeZone.getDefault().inDaylightTime(java.util.Date(t))) t + TimeZone.getDefault().dstSavings else t
    }

    fun netz(days: Long): Netz? {
        fun of(t: Long, src: String, w: String? = null) = Netz(days, t, secsOf(t), src, w)
        manualFor(days)?.let { return of(millis(days, it), "הוזן ידנית ליום הזה") }
        val f = if (table.times.isEmpty()) null else fromFile(days)
        val calc = computed(days)
        val calcName = "חישוב ל$placeName, " + if (useElevation) "לפי גובה $elevation מ'" else "נץ מישורי"
        if (useFile) {
            if (f != null) return of(f, "מהקובץ $fileName")
            if (calc != null) return of(calc, calcName, "התאריך לא נמצא בקובץ, ולכן מוצג חישוב.")
        } else {
            if (calc != null) return of(calc, calcName)
            if (f != null) return of(f, "מהקובץ $fileName")
        }
        return null
    }

    /** היום שעליו שואלים כשאין זמן נץ: היום, ומעשר בבוקר - מחר. */
    fun dayToAsk(): Long = nextNetz()?.days ?: if (secsOf(now()) < 10 * 3600 && manualFor(today()) == null) today() else today() + 1

    /** הנץ הבא. עד חצי שעה אחרי הנץ עדיין מוצג היום. */
    fun nextNetz(): Netz? {
        val t = today()
        val n = netz(t)
        return if (n != null && now() < n.at + 30 * 60000L) n else netz(t + 1)
    }
}

/** סוג היום לפי הלוח, לבחירת הקטעים. */
class DayInfo(val days: Long) {
    val heb = Heb.fromDays(days)
    val shabbat = Greg.weekday(days) == 6
    val tenDays = heb.month == 7 && heb.day in 1..10
    val label: String get() {
        val (y, m, d) = Greg.fromDays(days)
        val w = listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת")[Greg.weekday(days)]
        return "${if (shabbat) w else "יום $w"}, $heb · $d.$m.$y"
    }
    fun segments(p: Profile) = p.active(shabbat, tenDays)
    fun rules(p: Profile) = p.activeRules(shabbat, tenDays)
    /** כמה שניות לפני הנץ מתחילים, או null לזמן המומלץ. */
    fun fixed(p: Profile): Int? = if (p.startMode != StartMode.FIXED) null else if (shabbat) p.fixedShabbat else p.fixedStart
}

/** מתי מתחילים ישתבח, לפי הבחירה בפרופיל. */
class StartPlan(val at: Long, val natural: Double, val plan: Plan, val fixed: Int?) {
    companion object {
        fun of(p: Profile, day: DayInfo, target: Long): StartPlan {
            val order = p.segments.map { it.id }; val segs = day.segments(p); val rules = day.rules(p)
            val nat = Planner.natural(segs, rules, order); val fixed = day.fixed(p)
            val secs = fixed?.toDouble() ?: nat
            return StartPlan(target - (secs * 1000).toLong(), nat, Planner.plan(segs, rules, secs, order), fixed)
        }
    }
}
