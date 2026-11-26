#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

uniform sampler2D Sampler0;

in vec4 vertexColor;
in vec2 atlasUv;
in vec2 cellSize;
in vec2 glyphStyle;

out vec4 fragColor;

float median3(vec3 value) {
    return max(min(value.r, value.g), min(max(value.r, value.g), value.b));
}

void main() {
    vec4 sampleColor = texture(Sampler0, atlasUv);
    float coverage;
    if (glyphStyle.y > 0.5) {
        coverage = sampleColor.a;
    } else {
        float signedDistance = median3(sampleColor.rgb) - 0.5;
        vec2 unitRange = vec2(glyphStyle.x) / max(cellSize, vec2(1.0));
        vec2 screenTexSize = 1.0 / max(fwidth(atlasUv), vec2(0.000001));
        float screenPxRange = max(0.5 * dot(unitRange, screenTexSize), 1.0);
        coverage = clamp(signedDistance * screenPxRange + 0.5, 0.0, 1.0);
    }

    float alpha = vertexColor.a * coverage * ColorModulator.a;
    if (alpha <= 0.0) discard;
    fragColor = vec4(vertexColor.rgb * ColorModulator.rgb, alpha);
}
