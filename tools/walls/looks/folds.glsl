// Large soft sheets that lie on each other: each has an edge that catches light, a slow change of color, and a shadow on the one below.
vec3 pic;
void sheet(vec2 p, float d, int lit, int mid, int deep, float wide, float shade, float rim) {
    pic *= 1. - shade * exp(-max(d, 0.) / .09) * .75; float in_ = smoothstep(.0012, -.0012, d), t = clamp(-d / wide, 0., 1.);
    vec3 c = ramp(pow(t, .75), lit, mid, deep); c += rim * exp(-sq(max(-d, 0.) / .004)) * .5 + rim * exp(-max(-d, 0.) / .035) * .22; pic = mix(pic, c, in_);
}
float wave(vec2 p, vec2 at, float turn, float a, float k, float ph) { vec2 s = rot(turn) * (p - at); return (s.y - a * sin(s.x * k + ph) - a * .3 * sin(s.x * k * 1.9 + ph * 1.7)) / sqrt(1. + sq(a * k * cos(s.x * k + ph))); }
//// bluefold
vec3 paint(vec2 p) { ground(0x0c49c8, .05); melt(p, -.4, 1.1, .7, 0x0a2a86); melt(p, .5, .7, .6, 0x2b7df4); melt(p, -.2, .1, .5, 0x58a8ff); pic = melted();
    sheet(p, wave(p, vec2(0, .22), .62, .16, 2.4, .6), 0x7cc4ff, 0x2f80f7, 0x0b3fc0, .6, .35, .5);
    sheet(p, wave(p, vec2(0, -.12), .5, .17, 2.7, 1.5), 0x4fa4ff, 0x1a5ee6, 0x0a2f9c, .5, .5, .45);
    sheet(p, wave(p, vec2(0, -.45), .38, .15, 2.9, 2.5), 0x8fe0ff, 0x2f9df5, 0x0d49bd, .45, .5, .6);
    sheet(p, wave(p, vec2(0, -.82), .2, .13, 3.1, 3.4), 0x3f7cf0, 0x143db0, 0x071c60, .4, .55, .35); return pic; }
//// sunfold
vec3 paint(vec2 p) { ground(0xff8a5c, .05); melt(p, -.4, 1.1, .7, 0x5b3fc4); melt(p, .5, .8, .6, 0xb04fd0); melt(p, .1, .25, .5, 0xff7aa0); pic = melted();
    sheet(p, wave(p, vec2(0, .1), -.55, .17, 2.5, 2.), 0xffb0c8, 0xf0588f, 0x9a2b9c, .55, .35, .5);
    sheet(p, wave(p, vec2(0, -.22), -.42, .15, 2.8, 3.1), 0xffc08a, 0xff6f5e, 0xc42c7c, .5, .45, .5);
    sheet(p, wave(p, vec2(0, -.52), -.3, .14, 3., 4.2), 0xffdf9a, 0xff9a4a, 0xe0425c, .45, .45, .6);
    sheet(p, wave(p, vec2(0, -.84), -.14, .12, 3.2, 5.), 0xfff0c0, 0xffbf5e, 0xf06a3a, .4, .45, .5); return pic; }
//// mintfold
vec3 paint(vec2 p) { ground(0x3fb8a0, .05); melt(p, -.4, 1.1, .7, 0x0f5e63); melt(p, .5, .8, .6, 0x2a9d8f); melt(p, .1, .25, .5, 0x7be0c8); pic = melted();
    sheet(p, wave(p, vec2(.1, .05), 1.02, .13, 2.5, 1.), 0xc8fff0, 0x5fd6be, 0x137a78, .5, .35, .5);
    sheet(p, wave(p, vec2(.15, -.3), .86, .14, 2.8, 2.1), 0x9af5dc, 0x2fbfa8, 0x0b5a62, .45, .45, .5);
    sheet(p, wave(p, vec2(.2, -.66), .7, .12, 3., 3.2), 0xe4ffe0, 0x8ce8a8, 0x1c9a80, .42, .45, .6);
    sheet(p, wave(p, vec2(.2, -1.0), .5, .1, 3.2, 4.), 0x6fe6d2, 0x1a9a94, 0x07444e, .4, .45, .5); return pic; }
//// graphite
vec3 paint(vec2 p) { pic = blend(0x1a1b1f, 0x3c3e44, smoothstep(1.1, -.1, p.y));
    sheet(p, wave(p, vec2(0, .3), .8, .15, 2.3, .2), 0xb9bcc4, 0x54575f, 0x1b1c20, .45, .5, .4);
    sheet(p, wave(p, vec2(.05, -.05), .7, .16, 2.5, 1.2), 0x8d9199, 0x3a3c43, 0x101114, .45, .55, .35);
    sheet(p, wave(p, vec2(.1, -.42), .58, .15, 2.7, 2.2), 0xd8dae0, 0x6d7078, 0x222327, .42, .55, .45);
    sheet(p, wave(p, vec2(.1, -.82), .44, .13, 2.9, 3.2), 0x6e727a, 0x2c2e33, 0x0a0a0c, .4, .55, .3); return pic; }
