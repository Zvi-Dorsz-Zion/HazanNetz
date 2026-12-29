package com.hazan.netz

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import com.hazan.netz.core.*
import java.util.Locale
import kotlin.math.abs

class NetzScreen(a: MainActivity) : Screen(a) {
    override fun build(): View = page("זמני הנץ", "לחיצה על יום פותחת כתיבה של השעה בעצמכם. איזה נץ קובע, מישורי או נראה, שואלים את רב בית הכנסת.") {
        val t = store.today()
        for (d in listOf(t to "היום", t + 1 to "מחר")) {
            val n = store.netz(d.first)
            add(a.item(d.second, n?.let { it.warning ?: it.source } ?: "עוד לא נקבע", n?.let { Fmt.clock(it.secs) } ?: "כתיבה") { a.open(ManualScreen(a, d.first)) }, if (d.first == t) 14 else 6)
        }

        head("מאיפה לוקחים את הזמן")
        add(a.choice(listOf("חישוב לפי מקום", "לוח מקובץ"), if (store.useFile) 1 else 0) {
            store.useFile = it == 1
            a.refresh()
        }, 6)

        if (store.useFile) {
            head("לוח מקובץ")
            val n = store.table.times.size
            add(a.text(if (n > 0) "${store.fileName}: $n ימים" else "לוח PDF של ״עתים לבינה״ (רשימה או טבלה שנתית), וגם אקסל, CSV, טקסט או דף אינטרנט שמור, עם תאריך ושעת הנץ.", 15f, C.SOFT), 4)
            add(a.button(if (n > 0) "החלפת הקובץ" else "טעינת קובץ") { a.openFile { b, name -> load(name) { NetzReader.rows(b) } } }, 8)
            add(a.button("הדבקת טקסט") { a.open(PasteScreen(a)) }, 6)
            if (n > 0) add(a.check("השעות בקובץ הן תמיד בשעון חורף", store.fileWinter) { store.fileWinter = it; a.refresh() }, 6)
        } else {
            head("חישוב לפי מקום")
            val la = store.lat; val lo = store.lon
            add(a.text(if (la == null || lo == null) "עוד לא נבחר מקום." else "${store.placeName} (${"%.3f, %.3f".format(Locale.ROOT, la, lo)})", 15f, C.SOFT), 4)
            add(a.button("בחירת עיר") { a.pick("בחירת עיר", CITIES.map { it.name }) { i -> CITIES[i].let { store.setPlace(it.name, it.lat, it.lon, it.elevation) }; a.refresh() } }, 8)
            add(a.button("המיקום שלי") { locate() }, 6)
            add(a.button("הזנת קואורדינטות") { a.open(PlaceScreen(a)) }, 6)
            if (la != null) add(a.check("להתחשב בגובה המקום (${store.elevation} מ')", store.useElevation) { store.useElevation = it; a.refresh() }, 6)
            add(a.text("החישוב אינו יודע על הרים שמסתירים את האופק. לנץ הנראה צריך לוח מקובץ או הזנה ידנית.", 14f, C.SOFT), 4)
        }

        head("כתיבת השעה ליום אחר")
        add(a.button("בחירת יום") { a.pickDate(store.nextNetz()?.days ?: store.today()) { a.open(ManualScreen(a, it)) } }, 6)

        head("תיקונים")
        add(a.item("תחילת שמונה עשרה ביחס לנץ", null, signed(store.targetFix, "בדיוק")) {
            a.open(SecondsScreen(a, "תחילת שמונה עשרה", "כמה שניות אחרי הנץ מתחילים. 0 הוא בדיוק בנץ, ומינוס הוא לפניו.", store.targetFix) { store.targetFix = it })
        }, 6)
        add(a.item("תיקון שעון המכשיר", null, signed(store.clockFix, "אין")) {
            a.open(SecondsScreen(a, "תיקון שעון", "כמה שניות להוסיף לשעון המכשיר. אם הוא ממהר, כותבים מינוס.", store.clockFix) { store.clockFix = it })
        }, 6)
    }

    private fun signed(v: Int, zero: String) = when { v == 0 -> zero; v > 0 -> "ועוד $v שנ'"; else -> "פחות ${-v} שנ'" }

    private fun load(name: String, f: () -> List<List<String>>) = importRows(a, name, f)

    @Suppress("MissingPermission")
    private fun locate() = a.withLocation { ok ->
        if (!ok) { a.toast("בלי הרשאת מיקום אפשר לבחור עיר מהרשימה."); return@withLocation }
        val lm = a.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val on = runCatching { lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER } }.getOrDefault(emptyList())
        if (on.isEmpty()) { a.toast("שירותי המיקום כבויים במכשיר."); return@withLocation }
        a.toast("מחפש מיקום…")
        val h = Handler(Looper.getMainLooper()); var done = false
        val listeners = ArrayList<LocationListener>()
        fun use(l: Location?) {
            if (done) return; done = true; listeners.forEach { lm.removeUpdates(it) }; h.removeCallbacksAndMessages(null)
            if (l == null) a.toast("לא נמצא מיקום. אפשר לנסות ליד חלון או לבחור עיר.")
            else { store.setPlace("המיקום שלי", l.latitude, l.longitude, if (l.hasAltitude()) l.altitude.toInt().coerceIn(0, 3000) else 0); a.refresh(); a.toast("המיקום נקבע.") }
        }
        try {
            on.forEach { pr ->
                val li = object : LocationListener {
                    override fun onLocationChanged(l: Location) = use(l)
                    override fun onProviderDisabled(p: String) {}
                    override fun onProviderEnabled(p: String) {}
                    @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                }
                listeners += li; lm.requestLocationUpdates(pr, 0L, 0f, li, Looper.getMainLooper())
            }
        } catch (e: SecurityException) { a.toast("אין הרשאת מיקום."); return@withLocation }
        h.postDelayed({ use(on.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }) }, 30_000)
    }
}

