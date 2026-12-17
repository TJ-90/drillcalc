package com.drillcalc.app.ui.viz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.Pump
import com.drillcalc.core.PumpAction
import com.drillcalc.core.StringRow
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.flow.collectLatest

// ------------------------------------------------------------------ helpers

/** Both continuous drawings use the same motion setting as Compose transitions. */
internal suspend fun motionFrames(advance: (Float) -> Unit) {
    val motion = coroutineContext[MotionDurationScale]
    snapshotFlow { motion?.scaleFactor ?: 1f }.collectLatest { scale ->
        if (scale == 0f) return@collectLatest
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) advance((now - last) / 1e9f / scale)
                last = now
            }
        }
    }
}

// JDK 17's Math.toRadians: the angles the gauges and dials are drawn at.
private fun toRadians(degrees: Double): Double = degrees * 0.017453292519943295

private fun niceMax(v: Double): Double {
    if (v <= 0 || !v.isFinite()) return 1.0
    val mag = 10.0.pow(kotlin.math.floor(log10(v)))
    val n = v / mag
    val nice = when {
        n <= 1 -> 1.0
        n <= 2 -> 2.0
        n <= 2.5 -> 2.5
        n <= 5 -> 5.0
        else -> 10.0
    }
    return nice * mag
}

private fun DrawScope.text(m: TextMeasurer, s: String, at: Offset, style: TextStyle, center: Boolean = false, right: Boolean = false) {
    val l = m.measure(s, style)
    val x = when {
        center -> at.x - l.size.width / 2f
        right -> at.x - l.size.width
        else -> at.x
    }
    drawText(l, topLeft = Offset(x, at.y - l.size.height / 2f))
}

// ------------------------------------------------------------------ arc gauge

data class GaugeBand(val from: Double, val to: Double, val color: Color)

