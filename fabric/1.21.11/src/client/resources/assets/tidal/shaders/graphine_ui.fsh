#version 330

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

in vec2 localUv;
in vec3 styleIndex;

out vec4 fragColor;

vec4 styleRow(int row, int index) {
    return texelFetch(Sampler0, ivec2(index, row), 0);
}

float decode16(vec2 value) {
    vec2 bytes = floor(value * 255.0 + 0.5);
    return (bytes.x + bytes.y * 256.0) / 65535.0;
}

float roundedDistance(vec2 point, vec2 halfSize, float radius) {
    vec2 q = abs(point) - halfSize + radius;
    return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

void main() {
    ivec3 packedIndex = ivec3(floor(styleIndex * 255.0 + 0.5));
    int index = packedIndex.r | (packedIndex.g << 8) | (packedIndex.b << 16);
    vec2 texelSize = 1.0 / vec2(textureSize(Sampler0, 0));
    vec4 fillA = styleRow(0, index);
    vec4 fillB = styleRow(1, index);
    vec4 borderColor = styleRow(2, index);
    vec4 shadowColor = styleRow(3, index);
    vec4 radii = styleRow(4, index);
    vec4 style = styleRow(5, index);
    vec4 motion = styleRow(6, index);
    vec2 gradient = styleRow(7, index).rg * 2.0 - 1.0;
    float rectAlpha = style.a;

    vec2 baseSize = 1.0 / fwidth(localUv);
    float minSide = max(1.0, min(baseSize.x, baseSize.y));
    vec2 point = (localUv - 0.5) * baseSize / minSide;
    vec2 halfSize = baseSize / minSide * 0.5;
    float radius = point.x < 0.0
            ? (point.y < 0.0 ? radii.r : radii.a)
            : (point.y < 0.0 ? radii.g : radii.b);
    float distance = roundedDistance(point, halfSize, radius);
    float aa = max(fwidth(distance), 0.0001);
    float shape = 1.0 - smoothstep(-aa, aa, distance);
    float inner = 1.0 - smoothstep(-aa, aa, distance + style.r);
    float stroke = clamp(shape - inner, 0.0, 1.0);

    vec2 screenSize = vec2(textureSize(Sampler2, 0));
    vec2 screenUv = vec2(gl_FragCoord.x / screenSize.x,
            1.0 - gl_FragCoord.y / screenSize.y);
    vec4 clip0 = styleRow(8, index);
    vec4 clip1 = styleRow(9, index);
    vec2 clipOrigin = vec2(decode16(clip0.rg), decode16(clip0.ba));
    vec2 clipSize = vec2(decode16(clip1.rg), decode16(clip1.ba));
    float clipRadius = styleRow(10, index).r;
    if (clipSize.x > 0.0 && clipSize.y > 0.0) {
        vec2 clipPixels = clipSize * screenSize;
        float clipMinSide = max(1.0, min(clipPixels.x, clipPixels.y));
        vec2 clipPoint = (screenUv - clipOrigin - clipSize * 0.5)
                * screenSize / clipMinSide;
        float clipDistance = roundedDistance(clipPoint,
                clipPixels / clipMinSide * 0.5, clipRadius);
        shape *= 1.0 - smoothstep(-fwidth(clipDistance), fwidth(clipDistance), clipDistance);
        stroke *= shape;
    }

    vec2 backdropUv = vec2(gl_FragCoord.x / screenSize.x, gl_FragCoord.y / screenSize.y);
    vec3 scene = texture(Sampler2, backdropUv).rgb;
    vec3 blurred = texture(Sampler1, backdropUv).rgb;
    float blurWeight = clamp(motion.b * minSide / 24.0, 0.0, 1.0);
    vec3 backdrop = mix(scene, blurred, blurWeight);
    float saturation = motion.a * 2.0;
    float luminance = dot(backdrop, vec3(0.2126, 0.7152, 0.0722));
    backdrop = mix(vec3(luminance), backdrop, saturation);

    float gradientT = clamp(dot(localUv - 0.5, gradient) + 0.5, 0.0, 1.0);
    vec4 fill = mix(fillA, fillB, gradientT);
    vec3 glass = mix(backdrop, fill.rgb, fill.a);
    float rim = style.b * exp(-abs(distance + style.r * 0.35) * 32.0);
    glass += vec3(rim * 0.07);
    vec3 surface = mix(glass, borderColor.rgb, borderColor.a * stroke);
    float shapeAlpha = shape * rectAlpha;

    float shadowDistance = max(0.0, distance - (motion.r + motion.g - 1.0));
    float shadowRadius = max(style.g, 0.002);
    float shadowAlpha = (1.0 - shape) * shadowColor.a * rectAlpha
            * exp(-shadowDistance * shadowDistance / (2.0 * shadowRadius * shadowRadius));
    float alpha = max(shapeAlpha, shadowAlpha);
    vec3 color = mix(shadowColor.rgb, surface, shapeAlpha / max(alpha, 0.0001));
    fragColor = vec4(color * alpha, alpha);
}
