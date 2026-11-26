#version 330 core
// MSDF glyph / icon quad. Text and monochrome icons share this shader.
// mode 0 = MSDF (tinted by vColor), mode 1 = plain RGBA bitmap (drawn as baked, alpha from vColor).
// Inputs map 1:1 to the GLYPH record in DrawList (see docs/SHADER_CONTRACT.md).

layout(location = 0) in vec2 vUv;
layout(location = 1) in vec4 vColor;   // straight RGBA from the int colour, alpha already multiplied by record alpha
layout(location = 2) in vec4 vInfo;    // pxRange, quadW, quadH, mode
layout(location = 3) in vec4 vCell;    // cellW, cellH (atlas px), clipRadius, unused
layout(location = 4) in vec4 vClip;    // clip x, y, w, h in screen px (w <= 0: no clip)

uniform sampler2D AtlasSampler;
uniform vec2 ScreenSize;

layout(location = 0) out vec4 fragColor;

#moj_import <graphine_sdf.glsl>

void main() {
    vec4 texel = texture(AtlasSampler, vUv);
    float a;
    vec3 rgb = vColor.rgb;
    if (vInfo.w < 0.5) {
        a = gMsdfCoverage(texel.rgb, vInfo.x, vInfo.yz, vCell.xy);
    } else {
        a = texel.a;
        rgb = texel.rgb;
    }
    a *= vColor.a;
    if (vClip.z > 0.0) {
        vec2 cc = vClip.xy + vClip.zw * 0.5;
        a *= gCoverage(gSdRoundRect(gl_FragCoord.xy - cc, vClip.zw * 0.5, vec4(vCell.z)));
    }
    fragColor = vec4(rgb * a, a);   // premultiplied
}