//// lilacfold
vec3 paint(vec2 p) { ground(0xb9a4ff, .05); melt(p, -.4, 1.1, .7, 0x6f6bd8); melt(p, .5, .8, .6, 0xa98cf5); melt(p, 0., .25, .5, 0xe4c8ff); pic = melted();
    sheet(p, wave(p, vec2(0, .18), .2, .2, 2.9, .2), 0xf4e6ff, 0xc9a6ff, 0x7a5ce0, .5, .3, .5);
    sheet(p, wave(p, vec2(0, -.14), .1, .19, 3.1, 2.1), 0xffe2f6, 0xf0a8e6, 0xa05ed8, .45, .35, .5);
    sheet(p, wave(p, vec2(0, -.48), -.05, .17, 3.2, 4.), 0xe2e4ff, 0x9da6ff, 0x5a52d0, .45, .4, .6);
    sheet(p, wave(p, vec2(0, -.84), .08, .14, 3.4, 5.4), 0xffd8ec, 0xe58ad4, 0x8444b8, .4, .4, .5); return pic; }
//// spectrum
vec3 paint(vec2 p) { pic = blend(0x10131f, 0x2b2150, smoothstep(1.1, .2, p.y)); int a[7] = int[7](0x8a5cff, 0x3f7cff, 0x27b6f5, 0x3fd08a, 0xffd34a, 0xff8f3a, 0xff4f6e);
    for (int i = 0; i < 7; i++) { float k = float(i); int c = a[i]; vec3 l = blend(hex(c), vec3(1), .45), d = blend(hex(c), vec3(.01, 0, .03), .55); float e = wave(p, vec2(0, .42 - k * .21), .32 - k * .02, .12, 2.7, .6 + k * .42);
        pic *= 1. - .5 * exp(-max(e, 0.) / .07) * .8; float t = clamp(-e / .3, 0., 1.); vec3 s = t < .35 ? blend(l, hex(c), t / .35) : blend(hex(c), d, (t - .35) / .65); s += .35 * exp(-sq(max(-e, 0.) / .004)); pic = mix(pic, s, smoothstep(.0012, -.0012, e)); } return pic; }
//// redrock
vec3 paint(vec2 p) { ground(0xffc89a, .05); melt(p, -.3, 1.1, .7, 0x3f6fb5); melt(p, .5, .9, .6, 0x7fa8d8); melt(p, 0., .35, .4, 0xffe0c0); pic = melted();
    sheet(p, wave(p, vec2(-.1, .12), -.72, .12, 2.6, .2), 0xffb98a, 0xd9663a, 0x7a2716, .5, .25, .45);
    sheet(p, wave(p, vec2(.1, -.12), .66, .13, 2.5, 2.), 0xffa06a, 0xc24a24, 0x5c180e, .5, .45, .45);
    sheet(p, wave(p, vec2(0, -.5), -.42, .12, 2.8, 3.6), 0xffcf9a, 0xe88048, 0x8c3018, .45, .5, .5);
    sheet(p, wave(p, vec2(0, -.86), .3, .11, 3., 5.), 0xe8763e, 0xa13a1c, 0x3c0e08, .4, .5, .4); return pic; }
//// curtain
vec3 paint(vec2 p) { float x = p.x + .07 * sin(p.y * 2.1 + .6) + .03 * sin(p.y * 4.3); pic = blend(0x0c1a4a, 0x2f62d8, smoothstep(-1., 1., p.y));
    for (int i = 0; i < 9; i++) { float k = float(i), at = -.5 + k * .125 + .03 * sin(k * 2.3) + .05 * sin(p.y * 1.6 + k * .9); float d = at - x; d = -d; vec3 l = ramp(k / 8., 0x9fd0ff, 0x7aa0ff, 0xb48cff, 0xff9ad8), m = ramp(k / 8., 0x2f78ff, 0x3d55f0, 0x7a3fe8, 0xe04fb0), e = ramp(k / 8., 0x0a2a90, 0x141c80, 0x33127a, 0x701a60); d = -d;
        pic *= 1. - .55 * exp(-max(d, 0.) / .05); float t = clamp(-d / .17, 0., 1.); vec3 c = t < .4 ? blend(l, m, t / .4) : blend(m, e, (t - .4) / .6); c *= .75 + .35 * smoothstep(-1.1, 1., p.y); pic = mix(pic, c + .25 * exp(-sq(max(-d, 0.) / .003)), smoothstep(.0012, -.0012, d)); } return pic; }
