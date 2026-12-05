package com.drillcalc.app.share

import com.drillcalc.core.NumberFormat
import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.sheet.Workbook
import com.drillcalc.core.spec.Report
import com.drillcalc.core.spec.ReportBlock
import com.drillcalc.core.spec.ReportSource
import com.drillcalc.core.spec.Reports
import com.drillcalc.core.spec.SheetSpecs
import com.drillcalc.core.spec.cells
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.PDFKit.PDFDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The iPhone's PDF, drawn by [ReportPdf] on a simulator: a real file, as many pages as the report needs, and every
 * word the report holds in its text. The PDFs stay in [OUT] so CI can turn their pages into pictures to look at.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class ReportPdfTest {
    private val wb = Workbook.bundled()
    private val shared = WellDataCells.toCells(WellData())

    private fun showResult(v: CellValue?, dp: Int, kind: String): String = when (v) {
        is CellValue.Num -> NumberFormat.fixed(v.v, dp, grouping = true)
        is CellValue.Text -> v.s.ifBlank { Reports.EMPTY }
        is CellValue.Bool -> if (v.b) "Yes" else "No"
        is CellValue.Err -> v.code
        else -> Reports.EMPTY
    }

    private fun showInput(v: CellValue?, kind: String): String = when (v) {
        is CellValue.Num -> v.v.toString()
        is CellValue.Text -> v.s
        else -> ""
    }

    /** The report of a sheet with every section's working open, so it holds all the spec's rows. */
    private fun report(id: String): Report {
        val spec = SheetSpecs.byId(id)!!
        val typed = emptyMap<CellRef, CellValue>()
        val calc = wb.calc(shared + typed)
        val values = spec.cells().associateWith { calc.value(it) }
        val formulas = spec.cells().associateWith { wb.formula(it) }
        val source = ReportSource(values, typed, formulas, { WellDataCells.isEditable(WellData(), it) }, ::showResult, ::showInput)
        return Reports.build(spec, source, spec.title, "Well 1", "2026-12-05 10:00", expanded = spec.sections.indices.toSet())
    }

    /** What the PDF must say: the texts [ReportPdf] draws whole. A table's cells are cut to fit, so they are not here. */
    private fun Report.words(): List<String> = buildList {
        add(title); add(well); add(generated)
        hero?.let { add(it.label); add(it.value); it.unit?.let(::add) }
        warnings.forEach { add(it.message) }
        notes.forEach(::add)
        sections.forEach { s ->
            s.title?.let { add(it.uppercase()) }
            s.footer?.let(::add)
            s.blocks.forEach { b ->
                when (b) {
                    is ReportBlock.Rows -> {
                        b.title?.let(::add)
                        b.rows.forEach { r -> add(r.label); add(r.value); r.unit?.let(::add); r.hint?.let(::add) }
                    }
                    is ReportBlock.Text -> add(b.text)
                    is ReportBlock.Grid -> b.headers.forEach(::add)
                    is ReportBlock.Chart -> b.series.forEach { add(it.label) }
                    is ReportBlock.Drawing -> Unit
                }
            }
        }
    }

    private fun squash(s: String) = s.filterNot { it.isWhitespace() }.replace("ﬁ", "fi").replace("ﬂ", "fl")

    private fun check(id: String, minPages: Int) {
        val report = report(id)
        val dir = OUT
        NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val path = ReportPdf.write(dir, report)
        val data = ReportPdf.render(report)
        assertTrue(data.length > 0uL, "$id: empty PDF")
        val doc = PDFDocument(data) ?: error("$id: PDFKit cannot read the PDF")
        val pages = doc.pageCount.toInt()
        val text = squash(doc.string.orEmpty())
        val words = report.words().filter { it.isNotBlank() }
        val missing = words.filter { squash(it) !in text }
        println("REPORT-PDF $id: $path, ${data.length} bytes, $pages pages, ${words.size} texts checked, ${missing.size} missing")
        assertTrue(pages >= minPages, "$id: $pages pages, expected at least $minPages")
        assertEquals(emptyList(), missing, "$id: texts in the report but not in the PDF")
        // The page footer counts the pages the layout pass found.
        assertTrue("Page${pages}of$pages" in text, "$id: last page does not say it is page $pages of $pages")
    }

    @Test fun kickTolerance() = check("kick-tolerance", 1)

    /** Its figure is drawn in the PDF: CI turns the page into a picture to look at. */
    @Test fun flangeSlideRule() = check("flange-slide-rule", 1)

    @Test fun killSheet() = check("ver-kill-sheet", 2)

    private companion object {
        // A simulator's process may write anywhere on the Mac running it, so CI finds the files here.
        const val OUT = "/tmp/drillcalc-report-pdfs"
    }
}
