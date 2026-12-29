package com.hazan.netz

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.view.View
import com.hazan.netz.core.*
import java.io.ByteArrayOutputStream

/** דף זמנים ליום אחד, להדפסה מראש. */
class PrintScreen(a: MainActivity) : Screen(a) {
    private var days = nextShabbat()
    private fun nextShabbat(): Long { var d = store.today(); while (Greg.weekday(d) != 6) d++; return d }

    private class Row(val name: String, val at: String, val aloud: String)

    override fun build(): View {
        val p = store.current!!; val day = DayInfo(days); val n = store.netz(days); val segs = day.segments(p)
        return page("דף זמנים", day.label) {
            add(a.button("השבת הקרובה") { days = nextShabbat(); a.refresh() }, 14)
            add(a.button("יום אחר") { a.pickDate(days) { days = it; a.refresh() } }, 6)
            if (n == null) { add(a.text("לא נקבע זמן נץ ליום הזה.", 18f), 16); add(a.button("כתיבת שעת הנץ", true) { a.open(ManualScreen(a, days)) }, 10); add(a.button("לוח מקובץ או חישוב לפי מקום") { a.open(NetzScreen(a)) }, 6); return@page }
            if (segs.isEmpty()) { add(a.text("אין קטעים פעילים ליום הזה.", 18f), 16); return@page }
            val target = n.at + store.targetFix * 1000L
            val st = StartPlan.of(p, day, target); val rows = rows(p, segs, st)
            add(a.text("הנץ ${Fmt.clock(n.secs)}", 20f, C.DAWN, true), 16)
            add(a.text(n.source, 14f, C.SOFT), 2)
            n.warning?.let { add(a.text(it, 15f, C.WARN), 4) }
            HomeScreen.notes(st, p).forEach { add(a.text(it, 15f, C.WARN), 4) }
            if (segs.any { it.learned == 0 }) add(a.text("חלק מהזמנים הם ברירת המחדל, ועוד לא נלמדו אצלכם.", 15f, C.WARN), 4)
            rows.forEach { add(a.item(it.name, if (it.aloud.isEmpty()) null else "סיום בקול ${it.aloud}", it.at), 6) }
            add(a.item(AMIDA, null, store.clock(st.at + (st.plan.total * 1000).toLong())), 6)
            fun data() = pdf(p, day, n, st, rows)
            add(a.button("הדפסה", true) { print(data(), "זמני התפילה") }, 16)
            add(a.button("שמירה כ־PDF") { a.saveFile("זמני התפילה ${Greg.fromDays(days).let { (y, m, d) -> "$d.$m.$y" }}.pdf", "application/pdf", data()) }, 6)
        }
    }

    private fun rows(p: Profile, segs: List<Segment>, st: StartPlan): List<Row> {
        var t = st.at.toDouble()
        return segs.mapIndexed { i, s ->
            val at = t; val al = t + st.plan.quiet[i] * 1000; t = al + st.plan.aloud[i] * 1000
            Row(s.name, store.clock(at.toLong()), if (s.quiet > 0 && s.aloud > 0) store.clock(al.toLong()) else "")
        }
    }

    /** דף A4 אחד: שורות גדולות ככל שנכנסות. */
    private fun pdf(p: Profile, day: DayInfo, n: Netz, st: StartPlan, rows: List<Row>): ByteArray {
        val doc = PdfDocument(); val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); val g = pg.canvas
        val black = 0xFF000000.toInt()
        fun paint(size: Float, bold: Boolean = false, al: Paint.Align = Paint.Align.RIGHT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; color = black; textAlign = al; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val right = 545f; val left = 50f; var y = 70f
        g.drawText("זמני התפילה, ${day.label}", right, y, paint(20f, true)); y += 28
        g.drawText("הנץ ${Fmt.clock(n.secs)}, ${n.source}", right, y, paint(13f)); y += 20
        g.drawText(p.name, right, y, paint(13f)); y += 34
        val c2 = 235f
        val h = paint(13f, true); g.drawText("הקטע", right, y, h); h.textAlign = Paint.Align.CENTER
        g.drawText("מתחילים", c2 + 60, y, h); g.drawText("סיום בקול", left + 50, y, h); y += 8
        val ln = Paint().apply { color = 0xFF888888.toInt(); strokeWidth = 0.7f }
        val all = rows + Row(AMIDA, store.clock(st.at + (st.plan.total * 1000).toLong()), "")
        val step = minOf(34f, (800 - y) / all.size); val size = minOf(19f, step * 0.58f)
        all.forEachIndexed { i, r ->
            g.drawLine(left, y, right, y, ln)
            val b = y + step * 0.68f; val last = i == all.size - 1
            g.drawText(r.name, right, b, paint(size, last)); g.drawText(r.at, c2 + 60, b, paint(size, true, Paint.Align.CENTER)); g.drawText(r.aloud, left + 50, b, paint(size, false, Paint.Align.CENTER))
            y += step
        }
        g.drawLine(left, y, right, y, ln)
        doc.finishPage(pg)
        return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
    }

    private fun print(data: ByteArray, title: String) {
        val pm = a.getSystemService(android.content.Context.PRINT_SERVICE) as? PrintManager
        if (pm == null) { a.toast("אין במכשיר שירות הדפסה. אפשר לשמור כ־PDF."); return }
        try {
            pm.print(title, object : PrintDocumentAdapter() {
                override fun onLayout(o: PrintAttributes?, n: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, b: Bundle?) =
                    cb.onLayoutFinished(PrintDocumentInfo.Builder("$title.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build(), o != n)
                override fun onWrite(p: Array<out PageRange>?, d: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) = try {
                    ParcelFileDescriptor.AutoCloseOutputStream(d).use { it.write(data) }; cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) { cb.onWriteFailed(e.message) }
            }, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
        } catch (e: Exception) { a.toast("אי אפשר להדפיס מהמכשיר הזה. אפשר לשמור כ־PDF.") }
    }
}
