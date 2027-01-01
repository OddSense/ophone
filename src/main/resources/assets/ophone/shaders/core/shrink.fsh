#version 330

#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

in vec2 texCoord;

out vec4 fragColor;

// The part of the window that's in the photo, in a smaller picture.
void main() {
    vec2 step = vec2(dFdx(texCoord.x), dFdy(texCoord.y)) * 0.25;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        vec2 at = texCoord + step * vec2((i & 1) * 2 - 1, (i >> 1) * 2 - 1);
        sum += texture(Sampler0, 0.5 + (at * 2.0 - 1.0) * ColorModulator.xy).rgb;
    }
    fragColor = vec4(sum * 0.25, 1.0);
}
