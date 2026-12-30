package com.hazan.netz

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ScrollView
import android.widget.TextView
import com.hazan.netz.core.*

/** הפעלה ראשונה: בחירת נוסח. */
class WelcomeScreen(a: MainActivity) : Screen(a) {
    override fun build(): View = ScrollView(a).apply {
        isFillViewport = true
        addView(a.column(20) {
            gravity = Gravity.CENTER_VERTICAL
            add(a.text("חזן הנץ", 32f, bold = true))
            add(a.text("מישתבח ועד שמונה עשרה, בדיוק בנץ.", 18f, C.SOFT), 6)
            add(a.text("באיזה נוסח מתפללים?", 18f), 28)
            Nusach.entries.forEach { n ->
                add(a.button(n.label) {
                    val p = Templates.profile("p${System.currentTimeMillis()}", "נוסח ${n.label}", n)
                    store.save(p); store.currentId = p.id
                    a.home()
                }, 10)
            }
            add(a.text("את סדר הקטעים והזמנים אפשר לשנות אחר כך בהגדרות.", 14f, C.SOFT), 14)
        })
    }
}

/** התחלת תפילה, לימוד או תרגול, לפי הפרופיל והנץ הקרוב. */
class Starter(private val a: MainActivity) {
    private val store = a.store
    val p = store.current!!
    val netz: Netz? = store.nextNetz()
    val day = DayInfo(netz?.days ?: store.dayToAsk())
    val segs = day.segments(p)
    val target: Long? = netz?.let { it.at + store.targetFix * 1000L }

    fun begin() {
        val t = target ?: return
        fun go() = launch(t, store.now(), false, false)
        val left = t - store.now()
        when {
            left <= 0 -> a.ask("הנץ כבר עבר", "אפשר עדיין להתחיל, והאפליקציה תכוון לקצב המהיר ביותר.", "להתחיל") { go() }
            left > 60 * 60000L -> a.ask("עוד מוקדם", "עד הנץ נשארו ${Fmt.countdown(left)}. אם רוצים רק לנסות, יש ״תרגול״ בהגדרות.", "להתחיל בכל זאת") { go() }
            else -> go()
        }
    }

    fun learn() {
        a.ask("לימוד הקצב", "מתפללים כרגיל, ולוחצים בכל פעם שמתחילים קטע חדש. אפשר לסמן גם מתי החזן מתחיל לסיים בקול. כדאי ללמד בכמה תפילות: הזמן נקבע לפי האמצע שלהן, בלי ימים חריגים.", "מתחילים ישתבח") {
            val now = store.now()
            launch(target?.takeIf { it > now && it - now < 2 * 3600_000L } ?: 0L, now, true, false)
        }
    }

    fun practice() {
        val nat = Planner.natural(segs, day.rules(p), p.segments.map { it.id })
        val opts = listOf(nat to "בקצב הרגיל", nat * 1.15 to "לאט יותר", nat * 0.9 to "מהר יותר")
        a.pick("תרגול: נץ מדומה בעוד", opts.map { "${Fmt.span(it.first)} (${it.second})" }) { i ->
            val now = store.now(); launch(now + (opts[i].first * 1000).toLong(), now, false, true)
        }
    }

    fun launch(target: Long, at: Long, learning: Boolean, practice: Boolean) {
        if (segs.isEmpty()) { a.toast("אין קטעים פעילים להיום."); return }
        // הפרופיל שנשמר עם התפילה כולל רק את הכללים שתקפים היום, ואת הקטעים כפי שהם היום
        val eff = p.copy(rules = day.rules(p), segments = p.segments.map { s -> segs.firstOrNull { it.id == s.id } ?: s })
        val run = Run(segs, eff.rules, target, learning, p.segments.map { it.id }); run.start(at)
        val l = LiveRun(eff, run, practice); store.saveLive(l); a.open(PrayerScreen(a, l))
    }
}

class HomeScreen(a: MainActivity) : Screen(a) {
    private lateinit var st: Starter
    private var start: StartPlan? = null
    private lateinit var big: BigTime
    private lateinit var label: TextView
    private var builtFor = -1L
    private var close = false
    private var fired = 0L
    override val keepOn get() = close

