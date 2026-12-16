#version 330
in vec2 texCoord;
out vec4 fragColor;

uniform sampler2D uWallpaper;
uniform float uScreenAspect;

void main() {
    vec2 uv = texCoord;
    const float imageAspect = 1920.0 / 1080.0;
    if (uScreenAspect < imageAspect) {
        float crop = uScreenAspect / imageAspect;
        uv.x = 0.44 + (uv.x - 0.5) * crop;
    } else {
        float crop = imageAspect / uScreenAspect;
        uv.y = 0.53 + (uv.y - 0.5) * crop;
    }
    vec3 image = texture(uWallpaper, uv).rgb;
    vec3 dusk = vec3(0.035, 0.040, 0.065);
    fragColor = vec4(mix(image, dusk, 0.24), 1.0);
}
