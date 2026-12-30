#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// The blocks, how light it is already, and how far away everything is that's on the screen.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec3 place;
in vec3 facing;
in vec4 vertexColor;
in vec2 texCoord0;
in vec2 lightCoord;

out vec4 fragColor;

void main() {
    // Something else is in front of it, or it isn't there anymore.
    float seen = 1.0 - texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).r;
    if (abs((1.0 - gl_FragCoord.z) / max(seen, 1.0e-7) - 1.0) > 0.015) discard;
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a < 0.3) discard;

    // Nothing else needs this matrix here: where the light goes and how strong it is, where it comes from and how far it gets, and how wide its middle and all of it are.
    vec3 aim = TextureMat[0].xyz, from = TextureMat[1].xyz;
    float strong = TextureMat[0].w, far = TextureMat[1].w, middle = TextureMat[2].x, wide = TextureMat[2].y;
    vec3 way = place - from;
    float away = max(length(way), 0.01);
    way /= away;
    float off = acos(clamp(dot(way, aim), -1.0, 1.0));
    // A bright spot, a thin ring around it from the mirror behind the lamp, and soft light next to that.
    float spot = 1.0 - smoothstep(middle * 0.57, middle * 1.1, off);
    float ring = exp(-pow((off - middle * 1.15) / (middle * 0.1), 2.0)) * 0.07;
    float spill = (1.0 - smoothstep(middle * 0.83, wide, off)) * 0.26;
    float fade = (1.0 - smoothstep(far * 0.45, far, away)) / (1.0 + away * away * 0.011);
    float face = 0.3 + 0.7 * max(dot(normalize(facing), -way), 0.0);
    float light = (spot + ring + spill) * fade * face * strong;
    if (light < 0.002) discard;

    // What's bright already hardly gets any brighter.
    vec3 before = texture(Sampler2, lightCoord).rgb;
    float fog = total_fog_value(sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd);
    fragColor = vec4(color.rgb * vertexColor.rgb * vec3(1.0, 0.97, 0.89) * light * (1.0 - 0.88 * before) * (1.0 - fog * FogColor.a), 0.0);
}
