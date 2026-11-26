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

import cc.tidal.tidal.graphine.GraphineComposer;

public final class TidalMotion {
    private static long lastFrameNanos;
    private static float frameSeconds = 1.0f / 60.0f;

    public static final class Spring {
        private float value;
        private float velocity;

        public Spring(float initialValue) {
            value = initialValue;
        }

        public float step(float target, float stiffness, float dampingRatio) {
            if (!TidalConfig.uiAnimations) {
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

    public static void beginFrame() {
        long now = System.nanoTime();
        if (lastFrameNanos != 0) {
            frameSeconds = Math.min(0.05f,
                    Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
        }
        lastFrameNanos = now;
    }

    public static float frameDeltaSeconds() {
        return frameSeconds;
    }

    public static float durationMillis(float baseMillis) {
        float duration = baseMillis * TidalConfig.motionDurationScale;
        if (TidalConfig.reduceMotion) duration *= 0.55f;
        return Math.max(32.0f, duration);
    }

    public static float approach(float value, float target, float response) {
        return GraphineComposer.approach(value, target, response, frameSeconds);
    }
}
