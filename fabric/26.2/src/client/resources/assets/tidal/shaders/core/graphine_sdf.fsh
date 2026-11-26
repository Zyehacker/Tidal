#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

uniform sampler2D Sampler0;

in vec4 vertexColor;
in vec2 localUv;
in vec2 screenUv;
in vec2 rectStyle;
in vec2 backdropStyle;

out vec4 fragColor;

float roundedRectDistance(vec2 point, vec2 size, float radius) {
    vec2 halfSize = size * 0.5;
    vec2 q = abs(point - halfSize) - (halfSize - vec2(radius));
    return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

vec3 blurredBackdrop(vec2 uv, float radiusPx) {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0, 0));
    vec2 stepUv = texel * max(radiusPx * 0.5, 0.75);
    vec3 color = texture(Sampler0, uv).rgb * 0.25;
    color += (texture(Sampler0, uv + vec2(stepUv.x, 0.0)).rgb
            + texture(Sampler0, uv - vec2(stepUv.x, 0.0)).rgb
            + texture(Sampler0, uv + vec2(0.0, stepUv.y)).rgb
            + texture(Sampler0, uv - vec2(0.0, stepUv.y)).rgb) * 0.125;
    color += (texture(Sampler0, uv + stepUv).rgb
            + texture(Sampler0, uv - stepUv).rgb
            + texture(Sampler0, uv + vec2(stepUv.x, -stepUv.y)).rgb
            + texture(Sampler0, uv + vec2(-stepUv.x, stepUv.y)).rgb) * 0.0625;
    return color;
}

void main() {
    vec2 rectSize = 1.0 / max(fwidth(localUv), vec2(0.0001));
    float radius = min(rectStyle.x, min(rectSize.x, rectSize.y) * 0.5);
    vec2 localPosition = localUv * rectSize;
    float distanceToEdge = roundedRectDistance(localPosition, rectSize, radius);
    float antialias = max(fwidth(distanceToEdge), 0.65);
    float coverage = 1.0 - smoothstep(-antialias, antialias, distanceToEdge);
    if (coverage <= 0.0 || vertexColor.a <= 0.0) discard;

    float rim = (1.0 - smoothstep(0.0, max(1.0, radius * 0.2),
            abs(distanceToEdge))) * rectStyle.y;
    vec3 surfaceColor = vertexColor.rgb;
    float outputAlpha = vertexColor.a * coverage;
    if (backdropStyle.x > 0.0) {
        vec3 backdrop = blurredBackdrop(screenUv, backdropStyle.x);
        float luminance = dot(backdrop, vec3(0.2126, 0.7152, 0.0722));
        backdrop = mix(vec3(luminance), backdrop, backdropStyle.y);
        surfaceColor = mix(backdrop, vertexColor.rgb, vertexColor.a);
        outputAlpha = coverage;
    }
    surfaceColor = mix(surfaceColor, vec3(1.0),
            clamp(rim * 0.28, 0.0, 0.28));
    fragColor = vec4(surfaceColor * ColorModulator.rgb,
            outputAlpha * ColorModulator.a);
}
