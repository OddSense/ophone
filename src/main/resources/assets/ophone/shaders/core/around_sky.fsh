#version 330

#moj_import <ophone:around.glsl>

// What's behind everything else: the sky with its flat, square clouds, or what another world has instead.
in vec2 texCoord;

out vec4 fragColor;

const float CLOUDS = 192.0, CELL = 12.0;

float chance(vec2 at) {
    at = fract(at * vec2(0.1031, 0.1130));
    at += dot(at, at.yx + 33.33);
    return fract((at.x + at.y) * at.x);
}

// Smooth hills of chance, so clouds come in groups.
float hills(vec2 at) {
    vec2 cell = floor(at), part = fract(at);
    part = part * part * (3.0 - 2.0 * part);
    return mix(mix(chance(cell), chance(cell + vec2(1.0, 0.0)), part.x), mix(chance(cell + vec2(0.0, 1.0)), chance(cell + vec2(1.0, 1.0)), part.x), part.y);
}

void main() {
    vec2 at = texCoord * 2.0 - 1.0;
    vec3 way = normalize(Ahead.xyz + Right.xyz * at.x + Up.xyz * at.y), color = air(way);
    if (Air.y < 0.5 && way.y > 0.02 && Eye.y < CLOUDS) {
        float far = (CLOUDS - Eye.y) / way.y;
        vec2 cell = floor((Eye.xz + way.xz * far) / CELL);
        float there = step(0.6, hills(cell / 5.0) * 0.75 + chance(cell) * 0.25) * (1.0 - smoothstep(250.0, 900.0, far));
        color = mix(color, mix(vec3(1.0), vec3(0.11, 0.13, 0.2), Air.x), there * mix(0.8, 0.5, Air.x));
    }
    fragColor = vec4(color, 1.0);
}
