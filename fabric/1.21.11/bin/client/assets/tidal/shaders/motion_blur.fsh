#version 330

// Camera-motion-only world blur. Depth reprojects each pixel from the current
// camera into the previous camera; samples are taken along that backward vector.
// Moving objects are NOT tracked independently: their pixels blur with the
// camera motion recorded at their own depth. HUD/GUI are drawn after this pass.
//
// UBO layout: InvVpCurrent (mat4), VpPrev (mat4), BlurParams (vec4) where
// x = strength, y = sample count, z = camera sensitivity, w = unused.

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform FgParams {
    mat4 InvVpCurrent;
    mat4 VpPrev;
    vec4 BlurParams;
};

in vec2 texCoord;
out vec4 fragColor;

const int MAX_SAMPLES = 12;
const float MAX_VELOCITY = 0.12;

vec2 previousUv(vec2 uv) {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 coord = clamp(ivec2(floor(uv * vec2(size))), ivec2(0), size - 1);
    float depth = texelFetch(DepthSampler, coord, 0).r;
    if (!(depth >= 0.0 && depth <= 1.0)) return uv;

    vec4 clipCurrent = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 world = InvVpCurrent * clipCurrent;
    if (any(isnan(world)) || any(isinf(world))) return uv;

    vec4 clipPrev;
    if (abs(world.w) < 1e-4) {
        // Infinite far plane: a sky direction is independent of translation.
        clipPrev = VpPrev * vec4(world.xyz, 0.0);
    } else {
        clipPrev = VpPrev * vec4(world.xyz / world.w, 1.0);
    }
    if (!(clipPrev.w > 1e-4) || any(isnan(clipPrev)) || any(isinf(clipPrev))) return uv;

    vec2 result = clipPrev.xy / clipPrev.w * 0.5 + 0.5;
    if (any(isnan(result)) || any(isinf(result))
            || any(lessThan(result, vec2(-0.1)))
            || any(greaterThan(result, vec2(1.1)))) {
        return uv;
    }
    return result;
}

void main() {
    vec4 center = texture(InSampler, texCoord);
    int samples = clamp(int(BlurParams.y + 0.5), 2, MAX_SAMPLES);
    float strength = clamp(BlurParams.x, 0.0, 1.0);
    float sensitivity = BlurParams.z;

    vec2 velocity = (previousUv(texCoord) - texCoord) * strength * sensitivity;
    if (!(dot(velocity, velocity) > 1e-10)) {
        fragColor = center;
        return;
    }
    velocity *= min(1.0, MAX_VELOCITY / max(length(velocity), 1e-6));

    vec3 sum = center.rgb;
    float weightSum = 1.0;
    float last = float(samples - 1);
    for (int i = 1; i < MAX_SAMPLES; i++) {
        if (i >= samples) break;
        float t = float(i) / last;
        vec2 uv = clamp(texCoord + velocity * t, vec2(0.0), vec2(1.0));
        float weight = 1.0 - 0.5 * t;
        sum += texture(InSampler, uv).rgb * weight;
        weightSum += weight;
    }
    fragColor = vec4(sum / weightSum, center.a);
}
