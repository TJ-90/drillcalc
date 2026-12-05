package com.drillcalc.app.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.drillcalc.core.spec.CheckLevel
import com.drillcalc.core.spec.Figure
import com.drillcalc.core.spec.FigureBox
import com.drillcalc.core.spec.FigureLine
import com.drillcalc.core.spec.Report
import com.drillcalc.core.spec.ReportBlock
import com.drillcalc.core.spec.ReportCell
import com.drillcalc.core.spec.ReportRow
import com.drillcalc.core.spec.ReportSection
import com.drillcalc.core.spec.ReportSeries
import com.drillcalc.core.spec.Tone
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Writes a [Report] as an A4 PDF in the cache folder and hands it to the share sheet. */
object ReportPdf {
    private const val DIR = "reports"
    private const val STALE_AFTER_MS = 60 * 60 * 1000L

    /** Draws [report] and returns the file. Blocking: call it off the main thread. */
    fun write(cacheDir: File, report: Report): File {
        val dir = File(cacheDir, DIR).apply { mkdirs() }
        // Only old reports go: an app the previous one was shared to may still be reading it.
        val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
        dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        val file = File(dir, fileName(report))
        // Two passes: the first only lays the pages out, so every page can say "page x of y".
        val pages = ReportPainter(report, null, 0).layOut()
        PdfDocument().use { doc -> ReportPainter(report, doc, pages).layOut(); file.outputStream().use { doc.writeTo(it) } }
        return file
    }

    fun share(context: Context, file: File, report: Report) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${report.title} – ${report.well}")
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share ${report.title}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    /** "Kick-Tolerance-Well-1.pdf": safe in any file system and readable to whoever receives it. */
    private fun fileName(report: Report): String =
        ("${report.title} ${report.well}").replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(60).ifEmpty { "report" } + ".pdf"
}

private inline fun <T> PdfDocument.use(block: (PdfDocument) -> T): T = try { block(this) } finally { close() }

/**
 * Lays a report out on A4 pages. With [doc] null nothing is drawn and [paint] only returns how many pages the
 * report needs; with a document it draws them, [pageCount] being that number.
 */
private class ReportPainter(private val report: Report, private val doc: PdfDocument?, private val pageCount: Int) {
    private val w = 595
    private val h = 842
    private val margin = 40f
    private val left = margin
    private val right = w - margin
    private val bottom = h - 48f
    private val width = right - left

    private val ink = 0xFF1C1C1E.toInt()
    private val gray = 0xFF6C6C70.toInt()
    private val line = 0xFFD1D1D6.toInt()
    private val blue = 0xFF0A63D8.toInt()
    private val blueFill = 0x1F0A63D8

    /** A toned result's text colour, as on a light screen. */
    private fun toneInk(tone: Tone): Int = when (tone) {
        Tone.GOOD -> 0xFF1E7B34.toInt()
        Tone.WARN -> 0xFF9A5A00.toInt()
        Tone.BAD -> 0xFFC0271B.toInt()
    }

