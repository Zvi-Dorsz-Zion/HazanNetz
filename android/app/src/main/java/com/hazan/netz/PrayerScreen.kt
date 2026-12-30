package com.hazan.netz

import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.hazan.netz.core.*

/** התפילה עצמה: ניווט אל הנץ, או לימוד. */
class PrayerScreen(a: MainActivity, private val live: LiveRun) : Screen(a) {
    private val run = live.run
    private val segs = run.segs
    override val keepOn get() = !run.done
    override val dim get() = true

    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var name: TextView
    private lateinit var label: TextView
    private lateinit var big: BigTime
    private lateinit var bar: SegBar
    private var horizon: Horizon? = null
    private var after: TextView? = null
    private lateinit var next: TextView
    private var aloudBtn: View? = null
    private var undo: View? = null
    private var list: LinearLayout? = null
    private var scroll: ScrollView? = null
    private val rows = ArrayList<Pair<TextView, TextView>>()
    private var shown = ""
    private var narrow = false
    /** רק שם הקטע והפס. בלימוד אין פס, ולכן התצוגה רגילה. */
    private val only get() = store.show == ShowMode.BAR && !run.learning
    private var siddur: SiddurView? = null
    private var lastSeg = -1
    private var lastAloud = false
    private var lastTap = 0L

