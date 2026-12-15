/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

final class TidalMotion {
    static final int SNAP_MILLIS = 80;
    static final int FAST_MILLIS = 140;
    static final int STANDARD_MILLIS = 220;
    static final int EMPHASIS_MILLIS = 360;
    private static long lastFrameNanos;
    private static float frameSeconds = 1.0f / 60.0f;

    /** Reusable time-based tween holder; no allocation after construction. */
    static final class Tween {
        private float from;
        private float value;
        private float to;
        private long startedNanos;
        private int durationMillis;

        Tween(float initial) {
            from = initial;
            value = initial;
            to = initial;
        }

        float value() {
            return value;
        }

        void snapTo(float target) {
            from = target;
            to = target;
            value = target;
            startedNanos = 0L;
        }

        void retarget(float target, int duration) {
            from = value;
            to = target;
            durationMillis = Math.max(1, duration);
            startedNanos = System.nanoTime();
        }

        float step() {
            if (reducedMotion()) {
                value = to;
                return value;
            }
            if (startedNanos == 0L) return value;
            float raw = Math.min(1.0f,
                    (System.nanoTime() - startedNanos) / (durationMillis * 1_000_000.0f));
            value = from + (to - from) * easeStandard(raw);
            if (raw >= 1.0f) {
                value = to;
                startedNanos = 0L;
            }
            return value;
        }
    }

    static boolean reducedMotion() {
        return !TidalConfig.uiAnimations || TidalUiTestRunner.isActive();
    }

    static float easeStandard(float t) {
        return cubicBezier(t, 0.2f, 0.0f, 0.0f, 1.0f);
    }

    static float easeDecelerate(float t) {
        return cubicBezier(t, 0.05f, 0.7f, 0.1f, 1.0f);
    }

    static float easeAccelerate(float t) {
        return cubicBezier(t, 0.3f, 0.0f, 0.8f, 0.15f);
    }

    /** Solves the y of a cubic-bezier for x = t (Newton with bisection guard). */
    static float cubicBezier(float t, float x1, float y1, float x2, float y2) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        float x = t;
        for (int i = 0; i < 6; i++) {
            float curveX = bezier(x, x1, x2);
            float derivative = bezierDerivative(x, x1, x2);
            if (Math.abs(derivative) < 1.0e-4f) break;
            x = Math.max(0.0f, Math.min(1.0f, x - (curveX - t) / derivative));
        }
        return bezier(x, y1, y2);
    }

    private static float bezier(float t, float p1, float p2) {
        float inverse = 1.0f - t;
        return 3.0f * inverse * inverse * t * p1
                + 3.0f * inverse * t * t * p2 + t * t * t;
    }

    private static float bezierDerivative(float t, float p1, float p2) {
        float inverse = 1.0f - t;
        return 3.0f * inverse * inverse * p1
                + 6.0f * inverse * t * (p2 - p1)
                + 3.0f * t * t * (1.0f - p2);
    }

    static final class Spring {
        private float value;
        private float velocity;

        Spring(float initialValue) {
            value = initialValue;
        }

        float step(float target, float stiffness, float dampingRatio) {
            if (!TidalConfig.uiAnimations || TidalUiTestRunner.isActive()) {
                value = target;
                velocity = 0.0f;
                return value;
            }
            float angularFrequency = (float) Math.sqrt(stiffness);
            int steps = Math.max(1, (int) Math.ceil(frameSeconds / (1.0f / 120.0f)));
            float delta = frameSeconds / steps;
            for (int i = 0; i < steps; i++) {
                float acceleration = stiffness * (target - value)
                        - 2.0f * dampingRatio * angularFrequency * velocity;
                velocity += acceleration * delta;
                value += velocity * delta;
            }
            if (Math.abs(target - value) < 0.001f && Math.abs(velocity) < 0.001f) {
                value = target;
                velocity = 0.0f;
            }
            return value;
        }
    }

    private TidalMotion() {}

    static void beginFrame() {
        long now = System.nanoTime();
        if (lastFrameNanos != 0) {
            frameSeconds = Math.min(0.05f,
                    Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
        }
        lastFrameNanos = now;
    }

    static float approach(float value, float target, float response) {
        if (!TidalConfig.uiAnimations || TidalUiTestRunner.isActive()) return target;
        float amount = 1.0f - (float) Math.exp(-response * frameSeconds);
        return value + (target - value) * amount;
    }
}
