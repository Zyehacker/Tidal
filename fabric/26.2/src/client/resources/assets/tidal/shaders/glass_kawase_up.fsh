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
    // 8-tap Dual-Kawase tent upsample (cardinals weighted 2, diagonals weighted 1).
    vec2 halfPixel = uTexelSize * max(0.5, uOffset);
    vec3 color = texture(uSource, texCoord + halfPixel * vec2(-2.0,  0.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2(-1.0,  1.0)).rgb * 2.0;
    color += texture(uSource, texCoord + halfPixel * vec2( 0.0,  2.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2( 1.0,  1.0)).rgb * 2.0;
    color += texture(uSource, texCoord + halfPixel * vec2( 2.0,  0.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2( 1.0, -1.0)).rgb * 2.0;
    color += texture(uSource, texCoord + halfPixel * vec2( 0.0, -2.0)).rgb;
    color += texture(uSource, texCoord + halfPixel * vec2(-1.0, -1.0)).rgb * 2.0;
    fragColor = vec4(color / 12.0, 1.0);
}
