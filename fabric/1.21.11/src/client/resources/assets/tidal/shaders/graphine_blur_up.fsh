#version 330

uniform sampler2D Sampler0;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0, 0));
    vec2 d = texel * 0.5;
    vec4 color = texture(Sampler0, texCoord + vec2(-d.x, -d.y));
    color += texture(Sampler0, texCoord + vec2(d.x, -d.y));
    color += texture(Sampler0, texCoord + vec2(-d.x, d.y));
    color += texture(Sampler0, texCoord + vec2(d.x, d.y));
    fragColor = color * 0.25;
}
