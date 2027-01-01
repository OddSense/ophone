#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// The window, how far away everything in it is, and the soft picture.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

in vec2 texCoord;

out vec4 fragColor;

vec3 look(vec2 at) {
    vec4 color = texture(Sampler1, 0.5 + (at * 2.0 - 1.0) * ColorModulator.xy);
    float over = (color.r * 65280.0 + color.g * 255.0) / 65535.0 * 4.0, off = max(max(TextureMat[0].x - over, over - TextureMat[0].y), 0.0);
    return vec3(over, color.b > 0.5 ? 0.0 : min(TextureMat[0].w, off * TextureMat[0].z), color.b);
}

// The light on somebody. Bokeh.java has the same numbers for the photo.
vec3 shine(vec3 color, int light, float them) {
    vec4 place = TextureMat[2];
    float off = min(1.6, abs((texCoord.x - (place.x + place.z) * 0.5) / max(0.02, (place.z - place.x) * 0.5)));
    float down = (1.0 - texCoord.y - place.y) / max(0.05, place.w - place.y), gray = dot(color, vec3(0.3, 0.59, 0.11));
    vec3 own = color, behind = color;
    if (light == 1) {
        own = 1.0 - pow(1.0 - color, vec3(1.55));
        behind = own * 0.3 + color * 0.7;
    } else if (light == 2) {
        own = color * (1.16 - 0.72 * smoothstep(0.12, 1.05, off));
        own += (own * own * (3.0 - 2.0 * min(own, 1.0)) - own) * 0.45;
        behind = color * 0.62;
    } else if (light == 3 || light == 4) {
        own = (light == 3 ? color : vec3(gray)) * (1.18 - 0.42 * smoothstep(0.35, 1.25, off)) * (1.0 - 0.78 * smoothstep(0.3, 0.95, down));
        behind = vec3(0.0);
    } else if (light == 5) {
        own = vec3(1.0 - pow(1.0 - gray, 1.3));
        behind = vec3(0.965);
    }
    return mix(behind, min(own, 1.0), them);
}

void main() {
    vec2 step = vec2(dFdx(texCoord.x), dFdy(texCoord.y)), dot2 = 1.0 / vec2(textureSize(Sampler2, 0));
    vec3 here = look(texCoord), color = texture(Sampler0, 0.5 + (texCoord * 2.0 - 1.0) * ColorModulator.xy).rgb, sum = vec3(0.0);
    // In pixels of the soft picture, which is half as large.
    float size = TextureMat[0].w * ModelOffset.y * 0.5, own = here.y * ModelOffset.y * 0.5, all = 0.0, them = 0.0, spilled = 0.0;
    for (int i = 0; i < 9; i++) {
        vec2 off = vec2(i % 3 - 1, i / 3 - 1);
        vec4 one = texture(Sampler2, texCoord + off * dot2);
        // What's sharp stays out of what's soft, but between two soft things there'd be a line.
        float soft = max(0.0, one.a * 2.0 - 1.0) * size, least = min(soft, own), both = min(1.0, least / 4.0), away = (soft - own) / (1.0 + least);
        float much = 0.0005 + mix(1.0 / (1.0 + 8.0 * away * away), 1.0, both);
        sum += one.rgb * much;
        all += much;
        if (one.a < 0.5) spilled += one.a * 2.0 * much;
        them += look(texCoord + off * step).z / 9.0;
    }
    // Something soft in front comes over the edge of what's sharp.
    float part = max(smoothstep(0.0, 1.0, (here.y * ModelOffset.y - 0.5) / 1.6), min(1.0, spilled / all * 2.0));
    color = mix(color, sum / all, part);
    int light = int(TextureMat[1].x + 0.5);
    if (light > 0) color = mix(color, shine(color, light, them), TextureMat[1].y);
    fragColor = vec4(color, 1.0);
}
