#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
// Where it is in the picture of what's behind it, or something far outside of that if there is none.
in ivec2 UV2;

out vec2 texCoord0;
out vec2 behind;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    behind = vec2(UV2) / 8192.0;
    vertexColor = Color;
}
