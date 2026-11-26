#version 330 core
// Dual-Kawase downsample pass. Run N times into progressively smaller targets, then the
// matching upsample pass N times back up. Executed once per frame and only if the frame's
// DrawList contains at least one backdrop-sampling rect.
layout(location = 0) in vec2 vUv;
uniform sampler2D Source;
uniform vec2 HalfPixel;   // 0.5 / source texel size
layout(location = 0) out vec4 fragColor;
void main() {
    vec4 sum = texture(Source, vUv) * 4.0;
    sum += texture(Source, vUv - HalfPixel.xy);
    sum += texture(Source, vUv + HalfPixel.xy);
    sum += texture(Source, vUv + vec2(HalfPixel.x, -HalfPixel.y));
    sum += texture(Source, vUv - vec2(HalfPixel.x, -HalfPixel.y));
    fragColor = vec4((sum / 8.0).rgb, 1.0);
}
