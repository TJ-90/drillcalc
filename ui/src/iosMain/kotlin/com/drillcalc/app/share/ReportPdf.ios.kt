package com.drillcalc.app.share

import com.drillcalc.core.NumberFormat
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
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGLineJoin
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.NSString
import platform.Foundation.writeToFile
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Draws a [Report] as an A4 PDF, as `app`'s ReportPdf does on Android: the same pages, margins, sizes and colours.
 * Only the drawing calls differ (UIKit and Core Graphics in place of android.graphics), and the font is the iPhone's
 * own. The words the PDF holds are the report's: change what it says in `Reports.build`, never here.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal object ReportPdf {
    /** Draws [report] and returns the PDF's bytes. */
    fun render(report: Report): NSData {
        // Two passes: the first only lays the pages out, so every page can say "page x of y".
        val pages = ReportPainter(report, drawing = false, pageCount = 0).layOut()
        val data = NSMutableData()
        UIGraphicsBeginPDFContextToData(data, CGRectMake(0.0, 0.0, PAGE_W.toDouble(), PAGE_H.toDouble()), null)
        try {
            ReportPainter(report, drawing = true, pageCount = pages).layOut()
        } finally {
            UIGraphicsEndPDFContext()
        }
        return data
    }

    /** Draws [report] into the folder [dir] and returns the file's path. */
    fun write(dir: String, report: Report): String {
        val path = dir.trimEnd('/') + "/" + fileName(report)
        check(render(report).writeToFile(path, true)) { "could not write $path" }
        return path
    }

    /** "Kick-Tolerance-Well-1.pdf": safe in any file system and readable to whoever receives it, as on Android. */
    fun fileName(report: Report): String =
        ("${report.title} ${report.well}").replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(60).ifEmpty { "report" } + ".pdf"
}

internal const val PAGE_W = 595
internal const val PAGE_H = 842

/** A text style: size, colour as 0xAARRGGBB, weight. Measures and draws with the system font. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class Ink(val size: Float, val color: Long, val bold: Boolean = false) {
    private val font: UIFont = if (bold) UIFont.boldSystemFontOfSize(size.toDouble()) else UIFont.systemFontOfSize(size.toDouble())
    private val attributes: Map<Any?, Any?> = mapOf(NSFontAttributeName to font, NSForegroundColorAttributeName to uiColor(color))
    private val widths = HashMap<String, Float>()

    fun measure(s: String): Float = widths.getOrPut(s) {
        @Suppress("CAST_NEVER_SUCCEEDS") // Kotlin/Native's String is an NSString at runtime.
        (s as NSString).sizeWithAttributes(attributes).useContents { width }.toFloat()
    }

    /** How many characters of [s] fit in [maxWidth]. */
    fun fits(s: String, maxWidth: Float): Int {
        if (measure(s) <= maxWidth) return s.length
        var lo = 0
        var hi = s.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (measure(s.substring(0, mid)) <= maxWidth) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** Draws [s] with its baseline at [baseline]. */
    fun draw(s: String, x: Float, baseline: Float) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        (s as NSString).drawAtPoint(CGPointMake(x.toDouble(), (baseline - font.ascender).toDouble()), withAttributes = attributes)
    }

    /** Draws [s] with its line centred on ([cx], [cy]). */
    fun drawCentred(s: String, cx: Float, cy: Float) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        val h = (s as NSString).sizeWithAttributes(attributes).useContents { height }.toFloat()
        draw(s, cx - measure(s) / 2f, cy - h / 2f + font.ascender.toFloat())
    }
}

private fun uiColor(argb: Long): UIColor = UIColor.colorWithRed(
    red = ((argb shr 16) and 0xFF) / 255.0,
    green = ((argb shr 8) and 0xFF) / 255.0,
    blue = (argb and 0xFF) / 255.0,
    alpha = ((argb shr 24) and 0xFF) / 255.0,
)

