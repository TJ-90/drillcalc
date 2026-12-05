package com.drillcalc.app.ui.viz

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.spec.Figure
import com.drillcalc.core.spec.FigureBox
import com.drillcalc.core.spec.FigureLine
import kotlin.math.hypot

private const val BLACK = "000000"
private const val WHITE = "FFFFFF"

/**
 * A figure from the workbook, drawn as its author drew it: the same lines, boxes, letters and colours, in the same
 * order. Only the sheet's black and white follow the theme, as ink and paper, so the figure reads on a dark card.
 */
@Composable
fun FigureView(figure: Figure, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val measurer = rememberTextMeasurer()
    val shapes = remember(figure) { (figure.lines.map { it.z to it as Any } + figure.boxes.map { it.z to it as Any }).sortedBy { it.first }.map { it.second } }
    Canvas(modifier.fillMaxWidth().aspectRatio((figure.width / figure.height).toFloat())) {
        val k = size.width / figure.width.toFloat()
        val thin = 1.2.dp.toPx()
        // Sized with the figure, not with the phone's font setting: a letter has to stay inside its box.
        val letter = TextStyle(fontSize = (11f * k).toSp(), fontWeight = FontWeight.Bold)
        fun ink(hex: String): Color = if (hex == BLACK) c.label else Color(0xFF000000 or hex.toLong(16))
        fun at(x: Double, y: Double) = Offset(x.toFloat() * k, y.toFloat() * k)

        /** An arrowhead with its point at [tip], for a line that arrives from [from]. */
        fun arrow(tip: Offset, from: Offset, color: Color) {
            val length = hypot(tip.x - from.x, tip.y - from.y)
            if (length == 0f) return
            val ux = (tip.x - from.x) / length
            val uy = (tip.y - from.y) / length
            val long = 6.dp.toPx()
            val half = 2.6.dp.toPx()
            val base = Offset(tip.x - ux * long, tip.y - uy * long)
            val head = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x - uy * half, base.y + ux * half)
                lineTo(base.x + uy * half, base.y - ux * half)
                close()
            }
            drawPath(head, color)
        }

        shapes.forEach { shape ->
            when (shape) {
                is FigureLine -> {
                    val a = at(shape.x1, shape.y1)
                    val b = at(shape.x2, shape.y2)
                    val color = ink(shape.color)
                    drawLine(color, a, b, thin, pathEffect = if (shape.dash) PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())) else null)
                    if (shape.start) arrow(a, b, color)
                    if (shape.end) arrow(b, a, color)
                }
                is FigureBox -> {
                    val topLeft = at(shape.x, shape.y)
                    val box = Size(shape.w.toFloat() * k, shape.h.toFloat() * k)
                    val fill = shape.fill
                    if (fill != null) drawRect(if (fill == WHITE) c.card else ink(fill), topLeft, box)
                    shape.stroke?.let { drawRect(ink(it), topLeft, box, style = Stroke(thin)) }
                    shape.text?.let { text ->
                        // A letter sits on its box's colour, which is always a light one; on paper it is ink.
                        val on = if (fill == null || fill == WHITE) c.label else Color.Black
                        val layout = measurer.measure(text, letter.copy(color = on))
                        drawText(layout, topLeft = Offset(topLeft.x + (box.width - layout.size.width) / 2f, topLeft.y + (box.height - layout.size.height) / 2f))
                    }
                }
            }
        }
    }
}
