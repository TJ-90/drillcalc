package com.drillcalc.app.ui.viz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.theme.AppColors
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.spec.BoreScene
import com.drillcalc.core.spec.FluidKind
import com.drillcalc.core.spec.FluidWhere
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private fun fluidColor(kind: FluidKind, c: AppColors): Color = when (kind) {
    // Lead is the lighter slurry and is drawn lighter; the two must read apart at a glance in either theme.
    FluidKind.LEAD -> if (c.isDark) Color(0xFFDADAE0) else Color(0xFFB4B4BB)
    FluidKind.TAIL, FluidKind.CEMENT -> if (c.isDark) Color(0xFF77777F) else Color(0xFF5C5C63)
    FluidKind.SPACER -> c.cyan.copy(alpha = 0.8f)
    FluidKind.PILL -> c.purple.copy(alpha = 0.8f)
    FluidKind.INFLUX -> c.yellow.copy(alpha = 0.9f)
}

/**
 * The hole and what stands in it, drawn from a [BoreScene]: casing down to the shoe, rough open hole below, the
 * string run in it and each fluid as a band between the depths the sheet gives. The fluids rise into place once as
 * the drawing appears, and again on a tap. The depths named beside it are the sheet's; the widths are not to scale.
 */
@Composable
fun BoreDiagram(scene: BoreScene, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val measurer = rememberTextMeasurer()
    val haptics = rememberHaptics()
    val fill = remember { Animatable(0f) }
    var plays by remember { mutableIntStateOf(0) }
    LaunchedEffect(plays) {
        fill.snapTo(0f)
        delay(250)
        fill.animateTo(1f, tween(1400, easing = FastOutSlowInEasing))
    }
    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.label)
    val steel = c.steel
    val pipe = c.label.copy(alpha = 0.78f)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    haptics.tick()
                    plays++
                },
        ) {
            val w = size.width
            val h = size.height
            val unit = 1.dp.toPx()
            fun y(depth: Double) = scene.at(depth) * h

            val cx = w * 0.25f
            val holeHalf = w * 0.11f
            val casingHalf = holeHalf + 2f * unit
            val wall = 4f * unit
            val stringHalf = holeHalf * 0.52f
            val stringWall = 2.4f * unit
            val shoe = scene.shoe
            // Casing above the shoe, open hole below it; with no shoe, or one outside the drawing, it is all one.
            val bottomY = y(scene.bottom)
            val shoeY = when {
                shoe == null -> 0f
                shoe.depth <= scene.from -> 0f
                shoe.depth > scene.bottom -> h
                else -> y(shoe.depth)
            }
            // Where the bore drawn ends: at the bottom of the hole, or at the foot of the drawing when the casing is
            // set deeper than the string run inside it (a tieback) and so carries on below.
            val floorY = if (shoeY >= h) h else bottomY
            fun half(at: Float) = if (at < shoeY) casingHalf else holeHalf

            /** Fills the bore between two heights, wider inside the casing than in open hole. */
            fun bore(color: Color, top: Float, bottom: Float) {
                if (bottom <= top) return
                if (top < shoeY) drawRect(color, Offset(cx - casingHalf, top), Size(casingHalf * 2, min(bottom, shoeY) - top))
                if (bottom > shoeY) {
                    val from = max(top, shoeY)
                    drawRect(color, Offset(cx - holeHalf, from), Size(holeHalf * 2, bottom - from))
                }
            }

            // formation, then the bore full of mud down to the bottom of the hole
            drawRect(Brush.verticalGradient(listOf(c.brown.copy(alpha = 0.12f), c.brown.copy(alpha = 0.24f))))
            bore(c.card, 0f, floorY)
            bore(c.teal.copy(alpha = 0.22f), 0f, floorY)

            // Each fluid rises from its base to the depth the sheet gives for its top.
            fun span(f: BoreScene.Fluid): Pair<Float, Float> {
                val base = y(f.bottom)
                return (base - (base - y(f.top)) * fill.value) to base
            }
            val string = scene.string
            val stringTop = string?.let { if (it.top <= scene.from) 0f else y(it.top) }
            val stringBottom = string?.let { y(it.bottom) }
            // Around the string, or across the whole hole: the string's own bore is drawn over the middle afterwards.
            scene.fluids.filter { it.where != FluidWhere.STRING }.forEach { f ->
                val (top, base) = span(f)
                bore(fluidColor(f.kind, c), top, base)
            }
            if (stringTop != null && stringBottom != null) {
                val holeFluids = scene.fluids.filter { it.where == FluidWhere.HOLE }
                // Inside the string: mud, unless a fluid fills the whole hole there or stands in the string.
                drawRect(c.card, Offset(cx - stringHalf, stringTop), Size(stringHalf * 2, stringBottom - stringTop))
                drawRect(c.teal.copy(alpha = 0.22f), Offset(cx - stringHalf, stringTop), Size(stringHalf * 2, stringBottom - stringTop))
                (holeFluids + scene.fluids.filter { it.where == FluidWhere.STRING }).forEach { f ->
                    val (top, base) = span(f)
                    val from = max(top, stringTop)
                    val to = min(base, stringBottom)
                    if (to > from) drawRect(fluidColor(f.kind, c), Offset(cx - stringHalf, from), Size(stringHalf * 2, to - from))
                }
            }
            if (floorY == bottomY) drawLine(c.label.copy(alpha = 0.6f), Offset(cx - half(bottomY), bottomY), Offset(cx + half(bottomY), bottomY), 1.5f * unit)

            // casing and its shoe
            if (shoeY > 0f) {
                for (side in listOf(-1f, 1f)) {
                    val x = if (side < 0) cx - casingHalf - wall else cx + casingHalf
                    drawRect(steel, Offset(x, 0f), Size(wall, shoeY))
                    if (scene.shoeInView) {
                        val edge = if (side < 0) x else x + wall
                        val tip = Path().apply {
                            moveTo(edge, shoeY - 8f * unit); lineTo(edge + side * 6f * unit, shoeY); lineTo(edge, shoeY); close()
                        }
                        drawPath(tip, steel)
                    }
                }
            }

            // open hole with rough walls
            if (shoeY < bottomY) {
                for (side in listOf(-1f, 1f)) {
                    val rough = Path()
                    var at = shoeY
                    rough.moveTo(cx + side * holeHalf, at)
                    while (at < bottomY) {
                        at = min(bottomY, at + 5f)
                        val jitter = (sin(at * 1.7f) + sin(at * 0.53f)) * 1.6f
                        rough.lineTo(cx + side * (holeHalf + 1.5f + jitter), at)
                    }
                    drawPath(rough, c.brown, style = Stroke(width = 2.4f))
                }
            }

            // the string: two walls, closed across its lower end
            if (stringTop != null && stringBottom != null) {
                for (side in listOf(-1f, 1f)) {
                    val x = if (side < 0) cx - stringHalf - stringWall else cx + stringHalf
                    drawRect(pipe, Offset(x, stringTop), Size(stringWall, stringBottom - stringTop))
                }
                drawLine(pipe, Offset(cx - stringHalf - stringWall, stringBottom), Offset(cx + stringHalf + stringWall, stringBottom), stringWall)
            }

            // What is named, each beside its depth; names that would collide move down.
            val labelX = cx + casingHalf + wall + 16f * unit
            var floor = 0f
            scene.callouts.forEach { callout ->
                val at = y(callout.at)
                val layout = measurer.measure("${callout.label} ${fmt(callout.value, 0)} ${scene.unit}", labelStyle)
                val top = max(floor, at - layout.size.height / 2f).coerceAtMost(h - layout.size.height)
                floor = top + layout.size.height + 2f * unit
                drawLine(
                    c.secondaryLabel.copy(alpha = 0.7f),
                    Offset(cx + half(at) + wall + 2f * unit, at),
                    Offset(labelX - 4f * unit, top + layout.size.height / 2f),
                    unit,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * unit, 3f * unit)),
                )
                drawText(layout, topLeft = Offset(labelX, top))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            // The fluids the drawing names; one that only fills in a part already named (a shoe track) needs no key.
            scene.fluids.filter { it.callout }.distinctBy { it.label }.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(fluidColor(f.kind, c), Modifier.size(9.dp))
                    Text(" ${f.label}", style = AppType.caption, color = c.secondaryLabel)
                }
            }
            scene.string?.let { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(pipe, Modifier.size(9.dp))
                    Text(" ${s.label}", style = AppType.caption, color = c.secondaryLabel)
                }
            }
        }
        val shoe = scene.shoe
        if (shoe != null && !scene.shoeInView) {
            Text(
                "${shoe.label} at ${fmt(shoe.depth, 0)} ${scene.unit}, ${if (shoe.depth < scene.from) "above" else "below"} this view",
                style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