/** 240° speedometer gauge with coloured bands and a springy needle. */
@Composable
fun ArcGauge(value: Double?, min: Double, max: Double, bands: List<GaugeBand>, modifier: Modifier = Modifier, ticks: Int = 5) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val target = (((value ?: min) - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
    val anim by animateFloatAsState(target, spring(dampingRatio = 0.45f, stiffness = 90f), label = "needle")
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 11.sp, color = c.secondaryLabel, fontWeight = FontWeight.Medium)
    Canvas(modifier) {
        val stroke = size.minDimension * 0.075f
        val r = min(size.width / 2f, size.height / 1.55f) - stroke
        val center = Offset(size.width / 2f, r + stroke * 1.2f)
        val start = 150f
        val sweep = 240f
        val topLeft = Offset(center.x - r, center.y - r)
        val arcSize = Size(r * 2, r * 2)
        drawArc(c.fill, start, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        bands.forEach { b ->
            val f0 = ((b.from - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
            val f1 = ((b.to - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
            if (f1 > f0) drawArc(b.color, start + sweep * f0, sweep * (f1 - f0) * intro.value, false, topLeft, arcSize, style = Stroke(stroke))
        }
        for (i in 0..ticks) {
            val a = toRadians((start + sweep * i / ticks).toDouble())
            val p0 = Offset(center.x + (r - stroke * 1.1f) * cos(a).toFloat(), center.y + (r - stroke * 1.1f) * sin(a).toFloat())
            val p1 = Offset(center.x + (r - stroke * 1.7f) * cos(a).toFloat(), center.y + (r - stroke * 1.7f) * sin(a).toFloat())
            drawLine(c.tertiaryLabel, p0, p1, 2f)
            val lp = Offset(center.x + (r - stroke * 2.6f) * cos(a).toFloat(), center.y + (r - stroke * 2.6f) * sin(a).toFloat())
            text(m, fmt(min + (max - min) * i / ticks, if (max - min <= 5) 1 else 0), lp, style, center = true)
        }
        val a = toRadians((start + sweep * anim * intro.value).toDouble())
        val tip = Offset(center.x + (r - stroke * 0.2f) * cos(a).toFloat(), center.y + (r - stroke * 0.2f) * sin(a).toFloat())
        drawLine(c.label, center, tip, stroke * 0.32f, cap = StrokeCap.Round)
        drawCircle(c.label, stroke * 0.55f, center)
        drawCircle(c.card, stroke * 0.25f, center)
    }
}

// ------------------------------------------------------------------ ring

@Composable
fun Ring(fraction: Double?, color: Color, modifier: Modifier = Modifier, thickness: Float = 0.12f) {
    val c = Theme.colors
    val f by animateFloatAsState((fraction ?: 0.0).coerceIn(0.0, 1.0).toFloat(), spring(dampingRatio = 0.7f, stiffness = 120f), label = "ring")
    Canvas(modifier) {
        val s = size.minDimension * thickness
        val tl = Offset(s / 2 + (size.width - size.minDimension) / 2, s / 2 + (size.height - size.minDimension) / 2)
        val sz = Size(size.minDimension - s, size.minDimension - s)
        drawArc(c.fill, 0f, 360f, false, tl, sz, style = Stroke(s))
        drawArc(color, -90f, 360f * f, false, tl, sz, style = Stroke(s, cap = StrokeCap.Round))
    }
}

// ------------------------------------------------------------------ KRP pump-law chart

/** Pressure vs SPM: the square-law curve through the base SCR, the recorded SCRs, and the chosen point. */
@Composable
fun KrpChart(
    scr: List<Pair<Double, Double>>,
    baseSpm: Double,
    basePressure: Double,
    targetSpm: Double,
    targetPressure: Double?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) { draw.animateTo(1f, tween(1000, easing = FastOutSlowInEasing)) }
    val ts by animateFloatAsState(targetSpm.toFloat(), spring(dampingRatio = 0.7f, stiffness = 160f), label = "spm")
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "p")
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 10.sp, color = c.secondaryLabel)
    Canvas(modifier) {
        val left = 44f
        val bottom = size.height - 22f
        val right = size.width - 8f
        val topY = 8f
        val xMax = niceMax(max(scr.maxOfOrNull { it.first } ?: 0.0, targetSpm) * 1.15)
        val pAt = { s: Double -> if (baseSpm > 0) basePressure * (s / baseSpm).pow(2) else 0.0 }
        val yMax = niceMax(max(scr.maxOfOrNull { it.second } ?: 0.0, pAt(xMax)) * 1.05)
        fun px(s: Double) = left + ((s / xMax) * (right - left)).toFloat()
        fun py(p: Double) = bottom - ((p / yMax) * (bottom - topY)).toFloat()
        for (i in 0..4) {
            val yy = py(yMax * i / 4)
            drawLine(c.separator, Offset(left, yy), Offset(right, yy), 1f)
            text(m, fmt(yMax * i / 4, 0), Offset(left - 6f, yy), style, right = true)
        }
        for (i in 0..4) text(m, fmt(xMax * i / 4, 0), Offset(px(xMax * i / 4), bottom + 12f), style, center = true)
        // curve
        val path = Path()
        val steps = 60
        val upto = (steps * draw.value).toInt()
        for (i in 0..upto) {
            val s = xMax * i / steps
            val p = pAt(s).coerceAtMost(yMax)
            if (i == 0) path.moveTo(px(s), py(p)) else path.lineTo(px(s), py(p))
        }
        drawPath(path, tint, style = Stroke(4f, cap = StrokeCap.Round))
        // recorded SCRs
        scr.forEach { (s, p) ->
            drawCircle(c.card, 7f, Offset(px(s), py(p)))
            drawCircle(tint, 7f, Offset(px(s), py(p)), style = Stroke(3f))
        }
        // chosen point
        if (targetPressure != null && targetPressure <= yMax) {
            val pt = Offset(px(ts.toDouble()), py(pAt(ts.toDouble())))
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            drawLine(tint.copy(alpha = 0.5f), Offset(pt.x, bottom), pt, 1.5f, pathEffect = dash)
            drawLine(tint.copy(alpha = 0.5f), Offset(left, pt.y), pt, 1.5f, pathEffect = dash)
            drawCircle(tint.copy(alpha = 0.35f * (1 - pulse)), 9f + 16f * pulse, pt)
            drawCircle(tint, 8f, pt)
            drawCircle(Color.White, 3.5f, pt)
        }
    }
}

// ------------------------------------------------------------------ kill graph

/** Drill-pipe pressure schedule ICP → FCP over the string strokes (vertical well, linear). */
@Composable
fun KillGraph(icp: Double, fcp: Double, strokes: Double, tint: Color, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) { draw.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 10.sp, color = c.secondaryLabel)
    Canvas(modifier) {
        val left = 46f
        val bottom = size.height - 22f
        val right = size.width - 10f
        val topY = 10f
        val xMax = strokes * 1.25
        val yMax = niceMax(max(icp, fcp) * 1.1)
        fun px(s: Double) = left + ((s / xMax) * (right - left)).toFloat()
        fun py(p: Double) = bottom - ((p / yMax) * (bottom - topY)).toFloat()
        for (i in 0..4) {
            val yy = py(yMax * i / 4)
            drawLine(c.separator, Offset(left, yy), Offset(right, yy), 1f)
            text(m, fmt(yMax * i / 4, 0), Offset(left - 6f, yy), style, right = true)
        }
        text(m, "0", Offset(px(0.0), bottom + 12f), style, center = true)
        text(m, fmt(strokes, 0) + " stk", Offset(px(strokes), bottom + 12f), style, center = true)
        val x1 = px(strokes)
        val y0 = py(icp)
        val y1 = py(fcp)
        val endX = px(xMax)
        val prog = draw.value
        val x0 = px(0.0)
        val f = min(1f, prog * 1.25f)
        val pts = mutableListOf(Offset(x0, y0), Offset(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f))
        if (prog > 0.8f) pts += Offset(x1 + (endX - x1) * ((prog - 0.8f) / 0.2f), y1)
        val line = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            pts.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val area = Path().apply {
            moveTo(pts[0].x, bottom)
            pts.forEach { lineTo(it.x, it.y) }
            lineTo(pts.last().x, bottom)
            close()
        }
        drawPath(area, tint.copy(alpha = 0.14f))
        drawPath(line, tint, style = Stroke(4f, cap = StrokeCap.Round))
        drawCircle(tint, 6f, Offset(px(0.0), y0))
        if (prog > 0.8f) drawCircle(tint, 6f, Offset(x1, y1))
        text(m, "ICP " + fmt(icp, 0), Offset(px(0.0) + 10f, y0 - 12f), style.copy(color = tint, fontWeight = FontWeight.Bold))
        text(m, "FCP " + fmt(fcp, 0), Offset(x1, y1 - 14f), style.copy(color = tint, fontWeight = FontWeight.Bold), center = true)
    }
}

// ------------------------------------------------------------------ weight indicator

data class DialMarker(val label: String, val value: Double?, val color: Color)

/** A rig weight indicator ("drillometer") dial showing several hook loads at once. */
@Composable
fun WeightDial(markers: List<DialMarker>, selected: Int, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val maxVal = niceMax((markers.mapNotNull { it.value }.maxOrNull() ?: 100.0) * 1.15)
    val anims = markers.map { mk ->
        animateFloatAsState(((mk.value ?: 0.0) / maxVal).coerceIn(0.0, 1.0).toFloat(), spring(dampingRatio = 0.5f, stiffness = 70f), label = "dial").value
    }
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1200, easing = FastOutSlowInEasing)) }
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 10.sp, color = c.secondaryLabel, fontWeight = FontWeight.Medium)
    Canvas(modifier) {
        val r = size.minDimension / 2f - 6f
        val ctr = Offset(size.width / 2f, size.height / 2f)
        drawCircle(c.cardRaised, r, ctr)
        drawCircle(c.separator, r, ctr, style = Stroke(2f))
        val start = 135f
        val sweep = 270f
        val majors = 10
        for (i in 0..majors * 5) {
            val a = toRadians((start + sweep * i / (majors * 5)).toDouble())
            val major = i % 5 == 0
            val len = if (major) r * 0.12f else r * 0.06f
            drawLine(
                if (major) c.label else c.tertiaryLabel,
                Offset(ctr.x + (r - 4f) * cos(a).toFloat(), ctr.y + (r - 4f) * sin(a).toFloat()),
                Offset(ctr.x + (r - 4f - len) * cos(a).toFloat(), ctr.y + (r - 4f - len) * sin(a).toFloat()),
                if (major) 2.5f else 1.2f,
            )
            if (major) {
                val lp = Offset(ctr.x + (r * 0.74f) * cos(a).toFloat(), ctr.y + (r * 0.74f) * sin(a).toFloat())
                text(m, fmt(maxVal * i / (majors * 5), 0), lp, style, center = true)
            }
        }
        markers.forEachIndexed { i, mk ->
            if (mk.value == null) return@forEachIndexed
            val a = toRadians((start + sweep * anims[i] * intro.value).toDouble())
            val isSel = i == selected
            val len = if (isSel) r * 0.86f else r * 0.62f
            val tip = Offset(ctr.x + len * cos(a).toFloat(), ctr.y + len * sin(a).toFloat())
            drawLine(mk.color.copy(alpha = if (isSel) 1f else 0.75f), ctr, tip, if (isSel) 6f else 3.5f, cap = StrokeCap.Round)
            val outer = Offset(ctr.x + (r - 2f) * cos(a).toFloat(), ctr.y + (r - 2f) * sin(a).toFloat())
            drawCircle(mk.color, if (isSel) 6f else 4f, outer)
        }
        drawCircle(c.label, 9f, ctr)
        drawCircle(c.card, 4f, ctr)
        text(m, "klbs", Offset(ctr.x, ctr.y + r * 0.42f), style, center = true)
    }
}

