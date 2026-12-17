package com.example.poolaimoverlay

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Minimal 2D vector. Pure Kotlin so the engine can be unit-tested on the JVM. */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(k: Double) = Vec2(x * k, y * k)
    infix fun dot(o: Vec2) = x * o.x + y * o.y
    val length: Double get() = hypot(x, y)

    fun normalized(): Vec2 {
        val l = length
        return if (l < 1e-12) Vec2(0.0, 0.0) else Vec2(x / l, y / l)
    }
}

/** Playing surface = inner cushion edges, in the same coordinate space as the balls. */
data class TableBounds(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val diagonal: Double get() = hypot(width, height)
    fun inset(d: Double) = TableBounds(left + d, top + d, right - d, bottom - d)
}

/**
 * One shot to predict. [balls] are the OBJECT balls only (do not include the cue ball).
 * [angleRad] uses screen coordinates: 0 = +x (right), PI/2 = +y (down).
 */
data class ShotInput(
    val table: TableBounds,
    val radius: Double,
    val cueBall: Vec2,
    val angleRad: Double,
    val balls: List<Vec2>
)

/**
 * Result of a prediction. All paths are polylines of ball CENTRES.
 *
 * - [aimPath]: cue ball centre from its start to the Ghost Ball (hit) or along cushion bounces (miss).
 * - [ghostBall]: cue ball centre at the moment of contact, null on a miss.
 * - [objectPath]: target ball path after impact, including cushion rebounds.
 * - [cuePath]: cue ball tangent (90-degree rule, no spin) path after impact, including rebounds.
 */
data class ShotPrediction(
    val aimPath: List<Vec2>,
    val hit: Boolean,
    val ghostBall: Vec2?,
    val targetBall: Vec2?,
    val targetIndex: Int,
    val objectPath: List<Vec2>,
    val cuePath: List<Vec2>
)

object PhysicsEngine {

    const val MAX_AIM_BOUNCES = 3
    const val MAX_OBJECT_BOUNCES = 3
    const val MAX_CUE_BOUNCES = 2

    private const val EPS = 1e-9

    fun predict(input: ShotInput): ShotPrediction {
        val r = input.radius
        val bounds = input.table.inset(r) // legal region for ball centres
        if (r <= 0.0 || bounds.width <= 0.0 || bounds.height <= 0.0) {
            return ShotPrediction(listOf(input.cueBall), false, null, null, -1, emptyList(), emptyList())
        }

        val start = Vec2(
            input.cueBall.x.coerceIn(bounds.left, bounds.right),
            input.cueBall.y.coerceIn(bounds.top, bounds.bottom)
        )
        val dir = Vec2(cos(input.angleRad), sin(input.angleRad))
        val maxLen = input.table.diagonal * 4.0

        val aim = traceAim(start, dir, bounds, r, input.balls, MAX_AIM_BOUNCES, maxLen)

        val ghost = aim.ghost
        if (ghost == null || aim.ballIndex < 0) {
            return ShotPrediction(aim.points, false, null, null, -1, emptyList(), emptyList())
        }

        val target = input.balls[aim.ballIndex]
        // Line of centres at contact: the object ball leaves along it.
        val n = (target - ghost).normalized()
        val reboundLen = input.table.diagonal * 1.5

        val objectPath = traceRebounds(target, n, bounds, MAX_OBJECT_BOUNCES, reboundLen)

        // Equal masses, no spin, no friction: cue ball leaves along the tangent (90-degree rule).
        val tangent = aim.dirAtHit - n * (aim.dirAtHit dot n)
        val cuePath = if (tangent.length < 1e-6) {
            emptyList() // dead-straight hit: cue ball stops
        } else {
            traceRebounds(ghost, tangent.normalized(), bounds, MAX_CUE_BOUNCES, reboundLen)
        }

        return ShotPrediction(aim.points, true, ghost, target, aim.ballIndex, objectPath, cuePath)
    }

    // ---------------------------------------------------------------- internals

    private class AimTrace(
        val points: List<Vec2>,
        val ghost: Vec2?,
        val ballIndex: Int,
        val dirAtHit: Vec2
    )

