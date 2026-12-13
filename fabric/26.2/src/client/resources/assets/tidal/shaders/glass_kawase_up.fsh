#version 330

uniform sampler2D uSource;
uniform vec2 uTexelSize;
uniform float uOffset;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 d = uTexelSize * clamp(uOffset, 1.0, 2.0);
    vec3 color = texture(uSource, texCoord + d * vec2(-1.0, -1.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(1.0, -1.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(-1.0, 1.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(1.0, 1.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(-1.0, 0.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(1.0, 0.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(0.0, -1.0)).rgb;
    color += texture(uSource, texCoord + d * vec2(0.0, 1.0)).rgb;
    fragColor = vec4(color * 0.125, 1.0);
}
