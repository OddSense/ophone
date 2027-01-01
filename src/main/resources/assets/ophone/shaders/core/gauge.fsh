#version 330

// What takes the picture back to the world, the boxes that somebody is in, and after the first four the ones that something else is in.
layout(std140) uniform Who {
    mat4 Back;
    vec4 Least[16];
    vec4 Most[16];
};

// How far away everything is, as the game has remembered it for whatever it draws next.
uniform sampler2D Sampler0;

in vec2 texCoord;

out vec4 fragColor;

bool inside(vec3 place, int from, int to) {
    for (int i = from; i < to; i++) if (all(greaterThan(place, Least[i].xyz)) && all(lessThan(place, Most[i].xyz))) return true;
    return false;
}

void main() {
    float depth = texelFetch(Sampler0, ivec2(gl_FragCoord.xy), 0).r;
    // The last number is one over how far ahead it is.
    vec4 at = Back * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    float over = depth >= 1.0 ? 0.0 : clamp(at.w * 0.25, 0.0, 1.0);
    vec3 place = at.xyz / at.w;
    bool them = depth < 1.0 && inside(place, 0, 4) && !inside(place, 4, 16);
    // One color can only count to 255, so it takes two.
    float whole = floor(over * 65535.0 + 0.5), large = floor(whole / 256.0);
    fragColor = vec4(large / 255.0, (whole - large * 256.0) / 255.0, them ? 1.0 : 0.0, 1.0);
}