// ------------------------------------------------------------------ pump animation

/**
 * Animated pump fluid end: one cylinder per piston, phased evenly, running at the given SPM.
 * Double-acting pumps show fluid on both sides of the piston.
 */
@Composable
fun PumpAnimation(pump: Pump, spm: Double, tint: Color, modifier: Modifier = Modifier) {
    val c = Theme.colors
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spm) {
        motionFrames { seconds -> phase += seconds * (spm.toFloat().coerceIn(0f, 240f) / 60f) * (2 * PI).toFloat() }
    }
    val n = pump.pistons.coerceIn(1, 8)
    Canvas(modifier) {
        val gap = size.width * 0.04f
        val cw = (size.width - gap * (n + 1)) / n
        val manifoldH = size.height * 0.12f
        val bodyTop = manifoldH + 10f
        val bodyH = size.height - bodyTop - 26f
        // discharge manifold
        drawRoundRect(c.steel.copy(alpha = 0.5f), Offset(0f, 0f), Size(size.width, manifoldH), CornerRadius(manifoldH / 2))
        val flowX = ((phase / (2 * PI).toFloat()) % 1f) * size.width
        for (k in 0 until 6) {
            val x = (flowX + k * size.width / 6) % size.width
            drawCircle(tint.copy(alpha = 0.9f), manifoldH * 0.22f, Offset(x, manifoldH / 2))
        }
        for (i in 0 until n) {
            val x = gap + i * (cw + gap)
            val pos = (sin(phase + i * 2 * PI.toFloat() / n) + 1f) / 2f // 0 = top, 1 = bottom
            val stroke = bodyH * 0.42f
            val pistonH = bodyH * 0.16f
            val pistonY = bodyTop + 6f + pos * stroke
            // liner
            drawRoundRect(c.fill, Offset(x, bodyTop), Size(cw, bodyH * 0.65f), CornerRadius(8f))
            // fluid chamber above the piston
            drawRoundRect(
                tint.copy(alpha = 0.75f),
                Offset(x + 3f, bodyTop + 3f), Size(cw - 6f, max(0f, pistonY - bodyTop - 3f)), CornerRadius(6f),
            )
            if (pump.action == PumpAction.DOUBLE) {
                val below = pistonY + pistonH
                val end = bodyTop + bodyH * 0.65f - 3f
                drawRoundRect(tint.copy(alpha = 0.45f), Offset(x + 3f, below), Size(cw - 6f, max(0f, end - below)), CornerRadius(6f))
            }
            // piston + rod
            drawRoundRect(c.steel, Offset(x + 2f, pistonY), Size(cw - 4f, pistonH), CornerRadius(4f))
            val rodW = cw * 0.18f
            drawRect(c.steel.copy(alpha = 0.8f), Offset(x + cw / 2 - rodW / 2, pistonY + pistonH), Size(rodW, size.height - (pistonY + pistonH) - 14f))
            // crank pin
            val crankY = size.height - 12f
            drawCircle(c.secondaryLabel, 6f, Offset(x + cw / 2 + cos(phase + i * 2 * PI.toFloat() / n) * cw * 0.18f, crankY))
        }
        drawLine(c.separator, Offset(0f, size.height - 12f), Offset(size.width, size.height - 12f), 2f)
    }
}

