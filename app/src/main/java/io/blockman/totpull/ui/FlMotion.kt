package io.blockman.totpull.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Closed-form analytical spring ODE solver matching FlClash `prism_ui` (`_SheetSpring` /
 * Flutter `SpringSimulation`) across underdamped, critically damped, and overdamped regimes.
 */
class AnalyticalSpring(
    val mass: Float = 1f,
    val stiffness: Float,
    val dampingRatio: Float,
    val from: Float = 0f,
    val to: Float = 1f,
    val initialVelocity: Float = 0f,
    val distanceTolerance: Float = 1e-3f,
    val velocityTolerance: Float = 1e-3f * sqrt(max(1e-6f, stiffness / max(1e-6f, mass)))
) {
    private val m = max(1e-6f, mass)
    private val k = max(1e-6f, stiffness)
    private val zeta = max(0f, dampingRatio)
    private val omega = sqrt(k / m)

    val damping: Float = 2f * zeta * sqrt(m * k)

    private val x0 = from - to
    private val v0 = initialVelocity

    private val mode: Int = when {
        zeta < 1f - 1e-5f -> MODE_UNDERDAMPED
        zeta > 1f + 1e-5f -> MODE_OVERDAMPED
        else -> MODE_CRITICAL
    }

    private val decayRate = zeta * omega
    private val omegaD = if (mode == MODE_UNDERDAMPED) {
        omega * sqrt(max(0f, 1f - zeta * zeta))
    } else {
        0f
    }
    private val gamma = if (mode == MODE_OVERDAMPED) {
        omega * sqrt(max(0f, zeta * zeta - 1f))
    } else {
        0f
    }

    private val r1 = -decayRate + gamma
    private val r2 = -decayRate - gamma

    private val c1: Float
    private val c2: Float

    init {
        when (mode) {
            MODE_UNDERDAMPED -> {
                c1 = x0
                c2 = if (omegaD > 1e-6f) (v0 + decayRate * x0) / omegaD else 0f
            }
            MODE_CRITICAL -> {
                c1 = x0
                c2 = v0 + omega * x0
            }
            else -> {
                val denom = max(1e-6f, 2f * gamma)
                c1 = (v0 - r2 * x0) / denom
                c2 = x0 - c1
            }
        }
    }

    private fun offset(t: Float): Float {
        return when (mode) {
            MODE_UNDERDAMPED -> {
                val decay = exp((-decayRate * t).toDouble()).toFloat()
                val angle = (omegaD * t).toDouble()
                decay * (c1 * cos(angle).toFloat() + c2 * sin(angle).toFloat())
            }
            MODE_CRITICAL -> {
                val decay = exp((-omega * t).toDouble()).toFloat()
                (c1 + c2 * t) * decay
            }
            else -> {
                val e1 = exp((r1 * t).toDouble()).toFloat()
                val e2 = exp((r2 * t).toDouble()).toFloat()
                c1 * e1 + c2 * e2
            }
        }
    }

    fun dx(timeSeconds: Float): Float {
        if (timeSeconds <= 0f) return initialVelocity
        val t = timeSeconds
        return when (mode) {
            MODE_UNDERDAMPED -> {
                val decay = exp((-decayRate * t).toDouble()).toFloat()
                val angle = (omegaD * t).toDouble()
                val cosA = cos(angle).toFloat()
                val sinA = sin(angle).toFloat()
                decay * ((c2 * omegaD - decayRate * c1) * cosA - (c1 * omegaD + decayRate * c2) * sinA)
            }
            MODE_CRITICAL -> {
                val decay = exp((-omega * t).toDouble()).toFloat()
                (v0 - omega * c2 * t) * decay
            }
            else -> {
                val e1 = exp((r1 * t).toDouble()).toFloat()
                val e2 = exp((r2 * t).toDouble()).toFloat()
                c1 * r1 * e1 + c2 * r2 * e2
            }
        }
    }

    fun isDone(timeSeconds: Float): Boolean {
        if (timeSeconds <= 0f) return false
        return abs(offset(timeSeconds)) < distanceTolerance &&
            abs(dx(timeSeconds)) < velocityTolerance
    }

    fun x(timeSeconds: Float): Float {
        if (timeSeconds <= 0f) return from
        if (isDone(timeSeconds)) return to
        return to + offset(timeSeconds)
    }

    companion object {
        private const val MODE_UNDERDAMPED = 0
        private const val MODE_CRITICAL = 1
        private const val MODE_OVERDAMPED = 2
    }
}