/** קובץ PDF של שנה יכול לקחת כמה שניות בטלפון חלש, ולכן קוראים אותו ברקע ומציגים שממתינים. */
class ReadingScreen(a: MainActivity) : Screen(a) {
    override val keepOn = true
    override fun build(): View = page("קורא את הלוח…", "בלוח של שנה זה יכול לקחת כמה שניות.") {}
}

fun importRows(a: MainActivity, name: String, f: () -> List<List<String>>) {
    val wait = ReadingScreen(a); a.open(wait)
    Thread {
        val r = runCatching { ImportScreen(a, name.removeSuffix(".pdf").trim('_', ' '), f()).apply { prepare() } }
        a.runOnUiThread {
            if (a.isDestroyed || a.top !== wait) return@runOnUiThread      // המשתמש כבר חזר אחורה
            val e = r.exceptionOrNull()
            if (e == null) a.replace(r.getOrThrow())
            else { a.back(); a.tell("הלוח לא נקרא", if (e is IllegalArgumentException && !e.message.isNullOrEmpty()) e.message!! else "הקובץ פגום או במבנה לא מוכר.") }
        }
    }.start()
}

class PasteScreen(a: MainActivity) : Screen(a) {
    override fun build(): View = page("הדבקת לוח", "בכל שורה תאריך ושעה, למשל: 28/12/2026 6:38:12, או י\"ח טבת 6:38:12.") {
        val f = a.field("").apply { setSingleLine(false); minLines = 6; gravity = android.view.Gravity.TOP or android.view.Gravity.START }
        add(f, 14)
        add(a.button("המשך", true) { a.hideKeyboard(); importRows(a, "טקסט שהודבק") { NetzReader.rows(f.text.toString()) } }, 12)
    }
}

/** תצוגה מקדימה: לא שומרים לוח לפני שרואים מה הובן ממנו. */
class ImportScreen(a: MainActivity, private val name: String, private val rows: List<List<String>>) : Screen(a) {
    private var column: Int? = null
    private var parsed: Parsed? = null
    fun prepare(): Parsed = NetzReader.parse(rows, column, ::expected).also { parsed = it }

    /** השעה המחושבת לתאריך מהקובץ, להשוואה. תאריך בלי שנה נבדק מול השנה הקרובה. */
    private fun expected(key: String): Int? {
        val t = store.today()
        val p = key.drop(1).replace("L", "").split('-').map { it.toInt() }
        val d = when (key[0]) {
            'G' -> Greg.toDays(p[0], p[1], p[2])
            'H' -> Heb.toDays(HebDate(p[0], p[1], p[2]))
            'g' -> Greg.fromDays(t).let { (y, _, _) -> Greg.toDays(y, p[0], p[1]) }
            else -> Heb.fromDays(t).let { if (p[0] == 13 && !it.leap) return null else Heb.toDays(HebDate(it.year, p[0], p[1])) }
        }
        return store.computed(d)?.let { store.secsOf(it) }
    }

    override fun build(): View {
        val r = parsed ?: prepare()
        val n = r.table.times.size
        return page("בדיקת הלוח", name) {
            if (n == 0) {
                add(a.text("לא נמצאו בקובץ תאריכים עם שעות.", 20f, bold = true), 14)
                add(a.text("בכל שורה צריכים להיות תאריך ושעה כמו 6:38:12, או טבלה שבראש כל עמודה שם חודש ובתחילת כל שורה יום בחודש.", 16f, C.SOFT), 6)
                add(a.text("מ״עתים לבינה״ מפיקים לוח של הנץ בלבד, לשנה שלמה, ולא לוח של כל זמני היום.", 16f, C.SOFT), 6)
            } else {
                add(a.text("נמצאו $n ימים", 20f, bold = true), 14)
                if (r.columns.size > 1) {
                    add(a.text("בקובץ יש כמה עמודות של שעות. איזו מהן היא הנץ?", 16f), 14)
                    add(a.choice(r.columns, r.column) { column = it; prepare(); a.refresh() }, 6)
                }
                val t = store.today()
                add(a.text("לבדיקה, כך נקרא הקובץ:", 16f), 14)
                for (d in t..t + 3) add(a.item(DayInfo(d).label, null, r.table.find(d)?.let { Fmt.clock(it) } ?: "חסר"), 6)
                val g = NetzReader.gap(r.table, ::expected)
                if (g != null) {
                    if (g > 40 * 60) add(a.text("השעות רחוקות מהחישוב ל${store.placeName} ב־${Fmt.words(g)} בדרך כלל. אולי נבחרה עמודה אחרת, או שהלוח בשעון חורף או למקום אחר.", 15f, C.WARN), 12)
                    else add(a.text("הפער הרגיל מהחישוב ל${store.placeName}: ${Fmt.words(g)}.", 15f, C.SOFT), 12)
                    winterHint(r.table)?.let { add(a.text(it, 15f, C.WARN), 6) }
                }
                if (r.skipped.isNotEmpty()) {
                    add(a.text("${r.skipped.size} שורות עם שעה לא הובנו, ולא ייטענו:", 15f, C.WARN), 12)
                    r.skipped.take(3).forEach { add(a.text(it.take(80), 14f, C.SOFT), 2) }
                }
                add(a.button("שמירה ושימוש בלוח", true) {
                    store.saveTable(r.table, name); store.useFile = true; a.back(); a.toast("הלוח נשמר.")
                }, 16)
            }
            add(a.button("ביטול") { a.back() }, 8)
        }
    }

