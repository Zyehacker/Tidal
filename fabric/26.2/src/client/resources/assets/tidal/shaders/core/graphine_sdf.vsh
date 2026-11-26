#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec2 UV1;
in vec2 UV2;

out vec4 vertexColor;
out vec2 localUv;
out vec2 screenUv;
out vec2 rectStyle;
out vec2 backdropStyle;

void main() {
    vec2 screenSize = UV1 * 8192.0;
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    vertexColor = Color;
    localUv = UV0;
    screenUv = vec2(Position.x / screenSize.x, 1.0 - Position.y / screenSize.y);
    rectStyle.x = UV2.x * 256.0;
    float packedStyle = floor(UV2.y * 65535.0 + 0.5);
    rectStyle.y = mod(packedStyle, 256.0) / 255.0 * 2.0;
    backdropStyle.x = Position.z;
    backdropStyle.y = floor(packedStyle / 256.0) / 255.0 * 3.0;
}
