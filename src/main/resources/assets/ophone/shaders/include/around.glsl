#version 330

layout(std140) uniform Place {
    // The ways to the right and up, as long as the edge of the picture is away from its middle, and the way ahead.
    vec4 Right;
    vec4 Up;
    vec4 Ahead;
    // How dark it is outside, which world it is (0 with a sky, 1 with a roof, 2 the End), and from where on the mist starts and there's nothing else.
    vec4 Air;
    // Where the camera is.
    vec4 Eye;
};

// The color of the air that way, which is also what everything far away turns into.
vec3 air(vec3 way) {
    if (Air.y > 1.5) return mix(vec3(0.094, 0.075, 0.094), vec3(0.03, 0.02, 0.045), clamp(way.y * 1.6, 0.0, 1.0));
    if (Air.y > 0.5) return mix(vec3(0.24, 0.05, 0.04), vec3(0.11, 0.02, 0.02), clamp(way.y * 1.4, 0.0, 1.0));
    float up = 1.0 - pow(1.0 - clamp(way.y, 0.0, 1.0), 2.6);
    vec3 day = mix(vec3(0.765, 0.86, 0.985), vec3(0.34, 0.565, 0.93), up), night = mix(vec3(0.062, 0.08, 0.15), vec3(0.016, 0.022, 0.055), up);
    return mix(day, night, Air.x);
}

// What's left of light after it came that far: from 0 to 1, both of a lamp and of the sky.
float curve(float light) {
    return mix(light / (4.0 - 3.0 * light), light, 0.35);
}

vec3 light(vec2 lampAndSky) {
    float lamp = curve(lampAndSky.x), day = curve(lampAndSky.y);
    vec3 least = vec3(0.045), sun = mix(vec3(0.905, 0.9, 0.885), vec3(0.21, 0.25, 0.4), Air.x);
    if (Air.y > 0.5) {
        least = Air.y > 1.5 ? vec3(0.5, 0.48, 0.55) : vec3(0.58, 0.47, 0.44);
        sun = vec3(0.0);
    }
    // By day nobody notices a lamp.
    float seen = lamp * (Air.y > 0.5 ? 1.0 : 1.0 - 0.8 * day * (1.0 - Air.x));
    return min(least + sun * day + vec3(1.0, 0.82, 0.58) * seen, vec3(0.95));
}
