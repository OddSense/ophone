// The candidates for the phone's first wallpaper: one large calm shape, deep color at the top where the clock is.
vec3 pic;
void pane(vec2 p, float d, int lit, int mid, int deep, float wide, float shade, float rim, float solid, float tail) {
    pic *= 1. - shade * exp(-max(d, 0.) / .1) * .8; float in_ = smoothstep(.0012, -.0012, d), u = max(-d, 0.), t = clamp(u / wide, 0., 1.);
    vec3 c = ramp(pow(t, .7), lit, mid, deep); float a = mix(solid, tail, smoothstep(0., 1., t)); vec3 o = blend(pic, c, a); o += hex(lit) * rim * (.55 * exp(-sq(u / .0035)) + .25 * exp(-u / .03)); pic = mix(pic, o, in_);
}
float swing(vec2 p, vec2 at, float turn, float a, float k, float ph) { vec2 s = rot(turn) * (p - at); float b = a * cos(s.x * k + ph) * k; return (s.y - a * sin(s.x * k + ph)) / sqrt(1. + b * b); }
float disc(vec2 p, vec2 at, float r) { return length(p - at) - r; }
//// hero_one
vec3 paint(vec2 p) { ground(0x0b2f9c, .04); melt(p, -.4, 1.1, .7, 0x061a5c); melt(p, .5, .8, .6, 0x1650d0); melt(p, -.3, .2, .5, 0x2a86ff); melt(p, .4, -.9, .6, 0x04154a); pic = melted();
    pane(p, swing(p, vec2(.1, .34), 1.0, .2, 2., .3), 0x8fd0ff, 0x2f7cf5, 0x0a3ac0, .6, .25, .8, .85, .5); pane(p, swing(p, vec2(.12, -.02), .92, .22, 2.1, 1.), 0xb8e6ff, 0x3f9cff, 0x1048d0, .5, .4, .9, .9, .55);
    pane(p, swing(p, vec2(.15, -.36), .84, .22, 2.2, 1.7), 0x6ab8ff, 0x1a5cf0, 0x08249a, .5, .5, .8, .92, .6); pane(p, swing(p, vec2(.15, -.7), .74, .2, 2.3, 2.4), 0xd0f2ff, 0x56b4ff, 0x1450d8, .42, .5, 1., .92, .7); pane(p, swing(p, vec2(.15, -1.02), .6, .17, 2.4, 3.1), 0x4a90ff, 0x1238b8, 0x040f50, .4, .5, .6, .95, .9); return pic; }
//// hero_two
vec3 paint(vec2 p) { ground(0x101a5c, .04); melt(p, -.4, 1.1, .7, 0x0a1240); melt(p, .5, .7, .6, 0x3a2f9c); melt(p, -.2, .1, .5, 0x6a5ae0); melt(p, .3, -1., .6, 0xff7a6a); pic = melted();
    for (int i = 0; i < 6; i++) { float k = float(i); int a = i == 0 ? 0x9fb4ff : i == 1 ? 0xb8a0ff : i == 2 ? 0xf0a0f0 : i == 3 ? 0xff9ac0 : i == 4 ? 0xffb09a : 0xffd8a0, b = i == 0 ? 0x4a5cf0 : i == 1 ? 0x7a4cf0 : i == 2 ? 0xc04ad8 : i == 3 ? 0xf04a90 : i == 4 ? 0xff6a5a : 0xff9a4a, c = i == 0 ? 0x1a1f90 : i == 1 ? 0x2f1a9a : i == 2 ? 0x5a1a9a : i == 3 ? 0x8a1a80 : i == 4 ? 0xa82060 : 0xd04040; pane(p, disc(p, vec2(.62 - k * .05, -1.42 - k * .02), 1.62 - k * .21), a, b, c, .34, .4, .85, .95, .85); } return pic; }
//// hero_three
vec3 paint(vec2 p) { ground(0x0a2a4a, .04); melt(p, -.4, 1.1, .7, 0x04142c); melt(p, .5, .7, .6, 0x0c3f6a); melt(p, -.2, .1, .5, 0x1a7aa0); melt(p, .3, -1., .6, 0x0a3a50); pic = melted();
    pane(p, swing(p, vec2(0, .2), -.7, .24, 2., .2), 0xa0f0f0, 0x2ab0c8, 0x0a4a80, .55, .3, .9, .85, .5); pane(p, swing(p, vec2(0, -.1), .7, .24, 2., 1.2), 0xc0ffe8, 0x3ad0b8, 0x0a6a80, .5, .45, .9, .9, .6); pane(p, swing(p, vec2(0, -.5), -.55, .2, 2.2, 2.4), 0x7ad8ff, 0x1a80d8, 0x0a2f80, .45, .5, .8, .92, .7); pane(p, swing(p, vec2(0, -.85), .5, .17, 2.4, 3.6), 0xe0fff0, 0x6ae8c0, 0x128a8a, .4, .5, 1., .95, .85); return pic; }
//// hero_four
vec3 paint(vec2 p) { vec3 c = blend(0x020308, 0x060d2a, smoothstep(1., -.6, p.y)); pic = c; vec2 o = vec2(-.95, -.55);
    for (int i = 0; i < 5; i++) { float k = float(i), R = 1.42 - k * .19, d = length(p - o - vec2(k * .07, -k * .05)) - R; vec2 n = normalize(p - o); float a = atan(n.y, n.x), l = exp(-sq((a - .28 + k * .09) / .5)), u = max(-d, 0.); pic *= 1. - .6 * exp(-max(d, 0.) / .06); vec3 b = blend(0x1a4cff, 0x6ad0ff, l) * l * (.85 * exp(-u / .11) + .5 * exp(-u / .018)) + .9 * l * exp(-sq(u / .003)); pic = mix(pic + hex(0x2a6cff) * l * .12 * exp(-max(d, 0.) / .1), b + blend(0x02040c, 0x040a22, l), smoothstep(.0012, -.0012, d)); } return pic; }
