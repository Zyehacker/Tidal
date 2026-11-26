#version 330

uniform sampler2D Sampler0;

in vec2 texCoord;
in vec4 tint;

out vec4 fragColor;

float median(float r, float g, float b) {
    return max(min(r, g), min(max(r, g), b));
}

void main() {
#ifdef GRAPHINE_BITMAP
    float coverage = texture(Sampler0, texCoord).a;
#else
    float distance = median(texture(Sampler0, texCoord).rgb.r,
            texture(Sampler0, texCoord).rgb.g,
            texture(Sampler0, texCoord).rgb.b);
    vec2 unitRange = vec2(6.0) / vec2(textureSize(Sampler0, 0));
    vec2 screenTexSize = 1.0 / max(fwidth(texCoord), vec2(0.000001));
    float screenRange = max(0.5 * dot(unitRange, screenTexSize), 1.0);
    float coverage = clamp((distance - 0.5) * screenRange + 0.5, 0.0, 1.0);
#endif
    float alpha = tint.a * coverage;
    if (alpha <= 0.001) discard;
    fragColor = vec4(tint.rgb * alpha, alpha);
}
