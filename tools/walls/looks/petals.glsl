// Flowers made of light: petals around a middle, each one see-through at its tip.
vec3 pic;
void petal(vec2 p, float turn, float far, float long_, float wide, int in_, int out_, float much) {
    vec2 s = rot(turn) * p; s.x -= far; float u = s.x / long_; if (u < -.02 || u > 1.02) { } u = clamp(u, 0., 1.); float w = wide * pow(sin(3.14159 * pow(u, .72)), .8) + .0005, v = s.y / w, e = (abs(s.y) - w); if (s.x < 0. || s.x > long_) e = .02;
    float in2 = smoothstep(.0014, -.0014, e), over = s.x / long_; pic *= 1. - .38 * exp(-max(e, 0.) / .03) * step(0., s.x) * smoothstep(1., .8, over);
    vec3 c = blend(in_, out_, pow(u, .8)); float crease = .78 + .22 * smoothstep(0., .5, abs(v)) + .16 * smoothstep(.5, 1., v) - .2 * smoothstep(0., -1., v); c *= crease; c += .3 * exp(-sq(e / .0035)) * (.4 + .6 * u) * blend(out_, 0xffffff, .5) + .12 * exp(e / .03) * blend(out_, 0xffffff, .3);
    pic = mix(pic, c, in2 * much);
}
//// peony
vec3 paint(vec2 p) { pic = blend(0x14040e, 0x32092a, smoothstep(.9, -.9, p.y)); vec2 m = p - vec2(.02, -.34); pic += .22 * hex(0xff3f8f) * exp(-dot(m, m) / .35);
    for (int r = 0; r < 5; r++) { int n = 11 - r; for (int i = 0; i < n; i++) { float k = float(i), R = float(r); petal(m, 6.28318 * (k + R * .5) / float(n) + R * .37, .0, .72 - R * .125, .2 - R * .026, r < 2 ? 0x8a1250 : 0xd42a78, r < 1 ? 0xff7ab0 : r < 3 ? 0xffa6c8 : 0xffd6e4, .93); } }
    return pic + .5 * hex(0xffd08a) * exp(-dot(m, m) / .0016); }
//// lotus
vec3 paint(vec2 p) { ground(0x9fc4ff, .05); melt(p, -.4, 1., .7, 0x4f6ee8); melt(p, .5, .7, .6, 0x8a7cff); melt(p, 0., -.3, .6, 0xffc0dc); melt(p, .3, -1., .5, 0x6fb6ff); pic = melted(); vec2 m = p - vec2(0., -.92);
    for (int r = 0; r < 4; r++) { int n = 9 - 2 * r; for (int i = 0; i < n; i++) { float R = float(r), k = float(n - 1) * .5 - floor(float(i) * .5); if (i % 2 == 1) k = -k; petal(m, 1.5708 + k * (.36 - R * .02), .0, 1.08 - R * .2 - abs(k) * .05, .17 - R * .012, r < 2 ? 0x8a5ce8 : 0xf07ab8, r < 1 ? 0xe4c8ff : r < 2 ? 0xffd0ee : 0xfff0f6, .92); } } return pic; }
//// iris
vec3 paint(vec2 p) { pic = blend(0x04081c, 0x0a1a4a, smoothstep(.9, -.9, p.y)); vec2 m = p - vec2(.16, -.42); pic += .25 * hex(0x3f6bff) * exp(-dot(m, m) / .4);
    for (int r = 0; r < 4; r++) for (int i = 0; i < 7; i++) { float k = float(i), R = float(r); petal(m, 6.28318 * (k + R * .5) / 7. + R * .2 + .3, .0, .86 - R * .18, .24 - R * .035, r < 2 ? 0x141c8c : 0x4b2fd0, r < 1 ? 0x5f8cff : r < 2 ? 0x8fb4ff : 0xd0c4ff, .9); }
    return pic + .6 * hex(0xffe08a) * exp(-dot(m, m) / .0022); }
//// marigold
vec3 paint(vec2 p) { pic = blend(0x0a0402, 0x2a0e04, smoothstep(.9, -.9, p.y)); vec2 m = p - vec2(-.2, -.5); pic += .25 * hex(0xff7a1a) * exp(-dot(m, m) / .4);
    for (int r = 0; r < 7; r++) { int n = 17 - r; for (int i = 0; i < n; i++) { float k = float(i), R = float(r); petal(m, 6.28318 * (k + R * .5) / float(n) + R * .21, .0, .84 - R * .1, .1 - R * .007, r < 3 ? 0xa02a06 : 0xe06a10, r < 2 ? 0xff9a2e : 0xffc85a, .94); } } return pic; }
