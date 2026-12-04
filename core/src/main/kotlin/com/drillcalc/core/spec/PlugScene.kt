package com.drillcalc.core.spec

/**
 * What a [Plug] drawing shows, in depths that grow downward: the stretch of hole from [from] to [to] around a cement
 * plug whose base is at [bottom]. With the pipe in, the cement stands at [topPipeIn]; once the pipe is pulled it
 * settles to [top], lower because the steel no longer takes up room. The casing ends at [shoe], which may lie above
 * or below the stretch drawn.
 */
data class PlugScene(
    val shoe: Double,
    val bottom: Double,
    val top: Double,
    val topPipeIn: Double,
    val from: Double,
    val to: Double,
) {
    enum class Position { OPEN_HOLE, ACROSS_SHOE, CASED_HOLE }

    /** Where the settled plug sits against the casing shoe. */
    val position: Position
        get() = when {
            top >= shoe -> Position.OPEN_HOLE
            bottom <= shoe -> Position.CASED_HOLE
            else -> Position.ACROSS_SHOE
        }

    val shoeInView: Boolean get() = shoe in from..to

    /** Where [depth] falls in the drawing: 0 at its top edge, 1 at its bottom edge. */
    fun at(depth: Double): Float = ((depth - from) / (to - from)).toFloat().coerceIn(0f, 1f)

    /**
     * The job at [progress]. From 0 to 1 the cement is pumped: the pipe stays at the plug's base and the cement
     * rises to its balanced height. From 1 to 2 the pipe is pulled out of the drawing and the cement falls with it,
     * reaching its settled top as the end of the pipe clears it.
     */
    fun frame(progress: Float): Frame {
        val p = progress.coerceIn(0f, 2f).toDouble()
        if (p <= 1.0) return Frame(cementTop = bottom - (bottom - topPipeIn) * p, pipeEnd = bottom, settled = false)
        val pipeEnd = bottom - (bottom - pipeOut) * (p - 1.0)
        if (pipeEnd <= top) return Frame(cementTop = top, pipeEnd = pipeEnd, settled = true)
        val cleared = (bottom - pipeEnd) / (bottom - top)
        return Frame(cementTop = (topPipeIn + (top - topPipeIn) * cleared).coerceAtMost(top), pipeEnd = pipeEnd, settled = false)
    }

    /** Where the end of the pipe is once it has left the drawing. */
    private val pipeOut: Double get() = from - (to - from) * 0.1

    /** [settled] once the end of the pipe has cleared the cement, which then stands at the plug's top. */
    data class Frame(val cementTop: Double, val pipeEnd: Double, val settled: Boolean)

    companion object {
        /**
         * The scene for these depths, or null when they do not describe a plug: one is missing, the plug has no
         * height, or the cement would stand lower with the pipe in than without it.
         */
        fun of(shoe: Double?, bottom: Double?, top: Double?, topPipeIn: Double?): PlugScene? {
            if (shoe == null || bottom == null || top == null || topPipeIn == null) return null
            if (!listOf(shoe, bottom, top, topPipeIn).all { it.isFinite() && it >= 0 }) return null
            if (top >= bottom || topPipeIn > top) return null
            val height = bottom - topPipeIn
            var from = topPipeIn - 0.7 * height
            var to = bottom + 0.35 * height
            // A shoe a little outside the plug is worth the room; one far away would shrink the plug to a line.
            if (shoe < from && shoe >= topPipeIn - 2.5 * height) from = shoe - 0.3 * height
            if (shoe > to && shoe <= bottom + 2.0 * height) to = shoe + 0.3 * height
            return PlugScene(shoe, bottom, top, topPipeIn, from.coerceAtLeast(0.0), to)
        }
    }
}