// ------------------------------------------------------------------ survey triangle

@Composable
fun SurveyTriangle(incDeg: Double, tint: Color, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val inc by animateFloatAsState(incDeg.toFloat().coerceIn(0f, 89f), spring(dampingRatio = 0.6f, stiffness = 120f), label = "inc")
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 11.sp, color = c.secondaryLabel, fontWeight = FontWeight.Medium)
    Canvas(modifier) {
        val origin = Offset(size.width * 0.28f, 16f)
        val len = min(size.height - 40f, size.width * 0.9f)
        val a = toRadians(inc.toDouble())
        val end = Offset(origin.x + (len * sin(a)).toFloat(), origin.y + (len * cos(a)).toFloat())
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        drawLine(c.secondaryLabel, origin, Offset(origin.x, end.y), 2f, pathEffect = dash)
        drawLine(c.secondaryLabel, Offset(origin.x, end.y), end, 2f, pathEffect = dash)
        drawLine(tint, origin, end, 6f, cap = StrokeCap.Round)
        drawArc(tint.copy(alpha = 0.5f), 90f - inc, inc, true, Offset(origin.x - 40f, origin.y - 40f), Size(80f, 80f))
        drawCircle(tint, 7f, origin)
        drawCircle(tint, 7f, end)
        text(m, "ΔTVD", Offset(origin.x - 8f, (origin.y + end.y) / 2), style, right = true)
        text(m, "ΔMD", Offset((origin.x + end.x) / 2 + 12f, (origin.y + end.y) / 2 - 6f), style.copy(color = tint, fontWeight = FontWeight.Bold))
        text(m, "θ " + fmt(inc.toDouble(), 1) + "°", Offset(origin.x + 10f, origin.y + 56f), style)
    }
}

