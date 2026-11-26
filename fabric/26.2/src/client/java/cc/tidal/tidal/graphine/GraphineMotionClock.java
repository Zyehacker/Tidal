package cc.tidal.tidal.graphine;

import cc.tidal.tidal.TidalConfig;

import java.util.LinkedHashMap;
import java.util.Map;

public final class GraphineMotionClock {
    private final Map<String, SpringValue> tracks = new LinkedHashMap<>();

    public float approach(float value, float target, float response, float deltaSeconds) {
        if (TidalConfig.reduceMotion || !TidalConfig.uiAnimations) return target;
        float dt = Math.max(0.001f, Math.min(0.064f, deltaSeconds));
        float amount = 1.0f - (float) Math.exp(-response * dt);
        return value + (target - value) * amount;
    }

    public float animateTo(String id, float initialValue, float target,
                           float stiffness, float dampingRatio) {
        if (TidalConfig.reduceMotion || !TidalConfig.uiAnimations) {
            tracks.remove(id);
            return target;
        }
        SpringValue track = tracks.computeIfAbsent(id, ignored -> new SpringValue(initialValue));
        track.target = target;
        track.stiffness = Math.max(1.0f, stiffness);
        track.dampingRatio = Math.max(0.0f, dampingRatio);
        track.running = true;
        return track.value;
    }

    public void clear() {
        tracks.clear();
    }

    public void advance(float deltaSeconds) {
        if (tracks.isEmpty()) return;
        float dt = Math.max(0.001f, Math.min(0.064f, deltaSeconds));
        var iterator = tracks.entrySet().iterator();
        while (iterator.hasNext()) {
            SpringValue track = iterator.next().getValue();
            if (!track.running) continue;
            track.step(dt);
        }
    }

    public void animateTo(String id, float target, float stiffness, float dampingRatio) {
        if (TidalConfig.reduceMotion || !TidalConfig.uiAnimations) {
            tracks.remove(id);
            return;
        }
        SpringValue track = tracks.computeIfAbsent(id, ignored -> new SpringValue(0.0f));
        track.target = target;
        track.stiffness = Math.max(1.0f, stiffness);
        track.dampingRatio = Math.max(0.0f, dampingRatio);
        track.running = true;
    }

    public float value(String id) {
        return value(id, 0.0f);
    }

    public float value(String id, float fallback) {
        SpringValue track = tracks.get(id);
        return track == null ? fallback : track.value;
    }

    public void forget(String id) {
        tracks.remove(id);
    }

    public boolean isRunning() {
        return tracks.values().stream().anyMatch(track -> track.running);
    }

    private static final class SpringValue {
        private float value;
        private float target;
        private float velocity;
        private float stiffness = 430.0f;
        private float dampingRatio = 0.82f;
        private boolean running;

        private SpringValue(float initialValue) {
            value = initialValue;
            target = initialValue;
        }

        private void step(float dt) {
            float omega = (float) Math.sqrt(stiffness);
            float acceleration = -2.0f * dampingRatio * omega * velocity
                    - stiffness * (value - target);
            velocity += acceleration * dt;
            value += velocity * dt;
            if (Math.abs(value - target) < 0.001f
                    && Math.abs(velocity) < 0.008f) {
                value = target;
                velocity = 0.0f;
                running = false;
            }
        }
    }
}
