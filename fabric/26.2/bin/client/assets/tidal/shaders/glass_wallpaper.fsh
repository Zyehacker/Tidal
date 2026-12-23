#version 330

uniform sampler2D uWallpaper;

layout(std140) uniform WallpaperParams {
    float uScreenAspect;
    float uFlipY;
    float _pad0;
    float _pad1;
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    // OpenGL's screenquad has v=0 at bottom while NativeImage row 0 is top.
    if (uFlipY < 0.5) {
        uv.y = 1.0 - uv.y;
    }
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
