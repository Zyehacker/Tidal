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
out vec2 atlasUv;
out vec2 cellSize;
out vec2 glyphStyle;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    atlasUv = UV0;
    cellSize = UV1 * 1024.0;
    glyphStyle = UV2 * vec2(32.0, 1.0);
}
