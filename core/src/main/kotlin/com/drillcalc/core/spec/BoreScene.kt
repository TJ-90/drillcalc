package com.drillcalc.core.spec

/**
 * What a [Bore] drawing shows, in depths that grow downward: the stretch of hole from [from] to [to], the casing
 * already in the hole down to [shoe], the [string] run in it and the [fluids] standing in it. Every depth is a
 * number the sheet gives; only the stretch drawn is chosen here.
 */
data class BoreScene(
    val from: Double,
    val to: Double,
    val bottom: Double,
    val shoe: Mark?,
    val string: Pipe?,
    val fluids: List<Fluid>,
    val marks: List<Mark>,
    val unit: String,
) {
    data class Mark(val label: String, val depth: Double)

    /** [top] is 0 for a string that reaches surface. */
    data class Pipe(val label: String, val top: Double, val bottom: Double)

    /** [length] is set when the sheet gives the fluid's height and not the depth of its top. */
    data class Fluid(val label: String, val kind: FluidKind, val where: FluidWhere, val top: Double, val bottom: Double, val length: Double?, val callout: Boolean)

    /** A number the drawing names beside the hole: [value] is the sheet's, [at] the depth it is drawn beside. */
    data class Callout(val label: String, val value: Double, val at: Double)

    /** A shoe deeper than the hole drawn (a tieback run inside the casing) is below the view: the drawing is all casing. */
    val shoeInView: Boolean get() = shoe != null && shoe.depth in from..to && shoe.depth <= bottom

    /** Where [depth] falls in the drawing: 0 at its top edge, 1 at its bottom edge. */
    fun at(depth: Double): Float = ((depth - from) / (to - from)).toFloat().coerceIn(0f, 1f)

    /**
     * What is named beside the hole, top down: the shoe when it is in view, each mark, and each fluid's top (or
     * its height, where that is what the sheet gives). Two names for one depth are both kept; the drawing spaces them.
     */
    val callouts: List<Callout>
        get() = (
            listOfNotNull(shoe?.takeIf { shoeInView }?.let { Callout(it.label, it.depth, it.depth) }) +
                marks.map { Callout(it.label, it.depth, it.depth) } +
                fluids.filter { it.callout }.map { f ->
                    if (f.length != null) Callout("${f.label} height", f.length, f.top) else Callout("Top of ${midSentence(f.label)}", f.top, f.top)
                }
            ).sortedBy { it.at }

    companion object {
        /** A label as it reads after other words: "Lead slurry" loses its capital, "LCM pill" keeps its own. */
        private fun midSentence(label: String): String =
            if (label.length > 1 && label[1].isLowerCase()) label.replaceFirstChar(Char::lowercase) else label

        /**
         * The scene for these depths, or null when there is nothing to draw: no bottom, or no fluid with a height.
         * A fluid or mark whose depth is missing, negative or below [bottom] is left out; the rest is still drawn.
         */
        fun of(bottom: Double?, shoe: Mark?, string: Pipe?, fluids: List<Fluid>, marks: List<Mark>, unit: String, fromShoe: Boolean = false): BoreScene? {
            if (bottom == null || !bottom.isFinite() || bottom <= 0) return null
            fun ok(depth: Double) = depth.isFinite() && depth >= 0 && depth <= bottom
            val shown = fluids.filter { ok(it.top) && ok(it.bottom) && it.top < it.bottom }
            if (shown.isEmpty()) return null
            val pipe = string?.takeIf { ok(it.top) && ok(it.bottom) && it.top < it.bottom }
            val named = marks.filter { ok(it.depth) }
            // A shoe depth of 0 is how a sheet says there is no casing above.
            val casing = shoe?.takeIf { it.depth.isFinite() && it.depth > 0 }
            // The stretch that holds everything named, with room above it; a shoe a little higher is worth the room.
            val highest = (shown.map { it.top } + named.map { it.depth } + listOfNotNull(pipe?.top?.takeIf { it > 0 })).min()
            val span = bottom - highest
            var from = highest - 0.22 * span
            if (casing != null && casing.depth < from && casing.depth >= highest - 1.2 * span) from = casing.depth - 0.12 * span
            // Asked to start at the shoe: the whole open hole is drawn, and the fluids take the share of it they have.
            if (casing != null && fromShoe && casing.depth < from) from = casing.depth - 0.08 * (bottom - casing.depth)
            from = from.coerceAtLeast(0.0)
            // Room under the hole's bottom: a share of what is drawn above it, so the bottom never sits on the edge.
            return BoreScene(from, bottom + 0.06 * maxOf(span, (bottom - from) * 0.7), bottom, casing, pipe, shown, named, unit)
        }
    }
}
