#version 330

uniform sampler2D Sampler0;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 sourceSize = vec2(textureSize(Sampler0, 0));
    vec2 uv = texCoord;
    vec2 texel = 1.0 / sourceSize;

    vec3 color = texture(Sampler0, uv).rgb * 0.25;
    color += (texture(Sampler0, uv + vec2(texel.x, 0.0)).rgb
            + texture(Sampler0, uv - vec2(texel.x, 0.0)).rgb
            + texture(Sampler0, uv + vec2(0.0, texel.y)).rgb
            + texture(Sampler0, uv - vec2(0.0, texel.y)).rgb) * 0.125;
    color += (texture(Sampler0, uv + texel).rgb
            + texture(Sampler0, uv - texel).rgb
            + texture(Sampler0, uv + vec2(texel.x, -texel.y)).rgb
            + texture(Sampler0, uv + vec2(-texel.x, texel.y)).rgb) * 0.0625;
    fragColor = vec4(color, 1.0);
}