    override fun build(): View {
        st = Starter(a); val p = st.p; val n = st.netz; val day = st.day; builtFor = n?.at ?: -1
        start = st.target?.let { StartPlan.of(p, day, it) }
        return ScrollView(a).apply {
            isFillViewport = true
            addView(a.column(16) {
                add(a.text(day.label, 15f, C.SOFT))
                if (n == null) {
                    add(a.text("עוד לא נקבע זמן הנץ", 24f, bold = true), 10)
                    add(a.text("כותבים את שעת הנץ והתפילה תתנהל לפיה, או קובעים לוח קבוע.", 16f, C.SOFT), 4)
                    add(a.button(if (day.days == store.today()) "כתיבת שעת הנץ היום" else "כתיבת שעת הנץ מחר", true) { a.open(ManualScreen(a, day.days)) }, 14)
                    add(a.button("לוח מקובץ או חישוב לפי מקום") { a.open(NetzScreen(a)) }, 8)
                } else {
                    add(a.line {
                        add(a.text("הנץ", 20f), w = WRAP_CONTENT)
                        add(a.text(Fmt.clock(n.secs), 28f, C.DAWN, true), w = 0, weight = 1f, start = 10)
                        add(a.button("שינוי") { a.open(ManualScreen(a, n.days)) }.apply { contentDescription = "שינוי שעת הנץ ליום הזה" }, w = WRAP_CONTENT, start = 8)
                    }, 8)
                    add(a.text(n.source, 14f, C.SOFT), 2)
                    n.warning?.let { add(a.text(it, 15f, C.WARN), 4) }
                    label = a.text("", 17f); add(label, 14)
                    big = BigTime(a); add(big, 4, h = dp(84))
                    val sp = start!!
                    add(a.text(startText(sp), 15f, C.SOFT), 4)
                    notes(sp, p).forEach { add(a.text(it, 15f, C.WARN), 4) }
                    add(a.button("מתחילים ישתבח", true) { st.begin() }.apply { post { if (!isInTouchMode) requestFocus() } }, 12)
                }
                if (p.base < Templates.VERSION) {
                    add(a.text("יש זמני ברירת מחדל חדשים", 18f, bold = true), 22)
                    add(a.text("הם לפי תפילה אמיתית שנמדדה. הפרופיל ״${p.name}״ עדיין לפי הזמנים הקודמים.", 15f, C.SOFT), 4)
                    add(a.button("עדכון הפרופיל") {
                        val new = Merge.reset(p); val lost = p.rules.count { r -> r.enabled && new.rules.none { it.id == r.id && it.enabled } }
                        a.ask("לעדכן את ״${p.name}״?", "הקטעים והזמנים יוחלפו בברירת המחדל החדשה, וישתבח יתחיל ${Fmt.span(DEFAULT.fixedStart.toDouble())} לפני הנץ. שינויים שעשיתם בקטעים ובזמנים יימחקו. התפילות שנמדדו נשארות" + (if (lost == 0) ", וגם הכללים." else ". כללים שיכובו, כי הגבול שלהם כבר לא קיים: $lost."), "לעדכן") {
                            store.save(new.copy(startMode = DEFAULT.startMode, fixedStart = DEFAULT.fixedStart))
                            store.baseAt = store.now(); a.refresh(); a.toast("הפרופיל עודכן.")
                        }
                    }, 8)
                    add(a.button("להשאיר כמו שהוא") { store.save(p.copy(base = Templates.VERSION)); a.refresh() }, 6)
                }
                add(a.button("הגדרות") { a.open(SettingsScreen(a)) }, 22)
            })
        }
    }

    private fun startText(s: StartPlan): String {
        val at = store.clock(s.at)
        return if (s.fixed != null) "בשעה $at, ${Fmt.span(s.fixed.toDouble())} לפני הנץ. ${Fmt.pace(paceOf(s))}."
        else "בשעה $at, לפי הקצב הרגיל (${Fmt.span(s.natural)} דקות)."
    }

    private fun paceOf(s: StartPlan): Double {
        val segs = st.segs; val i = segs.indices.filter { segs[it].kind == Kind.NORMAL || segs[it].kind == Kind.SHEMA }
        val b = i.sumOf { segs[it].quiet }
        return if (b > 0) i.sumOf { s.plan.quiet[it] } / b else 1.0
    }

    override fun tick(now: Long) {
        val n = st.netz ?: return
        if ((store.nextNetz()?.at ?: -1) != builtFor) { a.refresh(); return }
        val s = start ?: return
        val left = s.at - now
        close = left < 15 * 60000L && now < n.at
        when {
            left > 0 -> { label.show = "ישתבח בעוד"; big.value = Fmt.countdown(left); big.color = if (left < 60000) C.DAWN else C.TEXT }
            now < n.at -> { label.show = "ישתבח היה צריך להתחיל לפני"; big.value = Fmt.span(-left / 1000.0); big.color = C.WARN }
            else -> { label.show = "הנץ היה לפני"; big.value = Fmt.span((now - n.at) / 1000.0); big.color = C.SOFT }
        }
        val p = store.current!!
        if (s.fixed != null && p.autoStart && left <= 0 && left > -3000 && fired != s.at) { fired = s.at; Starter(a).launch(n.at + store.targetFix * 1000L, s.at, false, false) }
    }

