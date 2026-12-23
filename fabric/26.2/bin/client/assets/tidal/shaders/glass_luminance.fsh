#version 330

uniform sampler2D uWorld;
uniform sampler2D uBlurred;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    float worldLuminance = 0.0;
    float blurredLuminance = 0.0;
    const int GRID = 32;
    for (int y = 0; y < GRID; y++) {
        for (int x = 0; x < GRID; x++) {
            vec2 uv = (vec2(float(x), float(y)) + vec2(0.5)) / float(GRID);
            vec3 world = texture(uWorld, uv).rgb;
            vec3 blurred = texture(uBlurred, uv).rgb;
            worldLuminance += dot(world, vec3(0.2126, 0.7152, 0.0722));
            blurredLuminance += dot(blurred, vec3(0.2126, 0.7152, 0.0722));
        }
    }
    float samples = float(GRID * GRID);
    fragColor = vec4(worldLuminance / samples, blurredLuminance / samples, 0.0, 1.0);
}
