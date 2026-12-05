package com.drillcalc.core.spec

import com.drillcalc.core.Lock
import com.drillcalc.core.resourceText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A figure the workbook's author drew on a sheet out of lines, boxes and letters (the flange slide rule's
 * cross-section, with a letter on each dimension). It is exported from the workbook by tools/workbook/figures.py and
 * drawn as it is: nothing is added, moved or renamed. Coordinates are in the sheet's pixels, [width] by [height];
 * colours are the sheet's, as six hex digits.
 */
@Serializable
data class Figure(
    val width: Double,
    val height: Double,
    val lines: List<FigureLine> = emptyList(),
    val boxes: List<FigureBox> = emptyList(),
    /** For each letter the sheet repeats beside a value: the sheet row that value is on. */
    val keys: Map<String, Int> = emptyMap(),
) {
    /** The letters and words the figure carries, in the order drawn. */
    val labels: List<String> get() = boxes.mapNotNull { it.text }
}

/** [start] and [end] say which ends carry an arrowhead (a dimension line has both). [z] is its place in the drawing order. */
@Serializable
data class FigureLine(
    val z: Int,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val color: String,
    val dash: Boolean = false,
    val start: Boolean = false,
    val end: Boolean = false,
)

/**
 * A rectangle, filled, outlined or both; with [text] it is a label, written inside it. [z] is its place in the drawing
 * order: a box filled with the sheet's white covers the lines drawn before it.
 */
@Serializable
data class FigureBox(
    val z: Int,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val fill: String? = null,
    val stroke: String? = null,
    val text: String? = null,
)

object Figures {
    private val json = Json { ignoreUnknownKeys = false }
    private val loaded = HashMap<String, Figure?>()
    private val lock = Lock()

    /** The bundled figure of that name (a spec's id), or null when there is none. */
    fun byName(name: String): Figure? = lock.withLock {
        loaded.getOrPut(name) {
            resourceText("com/drillcalc/core/figures/$name.json")?.let { json.decodeFromString(Figure.serializer(), it) }
        }
    }
}
