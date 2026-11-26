// Graphine shared shader functions. Pure math, no Minecraft-specific API.
// Mirrored 1:1 by previews/render_preview.py (that script produced previews/*.png).
// STATUS: not compiled against Minecraft's shader loader. See docs/SHADER_CONTRACT.md.

// Rounded-rect signed distance. p is relative to the rect centre, y points down.
// r = (topLeft, topRight, bottomRight, bottomLeft) corner radii in pixels.
float gSdRoundRect(vec2 p, vec2 halfSize, vec4 r) {
    float rad = (p.x < 0.0) ? ((p.y < 0.0) ? r.x : r.w) : ((p.y < 0.0) ? r.y : r.z);
    rad = min(rad, min(halfSize.x, halfSize.y));
    vec2 q = abs(p) - halfSize + rad;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rad;
}

// 1 px analytic anti-aliasing. d is in pixels, so this is resolution independent.
float gCoverage(float d) {
    return clamp(0.5 - d, 0.0, 1.0);
}

// Outward soft shadow, masked so it never darkens the glass it belongs to.
float gShadow(float dShadow, float dShape, float blur) {
    if (blur <= 0.0) return 0.0;
    float s = 1.0 - smoothstep(-0.5 * blur, blur, dShadow);
    return s * smoothstep(-0.5, 0.5, dShape);
}

// Gradient parameter along direction g (unit vector) across the rect.
float gGradientT(vec2 p, vec2 halfSize, vec2 g) {
    float extent = abs(g.x) * halfSize.x + abs(g.y) * halfSize.y + 1e-4;
    return clamp(0.5 + dot(g, p) / (2.0 * extent), 0.0, 1.0);
}

vec3 gSaturate(vec3 rgb, float amount) {
    float lum = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    return mix(vec3(lum), rgb, amount);
}

// Median of the three MSDF channels (msdfgen reference formula).
float gMedian(vec3 c) {
    return max(min(c.r, c.g), min(max(c.r, c.g), c.b));
}

// pxRange: distance range the atlas was baked with, in atlas pixels.
// quadPx: on-screen size of the glyph quad in pixels; atlasPx: size of the glyph cell in the atlas.
// Uses the quad size instead of dFdx so the result is not noisy on 2x2 quads.
float gMsdfCoverage(vec3 texel, float pxRange, vec2 quadPx, vec2 atlasPx) {
    vec2 unit = vec2(pxRange) / max(atlasPx, vec2(1.0));
    float screenPxRange = max(0.5 * dot(unit, quadPx), 1.0);
    float sd = gMedian(texel) - 0.5;
    return clamp(screenPxRange * sd + 0.5, 0.0, 1.0);
}
