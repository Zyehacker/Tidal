#version 330

uniform sampler2D uSource;
uniform vec2 uTexelSize;
uniform vec2 uDirection;
uniform float uRadius;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 stepUv = uTexelSize * uDirection * uRadius;
    vec3 color = texture(uSource, texCoord).rgb * 0.227027;
    color += texture(uSource, texCoord + stepUv * 1.384615).rgb * 0.316216;
    color += texture(uSource, texCoord - stepUv * 1.384615).rgb * 0.316216;
    color += texture(uSource, texCoord + stepUv * 3.230769).rgb * 0.070270;
    color += texture(uSource, texCoord - stepUv * 3.230769).rgb * 0.070270;
    fragColor = vec4(color, 1.0);
}
