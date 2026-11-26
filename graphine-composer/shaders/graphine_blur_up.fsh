#version 330 core
layout(location = 0) in vec2 vUv;
uniform sampler2D Source;
uniform vec2 HalfPixel;
layout(location = 0) out vec4 fragColor;
void main() {
    vec4 sum = texture(Source, vUv + vec2(-HalfPixel.x * 2.0, 0.0));
    sum += texture(Source, vUv + vec2(-HalfPixel.x, HalfPixel.y)) * 2.0;
    sum += texture(Source, vUv + vec2(0.0, HalfPixel.y * 2.0));
    sum += texture(Source, vUv + vec2(HalfPixel.x, HalfPixel.y)) * 2.0;
    sum += texture(Source, vUv + vec2(HalfPixel.x * 2.0, 0.0));
    sum += texture(Source, vUv + vec2(HalfPixel.x, -HalfPixel.y)) * 2.0;
    sum += texture(Source, vUv + vec2(0.0, -HalfPixel.y * 2.0));
    sum += texture(Source, vUv + vec2(-HalfPixel.x, -HalfPixel.y)) * 2.0;
    fragColor = vec4((sum / 12.0).rgb, 1.0);
}