/**
 * Retargetable continuous analytical spring preserving instantaneous velocity and acceleration
 * across per-frame pointer updates (1:1 port of `_Spring` in `prism_ui/lib/navigation_dock.dart`).
 */
class ContinuousSpring(
    initialValue: Float = 0f,
    private val defaultRest: Float = 1e-3f
) {
    var value: Float = initialValue
        private set

    var target: Float = initialValue
        private set

    private var sim: AnalyticalSpring? = null
    private var elapsed: Float = 0f

    val isActive: Boolean
        get() = sim != null

    val velocity: Float
        get() = sim?.dx(elapsed) ?: 0f

    val acceleration: Float
        get() {
            val s = sim ?: return 0f
            val v = s.dx(elapsed)
            return (s.stiffness * (target - value) - s.damping * v) / s.mass
        }

    fun springTo(
        newTarget: Float,
        stiffness: Float,
        dampingRatio: Float,
        mass: Float = 1f,
        rest: Float = defaultRest
    ) {
        val v = velocity
        val velTol = rest * sqrt(max(1e-6f, stiffness / max(1e-6f, mass)))
        if (abs(newTarget - value) < rest && abs(v) < velTol) {
            value = newTarget
            target = newTarget
            sim = null
            elapsed = 0f
            return
        }
        sim = AnalyticalSpring(
            mass = mass,
            stiffness = stiffness,
            dampingRatio = dampingRatio,
            from = value,
            to = newTarget,
            initialVelocity = v,
            distanceTolerance = rest,
            velocityTolerance = velTol
        )
        target = newTarget
        elapsed = 0f
    }

    fun jumpTo(newValue: Float) {
        sim = null
        elapsed = 0f
        value = newValue
        target = newValue
    }

    fun step(dtSeconds: Float): Boolean {
        val s = sim ?: return false
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        elapsed += dt
        if (s.isDone(elapsed)) {
            value = target
            sim = null
            elapsed = 0f
            return false
        }
        value = s.x(elapsed)
        return true
    }
}

/**
 * Exact `prism_ui/lib/motion.dart` `riseAndFall` impulse curve:
 * rises smoothly from 0 to peak 1.0 at `t == peak`, then decays exponentially with sharpness `fall`.
 */
fun riseAndFall(t: Float, peak: Float, fall: Float): Float {
    if (t <= 0f || peak <= 0f) return 0f
    val x = (t / peak).toDouble()
    if (x > 60.0) return 0f
    val f = fall.toDouble()
    return (x.pow(f) * exp(f * (1.0 - x))).toFloat()
}

/**
 * UIKit / `prism_ui` rubber-band damping past a boundary.
 */
fun rubberBand(overshoot: Float, limit: Float, coefficient: Float = 0.55f): Float {
    if (limit <= 0f || overshoot == 0f) return 0f
    val pull = 1f - 1f / (abs(overshoot) * coefficient / limit + 1f)
    return limit * pull * sign(overshoot)
}

/**
 * Hyperbolic saturation curve `tanh(value)` matching `_saturate` in `navigation_dock.dart`.
 */
fun saturateTanh(value: Float): Float {
    val clamped = value.coerceIn(-12f, 12f)
    return 1f - 2f / (exp(2f * clamped) + 1f)
}

