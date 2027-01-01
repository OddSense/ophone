#version 330

uniform sampler2D Sampler0;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

// The game leaves what's clear in its picture, like the thin line above a flat horizon where it draws no sky. The color there is still the right one.
void main() {
    fragColor = vec4(texture(Sampler0, texCoord0).rgb * vertexColor.rgb, 1.0);
}
