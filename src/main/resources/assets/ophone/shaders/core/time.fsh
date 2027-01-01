#version 330

// See Figures: how far the edge is, once exact and once further in, and the way out of the digit.
uniform sampler2D Sampler0;
// What's behind the clock, and soft.
uniform sampler2D Sampler1;

in vec2 texCoord0;
in vec2 behind;
in vec4 vertexColor;

out vec4 fragColor;

// In measures of a digit, like everything here.
const float NEAR = 0.03, FAR = 0.13;
// The light comes from above, and a little from the left.
const vec2 LIGHT = vec2(-0.34, -0.94);

void main() {
    vec4 here = texture(Sampler0, texCoord0);
    vec2 at = texCoord0 * vec2(textureSize(Sampler0, 0)) / float(FINE);
    float pixel = max(length(dFdx(at)), length(dFdy(at))), far = (here.a * 2.0 - 1.0) * NEAR, deep = (here.r * 2.0 - 1.0) * FAR;
    float there = clamp(far / pixel + 0.5, 0.0, 1.0);
    // One color and nothing else.
    if (behind.y > 3.0) {
        if (there == 0.0) discard;
        fragColor = vec4(vertexColor.rgb, vertexColor.a * there);
        return;
    }
    float toward = dot(here.gb * 2.0 - 1.0, LIGHT), bright = toward * toward;
    // A hair of light runs along the edge, and where that looks up or down some of it goes into the glass.
    float hair = 1.0 - smoothstep(0.35, 1.0, far / max(0.0105, 1.5 * pixel));
    float light = there * max(hair * (0.4 + 0.55 * bright), 0.26 * bright * exp(-max(deep, 0.0) * 34.0));
    // A small one is hardly wider than that line, and would be nothing but light.
    light *= clamp(0.014 / (1.5 * pixel), 0.4, 1.0);
    // Around it there's a fine dark line, or nobody could tell where it ends on something bright.
    float shade = (1.0 - there) * 0.42 * smoothstep(-0.02, 0.0, far);

    float much = vertexColor.a;
    vec3 glass = vertexColor.rgb * much;
    if (behind.x > -3.0) {
        // It's all there then, and what's behind it is only soft. That's as dark as everything up there.
        vec3 back = texture(Sampler1, clamp(behind, 0.0, 1.0)).rgb * 0.8;
        // On something that's bright already it takes more to be seen.
        much += (1.0 - much) * 0.45 * smoothstep(0.5, 0.75, dot(back, vec3(0.3, 0.59, 0.11)));
        glass = vertexColor.rgb * much + back * (1.0 - much);
        much = 1.0;
    }
    much *= there;
    glass = mix(glass * there, vec3(1.0), light);
    much = mix(much, 1.0, light);
    float all = much + shade * (1.0 - much);
    if (all < 0.004) discard;
    fragColor = vec4(glass / all, all);
}