    companion object {
        private val DEFAULT = Templates.profile("", "", Nusach.ASHKENAZ)

        /** אזהרות על תכנון: כללים שלא מתקיימים וזמן שלא מספיק. */
        fun notes(s: StartPlan, p: Profile): List<String> {
            val out = ArrayList<String>()
            if (s.plan.late > 0) out += "הזמן קצר מדי: גם בקצב המהיר ביותר תאחרו ב־${Fmt.words(s.plan.late)}."
            else if (s.plan.rush < 1) out += "הזמן קצר: כדי להגיע בנץ יהיה צריך להתפלל מהר מהגבול שנקבע לקטעים."
            if (s.plan.early > 0) out += "הזמן ארוך מדי: גם בקצב האיטי ביותר תקדימו ב־${Fmt.words(s.plan.early)}."
            s.plan.misses.forEach { out += "הכלל ״${ruleText(p, it.rule)}״ לא יתקיים: ייצא ${Fmt.span(it.got)}." }
            return out
        }
    }
}

/** זמן מומלץ או קבוע לתחילת ישתבח. */
class StartScreen(a: MainActivity) : Screen(a) {
    override fun build(): View {
        val p = store.current!!
        val day = DayInfo(store.nextNetz()?.days ?: store.today()); val nat = StartPlan.of(p, day, 0).natural
        return page("תחילת ישתבח", "בקצב הרגיל התפילה ביום הקרוב אורכת ${Fmt.span(nat)} דקות.") {
            add(a.choice(listOf("זמן מומלץ, לפי הקצב הרגיל", "זמן קבוע לפני הנץ"), p.startMode.ordinal) {
                store.save(p.copy(startMode = StartMode.entries[it])); a.refresh()
            }, 14)
            if (p.startMode == StartMode.FIXED) {
                add(a.text("ביום חול, כמה זמן לפני הנץ (דקות:שניות)", 16f), 18)
                val f = a.field(Fmt.span(p.fixedStart.toDouble()), "10:00", true); add(f, 6)
                add(a.text("בשבת, כמה זמן לפני הנץ", 16f), 14)
                val g = a.field(p.fixedShabbat?.let { Fmt.span(it.toDouble()) } ?: "", "ריק: זמן מומלץ", true); add(g, 6)
                add(a.check("להתחיל את הספירה לבד כשמגיע הזמן", p.autoStart) { store.save(store.current!!.copy(autoStart = it)) }, 10)
                add(a.text("כשהמסך הראשי פתוח, הספירה תתחיל בלי לחיצה.", 14f, C.SOFT), 2)
                add(a.button("שמירה", true) {
                    val s = Fmt.parseSpan(f.text.toString()); val sh = Fmt.parseSpan(g.text.toString()); val empty = g.text.isBlank()
                    if (s == null || s !in 30..7200 || !empty && (sh == null || sh !in 30..7200)) a.toast("יש לכתוב דקות, למשל 10 או 9:30.")
                    else { store.save(store.current!!.copy(fixedStart = s, fixedShabbat = if (empty) null else sh)); a.back() }
                }, 16)
            }
        }
    }
}

/** כל ההגדרות והאפשרויות, לפי נושא. */
class SettingsScreen(a: MainActivity) : Screen(a) {
    override fun build(): View {
        val st = Starter(a); val p = st.p
        return page("הגדרות") {
            head("סדר התפילה")
            add(a.item("תחילת ישתבח", if (p.startMode == StartMode.FIXED) "זמן קבוע לפני הנץ" else "זמן מומלץ לפי הקצב",
                if (p.startMode == StartMode.FIXED) Fmt.span(p.fixedStart.toDouble()) else null) { a.open(StartScreen(a)) }, 8)
            add(a.item("קטעים וזמנים", "אורך, חיבור, הוספה והורדה", Fmt.span(st.segs.sumOf { it.total })) { a.open(SegmentsScreen(a)) }, 6)
            add(a.item("כללי בית הכנסת", "כמה זמן מקדישים לכל חלק", p.rules.count { it.enabled }.let { if (it == 0) "אין" else "$it" }) { a.open(RulesScreen(a)) }, 6)

            head("הנץ")
            add(a.item("זמני הנץ", st.netz?.source ?: "עוד לא נקבע") { a.open(NetzScreen(a)) }, 8)

            head("מסך התפילה")
            add(a.item("תצוגה, רטט ולחצנים", store.show.label) { a.open(DisplayScreen(a)) }, 8)

            head("לימוד ותרגול")
            add(a.item("לימוד הקצב", learnedText(st.segs)) { st.learn() }, 8)
            add(a.item("תרגול", "תפילה לניסיון עם נץ מדומה") { st.practice() }, 6)
            add(a.item("תפילות קודמות", "מה נמדד בכל תפילה, ועדכון הקצב", store.sessions.count { it.profile == p.id }.let { if (it == 0) null else "$it" }) { a.open(HistoryScreen(a)) }, 6)

            head("עוד")
            add(a.item("דף זמנים להדפסה", "לשבת וליום טוב") { a.open(PrintScreen(a)) }, 8)
            add(a.item("פרופילים", p.name) { a.open(ProfilesScreen(a)) }, 6)
            add(a.item("אודות וקרדיט", "מקור נוסח התפילה") { a.open(AboutScreen(a)) }, 6)
        }
    }

