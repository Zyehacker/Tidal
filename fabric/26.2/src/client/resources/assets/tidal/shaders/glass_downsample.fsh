#version 330

uniform sampler2D uSource;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texel = 1.0 / vec2(textureSize(uSource, 0));
    // The half-resolution pixel spans a 2x2 source footprint. Sampling only
    // quarter-texel offsets aliases block edges into the shared blur.
    vec3 color = texture(uSource, texCoord + texel * vec2(-0.5, -0.5)).rgb;
    color += texture(uSource, texCoord + texel * vec2( 0.5, -0.5)).rgb;
    color += texture(uSource, texCoord + texel * vec2(-0.5,  0.5)).rgb;
    color += texture(uSource, texCoord + texel * vec2( 0.5,  0.5)).rgb;
    fragColor = vec4(color * 0.25, 1.0);
}