    /** The highlight behind a toned result: its text colour, mostly transparent. */
    private fun toneFill(tone: Tone): Int = (toneInk(tone) and 0x00FFFFFF) or 0x24000000
    private val palette = intArrayOf(0xFF0A63D8.toInt(), 0xFFFF9500.toInt(), 0xFF34C759.toInt(), 0xFFAF52DE.toInt(), 0xFF30B0C7.toInt(), 0xFFFF2D55.toInt())

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private val body = paint(10.5f)
    private val bodyBold = paint(10.5f, bold = true)
    private val small = paint(8.5f, gray)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.5f; color = line }

    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var pageNumber = 0
    private var y = 0f

    fun layOut(): Int {
        newPage()
        header()
        legend()
        warnings()
        report.hero?.let { hero(it) }
        report.sections.forEach { section(it) }
        notes()
        endPage()
        return pageNumber
    }

    // ---- pages ----

    private fun newPage() {
        endPage()
        pageNumber++
        if (doc != null) {
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNumber).create())
            canvas = page!!.canvas
        }
        y = margin
        if (pageNumber > 1) {
            text("${report.title} · ${report.well}", left, y + 8, small)
            rule(y + 16)
            y += 30
        }
    }

    private fun endPage() {
        val p = page ?: return
        val c = canvas!!
        c.drawText("DrillCalc", left, h - 24f, small)
        val label = "Page $pageNumber of $pageCount"
        c.drawText(label, right - small.measureText(label), h - 24f, small)
        doc!!.finishPage(p)
        page = null
        canvas = null
    }

    /** Starts a new page unless [height] more fits on this one. */
    private fun ensure(height: Float) {
        if (y + height > bottom) newPage()
    }

    // ---- drawing helpers (all no-ops while only counting pages) ----

    private fun text(s: String, x: Float, baseline: Float, p: Paint) {
        canvas?.drawText(s, x, baseline, p)
    }

    private fun textRight(s: String, xRight: Float, baseline: Float, p: Paint) = text(s, xRight - p.measureText(s), baseline, p)

    private fun rule(at: Float) {
        canvas?.drawLine(left, at, right, at, stroke)
    }

    private fun box(l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float = 3f) {
        fill.color = color
        canvas?.drawRoundRect(RectF(l, t, r, b), radius, radius, fill)
    }

    /** [s] cut to [maxWidth] with an ellipsis. */
    private fun fit(s: String, p: Paint, maxWidth: Float): String {
        if (p.measureText(s) <= maxWidth) return s
        val n = p.breakText(s, true, maxWidth - p.measureText("…"), null)
        return s.take(n).trimEnd() + "…"
    }

    /** [s] broken into lines no wider than [maxWidth], at spaces where it can. */
    private fun wrap(s: String, p: Paint, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in s.split('\n')) {
            var rest = paragraph.trim()
            if (rest.isEmpty()) { out += ""; continue }
            while (rest.isNotEmpty()) {
                val n = p.breakText(rest, true, maxWidth, null)
                if (n >= rest.length) { out += rest; break }
                val cut = rest.lastIndexOf(' ', n - 1).takeIf { it > 0 } ?: n.coerceAtLeast(1)
                out += rest.take(cut).trimEnd()
                rest = rest.drop(cut).trimStart()
            }
        }
        return out
    }

    private fun paragraph(s: String, p: Paint, lineHeight: Float, x: Float = left, maxWidth: Float = width) {
        for (l in wrap(s, p, maxWidth)) {
            ensure(lineHeight)
            text(l, x, y + lineHeight - 3, p)
            y += lineHeight
        }
    }

    // ---- content ----

    private fun header() {
        text(report.title, left, y + 20, paint(20f, bold = true))
        text("${report.well}  ·  ${report.generated}", left, y + 38, paint(10.5f, gray))
        y += 50
        rule(y)
        y += 12
    }

    /** What the boxes mean, as the app's own footer says it. */
    private fun legend() {
        val sample = "12.7"
        val bw = bodyBold.measureText(sample) + 12
        box(left, y, left + bw, y + 17, blueFill)
        text(sample, left + 6, y + 12.5f, paint(10.5f, blue, bold = true))
        text("Blue boxes are inputs. Everything else is calculated.", left + bw + 8, y + 12.5f, small)
        y += 30
    }

    /** The messages the sheet is raising, ahead of the numbers they qualify. */
    private fun warnings() {
        report.warnings.forEach { warning ->
            val stop = warning.level == CheckLevel.STOP
            val color = if (stop) 0xFFD70015.toInt() else 0xFFB36200.toInt()
            val lines = wrap(warning.message, body, width - 24)
            val height = 31f + (lines.size - 1) * 14f + 10f
            ensure(height)
            box(left, y, right, y + height, (color and 0xFFFFFF) or 0x1F000000, 6f)
            text(if (stop) "STOP" else "WARNING", left + 12, y + 15, paint(8.5f, color, bold = true))
            lines.forEachIndexed { i, l -> text(l, left + 12, y + 31 + i * 14f, body) }
            y += height + 8
        }
    }

    private fun hero(hero: ReportRow) {
        ensure(60f)
        box(left, y, right, y + 56, 0xFFF2F2F7.toInt(), 8f)
        text(hero.label, left + 14, y + 20, paint(10.5f, gray))
        val value = paint(26f, hero.tone?.let(::toneInk) ?: ink, bold = true)
        text(hero.value, left + 14, y + 46, value)
        hero.unit?.let { text(it, left + 14 + value.measureText(hero.value) + 6, y + 46, paint(12f, gray)) }
        y += 70
    }

    private fun section(section: ReportSection) {
        ensure(60f)
        section.title?.let {
            text(it.uppercase(), left, y + 10, paint(8.5f, gray, bold = true))
            y += 18
        }
        section.blocks.forEachIndexed { i, block ->
            if (i > 0) y += 8
            when (block) {
                is ReportBlock.Rows -> rows(block)
                is ReportBlock.Grid -> grid(block)
                is ReportBlock.Chart -> chart(block)
                is ReportBlock.Text -> paragraph(block.text, paint(9.5f, gray), 13f)
                is ReportBlock.Drawing -> drawing(block.figure)
            }
        }
        section.footer?.let {
            y += 3
            paragraph(it, small, 12f)
        }
        y += 16
    }

    private fun rows(block: ReportBlock.Rows) {
        block.title?.let {
            ensure(36f)
            text(it, left, y + 11, paint(10.5f, bold = true))
            y += 17
        }
        block.rows.forEachIndexed { i, r -> drawRow(r, first = i == 0) }
    }

    /** One label and value. A value too long to sit beside its label goes under it. */
    private fun drawRow(row: ReportRow, first: Boolean) {
        val unit = row.unit?.let { " $it" }.orEmpty()
        val tone = row.tone.takeIf { !row.input }
        val valuePaint = when {
            row.input -> paint(10.5f, blue, bold = true)
            tone != null -> paint(10.5f, toneInk(tone), bold = true)
            else -> bodyBold
        }
        // An input sits in a blue box and a toned result on its highlight; both need the box's padding.
        val boxFill = if (row.input) blueFill else tone?.let(::toneFill)
        val valueWidth = valuePaint.measureText(row.value) + body.measureText(unit) + if (boxFill != null) 12 else 0
        val stacked = valueWidth > width * 0.5f
        val labelLines = wrap(row.label, body, if (stacked) width else width - valueWidth - 14)
        val hintLines = row.hint?.let { wrap(it, small, width * 0.7f) }.orEmpty()
        val valueLines = if (stacked) wrap(row.value + unit, valuePaint, width) else emptyList()
        val height = 8f + labelLines.size * 14f + hintLines.size * 11f + valueLines.size * 14f + 6f
        ensure(height)
        if (!first) rule(y)
        var by = y + 8
        labelLines.forEach { by += 14; text(it, left, by - 3, body) }
        hintLines.forEach { by += 11; text(it, left, by - 2, small) }
        if (stacked) {
            valueLines.forEach { by += 14; text(it, left, by - 3, valuePaint) }
        } else {
            val base = y + 8 + 11f
            var x = right
            if (unit.isNotEmpty()) {
                x -= body.measureText(unit)
                text(unit, x, base, paint(10.5f, gray))
            }
            if (boxFill != null) {
                val bw = valuePaint.measureText(row.value) + 12
                box(x - bw, base - 12.5f, x, base + 4.5f, boxFill)
                text(row.value, x - bw + 6, base, valuePaint)
            } else {
                text(row.value, x - valuePaint.measureText(row.value), base, valuePaint)
            }
        }
        y += height
    }

    private fun grid(block: ReportBlock.Grid) {
        val n = block.headers.size
        if (n == 0) return
        val size = if (n > 6) 7.5f else 8.5f
        val head = paint(size, gray, bold = true)
        val cell = paint(size)
        val cellBlue = paint(size, blue, bold = true)
        val weights = FloatArray(n) { if (it == 0) 1.6f else 1f }
        val unitWidth = width / weights.sum()
        val colLeft = FloatArray(n) { left + weights.take(it).sum() * unitWidth }
        val colRight = FloatArray(n) { colLeft[it] + weights[it] * unitWidth - 6 }

        fun headerRow() {
            val lines = block.headers.mapIndexed { c, name -> wrap(name, head, colRight[c] - colLeft[c]).take(3) }
            val rowHeight = 6f + (lines.maxOf { it.size }) * (size + 3) + 3
            lines.forEachIndexed { c, ls ->
                ls.forEachIndexed { li, l ->
                    val by = y + 6 + (li + 1) * (size + 3) - 3
                    if (c == 0) text(l, colLeft[c], by, head) else textRight(l, colRight[c], by, head)
                }
            }
            y += rowHeight
        }
        ensure(60f)
        headerRow()
        for (r in block.rows) {
            if (y + size + 11 > bottom) {
                newPage()
                headerRow()
            }
            rule(y)
            val base = y + size + 5
            r.forEachIndexed { c, cellValue -> gridCell(cellValue, c, base, colLeft[c], colRight[c], cell, cellBlue, size) }
            y += size + 11
        }
        rule(y)
    }

    private fun gridCell(cell: ReportCell, col: Int, baseline: Float, l: Float, r: Float, normal: Paint, blueText: Paint, size: Float) {
        val p = if (cell.input) blueText else normal
        val s = fit(cell.text, p, r - l - if (cell.input) 6 else 0)
        val tw = p.measureText(s)
        if (cell.input) {
            val x0 = if (col == 0) l else r - tw - 6
            box(x0, baseline - size - 1, x0 + tw + 6, baseline + 3, blueFill, 2f)
            text(s, x0 + 3, baseline, p)
        } else if (col == 0) text(s, l, baseline, p) else textRight(s, r, baseline, p)
    }

    /** The sheet's figure in the sheet's own colours: the page is white, as the sheet is. */
    private fun drawing(figure: Figure) {
        val scale = min(width * 0.72f / figure.width.toFloat(), 230f / figure.height.toFloat())
        val height = figure.height.toFloat() * scale
        ensure(height + 14f)
        val ox = left + (width - figure.width.toFloat() * scale) / 2f
        val oy = y + 4f
        y = oy + height + 10f
        val c = canvas ?: return
        fun rgb(hex: String) = (0xFF000000 or hex.toLong(16)).toInt()
        fun px(x: Double) = ox + x.toFloat() * scale
        fun py(v: Double) = oy + v.toFloat() * scale
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f }
        val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val letter = paint(11f * scale, 0xFF000000.toInt(), bold = true)

        /** An arrowhead with its point at the first position, for a line that arrives from the second. */
        fun arrow(tx: Float, ty: Float, fx: Float, fy: Float, color: Int) {
            val length = kotlin.math.hypot(tx - fx, ty - fy)
            if (length == 0f) return
            val ux = (tx - fx) / length
            val uy = (ty - fy) / length
            val bx = tx - ux * 5f
            val by = ty - uy * 5f
            solid.color = color
            c.drawPath(Path().apply { moveTo(tx, ty); lineTo(bx - uy * 2f, by + ux * 2f); lineTo(bx + uy * 2f, by - ux * 2f); close() }, solid)
        }

        val shapes = (figure.lines.map { it.z to it as Any } + figure.boxes.map { it.z to it as Any }).sortedBy { it.first }.map { it.second }
        for (shape in shapes) when (shape) {
            is FigureLine -> {
                pen.color = rgb(shape.color)
                pen.pathEffect = if (shape.dash) DashPathEffect(floatArrayOf(5f, 3f), 0f) else null
                c.drawLine(px(shape.x1), py(shape.y1), px(shape.x2), py(shape.y2), pen)
                if (shape.start) arrow(px(shape.x1), py(shape.y1), px(shape.x2), py(shape.y2), pen.color)
                if (shape.end) arrow(px(shape.x2), py(shape.y2), px(shape.x1), py(shape.y1), pen.color)
            }
            is FigureBox -> {
                val box = RectF(px(shape.x), py(shape.y), px(shape.x + shape.w), py(shape.y + shape.h))
                shape.fill?.let { solid.color = rgb(it); c.drawRect(box, solid) }
                shape.stroke?.let { pen.color = rgb(it); pen.pathEffect = null; c.drawRect(box, pen) }
                shape.text?.let { c.drawText(it, box.centerX() - letter.measureText(it) / 2f, box.centerY() - (letter.ascent() + letter.descent()) / 2f, letter) }
            }
        }
    }

    private fun chart(block: ReportBlock.Chart) {
        val points = block.series.flatMap { it.points }
        if (points.isEmpty()) return
        val plotH = 150f
        ensure(plotH + 40f)
        val plotL = left + 34
        val plotT = y + 4
        val plotR = right - 6
        val plotB = y + plotH
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val minY = min(0.0, points.minOf { it.second })
        val maxY = max(points.maxOf { it.second }, minY + 1e-9)
        val sx = (plotR - plotL) / (if (maxX > minX) (maxX - minX) else 1.0).toFloat()
        val sy = (plotB - plotT) / (maxY - minY).toFloat()
        fun px(x: Double) = plotL + (x - minX).toFloat() * sx
        fun py(v: Double) = plotB - (v - minY).toFloat() * sy

        canvas?.drawRect(plotL, plotT, plotR, plotB, stroke)
        val tick = paint(7.5f, gray)
        listOf(minY, (minY + maxY) / 2, maxY).forEach { v -> textRight(axis(v), plotL - 4, py(v) + 3, tick) }
        listOf(minX, maxX).forEachIndexed { i, v -> if (i == 0) text(axis(v), plotL, plotB + 10, tick) else textRight(axis(v), plotR, plotB + 10, tick) }
        val axes = listOfNotNull(block.xLabel?.let { "x: $it" }, block.yLabel?.let { "y: $it" }).joinToString("   ")
        if (axes.isNotEmpty()) text(axes, plotL + 40, plotB + 10, tick)

        block.series.forEachIndexed { i, s -> polyline(s, palette[i % palette.size], ::px, ::py) }
        var lx = plotL
        val ly = plotB + 24
        block.series.forEachIndexed { i, s ->
            fill.color = palette[i % palette.size]
            canvas?.drawCircle(lx + 3, ly - 3, 3f, fill)
            text(s.label, lx + 10, ly, small)
            lx += 18 + small.measureText(s.label)
        }
        y = plotB + 32
    }

    private fun polyline(s: ReportSeries, color: Int, px: (Double) -> Float, py: (Double) -> Float) {
        val c = canvas ?: return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; this.color = color; strokeJoin = Paint.Join.ROUND }
        if (s.points.size == 1) {
            fill.color = color
            c.drawCircle(px(s.points[0].first), py(s.points[0].second), 2.5f, fill)
            return
        }
        val path = Path()
        s.points.forEachIndexed { i, (x, v) -> if (i == 0) path.moveTo(px(x), py(v)) else path.lineTo(px(x), py(v)) }
        c.drawPath(path, p)
    }

    private fun axis(v: Double): String = if (kotlin.math.abs(v) >= 100 || v == v.toLong().toDouble()) "%,.0f".format(java.util.Locale.US, v) else "%,.2f".format(java.util.Locale.US, v)

    private fun notes() {
        if (report.notes.isEmpty()) return
        ensure(40f)
        text("NOTES FROM THE SHEET", left, y + 10, paint(8.5f, gray, bold = true))
        y += 18
        report.notes.forEach {
            paragraph(it, paint(9.5f, gray), 13f)
            y += 4
        }
    }
}
