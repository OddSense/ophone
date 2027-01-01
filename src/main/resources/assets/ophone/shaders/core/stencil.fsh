#version 330

// What takes the picture back to the world, the number of whoever was drawn alone, and whether the player's own hand is in the picture.
layout(std140) uniform Alone {
    mat4 Back;
    vec4 Which;
};

// How far away everything is, as numbers, then how far away this one is without anything else, and then the hand.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    float depth = texture(Sampler1, texCoord).r;
    if (depth >= 1.0) discard;
    float alone = clamp((Back * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0)).w * 0.25, 0.0, 1.0);
    vec2 parts = floor(texture(Sampler0, texCoord).rg * 255.0 + 0.5);
    float all = (parts.r * 256.0 + parts.g) / 65535.0;
    // Something's in front of them there, or they were never drawn because nobody should see them.
    if (abs(all - alone) > alone * 0.015 + 0.00006) discard;
    if (Which.y > 0.5 && texture(Sampler2, texCoord).r < 1.0) discard;
    fragColor = vec4(Which.x / 255.0, 0.0, 0.0, 1.0);
}
