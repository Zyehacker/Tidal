#version 330

uniform sampler2D uSource;

layout(std140) uniform KawaseParams {
    vec2 uTexelSize;
    float uOffset;
    float _pad0;
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    // 5-tap Dual-Kawase downsample (center weighted 4, corners weighted 1).
    vec2 halfPixel = uTexelSize * max(0.5, uOffset);
    vec3 color = texture(uSource, texCoord).rgb * 4.0;
    color += texture(uSource, texCoord + halfPixel * vec2(-1.0, -1.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2( 1.0, -1.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2(-1.0,  1.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2( 1.0,  1.0)).rgb;
    fragColor = vec4(color * 0.125, 1.0);
}