    override fun build(): View {
        if (run.done) return quiet()
        rows.clear(); shown = ""; lastSeg = -1; list = null; scroll = null; horizon = null; after = null; aloudBtn = null; siddur = null
        val cfg = a.resources.configuration
        val h = cfg.screenHeightDp; val side = cfg.screenWidthDp > h && h < 480 && cfg.screenWidthDp >= 300
        val small = h < 560; val tiny = h < 420
        narrow = cfg.screenWidthDp < 340
        // במסך זעיר אין מקום לרשימה, ולכן מוצג בו קטע אחד
        val chapters = store.show == ShowMode.CHAPTERS && !tiny
        val whole = store.show == ShowMode.TEXT
        val pad = if (small) 8 else 16

        fun LinearLayout.body() {
            info = a.text("", if (small) 14f else 16f, C.SOFT); if (!only) add(info)
            if (!run.learning && !small && !whole && !only) { horizon = Horizon(a); add(horizon!!, 8, h = dp(44)) }
            if (whole) {
                // הטקסט מקבל את כל המקום: השם והספירה בשורה אחת
                name = a.text("", if (small) 17f else 22f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
                label = a.text("", if (small) 13f else 15f, C.SOFT).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
                big = BigTime(a)
                add(a.line {
                    add(a.column { add(name); add(label) }, w = 0, weight = 1f)
                    add(big, w = dp(if (small) 84 else 124), h = dp(if (small) 40 else 56), start = 8)
                }, if (small) 0 else 6)
                bar = SegBar(a); if (!run.learning) add(bar, 4, h = dp(if (small) 5 else 8))
                status = a.text("", 14f, C.SOFT); if (!tiny) add(status, 4)
                siddur = SiddurView(a, segs, store.text(live.profile.nusach), SiddurView.SIZES[store.textSize]) { i -> act { run.jump(i, it) } }
                add(siddur!!, 4, h = 0, weight = 1f)
                return
            }
            name = a.text("", if (small) 21f else 30f, bold = true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
            if (only) {
                // הספירה וההודעות לא נכנסות למסך. התווית נשארת רק בשביל ההמתנה לנץ
                label = a.text("", if (small) 15f else 18f, C.SOFT); big = BigTime(a); status = a.text(""); bar = SegBar(a)
                add(View(a), h = 0, weight = 1f)
                add(name); add(bar, if (small) 8 else 16, h = dp(if (small) 20 else 32)); add(label, if (small) 4 else 10)
                add(View(a), h = 0, weight = 1f)
                return
            }
            add(name, if (small) 2 else 12)
            label = a.text("", if (small) 15f else 18f, C.SOFT); add(label, if (small) 0 else 2)
            big = BigTime(a)
            if (chapters) add(big, 2, h = dp(if (small) 60 else 96)) else add(big, 2, h = 0, weight = 1f)
            bar = SegBar(a); if (!run.learning) add(bar, 4, h = dp(if (small) 8 else 12))
            status = a.text("", if (small) 14f else 16f, C.SOFT); add(status, if (small) 2 else 8)
            if (chapters) {
                val l = a.column { }
                segs.forEachIndexed { i, s ->
                    val n = a.text(s.name, 17f); val t = a.text("", 15f, C.SOFT)
                    rows += n to t
                    l.addView(a.line {
                        setPadding(dp(10), dp(6), dp(10), dp(6)); minimumHeight = dp(44); background = box(context, C.NIGHT)
                        add(n, w = 0, weight = 1f); add(t, w = WRAP_CONTENT, start = 8)
                        isClickable = true; isFocusable = true
                        setOnClickListener { act { run.jump(i, it) } }
                    }, lp())
                }
                list = l
                scroll = ScrollView(a).apply { addView(l) }
                add(scroll!!, 4, h = 0, weight = 1f)
            } else if (!tiny) after = a.text("", if (small) 15f else 18f, C.SOFT).also { add(it, if (small) 2 else 10) }
        }
        fun TextView.compact() = apply { if (small) { minHeight = dp(40); setPadding(dp(4), dp(6), dp(4), dp(6)); textSize = 15f; maxLines = 1 } }
        fun LinearLayout.buttons() {
            if (run.learning && !tiny) aloudBtn = add(a.button("מתחיל לסיים בקול") { act { run.tapAloud(it) } }.compact(), 4)
            // בלימוד לוחצים בכל קטע, ולכן הלחצן בולט. בתפילה רגילה לוחצים רק כדי לתקן
            next = a.button("", run.learning) { tap() }; if (small) { next.textSize = if (run.learning) 17f else 15f; next.setPadding(dp(8), dp(8), dp(8), dp(8)) }
            if (whole && tiny && !side) {
                // במסך זעיר גם הלחצנים בשורה אחת, והיציאה במקש החזרה
                add(a.line {
                    add(next, w = 0, weight = 1f)
                    if (run.learning) aloudBtn = add(a.button("בקול") { act { run.tapAloud(it) } }.compact(), w = dp(52), start = 4)
                    undo = add(a.button("ביטול") { act(true) { run.undo() } }.compact(), w = dp(56), start = 4)
                }, 4)
                next.textSize = 15f; next.maxLines = 2
                next.post { if (!next.isInTouchMode) next.requestFocus() }
                return
            }
            if (side && run.learning) add(next, 4, h = 0, weight = 1f) else if (side) { add(View(a), 0, h = 0, weight = 1f); add(next, 4) } else add(next, if (small) 4 else 6)
            next.post { if (!next.isInTouchMode) next.requestFocus() }
            add(a.line {
                // כשאין רשימה על המסך, מכאן מסמנים קטע אחר מזה שהלחצן מציע
                val other = !run.learning && !chapters && !whole
                undo = a.button(if (narrow || side || other) "ביטול" else "ביטול הלחיצה") { act(true) { run.undo() } }.compact()
                if (run.learning && tiny) aloudBtn = add(a.button("בקול") { act { run.tapAloud(it) } }.compact().apply { contentDescription = "מתחיל לסיים בקול" }, w = 0, weight = 1f)
                add(undo!!, w = 0, weight = 1f, start = if (aloudBtn != null && tiny) 6 else 0)
                if (other) add(a.button("קטע אחר") { choose() }.compact(), w = 0, weight = 1.3f, start = 6)
                add(a.button("יציאה") { leave() }.compact(), w = 0, weight = 1f, start = 6)
            }, if (small) 4 else 6)
        }
        return if (side) a.line {
            setPadding(dp(8), dp(4), dp(8), dp(4))
            addView(a.column { body() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f))
            addView(a.column { buttons() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2f).apply { marginStart = dp(8) })
        } else a.column(pad) { body(); buttons() }
    }

    /** אחרי תחילת שמונה עשרה: מסך כמעט ריק, והסיכום מחכה. */
    private fun quiet(): View = a.column(20) {
        gravity = Gravity.CENTER_VERTICAL
        add(a.text("התחלתם שמונה עשרה.", 20f, C.SOFT))
        add(a.text("הסיכום מחכה לאחר התפילה.", 16f, C.SOFT), 6)
        add(a.button("לסיכום") { finish() }, 24)
    }

    private fun tap() = act { run.tap(it) }

    private fun choose() = a.pick("מה התחלנו עכשיו?", segs.map { it.name } + AMIDA) { i -> if (!run.done) act(true) { run.jump(i, it) } }

    /** לחיצה כפולה בטעות בתוך חצי שנייה לא נספרת. */
    private fun act(force: Boolean = false, f: (Long) -> Unit) {
        val now = store.now()
        if (!force && now - lastTap < 500) return
        lastTap = now; f(now); store.saveLive(live)
        if (run.done) { save(); store.saveLive(null); a.show() } else { shown = ""; tick(now) }
    }

    override fun key(code: Int): Boolean {
        if (run.done) return false
        if (store.volumeKeys && (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP)) { tap(); return true }
        return false
    }

    override fun scroll(d: Int): Boolean { val s = siddur ?: return false; if (run.done) return false; s.nudge(d); return true }

    override fun back(): Boolean { if (run.done) finish() else leave(); return true }

    private fun leave() {
        val none = run.marks.size < 2
        a.ask("לצאת מהתפילה?", if (none) "עוד לא נמדד שום קטע." else "מה שנמדד עד עכשיו יישמר.", "יציאה", "להמשיך") {
            store.saveLive(null)
            if (none) a.back() else { save(); finish() }
        }
    }

    private var saved: Session? = null
    private fun save() {
        val s = Session(run.marks[0].at, live.profile.id, run.learning, run.target, if (run.done) run.marks.last().at else null, Learn.samples(run), practice = live.practice)
        store.save(s); saved = s
    }
    private fun finish() { saved?.let { a.replace(SummaryScreen(a, it.id)) } ?: a.back() }

    override fun tick(now: Long) {
        if (run.done) return
        val pos = run.position(now); val i = pos.seg
        val left = run.target - now
        info.show = when {
            run.target == 0L -> store.clock(now)
            narrow && left >= 0 -> "הנץ ${store.clock(run.target)}, בעוד ${Fmt.countdown(left)}"
            narrow -> "הנץ היה לפני ${Fmt.span(-left / 1000.0)}"
            left >= 0 -> "${store.clock(now)}   ·   הנץ ב־${store.clock(run.target)}, בעוד ${Fmt.countdown(left)}"
            else -> "${store.clock(now)}   ·   הנץ היה לפני ${Fmt.span(-left / 1000.0)}"
        }
        undo?.visibility = if (run.marks.size > 1) View.VISIBLE else View.INVISIBLE

        if (i >= segs.size) {
            name.show = AMIDA; label.show = if (left > 500) "ממתינים לנץ" else "הגיע הזמן"
            big.value = Fmt.countdown(left); big.color = C.DAWN; status.show = ""; after?.show = ""
            // כשאין ספירה, הפס עצמו מתמלא עד הנץ
            val end = run.starts[segs.size]
            bar.set(if (only && run.target > end) (now - end) / (run.target - end).toFloat() else 1f, -1f)
        } else {
            val s = segs[i]
            name.show = s.name
            if (run.learning) {
                label.show = if (pos.aloud) "מסיים בקול" else "זמן בקטע"
                big.value = Fmt.span((now - pos.from) / 1000.0); big.color = C.TEXT
                status.show = if (s.learned > 0) "עד עכשיו: ${Fmt.span(s.total)}" else ""
                aloudBtn?.visibility = if (s.quiet > 0 && !pos.aloud) View.VISIBLE else View.INVISIBLE
            } else {
                label.show = when {
                    only -> ""
                    pos.aloud && s.quiet <= 0 -> "בקול, מסתיים בעוד"
                    pos.aloud -> "עכשיו בקול" + (if (s.cue.isNotEmpty()) ": ${s.cue}" else "") + ". עוד"
                    s.aloud > 0 -> "סיים בקול בעוד"
                    else -> "ממשיכים הלאה בעוד"
                }
                big.value = Fmt.countdown(pos.until - now)
                big.color = if (pos.aloud || pos.until - now < 6000) C.DAWN else C.TEXT
                val from = run.starts[i]; val len = (run.starts[i + 1] - from).coerceAtLeast(1).toFloat()
                bar.set((now - from) / len, if (s.quiet > 0 && s.aloud > 0) (run.aloudAt[i] - from) / len else -1f)
                val pl = run.plan
                val warn = when {
                    pl.late > 0 -> "גם מהר מאוד תאחרו ב־${Fmt.words(pl.late)}"
                    pl.early > 0 -> "גם לאט מאוד תקדימו ב־${Fmt.words(pl.early)}"
                    pl.rush < 1 -> "כדי להגיע בנץ: ${Fmt.pace(run.pace(now))}"
                    else -> null
                }
                status.show = warn ?: Fmt.pace(run.pace(now)); status.setTextColor(if (warn != null) C.WARN else C.SOFT)
                after?.show = "אחר כך: ${segs.getOrNull(i + 1)?.name ?: AMIDA}"
            }
        }
        siddur?.let { v ->
            if (i >= segs.size) v.update(segs.size, 0f, false)
            else {
                val s = segs[i]; val from = run.starts[i]
                // בלימוד אין תכנון, ולכן מתקדמים לפי הזמן הידוע של הקטע
                val len = if (run.learning) (if (s.quiet > 0) s.quiet else s.total) * 1000 else ((if (s.quiet > 0) run.aloudAt[i] else run.starts[i + 1]) - from).toDouble()
                v.update(i, ((now - from) / maxOf(1.0, len)).toFloat(), pos.aloud && s.quiet > 0)
            }
        }
        horizon?.let { h ->
            val a0 = run.starts[0]; val all = (maxOf(run.starts[segs.size], run.target) - a0).coerceAtLeast(1).toFloat()
            h.set(FloatArray(segs.size) { (run.starts[it] - a0) / all }, (now - a0) / all)
        }
        val c = run.candidate(now)
        next.show = "התחלנו: ${segs.getOrNull(c)?.name ?: AMIDA}"

        val sig = "$i/${run.anchor}/${run.marks.size}"
        if (sig != shown) {
            shown = sig
            rows.forEachIndexed { k, (n, t) ->
                n.setTextColor(if (k == i) C.DAWN else if (k < i) C.SOFT else C.TEXT)
                t.setTextColor(if (k == i) C.DAWN else C.SOFT)
                t.show = if (run.learning) (if (k <= run.anchor && run.starts[k] > 0) store.clock(run.starts[k]) else "") else store.clock(run.starts[k])
            }
            scroll?.let { sv -> list?.getChildAt((i - 1).coerceIn(0, segs.size - 1))?.let { r -> sv.post { sv.smoothScrollTo(0, r.top) } } }
        }
        if (!run.learning && lastSeg >= 0) {
            if (pos.aloud && !lastAloud && i < segs.size && segs[i].quiet > 0 && store.vibrate >= 1) a.buzz(120)
            else if (i != lastSeg && store.vibrate == 2 && now - lastTap > 1000) a.buzz(50)
        }
        lastSeg = i; lastAloud = pos.aloud
    }
}
