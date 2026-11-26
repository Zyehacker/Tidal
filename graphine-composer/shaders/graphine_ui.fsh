#version 330 core
// Graphine UI fragment shader: rounded rect uber-primitive (fill, gradient, border, rim shine,
// shadow, optional blurred-backdrop sampling). One quad per DrawList RECT record.
// Contract and attribute layout: docs/SHADER_CONTRACT.md. Adapt qualifiers per target version.

#ifdef VULKAN
#define GLOC(n) layout(location = n)
#else
#define GLOC(n) layout(location = n)
#endif

// Everything is flat per quad; the quad is expanded by `expand` px so shadows are not cut off.
GLOC(0) in vec2 vPos;            // pixel offset from rect centre (y down)
GLOC(1) in vec4 vRect;           // x, y, w, h (screen px)
GLOC(2) in vec4 vRadii;          // tl, tr, br, bl
GLOC(3) in vec4 vStyle;          // borderW, shadowBlur, rim, alpha
GLOC(4) in vec4 vShadow;         // dx, dy, backdropLevel, saturation
GLOC(5) in vec4 vGradClip;       // gradX, gradY, clipRadius, 0
GLOC(6) in vec4 vClip;           // clip x, y, w, h (w <= 0: no clip)
GLOC(7) in vec4 vFillA;
GLOC(8) in vec4 vFillB;
GLOC(9) in vec4 vBorder;
GLOC(10) in vec4 vShadowColor;

uniform sampler2D BackdropSampler;   // blurred copy of the scene (level mix done by `vShadow.z`)
uniform vec2 ScreenSize;

layout(location = 0) out vec4 fragColor;

#moj_import <graphine_sdf.glsl>

void main() {
    vec2 halfSize = vRect.zw * 0.5;
    float d = gSdRoundRect(vPos, halfSize, vRadii);
    float cov = gCoverage(d);

    // Optional rounded clip, evaluated in the shader instead of GL scissor.
    float clipCov = 1.0;
    if (vClip.z > 0.0) {
        vec2 cc = vClip.xy + vClip.zw * 0.5;
        vec2 pScreen = vPos + vRect.xy + halfSize;
        clipCov = gCoverage(gSdRoundRect(pScreen - cc, vClip.zw * 0.5, vec4(vGradClip.z)));
    }

    float shadowA = gShadow(gSdRoundRect(vPos - vShadow.xy, halfSize, vRadii), d, vStyle.y) * vShadowColor.a;

    // Fill: premultiplied gradient.
    float t = gGradientT(vPos, halfSize, vGradClip.xy);
    vec4 fa = vec4(vFillA.rgb * vFillA.a, vFillA.a);
    vec4 fb = vec4(vFillB.rgb * vFillB.a, vFillB.a);
    vec4 fill = mix(fa, fb, t);

    // Glass: replace what is behind the shape with the blurred backdrop.
    vec4 col = fill;
    if (vShadow.z > 0.0) {
        vec3 bg = texture(BackdropSampler, gl_FragCoord.xy / ScreenSize).rgb;
        bg = gSaturate(bg, vShadow.w);
        col = vec4(bg, 1.0) * (1.0 - fill.a) + fill;
    }

    // Rim shine: thin inner band, brighter on the top-left edge.
    if (vStyle.z > 0.0) {
        float e = 0.5;
        vec2 n = vec2(gSdRoundRect(vPos + vec2(e, 0.0), halfSize, vRadii) - gSdRoundRect(vPos - vec2(e, 0.0), halfSize, vRadii),
                      gSdRoundRect(vPos + vec2(0.0, e), halfSize, vRadii) - gSdRoundRect(vPos - vec2(0.0, e), halfSize, vRadii));
        n = n / max(length(n), 1e-4);
        float lit = 0.5 + 0.5 * dot(n, normalize(vec2(-0.6, -0.8)));
        float band = smoothstep(-1.6, -0.3, d) * (1.0 - smoothstep(-0.5, 0.5, d));
        float a = clamp(vStyle.z * 0.5 * band * (0.3 + 0.7 * lit), 0.0, 1.0);
        col = col * (1.0 - a) + vec4(a);
    }

    // Border: stroke inside the shape edge.
    if (vStyle.x > 0.0) {
        float bd = abs(d + vStyle.x * 0.5) - vStyle.x * 0.5;
        float ba = gCoverage(bd) * vBorder.a;
        col = col * (1.0 - ba) + vec4(vBorder.rgb * ba, ba);
    }

    col *= cov;
    vec4 shadow = vec4(vShadowColor.rgb * shadowA, shadowA);
    col = col + shadow * (1.0 - col.a);
    col *= clipCov * vStyle.w;

    // Pipeline blend must be ONE, ONE_MINUS_SRC_ALPHA (premultiplied). For straight alpha
    // blending define GRAPHINE_STRAIGHT_ALPHA.
#ifdef GRAPHINE_STRAIGHT_ALPHA
    fragColor = vec4(col.rgb / max(col.a, 1e-5), col.a);
#else
    fragColor = col;
#endif
}
