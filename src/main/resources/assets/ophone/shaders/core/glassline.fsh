#version 330

// The word as a line: red is how near to the middle of it, green whether it's there at all. Then what's behind it.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(std140) uniform Word {
    // This picture in pixels, how wide the line is, and how strong all of it is.
    vec4 Size;
    // Where the top and the bottom of this picture are on what's behind it, from 0 at its bottom to 1 at its top.
    vec4 Place;
};

in vec2 texCoord;

out vec4 fragColor;

const vec2 AROUND[8] = vec2[](vec2(1.0, 0.0), vec2(0.7071, 0.7071), vec2(0.0, 1.0), vec2(-0.7071, 0.7071), vec2(-1.0, 0.0), vec2(-0.7071, -0.7071), vec2(0.0, -1.0), vec2(0.7071, -0.7071));
// From the upper left.
const vec2 LIGHT = vec2(-0.5547, 0.8321);

vec3 behind(vec2 at) {
    return texture(Sampler1, vec2(at.x, mix(Place.y, Place.x, at.y))).rgb;
}

void main() {
    vec2 dot1 = 1.0 / Size.xy;
    float wide = Size.z;
    // How high the glass is here and which way it goes up. Looking a little around makes one surface of it where the line crosses itself.
    float high = texture(Sampler0, texCoord).r * 2.0, all = 2.0;
    vec2 up = vec2(0.0);
    for (int i = 0; i < 8; i++) {
        float near = texture(Sampler0, texCoord + AROUND[i] * wide * 0.10 * dot1).r, far = texture(Sampler0, texCoord + AROUND[i] * wide * 0.2 * dot1).r;
        high += near + far * 0.5;
        all += 1.5;
        up += AROUND[i] * (near * 2.0 + far);
    }
    high /= all;
    float there = texture(Sampler0, texCoord).g, steep = length(up);
    vec2 in1 = steep > 0.0001 ? up / steep : vec2(0.0);
    // On the ridge in the middle there's no direction.
    in1 *= smoothstep(0.0, 1.2, steep);
    float edge = clamp(1.0 - high, 0.0, 1.0);

    // The nearer to the edge, the farther away is what can be seen in it, and the colors of the light come apart a little.
    float bend = pow(edge, 2.4) * wide * 1.9;
    vec2 off = in1 * bend * dot1;
    vec3 color = vec3(behind(texCoord + off * 0.94).r, behind(texCoord + off).g, behind(texCoord + off * 1.06).b);
    float gray = dot(behind(texCoord), vec3(0.3, 0.59, 0.11)), bright = smoothstep(0.55, 0.92, gray);
    color = clamp(mix(vec3(dot(color, vec3(0.3, 0.59, 0.11))), color, 1.18), 0.0, 1.0);
    color = mix(color, vec3(1.0), mix(0.17, 0.3, bright));

    float toward = dot(-in1, LIGHT), rim = smoothstep(0.42, 0.86, edge), line = smoothstep(0.66, 0.92, edge);
    // On something bright only what's darker shows where glass is.
    color *= 1.0 - bright * (0.06 + 0.42 * rim * (1.0 - 0.75 * max(toward, 0.0)));
    color *= 1.0 - (1.0 - bright) * 0.16 * rim * (1.0 - abs(toward));
    float shine = rim * (pow(max(toward, 0.0), 1.8) * 0.95 + pow(max(-toward, 0.0), 2.6) * 0.62) + line * 0.2 * (1.0 - bright) + pow(max(toward, 0.0), 1.5) * smoothstep(0.1, 0.7, edge) * 0.16;
    color = mix(color, vec3(1.0), clamp(shine, 0.0, 1.0));

    float shade = 0.0;
    for (int i = 0; i < 8; i++) {
        vec2 from = texCoord + vec2(-0.1, 0.34) * wide * dot1;
        shade += texture(Sampler0, from + AROUND[i] * wide * 0.28 * dot1).g * 0.075 + texture(Sampler0, from + AROUND[i] * wide * 0.62 * dot1).g * 0.05;
    }
    shade *= 0.26;
    float alpha = there + shade * (1.0 - there);
    // Nothing is left out, or what was there in the picture before would stay.
    fragColor = alpha < 0.002 ? vec4(0.0) : vec4(color * there / alpha, alpha * Size.w);
}
