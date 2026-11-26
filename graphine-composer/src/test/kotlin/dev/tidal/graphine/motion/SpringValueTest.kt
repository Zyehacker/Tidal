package dev.tidal.graphine.motion

import dev.tidal.graphine.resetGraphine
import dev.tidal.graphine.core.Graphine
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpringValueTest {
    @AfterTest
    fun tearDown() = resetGraphine()

    private fun settle(v: SpringValue, seconds: Float, dt: Float = 1f / 60f) {
        var t = 0f
        while (t < seconds) {
            v.step(dt)
            t += dt
        }
    }

    @Test
    fun convergesForUnderCriticalAndOverDamping() {
        for (zeta in floatArrayOf(0.3f, 0.82f, 1.0f, 1.6f)) {
            val v = SpringValue(0f)
            v.retarget(1f, SpringSpec(zeta, 430f))
            settle(v, 6f)
            assertEquals(1f, v.value, absoluteTolerance = 0.001f, message = "zeta=$zeta")
            assertFalse(v.isRunning, "zeta=$zeta")
        }
    }

    @Test
    fun stepIsFrameRateIndependent() {
        val a = SpringValue(0f)
        val b = SpringValue(0f)
        val spec = SpringSpec(0.74f, 300f)
        a.retarget(1f, spec)
        b.retarget(1f, spec)
        a.step(0.12f)
        repeat(12) { b.step(0.01f) }
        assertEquals(a.value, b.value, absoluteTolerance = 0.0005f)
        assertEquals(a.velocity, b.velocity, absoluteTolerance = 0.005f)
    }

    @Test
    fun retargetKeepsValueAndVelocity() {
        val v = SpringValue(0f)
        v.retarget(1f, SpringSpec(0.82f, 430f))
        repeat(8) { v.step(1f / 60f) }
        val value = v.value
        val velocity = v.velocity
        v.retarget(-0.5f, SpringSpec(0.82f, 430f))
        assertEquals(value, v.value)
        assertEquals(velocity, v.velocity)
        assertTrue(v.isRunning)
    }

    @Test
    fun criticalDampingNeverOvershoots() {
        val v = SpringValue(0f)
        v.retarget(1f, Motion.Page)
        var max = 0f
        repeat(300) {
            v.step(1f / 120f)
            if (v.value > max) max = v.value
        }
        assertTrue(max <= 1.0005f, "overshoot $max")
    }

    @Test
    fun hugeFrameDeltaLandsAtTargetWithoutBlowingUp() {
        val v = SpringValue(0f)
        v.retarget(1f, SpringSpec(0.82f, 430f))
        v.step(5f)
        assertEquals(1f, v.value, absoluteTolerance = 0.001f)
    }

    @Test
    fun settleHelperReachesTwoPercentNearRequestedTime() {
        val spec = SpringSpec.fromSettle(0.88f, 0.22f)
        val v = SpringValue(0f)
        v.retarget(1f, spec)
        var t = 0f
        while (v.value < 0.98f && t < 2f) {
            v.step(0.001f)
            t += 0.001f
        }
        assertTrue(t in 0.12f..0.30f, "settle time $t")
    }

    @Test
    fun durationScaleStretchesMotion() {
        val slow = SpringSpec(0.9f, 400f).scaled(2f)
        assertEquals(100f, slow.stiffness, absoluteTolerance = 0.01f)
    }

    @Test
    fun clockIsIdleWhenNothingRunsAndSnapsUnderReducedMotion() {
        val clock = MotionClock()
        val v = SpringValue(0f)
        clock.animate(v, 1f)
        assertEquals(1, clock.activeCount)
        repeat(240) { clock.advance(16_666_667L) }
        assertTrue(clock.isIdle)
        assertEquals(1f, v.value, absoluteTolerance = 0.001f)

        Graphine.updateConfiguration { it.copy(reduceMotion = true) }
        clock.animate(v, 0f)
        assertEquals(0f, v.value)
        assertTrue(clock.isIdle)
    }
}
