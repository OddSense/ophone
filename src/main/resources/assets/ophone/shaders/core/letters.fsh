#version 330

uniform sampler2D Sampler0;

in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

// The game makes the edges of its letters dark as well as see-through, so small ones come out thin with something like a shadow around them.
// Here only how much of a pixel a letter covers counts, and its color stays what it is.
void main() {
    float there = texture(Sampler0, texCoord0).r;
    if (there < 0.004) discard;
    fragColor = vec4(vertexColor.rgb, vertexColor.a * pow(there, 0.85));
}
