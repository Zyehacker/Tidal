package dev.tidal.graphine.motion

import dev.tidal.graphine.core.Graphine
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Damped spring description. Mass is fixed at 1, so stiffness equals omega squared. */
data class SpringSpec(
    val dampingRatio: Float = 0.82f,
    val stiffness: Float = 430f,
) {
    init {
        require(dampingRatio > 0f) { "dampingRatio must be positive" }
        require(stiffness > 0f) { "stiffness must be positive" }
    }

    /** Time scaling: scale 2 makes the motion take twice as long (stiffness / scale^2). */
    fun scaled(durationScale: Float): SpringSpec {
        val s = durationScale.coerceAtLeast(0.1f)
        return SpringSpec(dampingRatio, stiffness / (s * s))
    }

    companion object {
        /** Spring that settles to about 2% within [settleSeconds] (underdamped approximation 4 / (zeta * omega)). */
        fun fromSettle(dampingRatio: Float, settleSeconds: Float): SpringSpec {
            val omega = 4f / (dampingRatio * settleSeconds.coerceAtLeast(0.05f))
            return SpringSpec(dampingRatio, omega * omega)
        }
    }
}

/** Intent presets. Springs replace tweens everywhere: they are interruptible and keep velocity. */
object Motion {
    /** Press feedback. */
    val Micro = SpringSpec(0.92f, 900f)

    /** Hover, selection, toggles. */
    val Responsive = SpringSpec(0.86f, 620f)
    val Standard = SpringSpec(0.82f, 430f)
    val Expressive = SpringSpec(0.74f, 300f)

    /** Page and reveal progress use critical damping so alpha and scale never overshoot. */
    val Page = SpringSpec(1.0f, 380f)
    val Reveal = SpringSpec(1.0f, 520f)

    /** Smooth wheel scrolling. */
    val Scroll = SpringSpec(1.0f, 700f)

    /**
     * Applies the user's reduced-motion and duration preferences. Returns null when the value
     * must jump straight to its target.
     */
    fun resolve(spec: SpringSpec): SpringSpec? {
        val c = Graphine.configuration()
        if (c.reduceMotion || c.motionDurationScale <= 0f) return null
        return if (c.motionDurationScale == 1f) spec else spec.scaled(c.motionDurationScale)
    }
}

/**
 * A float that chases a target using the exact closed-form solution of a damped spring.
 * Because the solution is analytic, [step] is stable for any frame time (no integrator error,
 * no substeps) and stepping twice by dt/2 equals stepping once by dt.
 */
class SpringValue(initial: Float = 0f) {
    var value: Float = initial
        private set
    var velocity: Float = 0f
        private set
    var target: Float = initial
        private set
    var isRunning: Boolean = false
        private set

    private var damping: Float = 0.82f
    private var stiffness: Float = 430f

    /**
     * Changes the target without touching value or velocity (so interrupted motion is continuous).
     * [initialVelocity] overrides the current velocity when given (e.g. drag release).
     */
    fun retarget(newTarget: Float, spec: SpringSpec, initialVelocity: Float? = null) {
        target = newTarget
        if (initialVelocity != null) velocity = initialVelocity
        damping = spec.dampingRatio
        stiffness = spec.stiffness
        isRunning = abs(value - target) > REST_DISTANCE || abs(velocity) > REST_VELOCITY
        if (!isRunning) {
            value = target
            velocity = 0f
        }
    }

    fun snapTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
        isRunning = false
    }

    /** Advances by [dtSeconds]. Returns whether the spring is still running. */
    fun step(dtSeconds: Float): Boolean {
        if (!isRunning || dtSeconds <= 0f) return isRunning
        val dt = dtSeconds.coerceAtMost(1f).toDouble()
        val x0 = (value - target).toDouble()
        val v0 = velocity.toDouble()
        val zeta = damping.toDouble()
        val w0 = sqrt(stiffness.toDouble())
        val nx: Double
        val nv: Double
        if (zeta < 1.0 - 1e-4) {
            val a = zeta * w0
            val wd = w0 * sqrt(1.0 - zeta * zeta)
            val e = exp(-a * dt)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            nx = e * (x0 * c + ((v0 + a * x0) / wd) * s)
            nv = e * (v0 * c - ((a * v0 + w0 * w0 * x0) / wd) * s)
        } else if (zeta <= 1.0 + 1e-4) {
            val e = exp(-w0 * dt)
            val k = v0 + w0 * x0
            nx = e * (x0 + k * dt)
            nv = e * (v0 - w0 * k * dt)
        } else {
            val root = w0 * sqrt(zeta * zeta - 1.0)
            val r1 = -zeta * w0 + root
            val r2 = -zeta * w0 - root
            val c2 = (v0 - r1 * x0) / (r2 - r1)
            val c1 = x0 - c2
            val e1 = exp(r1 * dt)
            val e2 = exp(r2 * dt)
            nx = c1 * e1 + c2 * e2
            nv = c1 * r1 * e1 + c2 * r2 * e2
        }
        value = target + nx.toFloat()
        velocity = nv.toFloat()
        if (abs(value - target) < REST_DISTANCE && abs(velocity) < REST_VELOCITY) {
            value = target
            velocity = 0f
            isRunning = false
        }
        return isRunning
    }

    companion object {
        const val REST_DISTANCE = 0.0005f
        const val REST_VELOCITY = 0.01f
    }
}

/**
 * Host-driven clock for every [SpringValue] in a UI tree. It owns no thread, timer or coroutine:
 * the UI root calls [advance] once per rendered frame and the clock is empty (free) when nothing moves.
 */
class MotionClock {
    private val active = LinkedHashSet<SpringValue>()
    private val scratch = ArrayList<SpringValue>()

    val activeCount: Int get() = active.size
    val isIdle: Boolean get() = active.isEmpty()

    /** Retargets [value]. Honors reduced motion and the duration scale through [Motion.resolve]. */
    fun animate(value: SpringValue, target: Float, spec: SpringSpec = Motion.Standard, initialVelocity: Float? = null) {
        val resolved = Motion.resolve(spec)
        if (resolved == null) {
            value.snapTo(target)
            active.remove(value)
            return
        }
        value.retarget(target, resolved, initialVelocity)
        if (value.isRunning) active.add(value) else active.remove(value)
    }

    fun snap(value: SpringValue, target: Float) {
        value.snapTo(target)
        active.remove(value)
    }

    /** Advances all running springs. Large deltas (pauses, debugger stops) are safe: the maths is exact. */
    fun advance(deltaNanos: Long) {
        if (active.isEmpty()) return
        val dt = deltaNanos.coerceAtLeast(0L) / 1_000_000_000f
        if (dt <= 0f) return
        scratch.clear()
        scratch.addAll(active)
        for (i in 0 until scratch.size) {
            val v = scratch[i]
            if (!v.step(dt)) active.remove(v)
        }
        scratch.clear()
    }

    fun clear() {
        active.clear()
    }
}