// ------------------------------------------------------------------ BHA strip

/** Horizontal strip of the drill string; the top (auto) component is compressed so the BHA is legible. */
@Composable
fun StringStrip(rows: List<StringRow>, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 10.sp, color = c.card, fontWeight = FontWeight.Bold)
    Box(modifier) {
        Canvas(Modifier.fillMaxWidth().matchParentSize()) {
            val live = rows.filter { it.length > 0 }
            if (live.isEmpty()) return@Canvas
            val pipe = live.first()
            val rest = live.drop(1)
            val restLen = rest.sumOf { it.length }.coerceAtLeast(1.0)
            val pipeW = size.width * if (rest.isEmpty()) 1f else 0.22f
            val gap = 3f
            val maxOd = live.maxOf { it.tubular.od }
            fun hFor(od: Double) = (size.height * (0.45 + 0.55 * od / maxOd)).toFloat()
            var x = 0f
            val totalW = size.width * grow.value
            fun seg(r: StringRow, w: Float) {
                if (x >= totalW) return
                val ww = min(w, totalW - x)
                val hh = hFor(r.tubular.od)
                val col = tubularColor(r.tubular.type, c)
                drawRoundRect(
                    col,
                    Offset(x, (size.height - hh) / 2), Size(max(1f, ww - gap), hh), CornerRadius(5f),
                )
                if (ww > 34f) {
                    val l = m.measure(r.tubular.type.label.take(6), style)
                    if (l.size.width < ww - gap - 4) drawText(l, topLeft = Offset(x + (ww - gap - l.size.width) / 2, (size.height - l.size.height) / 2))
                }
                x += w
            }
            seg(pipe, pipeW)
            if (rest.isNotEmpty()) {
                val w = size.width - pipeW
                rest.forEach { seg(it, (w * it.length / restLen).toFloat()) }
            }
        }
    }
}

@Composable
fun LegendDot(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawCircle(color, size.minDimension / 2) }
}

// ------------------------------------------------------------------ generic line chart

data class ChartSeries(val label: String, val points: List<Pair<Double, Double>>, val color: Color)