    private class WallHit(val t: Double, val flipX: Boolean, val flipY: Boolean)

    /** Ray from the cue ball; stops at the first object ball (Ghost Ball) or bounces off cushions. */
    private fun traceAim(
        start: Vec2,
        dir0: Vec2,
        bounds: TableBounds,
        r: Double,
        balls: List<Vec2>,
        maxBounces: Int,
        maxLength: Double
    ): AimTrace {
        val pts = arrayListOf(start)
        var pos = start
        var dir = dir0
        var remaining = maxLength
        var bounces = 0

        while (remaining > EPS) {
            val wall = wallHit(pos, dir, bounds)

            var tBall = Double.POSITIVE_INFINITY
            var idx = -1
            for (i in balls.indices) {
                val t = rayCircleHit(pos, dir, balls[i], 2.0 * r)
                if (t != null && t < tBall) {
                    tBall = t
                    idx = i
                }
            }

            if (idx >= 0 && tBall <= wall.t && tBall <= remaining) {
                val ghost = pos + dir * tBall
                pts.add(ghost)
                return AimTrace(pts, ghost, idx, dir)
            }

            if (wall.t.isInfinite()) break
            val step = min(wall.t, remaining)
            pos += dir * step
            pts.add(pos)
            remaining -= step

            if (step < wall.t - EPS) break // ran out of length before reaching the cushion
            if (bounces >= maxBounces) break
            dir = Vec2(if (wall.flipX) -dir.x else dir.x, if (wall.flipY) -dir.y else dir.y)
            bounces++
        }
        return AimTrace(pts, null, -1, dir)
    }

    /** Post-impact travel: straight line with cushion rebounds, no other balls considered. */
    private fun traceRebounds(
        start: Vec2,
        dir0: Vec2,
        bounds: TableBounds,
        maxBounces: Int,
        maxLength: Double
    ): List<Vec2> {
        val s = Vec2(start.x.coerceIn(bounds.left, bounds.right), start.y.coerceIn(bounds.top, bounds.bottom))
        val pts = arrayListOf(s)
        var pos = s
        var dir = dir0
        var remaining = maxLength
        var bounces = 0

        while (remaining > EPS) {
            val wall = wallHit(pos, dir, bounds)
            if (wall.t.isInfinite()) break
            val step = min(wall.t, remaining)
            pos += dir * step
            pts.add(pos)
            remaining -= step
            if (step < wall.t - EPS) break
            if (bounces >= maxBounces) break
            dir = Vec2(if (wall.flipX) -dir.x else dir.x, if (wall.flipY) -dir.y else dir.y)
            bounces++
        }
        return pts
    }

    /** Distance along [dir] to the cushion limits of [b] and which axes flip (both at a corner). */
    private fun wallHit(pos: Vec2, dir: Vec2, b: TableBounds): WallHit {
        val tx = when {
            dir.x > EPS -> (b.right - pos.x) / dir.x
            dir.x < -EPS -> (b.left - pos.x) / dir.x
            else -> Double.POSITIVE_INFINITY
        }
        val ty = when {
            dir.y > EPS -> (b.bottom - pos.y) / dir.y
            dir.y < -EPS -> (b.top - pos.y) / dir.y
            else -> Double.POSITIVE_INFINITY
        }
        val t = max(0.0, min(tx, ty))
        return WallHit(t, tx <= t + 1e-7, ty <= t + 1e-7)
    }

    /**
     * Ray vs circle of radius [reach] (= 2 * ballRadius) centred on the target.
     * Returns the distance along [dir] at which the cue centre first touches it, or null.
     */
    private fun rayCircleHit(origin: Vec2, dir: Vec2, center: Vec2, reach: Double): Double? {
        val f = center - origin
        val proj = f dot dir
        if (proj <= 0.0) return null
        val perp2 = (f dot f) - proj * proj
        val reach2 = reach * reach
        if (perp2 > reach2) return null
        val t = proj - sqrt(reach2 - perp2)
        return max(t, 0.0)
    }

    @Suppress("unused")
    private fun nearlyEqual(a: Double, b: Double) = abs(a - b) < 1e-6
}