/**
 * Lays a report out on A4 pages. With [drawing] false nothing is drawn and [layOut] only returns how many pages the
 * report needs; otherwise it draws them, [pageCount] being that number. The PDF context must already be open then.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class ReportPainter(private val report: Report, private val drawing: Boolean, private val pageCount: Int) {
    private val w = PAGE_W
    private val h = PAGE_H
    private val margin = 40f
    private val left = margin
    private val right = w - margin
    private val bottom = h - 48f
    private val width = right - left

    private val ink = 0xFF1C1C1EL
    private val gray = 0xFF6C6C70L
    private val line = 0xFFD1D1D6L
    private val blue = 0xFF0A63D8L
    private val blueFill = 0x1F0A63D8L

    /** A toned result's text colour, as on a light screen. */
    private fun toneInk(tone: Tone): Long = when (tone) {
        Tone.GOOD -> 0xFF1E7B34L
        Tone.WARN -> 0xFF9A5A00L
        Tone.BAD -> 0xFFC0271BL
    }

    /** The highlight behind a toned result: its text colour, mostly transparent. */
    private fun toneFill(tone: Tone): Long = (toneInk(tone) and 0x00FFFFFFL) or 0x24000000L
    private val palette = longArrayOf(0xFF0A63D8L, 0xFFFF9500L, 0xFF34C759L, 0xFFAF52DEL, 0xFF30B0C7L, 0xFFFF2D55L)

    private val inks = HashMap<Triple<Float, Long, Boolean>, Ink>()
    private fun paint(size: Float, color: Long = ink, bold: Boolean = false): Ink = inks.getOrPut(Triple(size, color, bold)) { Ink(size, color, bold) }

    private val body = paint(10.5f)
    private val bodyBold = paint(10.5f, bold = true)
    private val small = paint(8.5f, gray)

    private var pageNumber = 0
    private var open = false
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
        if (drawing) UIGraphicsBeginPDFPageWithInfo(CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), null)
        open = true
        y = margin
        if (pageNumber > 1) {
            text("${report.title} · ${report.well}", left, y + 8, small)
            rule(y + 16)
            y += 30
        }
    }

    private fun endPage() {
        if (!open) return
        text("DrillCalc", left, h - 24f, small)
        val label = "Page $pageNumber of $pageCount"
        text(label, right - small.measure(label), h - 24f, small)
        open = false
    }

    /** Starts a new page unless [height] more fits on this one. */
    private fun ensure(height: Float) {
        if (y + height > bottom) newPage()
    }

    // ---- drawing helpers (all no-ops while only counting pages) ----

    private fun text(s: String, x: Float, baseline: Float, p: Ink) {
        if (drawing) p.draw(s, x, baseline)
    }

    private fun textRight(s: String, xRight: Float, baseline: Float, p: Ink) = text(s, xRight - p.measure(s), baseline, p)

    private fun stroke(path: UIBezierPath, color: Long, lineWidth: Float) {
        uiColor(color).setStroke()
        path.lineWidth = lineWidth.toDouble()
        path.stroke()
    }

    private fun segment(x1: Float, y1: Float, x2: Float, y2: Float, color: Long, lineWidth: Float) {
        if (!drawing) return
        val path = UIBezierPath.bezierPath()
        path.moveToPoint(CGPointMake(x1.toDouble(), y1.toDouble()))
        path.addLineToPoint(CGPointMake(x2.toDouble(), y2.toDouble()))
        stroke(path, color, lineWidth)
    }

    private fun rule(at: Float) = segment(left, at, right, at, line, 0.5f)

    private fun box(l: Float, t: Float, r: Float, b: Float, color: Long, radius: Float = 3f) {
        if (!drawing) return
        uiColor(color).setFill()
        UIBezierPath.bezierPathWithRoundedRect(CGRectMake(l.toDouble(), t.toDouble(), (r - l).toDouble(), (b - t).toDouble()), radius.toDouble()).fill()
    }

    private fun rectOutline(l: Float, t: Float, r: Float, b: Float, color: Long, lineWidth: Float) {
        if (!drawing) return
        stroke(UIBezierPath.bezierPathWithRect(CGRectMake(l.toDouble(), t.toDouble(), (r - l).toDouble(), (b - t).toDouble())), color, lineWidth)
    }

    private fun dot(cx: Float, cy: Float, radius: Float, color: Long) {
        if (!drawing) return
        uiColor(color).setFill()
        UIBezierPath.bezierPathWithOvalInRect(CGRectMake((cx - radius).toDouble(), (cy - radius).toDouble(), (2 * radius).toDouble(), (2 * radius).toDouble())).fill()
    }

    /** [s] cut to [maxWidth] with an ellipsis. */
    private fun fit(s: String, p: Ink, maxWidth: Float): String {
        if (p.measure(s) <= maxWidth) return s
        val n = p.fits(s, maxWidth - p.measure("…"))
        return s.take(n).trimEnd() + "…"
    }

    /** [s] broken into lines no wider than [maxWidth], at spaces where it can. */
    private fun wrap(s: String, p: Ink, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in s.split('\n')) {
            var rest = paragraph.trim()
            if (rest.isEmpty()) { out += ""; continue }
            while (rest.isNotEmpty()) {
                val n = p.fits(rest, maxWidth)
                if (n >= rest.length) { out += rest; break }
                val cut = rest.lastIndexOf(' ', n - 1).takeIf { it > 0 } ?: n.coerceAtLeast(1)
                out += rest.take(cut).trimEnd()
                rest = rest.drop(cut).trimStart()
            }
        }
        return out
    }

    private fun paragraph(s: String, p: Ink, lineHeight: Float, x: Float = left, maxWidth: Float = width) {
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
        val bw = bodyBold.measure(sample) + 12
        box(left, y, left + bw, y + 17, blueFill)
        text(sample, left + 6, y + 12.5f, paint(10.5f, blue, bold = true))
        text("Blue boxes are inputs. Everything else is calculated.", left + bw + 8, y + 12.5f, small)
        y += 30
    }

    /** The messages the sheet is raising, ahead of the numbers they qualify. */
    private fun warnings() {
        report.warnings.forEach { warning ->
            val stop = warning.level == CheckLevel.STOP
            val color = if (stop) 0xFFD70015L else 0xFFB36200L
            val lines = wrap(warning.message, body, width - 24)
            val height = 31f + (lines.size - 1) * 14f + 10f
            ensure(height)
            box(left, y, right, y + height, (color and 0xFFFFFFL) or 0x1F000000L, 6f)
            text(if (stop) "STOP" else "WARNING", left + 12, y + 15, paint(8.5f, color, bold = true))
            lines.forEachIndexed { i, l -> text(l, left + 12, y + 31 + i * 14f, body) }
            y += height + 8
        }
    }

    private fun hero(hero: ReportRow) {
        ensure(60f)
        box(left, y, right, y + 56, 0xFFF2F2F7L, 8f)
        text(hero.label, left + 14, y + 20, paint(10.5f, gray))
        val value = paint(26f, hero.tone?.let(::toneInk) ?: ink, bold = true)
        text(hero.value, left + 14, y + 46, value)
        hero.unit?.let { text(it, left + 14 + value.measure(hero.value) + 6, y + 46, paint(12f, gray)) }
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
                is ReportBlock.Drawing -> figure(block.figure)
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
        val valueWidth = valuePaint.measure(row.value) + body.measure(unit) + if (boxFill != null) 12 else 0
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
                x -= body.measure(unit)
                text(unit, x, base, paint(10.5f, gray))
            }
            if (boxFill != null) {
                val bw = valuePaint.measure(row.value) + 12
                box(x - bw, base - 12.5f, x, base + 4.5f, boxFill)
                text(row.value, x - bw + 6, base, valuePaint)
            } else {
                text(row.value, x - valuePaint.measure(row.value), base, valuePaint)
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

    private fun gridCell(cell: ReportCell, col: Int, baseline: Float, l: Float, r: Float, normal: Ink, blueText: Ink, size: Float) {
        val p = if (cell.input) blueText else normal
        val s = fit(cell.text, p, r - l - if (cell.input) 6 else 0)
        val tw = p.measure(s)
        if (cell.input) {
            val x0 = if (col == 0) l else r - tw - 6
            box(x0, baseline - size - 1, x0 + tw + 6, baseline + 3, blueFill, 2f)
            text(s, x0 + 3, baseline, p)
        } else if (col == 0) text(s, l, baseline, p) else textRight(s, r, baseline, p)
    }

    /** The sheet's figure in the sheet's own colours: the page is white, as the sheet is. */
    private fun figure(figure: Figure) {
        val scale = min(width * 0.72f / figure.width.toFloat(), 230f / figure.height.toFloat())
        val height = figure.height.toFloat() * scale
        ensure(height + 14f)
        val ox = left + (width - figure.width.toFloat() * scale) / 2f
        val oy = y + 4f
        y = oy + height + 10f
        if (!drawing) return
        fun rgb(hex: String) = 0xFF000000L or hex.toLong(16)
        fun px(x: Double) = ox + x.toFloat() * scale
        fun py(v: Double) = oy + v.toFloat() * scale
        val letter = paint(11f * scale, 0xFF000000L, bold = true)

        /** An arrowhead with its point at the first position, for a line that arrives from the second. */
        fun arrow(tx: Float, ty: Float, fx: Float, fy: Float, color: Long) {
            val length = hypot(tx - fx, ty - fy)
            if (length == 0f) return
            val ux = (tx - fx) / length
            val uy = (ty - fy) / length
            val bx = tx - ux * 5f
            val by = ty - uy * 5f
            val head = UIBezierPath.bezierPath()
            head.moveToPoint(CGPointMake(tx.toDouble(), ty.toDouble()))
            head.addLineToPoint(CGPointMake((bx - uy * 2f).toDouble(), (by + ux * 2f).toDouble()))
            head.addLineToPoint(CGPointMake((bx + uy * 2f).toDouble(), (by - ux * 2f).toDouble()))
            head.closePath()
            uiColor(color).setFill()
            head.fill()
        }

        val shapes = (figure.lines.map { it.z to it as Any } + figure.boxes.map { it.z to it as Any }).sortedBy { it.first }.map { it.second }
        for (shape in shapes) when (shape) {
            is FigureLine -> {
                val color = rgb(shape.color)
                val x1 = px(shape.x1); val y1 = py(shape.y1); val x2 = px(shape.x2); val y2 = py(shape.y2)
                if (shape.dash) dashed(x1, y1, x2, y2, color, 0.8f) else segment(x1, y1, x2, y2, color, 0.8f)
                if (shape.start) arrow(x1, y1, x2, y2, color)
                if (shape.end) arrow(x2, y2, x1, y1, color)
            }
            is FigureBox -> {
                val l = px(shape.x); val t = py(shape.y); val r = px(shape.x + shape.w); val b = py(shape.y + shape.h)
                shape.fill?.let { box(l, t, r, b, rgb(it), 0f) }
                shape.stroke?.let { rectOutline(l, t, r, b, rgb(it), 0.8f) }
                shape.text?.let { letter.drawCentred(it, (l + r) / 2f, (t + b) / 2f) }
            }
        }
    }

    /** A line of 5-point dashes with 3-point gaps, as Android's DashPathEffect(5, 3) draws it. */
    private fun dashed(x1: Float, y1: Float, x2: Float, y2: Float, color: Long, lineWidth: Float) {
        val length = hypot(x2 - x1, y2 - y1)
        if (length == 0f) return
        val ux = (x2 - x1) / length
        val uy = (y2 - y1) / length
        var at = 0f
        while (at < length) {
            val end = min(at + 5f, length)
            segment(x1 + ux * at, y1 + uy * at, x1 + ux * end, y1 + uy * end, color, lineWidth)
            at += 8f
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

        rectOutline(plotL, plotT, plotR, plotB, line, 0.5f)
        val tick = paint(7.5f, gray)
        listOf(minY, (minY + maxY) / 2, maxY).forEach { v -> textRight(axis(v), plotL - 4, py(v) + 3, tick) }
        listOf(minX, maxX).forEachIndexed { i, v -> if (i == 0) text(axis(v), plotL, plotB + 10, tick) else textRight(axis(v), plotR, plotB + 10, tick) }
        val axes = listOfNotNull(block.xLabel?.let { "x: $it" }, block.yLabel?.let { "y: $it" }).joinToString("   ")
        if (axes.isNotEmpty()) text(axes, plotL + 40, plotB + 10, tick)

        block.series.forEachIndexed { i, s -> polyline(s, palette[i % palette.size], ::px, ::py) }
        var lx = plotL
        val ly = plotB + 24
        block.series.forEachIndexed { i, s ->
            dot(lx + 3, ly - 3, 3f, palette[i % palette.size])
            text(s.label, lx + 10, ly, small)
            lx += 18 + small.measure(s.label)
        }
        y = plotB + 32
    }

    private fun polyline(s: ReportSeries, color: Long, px: (Double) -> Float, py: (Double) -> Float) {
        if (!drawing) return
        if (s.points.size == 1) {
            dot(px(s.points[0].first), py(s.points[0].second), 2.5f, color)
            return
        }
        val path = UIBezierPath.bezierPath()
        s.points.forEachIndexed { i, (x, v) ->
            val p = CGPointMake(px(x).toDouble(), py(v).toDouble())
            if (i == 0) path.moveToPoint(p) else path.addLineToPoint(p)
        }
        path.lineJoinStyle = CGLineJoin.kCGLineJoinRound
        stroke(path, color, 1.5f)
    }

    private fun axis(v: Double): String = NumberFormat.fixed(v, if (abs(v) >= 100 || v == v.toLong().toDouble()) 0 else 2, true)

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