/** Where a chart of these points puts a value on a canvas of this size. */
private class ChartScale(private val all: List<Pair<Double, Double>>, width: Float, height: Float) {
    val left = 52f
    val bottom = height - 22f
    val right = width - 10f
    val top = 8f
    val xMin = min(0.0, all.minOf { it.first })
    val yMin = min(0.0, all.minOf { it.second })
    val xMax = xMin + niceMax((all.maxOf { it.first } - xMin).coerceAtLeast(1e-9))
    val yMax = yMin + niceMax((all.maxOf { it.second } - yMin).coerceAtLeast(1e-9))
    fun px(x: Double) = left + (((x - xMin) / (xMax - xMin)) * (right - left)).toFloat()
    fun py(y: Double) = bottom - (((y - yMin) / (yMax - yMin)) * (bottom - top)).toFloat()

    /** The x of the point drawn nearest to a touch at [at]: always a point of the data, never one between two. */
    fun nearestX(at: Float): Double? = all.minByOrNull { abs(px(it.first) - at) }?.first
}

/**
 * Lines through (x, y) points on shared axes that start at the data's minimum and end on round numbers. With
 * [onMark], a tap or a sideways drag reports the x of the nearest point; [marked] is the x to mark, with a line
 * down the chart and a dot on each series that has a point there.
 */
@Composable
fun LineChart(series: List<ChartSeries>, modifier: Modifier = Modifier, marked: Double? = null, onMark: ((Double) -> Unit)? = null) {
    val c = Theme.colors
    val m = rememberTextMeasurer()
    val style = AppType.numberBody.copy(lineHeight = TextUnit.Unspecified, fontSize = 10.sp, color = c.secondaryLabel)
    val all = series.flatMap { it.points }
    val mark by rememberUpdatedState(onMark)
    val touch = if (onMark == null || all.size < 2) Modifier else Modifier
        .pointerInput(all) {
            detectTapGestures { at -> ChartScale(all, size.width.toFloat(), size.height.toFloat()).nearestX(at.x)?.let { x -> mark?.invoke(x) } }
        }
        // Sideways only, so a swipe up or down over the chart still scrolls the page.
        .pointerInput(all) {
            detectHorizontalDragGestures(
                onDragStart = { at -> ChartScale(all, size.width.toFloat(), size.height.toFloat()).nearestX(at.x)?.let { x -> mark?.invoke(x) } },
            ) { change, _ ->
                change.consume()
                ChartScale(all, size.width.toFloat(), size.height.toFloat()).nearestX(change.position.x)?.let { x -> mark?.invoke(x) }
            }
        }
    Canvas(modifier.then(touch)) {
        if (all.size < 2) return@Canvas
        val s = ChartScale(all, size.width, size.height)
        fun tick(v: Double) = fmt(v, if (abs(v) < 10 && v != kotlin.math.floor(v)) 1 else 0)
        for (i in 0..4) {
            val y = s.yMin + (s.yMax - s.yMin) * i / 4
            drawLine(c.separator, Offset(s.left, s.py(y)), Offset(s.right, s.py(y)), 1f)
            text(m, tick(y), Offset(s.left - 6f, s.py(y)), style, right = true)
            val x = s.xMin + (s.xMax - s.xMin) * i / 4
            text(m, tick(x), Offset(s.px(x), s.bottom + 12f), style, center = true)
        }
        if (marked != null && marked >= s.xMin && marked <= s.xMax) {
            drawLine(c.label.copy(alpha = 0.4f), Offset(s.px(marked), s.top), Offset(s.px(marked), s.bottom), 1.dp.toPx())
        }
        series.forEach { line ->
            if (line.points.size < 2) return@forEach
            val path = Path()
            line.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(s.px(x), s.py(y)) else path.lineTo(s.px(x), s.py(y)) }
            drawPath(path, line.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            if (line.points.size <= 40) line.points.forEach { (x, y) -> drawCircle(line.color, 3.dp.toPx(), Offset(s.px(x), s.py(y))) }
        }
        if (marked != null) {
            series.forEach { line ->
                line.points.firstOrNull { it.first == marked }?.let { (x, y) ->
                    drawCircle(c.card, 7.dp.toPx(), Offset(s.px(x), s.py(y)))
                    drawCircle(line.color, 5.dp.toPx(), Offset(s.px(x), s.py(y)))
                }
            }
        }
    }
}