    private fun learnedText(segs: List<Segment>): String {
        val n = segs.count { it.learned > 0 }
        return when (n) { 0 -> "עכשיו לפי זמני ברירת המחדל"; segs.size -> "כל הקטעים נלמדו"; else -> "נלמדו $n מתוך ${segs.size} קטעים" }
    }
}

class DisplayScreen(a: MainActivity) : Screen(a) {
    override fun build(): View = page("מסך התפילה") {
        head("מה מוצג")
        add(a.choice(ShowMode.entries.map { it.label }, store.show.ordinal) { store.show = ShowMode.entries[it]; a.refresh() }, 8)
        if (store.show == ShowMode.BAR) add(a.text("שם הקטע והפס שלו, בלי שעון, בלי ספירה ובלי הודעות על הקצב. הסימון שעל הפס מראה מתי מתחילים לסיים בקול.", 14f, C.SOFT), 8)
        if (store.show == ShowMode.TEXT) {
            head("גודל האותיות")
            add(a.choice(listOf("קטן", "רגיל", "גדול", "גדול מאוד"), store.textSize) { store.textSize = it; a.refresh() }, 8)
            add(a.text(SiddurView.styled(store.text(store.current!!.nusach).getValue("yotzer")), SiddurView.SIZES[store.textSize]).apply { typeface = android.graphics.Typeface.SERIF }, 8)
        }
        head("בהירות")
        add(a.choice(listOf("כמו במכשיר", "נמוכה", "נמוכה מאוד"), store.dim) { store.dim = it; a.refresh() }, 8)
        head("רטט")
        add(a.choice(listOf("בלי רטט", "כשמגיע הזמן לסיים בקול", "גם במעבר לקטע הבא"), store.vibrate) { store.vibrate = it; if (it > 0) a.buzz(60); a.refresh() }, 8)
        head("לחצנים")
        add(a.check("לחצני העוצמה מסמנים מעבר לקטע הבא", store.volumeKeys) { store.volumeKeys = it }, 4)
        add(a.text("כדי שלא יפריעו שיחות והודעות, כדאי להעביר את המכשיר למצב טיסה לפני התפילה. האפליקציה לא צריכה אינטרנט ולא משמיעה צליל.", 14f, C.SOFT), 18)
    }
}

class AboutScreen(a: MainActivity) : Screen(a) {
    override fun build(): View = page("אודות", "חזן הנץ, גרסה ${a.packageManager.getPackageInfo(a.packageName, 0).versionName}. מאת צבי דורש ציון.") {
        fun part(t: String, s: String) { add(a.text(t, 18f, bold = true), 18); add(a.text(s, 16f, C.SOFT), 4) }
        part("נוסח התפילה", "הטקסט לקוח מוויקיטקסט העברי, ותודתנו נתונה לכותבים ולמגיהים. הוא מופץ ברישיון ייחוס-שיתוף זהה, CC BY-SA 4.0: ‏creativecommons.org/licenses/by-sa/4.0/deed.he")
        part("הדפים בוויקיטקסט", "באתר he.wikisource.org:\n• סידור/נוסח אשכנז/חול/שחרית\n• סידור/נוסח ספרד/חול/שחרית\n• סידור/נוסח עדות המזרח/חול/שחרית")
        part("מה שונה", "הטקסט חולק לקטעים, הוסרו ממנו מראי מקומות, גרסאות אחרות וחלק מההערות, תוקנו שגיאות ניקוד, והשם נכתב יְיָ. גם הנוסח המעובד מופץ באותו רישיון.")
        add(a.text("אם נמצאה טעות בנוסח, נוהגים לפי הסידור שבבית הכנסת.", 15f, C.SOFT), 20)
    }
}
