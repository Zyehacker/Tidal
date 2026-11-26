#version 330

uniform sampler2D Sampler0;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0, 0));
    vec2 d = texel * 0.5;
    vec4 color = texture(Sampler0, texCoord) * 0.25;
    color += texture(Sampler0, texCoord + vec2(-d.x, -d.y)) * 0.125;
    color += texture(Sampler0, texCoord + vec2(d.x, -d.y)) * 0.125;
    color += texture(Sampler0, texCoord + vec2(-d.x, d.y)) * 0.125;
    color += texture(Sampler0, texCoord + vec2(d.x, d.y)) * 0.125;
    color += texture(Sampler0, texCoord + vec2(-texel.x, 0.0)) * 0.0625;
    color += texture(Sampler0, texCoord + vec2(texel.x, 0.0)) * 0.0625;
    color += texture(Sampler0, texCoord + vec2(0.0, -texel.y)) * 0.0625;
    color += texture(Sampler0, texCoord + vec2(0.0, texel.y)) * 0.0625;
    fragColor = color;
}
