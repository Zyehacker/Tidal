#version 330
in vec2 texCoord;
out vec4 fragColor;

uniform sampler2D InSampler;

layout(std140) uniform GlassConfig {
    vec4 Shape;
    vec4 Optical;
    vec4 Tint;
    vec4 Screen;
    vec4 Grade;
};

float roundedBoxDistance(vec2 point, vec2 halfSize, float radius) {
    vec2 q = abs(point) - halfSize + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

void main() {
    vec4 original = texture(InSampler, texCoord);
    vec2 pixel = gl_FragCoord.xy;
    float coverage;
    float edgeDistance;
    vec2 normal;

    if (Screen.z > 0.5) {
        vec2 delta = pixel - Shape.xy;
        float distanceFromCenter = length(delta);
        float angle = degrees(atan(delta.y, delta.x));
        float angleDelta = mod(angle - Screen.w + 540.0, 360.0) - 180.0;
        float radialCoverage = smoothstep(Shape.z - 1.0, Shape.z + 1.0,
                distanceFromCenter)
                * (1.0 - smoothstep(Shape.w - 1.0, Shape.w + 1.0,
                distanceFromCenter));
        float angularCoverage = 1.0 - smoothstep(Grade.w - 0.8,
                Grade.w + 0.8, abs(angleDelta));
        coverage = radialCoverage * angularCoverage;
        edgeDistance = min(abs(distanceFromCenter - Shape.z),
                abs(distanceFromCenter - Shape.w));
        normal = normalize(delta);
    } else {
        vec2 halfSize = Shape.zw * 0.5;
        vec2 local = pixel - (Shape.xy + halfSize);
        edgeDistance = roundedBoxDistance(local, halfSize, Optical.x);
        coverage = 1.0 - smoothstep(-0.8, 0.8, edgeDistance);
        float localLength = length(local);
        normal = localLength > 0.001 ? local / localLength : vec2(0.0, 1.0);
    }

    if (coverage <= 0.001) {
        fragColor = original;
        return;
    }

    vec2 texel = 1.0 / Screen.xy;
    vec2 bend = normal * (Optical.y * texel);
    vec2 dispersion = normal * (Optical.z * texel);
    vec3 refracted = vec3(
            texture(InSampler, texCoord + bend + dispersion).r,
            texture(InSampler, texCoord + bend).g,
            texture(InSampler, texCoord + bend - dispersion).b);

    float blurRadius = min(Optical.w, 24.0);
    vec2 blurX = vec2(blurRadius * texel.x, 0.0);
    vec2 blurY = vec2(0.0, blurRadius * texel.y);
    vec3 blurred = refracted * 0.36
            + texture(InSampler, texCoord + blurX).rgb * 0.16
            + texture(InSampler, texCoord - blurX).rgb * 0.16
            + texture(InSampler, texCoord + blurY).rgb * 0.16
            + texture(InSampler, texCoord - blurY).rgb * 0.16;

    vec3 color = mix(refracted, blurred, clamp(blurRadius / 28.0, 0.0, 0.42));
    float luminance = dot(color, vec3(0.2126, 0.7152, 0.0722));
    color = mix(vec3(luminance), color, max(0.0, Grade.x));
    color = (color - 0.5) * max(0.0, Grade.z) + 0.5;
    color *= max(0.0, Grade.y);
    color = mix(color, Tint.rgb, clamp(Tint.a, 0.0, 0.18));

    float rim = (1.0 - smoothstep(0.0, 2.0, edgeDistance)) * 0.12;
    color += vec3(rim);
    fragColor = vec4(mix(original.rgb, color, coverage), original.a);
}