fun flLerp(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

fun easeOutCubic(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    val inv = 1f - u
    return 1f - inv * inv * inv
}

fun easeInQuad(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    return u * u
}

fun easeInOutQuad(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    return if (u < 0.5f) 2f * u * u else 1f - (-2f * u + 2f).let { it * it } / 2f
}

/**
 * Standard CSS / Flutter `Curves.easeOutBack` (s = 1.70158).
 */
fun easeOutBack(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val x = u - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

/**
 * Evaluates a CSS/Flutter cubic-bezier easing curve `Cubic(x1, y1, x2, y2)` at `t in 0..1`.
 */
fun evalCubicBezier(t: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val targetX = t.coerceIn(0f, 1f)
    if (targetX <= 0f) return 0f
    if (targetX >= 1f) return 1f
    var lo = 0f
    var hi = 1f
    var u = targetX
    repeat(10) {
        val inv = 1f - u
        val bx = 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
        if (bx < targetX) lo = u else hi = u
        u = (lo + hi) * 0.5f
    }
    val inv = 1f - u
    return 3f * inv * inv * u * y1 + 3f * inv * u * u * y2 + u * u * u
}

/**
 * Exact `SpringCurve` from `prism_ui/lib/motion.dart`: plays an [AnalyticalSpring] over [seconds]
 * and blends out any residual so the normalized curve lands at exactly 1.0 when `t == 1f`.
 */
fun evalSpringCurve(spring: AnalyticalSpring, seconds: Float, t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    if (u <= 0f) return 0f
    if (u >= 1f) return 1f
    val residual = 1f - spring.x(seconds)
    return spring.x(u * seconds) + residual * u
}

// ---------------------------------------------------------------------------
// 2D Rounded-Rect SDF + Polynomial Smooth-Minimum + Marching-Squares Metaball Engine
// Ported from `prism_ui/lib/goo.dart`
// ---------------------------------------------------------------------------

/**
 * Signed distance from point `(px, py)` to rounded rectangle [rect] with corner radius [radius]
 * (`_roundedDistance` in `goo.dart`). Negative inside, 0 on boundary, positive outside.
 */
fun roundedRectSdf(rect: Rect, radius: Float, px: Float, py: Float): Float {
    val r = min(max(0f, radius), rect.minDimension * 0.5f)
    val cx = (rect.left + rect.right) * 0.5f
    val cy = (rect.top + rect.bottom) * 0.5f
    val qx = abs(px - cx) - rect.width * 0.5f + r
    val qy = abs(py - cy) - rect.height * 0.5f + r
    val ox = max(qx, 0f)
    val oy = max(qy, 0f)
    return hypot(ox, oy) + min(max(qx, qy), 0f) - r
}

/**
 * Polynomial smooth-minimum (`_smoothMin` in `goo.dart`).
 */
fun smin(d1: Float, d2: Float, blend: Float): Float {
    if (blend <= 1e-4f) return min(d1, d2)
    val h = (0.5f + 0.5f * (d2 - d1) / blend).coerceIn(0f, 1f)
    return (d2 + (d1 - d2) * h) - blend * h * (1f - h)
}

/**
 * How far inside [a] (rounded by [aRadius]) all corners of [b] lie past where [blend] still
 * swells [a]'s outline (`gooPairDepth` in `goo.dart`). `>= 0` means [b] is fully absorbed.
 */
fun gooPairDepth(a: Rect, aRadius: Float, b: Rect, blend: Float): Float {
    val d0 = roundedRectSdf(a, aRadius, b.left, b.top)
    val d1 = roundedRectSdf(a, aRadius, b.right, b.top)
    val d2 = roundedRectSdf(a, aRadius, b.left, b.bottom)
    val d3 = roundedRectSdf(a, aRadius, b.right, b.bottom)
    val outermost = max(max(d0, d1), max(d2, d3))
    return -outermost - blend
}

private class GooContourScratch(val cols: Int = 44, val rows: Int = 44) {
    val nodeCols = cols + 1
    val nodeRows = rows + 1
    val field = FloatArray(nodeCols * nodeRows)

    val hEdgeCount = (rows + 1) * cols
    val vEdgeCount = rows * (cols + 1)
    val totalEdges = hEdgeCount + vEdgeCount

    val nextEdge = IntArray(totalEdges) { -1 }
    val visited = BooleanArray(totalEdges)
    val activeEdges = IntArray(totalEdges)
    var activeCount = 0

    // Reusable per-loop refined vertex storage
    val loopX = FloatArray(totalEdges)
    val loopY = FloatArray(totalEdges)

    fun resetActive() {
        for (i in 0 until activeCount) {
            val id = activeEdges[i]
            nextEdge[id] = -1
            visited[id] = false
        }
        activeCount = 0
    }

    fun link(fromEdge: Int, toEdge: Int) {
        if (nextEdge[fromEdge] == -1) {
            activeEdges[activeCount++] = fromEdge
        }
        nextEdge[fromEdge] = toEdge
    }

    fun hEdgeId(cx: Int, cy: Int): Int = cy * cols + cx
    fun vEdgeId(cx: Int, cy: Int): Int = hEdgeCount + cy * (cols + 1) + cx
}

private val gooScratchLocal = object : ThreadLocal<GooContourScratch>() {
    override fun initialValue(): GooContourScratch = GooContourScratch(cols = 44, rows = 44)
}

private fun addRoundedRectToPath(path: Path, rect: Rect, radius: Float) {
    if (rect.width <= 0.1f || rect.height <= 0.1f) return
    val r = min(max(0f, radius), rect.minDimension * 0.5f)
    path.addRoundRect(
        RoundRect(
            left = rect.left,
            top = rect.top,
            right = rect.right,
            bottom = rect.bottom,
            cornerRadius = CornerRadius(r, r)
        )
    )
}

/**
 * Computes the 2D liquid metaball union outline of [platter] (rounded by [platterRadius]) and
 * [droplet] (rounded by [dropletRadius]) fused with smooth-minimum radius [blend].
 *
 * Uses fast-path exact rounded-rects when either shape absorbs the other, when [droplet] is empty,
 * or when separation exceeds `blend * 1.5f`. When close enough to flow together, traces the exact
 * `smin(d1, d2, blend) == 0` iso-contour with an allocation-free 44x44 marching-squares solver,
 * sub-pixel SDF gradient projection, and C1 midpoint-quadratic Bezier smoothing.
 */
fun gooPairOutline(
    platter: Rect,
    platterRadius: Float,
    droplet: Rect,
    dropletRadius: Float = droplet.minDimension / 2f,
    blend: Float,
    outPath: Path? = null
): Path {
    val path = outPath?.apply { reset() } ?: Path()
    path.fillType = PathFillType.NonZero

    val platterValid = !platter.isEmpty && platter.width > 0.5f && platter.height > 0.5f
    val dropletValid = !droplet.isEmpty && droplet.width > 0.5f && droplet.height > 0.5f

    if (!platterValid && !dropletValid) return path
    if (!dropletValid) {
        addRoundedRectToPath(path, platter, platterRadius)
        return path
    }
    if (!platterValid) {
        addRoundedRectToPath(path, droplet, dropletRadius)
        return path
    }

    val r1 = min(max(0f, platterRadius), platter.minDimension * 0.5f)
    val r2 = min(max(0f, dropletRadius), droplet.minDimension * 0.5f)

    if (blend <= 0.5f) {
        addRoundedRectToPath(path, platter, r1)
        addRoundedRectToPath(path, droplet, r2)
        return path
    }

    // Fast path: droplet fully absorbed inside platter beyond blend reach
    if (gooPairDepth(platter, r1, droplet, blend) >= 0f) {
        addRoundedRectToPath(path, platter, r1)
        return path
    }
    // Fast path: platter fully inside droplet beyond blend reach
    if (gooPairDepth(droplet, r2, platter, blend) >= 0f) {
        addRoundedRectToPath(path, droplet, r2)
        return path
    }

    // Fast path: far enough apart that smooth-minimum adds zero bridge
    val gapX = max(0f, max(platter.left - droplet.right, droplet.left - platter.right))
    val gapY = max(0f, max(platter.top - droplet.bottom, droplet.top - platter.bottom))
    if (hypot(gapX, gapY) >= blend * 1.5f) {
        addRoundedRectToPath(path, platter, r1)
        addRoundedRectToPath(path, droplet, r2)
        return path
    }

    val scratch = gooScratchLocal.get()!!
    val cols = scratch.cols
    val rows = scratch.rows
    val nodeCols = scratch.nodeCols
    val nodeRows = scratch.nodeRows

    // Pad beyond max possible smooth-min expansion (0.25 * blend) so outer boundary is strictly > 0
    val pad = blend * 0.45f + 4f
    val minX = min(platter.left, droplet.left) - pad
    val minY = min(platter.top, droplet.top) - pad
    val maxX = max(platter.right, droplet.right) + pad
    val maxY = max(platter.bottom, droplet.bottom) + pad
    val spanX = max(1f, maxX - minX)
    val spanY = max(1f, maxY - minY)
    val stepX = spanX / cols
    val stepY = spanY / rows

    val pCx = (platter.left + platter.right) * 0.5f
    val pCy = (platter.top + platter.bottom) * 0.5f
    val pHalfW = platter.width * 0.5f - r1
    val pHalfH = platter.height * 0.5f - r1

    val dCx = (droplet.left + droplet.right) * 0.5f
    val dCy = (droplet.top + droplet.bottom) * 0.5f
    val dHalfW = droplet.width * 0.5f - r2
    val dHalfH = droplet.height * 0.5f - r2

    val invBlend = 0.5f / blend

    fun evalField(px: Float, py: Float): Float {
        val pqx = abs(px - pCx) - pHalfW
        val pqy = abs(py - pCy) - pHalfH
        val d1 = hypot(max(pqx, 0f), max(pqy, 0f)) + min(max(pqx, pqy), 0f) - r1

        val dqx = abs(px - dCx) - dHalfW
        val dqy = abs(py - dCy) - dHalfH
        val d2 = hypot(max(dqx, 0f), max(dqy, 0f)) + min(max(dqx, dqy), 0f) - r2

        val h = (0.5f + (d2 - d1) * invBlend).coerceIn(0f, 1f)
        return (d2 + (d1 - d2) * h) - blend * h * (1f - h)
    }

    // 1. Sample 2D SDF grid
    val field = scratch.field
    for (iy in 0 until nodeRows) {
        val py = minY + iy * stepY
        val rowBase = iy * nodeCols
        for (ix in 0 until nodeCols) {
            val px = minX + ix * stepX
            field[rowBase + ix] = evalField(px, py)
        }
    }

    // 2. Build topological directed contour links across shared grid edges
    scratch.resetActive()
    for (cy in 0 until rows) {
        val topRow = cy * nodeCols
        val botRow = (cy + 1) * nodeCols
        for (cx in 0 until cols) {
            val vTL = field[topRow + cx]
            val vTR = field[topRow + cx + 1]
            val vBR = field[botRow + cx + 1]
            val vBL = field[botRow + cx]

            val mask = (if (vTL < 0f) 1 else 0) or
                (if (vTR < 0f) 2 else 0) or
                (if (vBR < 0f) 4 else 0) or
                (if (vBL < 0f) 8 else 0)

            if (mask == 0 || mask == 15) continue

            val eTop = scratch.hEdgeId(cx, cy)
            val eRight = scratch.vEdgeId(cx + 1, cy)
            val eBottom = scratch.hEdgeId(cx, cy + 1)
            val eLeft = scratch.vEdgeId(cx, cy)

            when (mask) {
                1 -> scratch.link(eLeft, eTop)
                2 -> scratch.link(eTop, eRight)
                3 -> scratch.link(eLeft, eRight)
                4 -> scratch.link(eRight, eBottom)
                5 -> {
                    val centerVal = evalField(minX + (cx + 0.5f) * stepX, minY + (cy + 0.5f) * stepY)
                    if (centerVal < 0f) {
                        scratch.link(eLeft, eBottom)
                        scratch.link(eRight, eTop)
                    } else {
                        scratch.link(eLeft, eTop)
                        scratch.link(eRight, eBottom)
                    }
                }
                6 -> scratch.link(eTop, eBottom)
                7 -> scratch.link(eLeft, eBottom)
                8 -> scratch.link(eBottom, eLeft)
                9 -> scratch.link(eBottom, eTop)
                10 -> {
                    val centerVal = evalField(minX + (cx + 0.5f) * stepX, minY + (cy + 0.5f) * stepY)
                    if (centerVal < 0f) {
                        scratch.link(eTop, eLeft)
                        scratch.link(eBottom, eRight)
                    } else {
                        scratch.link(eTop, eRight)
                        scratch.link(eBottom, eLeft)
                    }
                }
                11 -> scratch.link(eBottom, eRight)
                12 -> scratch.link(eRight, eLeft)
                13 -> scratch.link(eRight, eTop)
                14 -> scratch.link(eTop, eLeft)
            }
        }
    }

    // 3. Chain closed cycles, Newton-project vertices onto exact SDF=0, and emit midpoint Beziers
    val hCount = scratch.hEdgeCount
    val nextEdge = scratch.nextEdge
    val visited = scratch.visited
    val loopX = scratch.loopX
    val loopY = scratch.loopY
    val maxShift = max(stepX, stepY) * 0.65f
    var emittedLoops = 0

    for (i in 0 until scratch.activeCount) {
        val start = scratch.activeEdges[i]
        if (visited[start] || nextEdge[start] == -1) continue

        var count = 0
        var curr = start
        val maxIter = scratch.activeCount + 2
        var steps = 0

        while (curr != -1 && !visited[curr] && steps < maxIter) {
            visited[curr] = true
            steps++

            val px: Float
            val py: Float
            if (curr < hCount) {
                val hy = curr / cols
                val hx = curr - hy * cols
                val v0 = field[hy * nodeCols + hx]
                val v1 = field[hy * nodeCols + hx + 1]
                val denom = v0 - v1
                val frac = if (abs(denom) > 1e-6f) (v0 / denom).coerceIn(0f, 1f) else 0.5f
                px = minX + (hx + frac) * stepX
                py = minY + hy * stepY
            } else {
                val vIdx = curr - hCount
                val vy = vIdx / nodeCols
                val vx = vIdx - vy * nodeCols
                val v0 = field[vy * nodeCols + vx]
                val v1 = field[(vy + 1) * nodeCols + vx]
                val denom = v0 - v1
                val frac = if (abs(denom) > 1e-6f) (v0 / denom).coerceIn(0f, 1f) else 0.5f
                px = minX + vx * stepX
                py = minY + (vy + frac) * stepY
            }

            // Two clamped Newton gradient projection steps snap vertex to sub-0.01px on SDF == 0
            var rx = px
            var ry = py
            repeat(2) {
                val f = evalField(rx, ry)
                if (abs(f) > 0.02f) {
                    val eps = 0.5f
                    val gx = evalField(rx + eps, ry) - evalField(rx - eps, ry)
                    val gy = evalField(rx, ry + eps) - evalField(rx, ry - eps)
                    val g2 = gx * gx + gy * gy
                    if (g2 > 1e-6f) {
                        val s = (f * 2f * eps) / g2
                        rx = (rx - gx * s).coerceIn(px - maxShift, px + maxShift)
                        ry = (ry - gy * s).coerceIn(py - maxShift, py + maxShift)
                    }
                }
            }

            loopX[count] = rx
            loopY[count] = ry
            count++
            curr = nextEdge[curr]
        }

        if (count >= 3) {
            val startMidX = (loopX[count - 1] + loopX[0]) * 0.5f
            val startMidY = (loopY[count - 1] + loopY[0]) * 0.5f
            path.moveTo(startMidX, startMidY)
            for (k in 0 until count) {
                val next = if (k + 1 == count) 0 else k + 1
                val midX = (loopX[k] + loopX[next]) * 0.5f
                val midY = (loopY[k] + loopY[next]) * 0.5f
                path.quadraticTo(loopX[k], loopY[k], midX, midY)
            }
            path.close()
            emittedLoops++
        }
    }

    if (emittedLoops == 0) {
        addRoundedRectToPath(path, platter, r1)
        addRoundedRectToPath(path, droplet, r2)
    }
    return path
}
