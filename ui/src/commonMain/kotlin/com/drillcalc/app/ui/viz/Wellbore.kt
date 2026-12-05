package com.drillcalc.app.ui.viz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.theme.AppColors
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.Results
import com.drillcalc.core.TubularType
import com.drillcalc.core.WellData
import com.drillcalc.core.WellboreConfig
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

fun tubularColor(t: TubularType, c: AppColors): Color = when (t) {
    TubularType.DP -> c.steel
    TubularType.HWDP -> c.indigo
    TubularType.DC -> c.blue
    TubularType.JAR -> c.orange
    TubularType.ACCELERATOR -> c.pink
    TubularType.MWD -> c.purple
    TubularType.MOTOR -> c.teal
    TubularType.STABILIZER -> c.mint
    TubularType.SUB -> c.brown
    TubularType.OTHER -> c.gray
}

/**
 * Vertical well schematic drawn to scale in diameter, with the depth axis split so the BHA
 * gets half the height. Draws casing / liners, open hole, the drill string coloured by tubular
 * type, the jar and the bit. Optional mud-flow particles run down the string and up the annulus.
 */
@Composable
fun WellboreSchematic(
    data: WellData,
    results: Results,
    modifier: Modifier = Modifier,
    flow: Boolean = false,
    flowSpeed: Float = 1f,
    labels: Boolean = true,
) {
    val c = Theme.colors
    val measurer = rememberTextMeasurer()
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    var time by remember { mutableFloatStateOf(0f) }
    if (flow) {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) time += (now - last) / 1e9f
                    last = now
                }
            }
        }
    }
    val rows = results.string.rows
    val labelStyle = TextStyle(fontSize = 10.sp, color = c.secondaryLabel, fontWeight = FontWeight.Medium)

    Canvas(modifier) {
        val h = size.height
        val w = size.width
        val maxDepth = max(1.0, max(data.holeMd, data.shoeMd)).toFloat()
        val bhaTop = rows.firstOrNull { it.tubular.type.isBha && it.length > 0 }?.topMd?.toFloat() ?: 0f
        val split = bhaTop > maxDepth * 0.2f
        val top = 6f
        val usable = h - top - 14f
        fun y(md: Double): Float {
            val d = md.toFloat().coerceIn(0f, maxDepth)
            return top + if (!split) usable * d / maxDepth
            else if (d <= bhaTop) usable * 0.45f * d / bhaTop
            else usable * (0.45f + 0.55f * (d - bhaTop) / (maxDepth - bhaTop))
        }
        fun mdAt(yy: Float): Double {
            val f = ((yy - top) / usable).coerceIn(0f, 1f)
            return if (!split) (f * maxDepth).toDouble()
            else if (f <= 0.45f) (f / 0.45f * bhaTop).toDouble()
            else (bhaTop + (f - 0.45f) / 0.55f * (maxDepth - bhaTop)).toDouble()
        }

        val zones = results.annulus.zones
        val maxDia = listOf(data.holeSize, data.casingOd, data.parentId + 1.0, data.outerId + 1.0, data.casingId)
            .filter { it > 0 }.maxOrNull() ?: 1.0
        val cx = if (labels) w * 0.36f else w / 2f
        val scale = ((if (labels) w * 0.6f else w * 0.9f) / maxDia).toFloat()
        fun half(dia: Double) = (dia * scale / 2).toFloat()

        // formation
        drawRect(Brush.verticalGradient(listOf(c.brown.copy(alpha = 0.10f), c.brown.copy(alpha = 0.22f))), size = Size(w, h))

        clipRect(bottom = top + usable * reveal.value + 14f) {
            // mud in each annulus zone
            zones.filter { it.active && it.length > 0 }.forEach { z ->
                val hw = half(z.outerId)
                drawRect(c.teal.copy(alpha = 0.22f), Offset(cx - hw, y(z.fromMd)), Size(hw * 2, y(z.toMd) - y(z.fromMd)))
            }

            // open hole with rough walls
            if (data.holeMd > data.shoeMd) {
                val y0 = y(data.shoeMd)
                val y1 = y(data.holeMd)
                val hw = half(data.holeSize)
                for (side in listOf(-1f, 1f)) {
                    val p = Path()
                    var yy = y0
                    p.moveTo(cx + side * hw, yy)
                    while (yy < y1) {
                        yy = min(y1, yy + 5f)
                        val jitter = (sin(yy * 1.7f) + sin(yy * 0.53f)) * 1.6f
                        p.lineTo(cx + side * (hw + 1.5f + jitter), yy)
                    }
                    drawPath(p, c.brown, style = Stroke(width = 2.4f))
                }
            }

            // casing strings: outer → parent → current
            fun casing(fromMd: Double, toMd: Double, id: Double, wall: Double, tint: Color) {
                if (toMd <= fromMd || id <= 0) return
                val y0 = y(fromMd)
                val y1 = y(toMd)
                val inner = half(id)
                val t = max(2.5f, (wall * scale / 2).toFloat())
                for (side in listOf(-1f, 1f)) {
                    val x = if (side < 0) cx - inner - t else cx + inner
                    drawRect(tint, Offset(x, y0), Size(t, y1 - y0))
                    // shoe
                    val sx = if (side < 0) cx - inner - t else cx + inner + t
                    val p = Path().apply {
                        moveTo(sx, y1 - 7f); lineTo(sx + side * 6f, y1); lineTo(sx, y1); close()
                    }
                    drawPath(p, tint)
                }
            }
            if (data.config == WellboreConfig.LINER_IN_LINER) {
                casing(0.0, if (data.outerShoeMd > 0) data.outerShoeMd else data.parentTopMd, data.outerId, 0.6, c.steel.copy(alpha = 0.7f))
            }
            if (data.config != WellboreConfig.CASING_TO_SURFACE) {
                val from = if (data.config == WellboreConfig.LINER_IN_LINER) data.parentTopMd else 0.0
                casing(from, if (data.parentShoeMd > 0) data.parentShoeMd else data.linerTopMd + 1, data.parentId, 0.55, c.steel.copy(alpha = 0.85f))
            }
            val curFrom = if (data.config == WellboreConfig.CASING_TO_SURFACE) 0.0 else data.linerTopMd
            casing(curFrom, data.shoeMd, data.casingId, max(0.4, data.casingOd - data.casingId), c.steel)

            // drill string
            rows.filter { it.length > 0 }.forEach { r ->
                val col = tubularColor(r.tubular.type, c)
                val hw = max(1.5f, half(r.tubular.od))
                val y0 = y(r.topMd)
                val y1 = y(r.bottomMd)
                drawRect(
                    Brush.horizontalGradient(
                        listOf(col.copy(alpha = 0.75f), col, col.copy(alpha = 0.6f)),
                        startX = cx - hw, endX = cx + hw,
                    ),
                    Offset(cx - hw, y0), Size(hw * 2, max(1f, y1 - y0)),
                )
                drawLine(Color.White.copy(alpha = 0.35f), Offset(cx - hw, y0), Offset(cx + hw, y0), 1f)
            }
            // bit
            rows.lastOrNull()?.let { r ->
                val hw = max(3f, half(min(data.holeSize, r.tubular.od + 1.0)))
                val yb = y(r.bottomMd)
                val p = Path().apply {
                    moveTo(cx - hw, yb - 1f); lineTo(cx + hw, yb - 1f); lineTo(cx + hw * 0.45f, yb + 8f)
                    lineTo(cx - hw * 0.45f, yb + 8f); close()
                }
                drawPath(p, c.yellow)
            }

            // mud flow particles
            if (flow && rows.isNotEmpty() && y(rows.last().bottomMd) - top > 4f) {
                val bottom = y(rows.last().bottomMd)
                val speedDown = 90f * flowSpeed
                val n = 14
                for (k in 0 until n) {
                    val yy = top + ((time * speedDown + k * (bottom - top) / n) % (bottom - top))
                    val md = mdAt(yy)
                    val od = rows.firstOrNull { md >= it.topMd && md <= it.bottomMd }?.tubular?.od ?: 0.0
                    val r = max(1.5f, half(od) * 0.28f)
                    drawCircle(Color.White.copy(alpha = 0.85f), radius = min(r, 3.2f), center = Offset(cx, yy))
                }
                val speedUp = 55f * flowSpeed
                for (k in 0 until n * 2) {
                    val yy = bottom - ((time * speedUp + k * (bottom - top) / (n * 2)) % (bottom - top))
                    val md = mdAt(yy)
                    val od = rows.firstOrNull { md >= it.topMd && md <= it.bottomMd }?.tubular?.od ?: 0.0
                    val outer = zones.firstOrNull { it.active && md >= it.fromMd && md <= it.toMd }?.outerId ?: continue
                    val inner = half(od)
                    val out = half(outer)
                    if (out - inner < 2f) continue
                    val side = if (k % 2 == 0) -1f else 1f
                    val x = cx + side * (inner + (out - inner) * 0.5f)
                    drawCircle(c.cyan.copy(alpha = 0.9f), radius = 2.4f, center = Offset(x, yy))
                }
            }
        }

        // labels
        if (labels) {
            val lx = cx + half(maxDia) + 10f
            fun label(text: String, md: Double, color: Color = c.secondaryLabel, bold: Boolean = false) {
                val style = labelStyle.copy(color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
                val layout = measurer.measure(text, style)
                val yy = (y(md) - layout.size.height / 2f).coerceIn(0f, h - layout.size.height)
                drawLine(color.copy(alpha = 0.45f), Offset(cx + half(maxDia) * 0.55f, y(md)), Offset(lx - 3f, y(md)), 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 3f)))
                drawText(layout, topLeft = Offset(lx, yy))
            }
            if (data.config != WellboreConfig.CASING_TO_SURFACE && data.linerTopMd > 0) label("Liner top ${fmt(data.linerTopMd, 0)}", data.linerTopMd)
            label("Shoe ${fmt(data.shoeMd, 0)} ft", data.shoeMd)
            results.string.jarIndex?.let { j -> label("Jar", rows[j].topMd, c.orange, true) }
            label("TD ${fmt(data.holeMd, 0)} ft", data.holeMd, c.label, true)
            if (split) {
                val yy = y(bhaTop.toDouble())
                drawSquiggle(Offset(4f, yy), c.tertiaryLabel)
                val l = measurer.measure("BHA", labelStyle.copy(color = c.tertiaryLabel))
                drawText(l, topLeft = Offset(4f, yy + 6f))
            }
        }
    }
}

private fun DrawScope.drawSquiggle(at: Offset, color: Color) {
    val p = Path().apply {
        moveTo(at.x, at.y)
        lineTo(at.x + 5f, at.y - 3f); lineTo(at.x + 10f, at.y + 3f); lineTo(at.x + 15f, at.y - 3f); lineTo(at.x + 20f, at.y)
    }
    drawPath(p, color, style = Stroke(width = 1.5f))
}
