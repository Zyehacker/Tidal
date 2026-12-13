#version 330

const int MAX_SURFACES = 160;
uniform sampler2D uBackdrop;
uniform sampler2D uShapeData;
uniform sampler2D uBackdropRaw;
uniform int uSurfaceCount;
uniform vec2 uScreenSize;
uniform float uTime;
uniform int uOutlineCount;
in vec2 texCoord;
out vec4 fragColor;

float roundedBoxSdf(vec2 point, vec2 halfSize, float radius) {
    vec2 q = abs(point) - halfSize + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

void main() {
    vec2 pixel = texCoord * uScreenSize;
    vec4 glass = vec4(0.0);

    for (int i = 0; i < MAX_SURFACES; i++) {
        if (i >= uSurfaceCount) break;
        vec4 rect = texelFetch(uShapeData, ivec2(0, i), 0);
        vec4 params = texelFetch(uShapeData, ivec2(1, i), 0);
        vec4 color = texelFetch(uShapeData, ivec2(2, i), 0);
        vec2 center = rect.xy + rect.zw * 0.5;
        float radius = min(params.x, min(rect.z, rect.w) * 0.5);
        float distance = roundedBoxSdf(pixel - center, rect.zw * 0.5, radius);
        float mask = 1.0 - smoothstep(-0.5, 0.5, distance);
        if (mask <= 0.001) continue;

        vec2 local = (pixel - rect.xy) / max(rect.zw, vec2(1.0));
        vec2 sampleUv = clamp(texCoord, 0.002, 0.998);
        vec3 blurred = texture(uBackdrop, sampleUv).rgb;
        vec3 raw = texture(uBackdropRaw, sampleUv).rgb;
        vec3 backdrop = mix(raw, blurred, clamp(params.z, 0.0, 1.0));
        vec3 tinted = mix(backdrop, color.rgb, clamp(params.y, 0.0, 1.0));
        float topEdge = 1.0 - smoothstep(0.0, 0.08, 1.0 - local.y);
        tinted = min(vec3(1.0), tinted + vec3(topEdge * params.w));
        float alpha = mask;
        float previousAlpha = glass.a;
        float outputAlpha = alpha + previousAlpha * (1.0 - alpha);
        vec3 premultiplied = tinted * alpha
                + glass.rgb * previousAlpha * (1.0 - alpha);
        glass.rgb = premultiplied / max(outputAlpha, 0.0001);
        glass.a = outputAlpha;
    }

    // Controls are batched as rounded SDF rings, independent of glass panels.
    for (int i = 0; i < MAX_SURFACES; i++) {
        if (i >= uOutlineCount) break;
        vec4 rect = texelFetch(uShapeData, ivec2(3, i), 0);
        vec4 params = texelFetch(uShapeData, ivec2(4, i), 0);
        vec4 borderColor = texelFetch(uShapeData, ivec2(5, i), 0);
        vec4 fillColor = texelFetch(uShapeData, ivec2(6, i), 0);
        vec2 center = rect.xy + rect.zw * 0.5;
        float radius = min(params.x, min(rect.z, rect.w) * 0.5);
        float distance = roundedBoxSdf(pixel - center, rect.zw * 0.5, radius);
        float antialias = max(fwidth(distance), 0.5);
        float halfStroke = max(params.y, 0.75) * 0.5;
        float borderCoverage = 1.0 - smoothstep(
                max(0.0, halfStroke - antialias * 0.5),
                halfStroke + antialias * 0.5, abs(distance));
        float fillCoverage = 1.0 - smoothstep(-antialias * 0.5,
                antialias * 0.5, distance);
        float borderAlpha = borderCoverage * params.z;
        float fillAlpha = fillCoverage * params.w * (1.0 - borderAlpha);
        float alpha = borderAlpha + fillAlpha;
        if (alpha <= 0.001) continue;
        float previousAlpha = glass.a;
        float outputAlpha = alpha + previousAlpha * (1.0 - alpha);
        vec3 shapeColor = borderColor.rgb * borderAlpha + fillColor.rgb * fillAlpha;
        vec3 premultiplied = shapeColor
                + glass.rgb * previousAlpha * (1.0 - alpha);
        glass.rgb = premultiplied / max(outputAlpha, 0.0001);
        glass.a = outputAlpha;
    }

    fragColor = glass;
}
