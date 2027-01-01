#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

out vec3 place;
out vec4 vertexColor;
out vec2 texCoord0;
out vec2 lightCoord;

void main() {
    // The camera never moves, everything else does, so it's just as exact far away from the middle of the world.
    place = Position + ModelOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(place, 1.0);
    vertexColor = Color;
    texCoord0 = UV0;
    lightCoord = vec2(UV2) / 240.0;
}
