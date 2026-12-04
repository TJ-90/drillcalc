package com.drillcalc.app.ui.viz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.spec.PlugScene
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private class DepthLabel(val text: String, val y: Float, val strong: Boolean)

/**
 * A balanced cement plug, drawn from a [PlugScene]: the stretch of hole around the plug, casing down to the shoe and
 * rough open hole below it. It plays the job once as it appears: the cement rises to its balanced height with the
 * pipe at the plug's base, then settles as the pipe is pulled. A tap plays it again. The depths are the sheet's; the
 * widths are not to scale.
 */
@Composable
fun PlugDiagram(scene: PlugScene, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val measurer = rememberTextMeasurer()
    val haptics = rememberHaptics()
    val progress = remember { Animatable(0f) }
    var plays by remember { mutableIntStateOf(0) }
    LaunchedEffect(plays) {
        progress.snapTo(0f)
        delay(300)
        progress.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
        delay(650)
        progress.animateTo(2f, tween(1900, easing = FastOutSlowInEasing))
    }
    // Read here only as "settled or not", so the text below changes once, not every frame, and at the same moment as
    // the label in the drawing.
    val pulled by remember(scene) { derivedStateOf { scene.frame(progress.value).cementTop >= scene.top } }
    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val cement = if (c.isDark) Color(0xFFA9A9B0) else Color(0xFF8A8A90)
    val pipe = c.label.copy(alpha = 0.78f)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    haptics.tick()
                    plays++
                },
        ) {
            val w = size.width
            val h = size.height
            val unit = 1.dp.toPx()
            val frame = scene.frame(progress.value)
            fun y(depth: Double) = scene.at(depth) * h

            val cx = w * 0.27f
            val holeHalf = w * 0.105f
            val casingHalf = holeHalf + 2f * unit
            val wall = 4f * unit
            val pipeHalf = holeHalf * 0.34f
            val pipeWall = 2.2f * unit
            // Casing above the shoe, open hole below it; a shoe outside the drawing leaves it all one or the other.
            val shoeY = when {
                scene.shoe <= scene.from -> 0f
                scene.shoe >= scene.to -> h
                else -> y(scene.shoe)
            }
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

            // formation, then the bore full of mud
            drawRect(Brush.verticalGradient(listOf(c.brown.copy(alpha = 0.12f), c.brown.copy(alpha = 0.24f))))
            bore(c.card, 0f, h)
            bore(c.teal.copy(alpha = 0.22f), 0f, h)

            // cement, standing at the same height inside the pipe and around it
            val baseY = y(scene.bottom)
            val tocY = y(frame.cementTop)
            bore(cement, tocY, baseY)
            drawLine(c.label.copy(alpha = 0.6f), Offset(cx - half(baseY), baseY), Offset(cx + half(baseY), baseY), 1.5f * unit)

            // casing and its shoe
            if (shoeY > 0f) {
                for (side in listOf(-1f, 1f)) {
                    val x = if (side < 0) cx - casingHalf - wall else cx + casingHalf
                    drawRect(c.steel, Offset(x, 0f), Size(wall, shoeY))
                    if (scene.shoeInView) {
                        val edge = if (side < 0) x else x + wall
                        val shoe = Path().apply {
                            moveTo(edge, shoeY - 8f * unit); lineTo(edge + side * 6f * unit, shoeY); lineTo(edge, shoeY); close()
                        }
                        drawPath(shoe, c.steel)
                    }
                }
            }

            // open hole with rough walls
            if (shoeY < h) {
                for (side in listOf(-1f, 1f)) {
                    val rough = Path()
                    var at = shoeY
                    rough.moveTo(cx + side * holeHalf, at)
                    while (at < h) {
                        at = min(h, at + 5f)
                        val jitter = (sin(at * 1.7f) + sin(at * 0.53f)) * 1.6f
                        rough.lineTo(cx + side * (holeHalf + 1.5f + jitter), at)
                    }
                    drawPath(rough, c.brown, style = Stroke(width = 2.4f))
                }
            }

            // the pipe, open at its end, until it has left the drawing
            val pipeY = y(frame.pipeEnd)
            if (pipeY > 0f) {
                for (side in listOf(-1f, 1f)) {
                    val x = if (side < 0) cx - pipeHalf - pipeWall else cx + pipeHalf
                    drawRect(pipe, Offset(x, 0f), Size(pipeWall, pipeY))
                }
            }

            // Depths, each beside the level it names; labels that would collide move down. The two tops carry the
            // names the rows below give them and the sheet's own depths, never a depth from mid-animation.
            val settled = frame.cementTop >= scene.top
            val labels = buildList {
                if (scene.shoeInView) add(DepthLabel("Shoe ${fmt(scene.shoe, 0)} ft", shoeY, false))
                if (settled) add(DepthLabel("Top of plug ${fmt(scene.top, 0)} ft", y(scene.top), true))
                else add(DepthLabel("Top of cement, pipe in ${fmt(scene.topPipeIn, 0)} ft", y(scene.topPipeIn), true))
                add(DepthLabel("Base ${fmt(scene.bottom, 0)} ft", baseY, false))
            }.sortedBy { it.y }
            val labelX = cx + casingHalf + wall + 16f * unit
            var floor = 0f
            labels.forEach { label ->
                val style = labelStyle.copy(
                    color = if (label.strong) c.label else c.secondaryLabel,
                    fontWeight = if (label.strong) FontWeight.SemiBold else FontWeight.Medium,
                )
                val layout = measurer.measure(label.text, style)
                val top = max(floor, label.y - layout.size.height / 2f).coerceAtMost(h - layout.size.height)
                floor = top + layout.size.height + 2f * unit
                drawLine(
                    c.secondaryLabel.copy(alpha = 0.7f),
                    Offset(cx + half(label.y) + wall + 2f * unit, label.y),
                    Offset(labelX - 4f * unit, top + layout.size.height / 2f),
                    unit,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * unit, 3f * unit)),
                )
                drawText(layout, topLeft = Offset(labelX, top))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when (scene.position) {
                        PlugScene.Position.OPEN_HOLE -> "Plug in open hole"
                        PlugScene.Position.ACROSS_SHOE -> "Plug across the casing shoe"
                        PlugScene.Position.CASED_HOLE -> "Plug inside casing"
                    },
                    style = AppType.headline, color = c.label,
                )
                Text(
                    if (pulled) "Pipe pulled: top of plug ${fmt(scene.top, 0)} ft" else "Pipe in: top of cement ${fmt(scene.topPipeIn, 0)} ft",
                    style = AppType.footnote, color = c.secondaryLabel,
                )
                if (!scene.shoeInView) {
                    Text(
                        "Casing shoe at ${fmt(scene.shoe, 0)} ft, ${if (scene.shoe < scene.from) "above" else "below"} this view",
                        style = AppType.footnote, color = c.secondaryLabel,
                    )
                }
            }
            Text(
                "Replay", style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.accent.copy(alpha = 0.14f))
                    .pressable(scaleDown = 0.92f) { plays++ }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}
