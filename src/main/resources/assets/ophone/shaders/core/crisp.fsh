#version 330

uniform sampler2D Sampler0;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

// Every pixel of the picture keeps its own color up to its very edge, and only the line between two of them is smooth, as wide as one pixel of the screen.
void main() {
    vec2 size = vec2(textureSize(Sampler0, 0)), at = texCoord0 * size, wide = max(fwidth(at), vec2(1e-5)), line = floor(at + 0.5);
    vec2 sharp = (line + clamp((at - line) / wide, -0.5, 0.5)) / size;
    fragColor = textureGrad(Sampler0, mix(texCoord0, sharp, lessThan(wide, vec2(1.0))), dFdx(texCoord0), dFdy(texCoord0)) * vertexColor;
}
