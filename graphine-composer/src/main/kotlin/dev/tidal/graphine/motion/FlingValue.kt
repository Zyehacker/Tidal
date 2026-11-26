package dev.tidal.graphine.motion

import kotlin.math.abs
import kotlin.math.exp

/** Exponential-deceleration track for inertial drag release (HUD Studio, custom scroll physics). */
class FlingValue(initialValue: Float = 0f) {
    var value: Float = initialValue
        private set
    var velocity: Float = 0f
        private set
    var isRunning: Boolean = false
        private set

    private var friction = 7.8f
    private var minValue = Float.NEGATIVE_INFINITY
    private var maxValue = Float.POSITIVE_INFINITY
    private var edgeRestitution = 0f

    fun start(
        initialVelocity: Float,
        friction: Float = 7.8f,
        minValue: Float = Float.NEGATIVE_INFINITY,
        maxValue: Float = Float.POSITIVE_INFINITY,
        edgeRestitution: Float = 0f,
    ) {
        require(friction > 0f)
        require(minValue <= maxValue)
        require(edgeRestitution in 0f..0.5f)
        this.friction = friction
        this.minValue = minValue
        this.maxValue = maxValue
        this.edgeRestitution = edgeRestitution
        velocity = initialVelocity
        isRunning = abs(velocity) >= 4f
        if (!isRunning) velocity = 0f
    }

    /** Exact exponential integration, stable across variable frame times. */
    fun advance(deltaSeconds: Float): Float {
        if (!isRunning || deltaSeconds <= 0f) return value
        val dt = deltaSeconds.coerceAtMost(0.064f)
        val decay = exp(-friction * dt)
        value += velocity * (1f - decay) / friction
        velocity *= decay
        if (value < minValue || value > maxValue) {
            value = value.coerceIn(minValue, maxValue)
            velocity = -velocity * edgeRestitution
        }
        if (abs(velocity) < 4f) {
            velocity = 0f
            isRunning = false
        }
        return value
    }

    fun stop() {
        velocity = 0f
        isRunning = false
    }
}
