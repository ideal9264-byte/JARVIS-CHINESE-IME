package com.jarvis.ime

import kotlin.math.abs
import kotlin.math.hypot

/** One pen-down to pen-up trace, reduced to one Rime five-stroke code.
 * Coordinates stay local to this gesture. Down and right are positive.
 */
internal object StrokeShape {
    data class Point(val x: Float, val y: Float)

    fun classify(trace: List<Point>, dotRadius: Float): Char? {
        if (trace.isEmpty()) return null
        val a = trace.first()
        val b = trace.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val chord = hypot(dx, dy)
        var radius = 0f
        var deviation = 0f
        for (p in trace) {
            val x = p.x - a.x
            val y = p.y - a.y
            radius = maxOf(radius, hypot(x, y))
            deviation = maxOf(deviation, abs(dx * y - dy * x))
        }
        if (radius < dotRadius) return 'n'
        // Curves with a pronounced change of direction, hooks and folds.
        if (chord < radius * .65f || deviation > chord * maxOf(dotRadius * .65f, chord * .20f)) return 'z'
        if (abs(dy) <= abs(dx) * .42f || dx > 0f && dy < 0f && -dy < dx * 1.3f) return 'h'
        if (abs(dx) <= abs(dy) * .26f) return 's'
        return if (dx * dy < 0f) 'p' else 'n'
    }
}