    /** בקיץ פער של כשעה, ובחורף בלי פער: סימן ללוח שכולו בשעון חורף. */
    private fun winterHint(t: NetzTable): String? {
        val d = t.times.entries.mapNotNull { e -> expected(e.key)?.let { it - e.value } }
        val hour = d.count { abs(it - 3600) < 1200 }
        return if (hour > 20 && d.count { abs(it) < 1200 } > 20) "ב־$hour ימים הלוח מקדים בשעה בערך. כנראה הוא כתוב כולו בשעון חורף, ויש לסמן זאת במסך זמני הנץ אחרי השמירה." else null
    }
}

class PlaceScreen(a: MainActivity) : Screen(a) {
    override fun build(): View = page("הזנת מקום") {
        add(a.text("שם", 16f), 14); val n = a.field(store.placeName.ifEmpty { "בית הכנסת" }); add(n, 4)
        add(a.text("קו רוחב", 16f), 12); val la = a.field(store.lat?.toString() ?: "", "31.778", true); add(la, 4)
        add(a.text("קו אורך", 16f), 12); val lo = a.field(store.lon?.toString() ?: "", "35.235", true); add(lo, 4)
        add(a.text("גובה במטרים", 16f), 12); val el = a.field(store.elevation.toString(), "0", true); add(el, 4)
        for (f in listOf(la, lo, el)) f.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
        add(a.button("שמירה", true) {
            val x = la.text.toString().toDoubleOrNull(); val y = lo.text.toString().toDoubleOrNull(); val e = el.text.toString().toDoubleOrNull()
            if (x == null || x !in -66.0..66.0 || y == null || y !in -180.0..180.0) a.toast("הקואורדינטות לא תקינות. למשל 31.778 ו־35.235.")
            else { store.setPlace(n.text.toString().trim().ifEmpty { "בית הכנסת" }, x, y, (e ?: 0.0).toInt().coerceIn(0, 3000)); a.back() }
        }, 16)
    }
}

class ManualScreen(a: MainActivity, private val days: Long) : Screen(a) {
    override fun build(): View = page("שעת הנץ", DayInfo(days).label) {
        val f = a.field((store.manualFor(days) ?: store.netz(days)?.secs)?.let { Fmt.clock(it) } ?: "", "למשל 6:38:12", true); add(f, 14)
        fun save() {
            val s = Fmt.parseClock(f.text.toString())
            if (s == null || s !in 3 * 3600..10 * 3600) a.toast("השעה לא ברורה. כותבים למשל 6:38:12.")
            else { store.setManual(days, s); a.hideKeyboard(); a.back() }
        }
        f.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        f.setOnEditorActionListener { _, _, e -> if (e == null || e.action == android.view.KeyEvent.ACTION_DOWN) save(); true }
        // הסמן כבר בשדה, כדי שאפשר יהיה להקליד מיד
        f.post { f.requestFocus(); f.selectAll(); a.showKeyboard(f) }
        add(a.text("אפשר גם בלי נקודתיים, למשל 63812, או בלי שניות. השעה תקפה רק ליום הזה, והיא קודמת ללוח ולחישוב.", 14f, C.SOFT), 6)
        add(a.button("שמירה", true) { save() }, 14)
        if (store.manualFor(days) != null) add(a.button("ביטול השעה שנכתבה ליום הזה") { store.setManual(days, null); a.hideKeyboard(); a.back() }, 8)
    }
}

class SecondsScreen(a: MainActivity, private val title: String, private val sub: String, private val v: Int, private val f: (Int) -> Unit) : Screen(a) {
    override fun build(): View = page(title, sub) {
        val e = a.field(v.toString(), "0", true); e.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
        add(e, 14)
        add(a.button("שמירה", true) { val s = e.text.toString().trim().toIntOrNull(); if (s == null || abs(s) > 1800) a.toast("כותבים מספר שניות, למשל 5 או 5-.") else { f(s); a.back() } }, 14)
    }
}
