#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// The picture, and how far away everything in it is.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

in vec2 texCoord;

out vec4 fragColor;

const int COUNT = 56;
const float GOLDEN = 2.39996323;

// One over the distance, and by how much of the height a dot is spread there. Bokeh.java does the same.
vec2 look(vec2 at) {
    vec4 color = texture(Sampler1, 0.5 + (at * 2.0 - 1.0) * ColorModulator.xy);
    float over = (color.r * 65280.0 + color.g * 255.0) / 65535.0 * 4.0, off = max(max(TextureMat[0].x - over, over - TextureMat[0].y), 0.0);
    return vec2(over, color.b > 0.5 ? 0.0 : min(TextureMat[0].w, off * TextureMat[0].z));
}

void main() {
    vec2 here = look(texCoord);
    float reach = TextureMat[0].w, all = 1.0, soft = ModelOffset.y, front = 0.0, dot1 = 1.0 / soft;
    // What's in front is on a layer of its own, which covers as much of the rest as it would in a real lens.
    vec3 before = vec3(0.0), sum = texture(Sampler0, texCoord).rgb;
    sum *= sum;
    // Every dot looks into other directions than the ones next to it, and what that leaves is gone once a few of them are mixed.
    float turn = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) * 6.2831853;
    for (int i = 1; i <= COUNT; i++) {
        float away = reach * sqrt((float(i) - 0.5) / float(COUNT)), angle = float(i) * GOLDEN + turn;
        vec2 at = clamp(texCoord + vec2(cos(angle) / ModelOffset.x, sin(angle)) * away, 0.0, 1.0);
        vec2 there = look(at);
        float spread = there.x < here.x * 0.985 ? min(there.y, here.y) : there.y, much = clamp((spread - away) * soft + 0.5, 0.0, 1.0);
        vec3 color = texture(Sampler0, at).rgb;
        color *= color;
        if (there.x > here.x * 1.015) {
            much *= min(12.0, reach * reach / max(dot1 * dot1, spread * spread));
            front += much;
            before += color * much;
            much = 0.0;
        }
        sum += mix(sum / all, color, much);
        all += 1.0;
    }
    float cover = min(1.0, front / float(COUNT));
    sum = sum / all * (1.0 - cover);
    if (front > 0.0) sum += before / front * cover;
    // The upper half says how soft it is itself, and the lower one how much of something soft is in front of what isn't.
    fragColor = vec4(sqrt(sum), here.y > 0.0 ? 0.5 + 0.5 * here.y / max(reach, 1.0e-5) : 0.498 * cover);
}
