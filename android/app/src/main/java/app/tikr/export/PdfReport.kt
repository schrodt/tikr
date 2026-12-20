package app.tikr.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import app.tikr.R
import app.tikr.domain.Timesheet
import app.tikr.i18n.tr
import app.tikr.ui.Fmt
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.math.abs

/** Zeichnet einen [Timesheet] als A4-PDF (Stundenzettel). */
object PdfReport {
    private const val W = 595 // A4 in Punkt
    private const val H = 842
    private const val M = 40f

    private val accent = Color.rgb(0x1F, 0x5F, 0x8B)

    private fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        this.color = color
    }

    private fun hm(seconds: Long): String {
        val s = abs(seconds)
        return (if (seconds < 0) "−" else "") + "%d:%02d".format(s / 3600, (s % 3600) / 60)
    }

    // Spalten: Tag | Kommen | Gehen | Pause | Arbeitszeit | Projekt / Notiz
    private val cols = floatArrayOf(M, M + 70, M + 115, M + 160, M + 205, M + 265)

    fun render(sheet: Timesheet, name: String, title: String): ByteArray {
        val doc = PdfDocument()
        var page: PdfDocument.Page? = null
        draw(
            sheet, name, title,
            beginPage = { no ->
                page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, no).create())
                page!!.canvas
            },
            endPage = { doc.finishPage(page) },
        )
        return ByteArrayOutputStream().use { out ->
            doc.writeTo(out)
            doc.close()
            out.toByteArray()
        }
    }

    /** Zeichnet alle Seiten; die Seiten liefert der Aufrufer (PDF oder, für Tests, Bitmaps). */
    fun draw(sheet: Timesheet, name: String, title: String, beginPage: (Int) -> Canvas, endPage: () -> Unit) {
        val text = paint(9f)
        val bold = paint(9f, bold = true)
        val muted = paint(8f, color = Color.GRAY)
        val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.5f }

        var pageNo = 0
        lateinit var c: Canvas
        var y = 0f

        fun header() {
            c.drawText("tikr", M, 50f, paint(9f, color = accent))
            c.drawText(title, M, 72f, paint(18f, bold = true))
            val sub = listOfNotNull(name.takeIf { it.isNotBlank() },
                "${Fmt.date(sheet.from)} – ${Fmt.date(sheet.to)}").joinToString("  ·  ")
            c.drawText(sub, M, 90f, paint(10f, color = Color.DKGRAY))
            y = 115f
            val labels = listOf(
                R.string.pdf_col_day, R.string.timer_clock_in, R.string.timer_clock_out, R.string.timer_break,
                R.string.pdf_col_work_time, R.string.pdf_col_project_note,
            ).map { tr(it) }
            labels.forEachIndexed { i, l -> c.drawText(l, cols[i], y, bold) }
            y += 5f
            c.drawLine(M, y, W - M, y, Paint().apply { color = accent; strokeWidth = 1f })
            y += 13f
        }

        fun footer() {
            val created = Fmt.date(LocalDate.now()) + " " + Fmt.time(System.currentTimeMillis())
            c.drawText(tr(R.string.pdf_footer, pageNo, created), M, H - 25f, muted)
        }

        fun newPage() {
            if (pageNo > 0) {
                footer()
                endPage()
            }
            pageNo++
            c = beginPage(pageNo)
            c.drawColor(Color.WHITE)
            header()
        }

        fun ensure(space: Float) {
            if (y + space > H - 60f) newPage()
        }

        fun ellipsize(s: String, p: Paint, width: Float): String {
            if (p.measureText(s) <= width) return s
            var t = s
            while (t.isNotEmpty() && p.measureText("$t…") > width) t = t.dropLast(1)
            return "$t…"
        }

        newPage()
        val descWidth = W - M - cols[5]
        for (day in sheet.days) {
            val rows = day.rows.ifEmpty { listOf(null) }
            ensure(14f * rows.size + 16f)
            rows.forEachIndexed { i, r ->
                if (i == 0) c.drawText(Fmt.shortDay(day.date), cols[0], y, bold)
                if (r != null) {
                    c.drawText(r.start, cols[1], y, text)
                    c.drawText(r.end, cols[2], y, text)
                    c.drawText(if (r.breakSeconds > 0) hm(r.breakSeconds) else "", cols[3], y, text)
                    c.drawText(hm(r.seconds), cols[4], y, text)
                    val desc = listOf(r.project, r.note).filter { it.isNotBlank() }.joinToString(" – ")
                    c.drawText(ellipsize(desc, text, descWidth), cols[5], y, text)
                } else {
                    c.drawText("—", cols[1], y, muted)
                }
                y += 14f
            }
            if (day.rows.size > 1 || day.targetSeconds > 0) {
                val summary = tr(R.string.pdf_day_sum, hm(day.seconds)) +
                    if (day.targetSeconds > 0) "  ·  " + tr(R.string.pdf_day_target, hm(day.targetSeconds)) +
                        "  ·  ${if (day.seconds >= day.targetSeconds) "+" else ""}${hm(day.seconds - day.targetSeconds)}" else ""
                if (day.breakSeconds > 0) c.drawText(hm(day.breakSeconds), cols[3], y - 2f, muted)
                c.drawText(summary, cols[4], y - 2f, muted)
                y += 10f
            }
            c.drawLine(M, y - 8f, W - M, y - 8f, line)
            y += 4f
        }

        // Zusammenfassung
        ensure(130f)
        y += 10f
        c.drawText(tr(R.string.pdf_summary), M, y, paint(12f, bold = true))
        y += 18f
        val summary = buildList {
            add(tr(R.string.pdf_actual_time) to hm(sheet.totalSeconds) + " h")
            add(tr(R.string.pdf_target_time) to hm(sheet.targetSeconds) + " h")
            add(tr(R.string.pdf_balance) to (if (sheet.balanceSeconds >= 0) "+" else "") + hm(sheet.balanceSeconds) + " h")
            add(tr(R.string.pdf_total_breaks) to hm(sheet.totalBreakSeconds) + " h")
            if (sheet.amount > 0) add(tr(R.string.common_billable) to Fmt.money(sheet.amount))
        }
        summary.forEach { (k, v) ->
            c.drawText(k, M, y, text)
            c.drawText(v, M + 160, y, bold)
            y += 15f
        }

        // Unterschriften
        ensure(60f)
        y += 40f
        c.drawLine(M, y, M + 200, y, Paint().apply { color = Color.DKGRAY; strokeWidth = 0.7f })
        c.drawLine(W - M - 200, y, W - M, y, Paint().apply { color = Color.DKGRAY; strokeWidth = 0.7f })
        c.drawText(tr(R.string.pdf_signature_employee), M, y + 12f, muted)
        c.drawText(tr(R.string.pdf_signature_supervisor), W - M - 200, y + 12f, muted)

        footer()
        endPage()
    }

    const val PAGE_WIDTH = W
    const val PAGE_HEIGHT = H
}
