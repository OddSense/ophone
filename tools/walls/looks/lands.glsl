#include world
#include grow
#ifdef VALLEY
float LAND(vec2 c) { return shape(c, 13., 7., 8., 100.); }
uvec4 column(vec2 c) { start(c); float wood = smoothstep(.36, .6, vn(c * .035 + 3.)); forest(c, 9., .8 * wood, 2, 2., 36., 0.); forest(c, 13., .4 * (1. - wood), 1, 2., 14., 1.); tree(c - vec2(-6, 7), LAND(vec2(-6, 7)), 1, .7); plant(c, .5, .2, 2., 26.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) return tLeaf(hex(LEAF) * (.82 + .36 * ID)); if (what == 2) return face == 0 ? tBark(0x6b4c2e) : tRing(0xb08a55, 0x6b4c2e); if (what == 3) return (at(c).w & 15u) == 1u ? growing(GRASS, ID, PX) : bloomy(ID < .4 ? hex(0xffffff) : ID < .7 ? hex(0xffd23c) : hex(0xe84a4a), PX); return earth(L, y, face, GRASS, SAND, 0x8a5f3a, 0x868b92, 38., 46.); }
vec3 glows(int what, vec2 c, float L, float y) { return vec3(0); }
#define VIEW world(vec3(-.5, 9.5, 30), eye(p, vec3(.06, -.06, -1), 1.2), SUN
#endif
#ifndef VALLEY
#ifndef LAVA
vec3 glows(int what, vec2 c, float L, float y) { return vec3(0); }
#endif
#endif
//// morning
#define BLOOM .3
#define SEED 3.7
#define VALLEY
#define LEAF 0x5aa64c
#define GRASS 0x74b04a
#define SAND 0xe6d3a0
#define THICK 250.
#define CLOUD .4
vec3 SUN = normalize(vec3(.86, .4, -.5));
vec3 heaven(vec3 rd) { float s = max(dot(rd, SUN), 0.); return ramp(rd.y * 1.6 + .03, 0xffd8b0, 0xffc4b4, 0x9dbcf0, 0x4a80d8) * .96 + hex(0xffd8a0) * (.22 * pow(s, 6.)); }
vec3 mist(vec3 rd) { return blend(0xdcc4cc, 0xffdcb4, near_(rd, SUN, 4.)); }
vec3 paint(vec2 p) { return VIEW, hex(0xffc688), hex(0x9db8ea) * .8); }
//// noon
#define BLOOM .2
#define SEED 3.7
#define VALLEY
#define LEAF 0x55aa44
#define GRASS 0x68ac42
#define SAND 0xdccb98
#define THICK 420.
#define CLOUD .44
vec3 SUN = normalize(vec3(-.55, .8, -.25));
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.5 + .03, 0xcfe8ff, 0x94c8ff, 0x4a98f2, 0x1e62d4); }
vec3 mist(vec3 rd) { return hex(0xb4d6f8); }
vec3 paint(vec2 p) { return VIEW, hex(0xffedcc) * .78, hex(0x9ccaf8) * .8); }
//// dusk
#define BLOOM .4
#define SEED 3.7
#define VALLEY
#define LEAF 0x5c9a50
#define GRASS 0x6ea04c
#define SAND 0xdcc496
#define THICK 210.
#define CLOUD .42
#define BEAMS .8
vec3 SUN = normalize(vec3(.22, .13, -1.));
vec3 heaven(vec3 rd) { float s = max(dot(rd, SUN), 0.); return ramp(rd.y * 1.6 + .03, 0xff9656, 0xf06a86, 0x8450b8, 0x2c2878) + hex(0xffb060) * (.35 * pow(s, 10.) + 1.2 * smoothstep(.002, -.002, squareDisc(rd, SUN, .055))); }
vec3 mist(vec3 rd) { return blend(0x9a609c, 0xff9a68, near_(rd, SUN, 7.)); }
vec3 paint(vec2 p) { return VIEW, hex(0xff9450), hex(0xb488cc) * .95); }
//// nightfall
#define BLOOM .35
#define SEED 3.7
#define VALLEY
#define LEAF 0x549a74
#define GRASS 0x5f9a70
#define SAND 0xb8b8b0
#define SEA 0x2a5f96
#define THICK 230.
#define CLOUD .2
vec3 SUN = normalize(vec3(.13, .6, -1.));
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.6 + .03, 0x2c5690, 0x17346e, 0x0c1f54, 0x060d30) + starry(rd, 1.) + squareMoon(rd, SUN, .055, hex(0xd0e0ff)); }
vec3 mist(vec3 rd) { return hex(0x28508a); }
vec3 paint(vec2 p) { return VIEW, hex(0x88acff) * .42, hex(0x4a74c0) * .62); }
//// cherrygrove
#define BLOOM .3
#define SEED 8.3
#define SEA 0x5a9ad0
#define THICK 230.
#define CLOUD .36
vec3 SUN = normalize(vec3(.7, .5, -.5));
float LAND(vec2 c) { return shape(c, -14., 5., 7., 70.); }
uvec4 column(vec2 c) { start(c); forest(c, 12., .78, 4, 2., 40., 0.); tree(c - vec2(7, 2), LAND(vec2(7, 2)), 4, .33); plant(c, .3, .5, 2., 30.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) return tBloom(hex(0xf796c4) * (.9 + .2 * ID), hex(0xffc4de), hex(0xe0508f)); if (what == 2) return face == 0 ? tBark(0x5a3646) : tRing(0xd8a0a0, 0x5a3646); if (what == 3) return (at(c).w & 15u) == 1u ? growing(0x86bc60, ID, PX) : bloomy(ID < .5 ? hex(0xff9ccb) : hex(0xffd4e6), PX); if (L >= 2. && face == 1 && y >= L - 1. && h2(c + 4.) > .55) return tBloom(hex(0x86bc60), hex(0xffb4d4), hex(0xf078ac)); return earth(L, y, face, 0x86bc60, 0xf0dcc0, 0x94694a, 0x8f8a94, 44., 52.); }
vec3 heaven(vec3 rd) { float s = max(dot(rd, SUN), 0.); return ramp(rd.y * 1.6 + .02, 0xffe0e8, 0xffc0d8, 0xc8b0f4, 0x7f98f0) * .97 + hex(0xfff0d8) * .2 * pow(s, 6.); }
vec3 mist(vec3 rd) { return blend(0xf0c8dc, 0xffe2da, near_(rd, SUN, 4.)); }
vec3 paint(vec2 p) { return world(vec3(.5, 9.5, 30), eye(p, vec3(-.05, -.05, -1), 1.2), SUN, hex(0xffe0c4) * .86, hex(0xd0b8f4) * .78); }
//// frozen
#define BLOOM .35
#define SEED 5.1
#define SEA 0x3a8fc4
#define THICK 240.
#define CLOUD 0.
#define BEAMS .2
vec3 SUN = normalize(vec3(-.5, .6, -.5));
float LAND(vec2 c) { return shape(c, 15., 7., 7., 120.); }
uvec4 column(vec2 c) { start(c); forest(c, 9., .75 * smoothstep(.3, .6, vn(c * .035 + 3.)), 2, 2., 40., 0.); tree(c - vec2(-6, 6), LAND(vec2(-6, 6)), 2, .4); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) { bool over = (at(c).y >> uint(y - L + 1.) & 1u) == 0u; vec3 k = tLeaf(hex(0x3f7a68) * (.85 + .3 * ID)); return over ? face == 1 ? tSnow() : face == 0 ? tTop(tSnow(), k) : k : k; } if (what == 2) return face == 0 ? tBark(0x4a3a2c) : tRing(0xa88860, 0x4a3a2c); if (face == 1) return tSnow(); return y >= L - 1. ? tTop(tSnow(), L > 30. ? tStone(0x8098b4) : tDirt(0x84664c)) : L > 30. || y < L - 3. ? tStone(0x8098b4) : tDirt(0x84664c); }
vec3 heaven(vec3 rd) { vec3 c = ramp(rd.y * 1.6 + .02, 0x3f8fa8, 0x1c4f86, 0x0c2358, 0x060f34) + starry(rd, .9); if (rd.y < .02) return c; float x = rd.x / max(-rd.z, .15) * 2.6, a = 0.; for (int i = 0; i < 3; i++) { float k = float(i), f = .2 + .12 * k + .08 * sin(x * (1.1 + k * .5) + k * 2. + 1.); float u = (rd.y - f) / .32; a = u > 0. ? exp(-u * 3.) * (1. - exp(-u * 40.)) * (.45 + .55 * vn(vec2(x * 9. + k * 7., 1.))) : 0.; c += mix(hex(0x2affa8), hex(0x8a5cff), clamp(u * 1.6, 0., 1.)) * a * (.95 - .2 * k); } return c; }
vec3 mist(vec3 rd) { return hex(0x3a7a9c); }
vec3 paint(vec2 p) { return world(vec3(-.5, 9.5, 30), eye(p, vec3(.05, .0, -1), 1.2), SUN, hex(0xa8dcff) * .5, hex(0x5ab0c8) * .62); }
//// mesa
#define BLOOM .2
#define SEED 15.3
#define WATER -99.
#define THICK 330.
#define CLOUD .3
vec3 SUN = normalize(vec3(-.8, .5, -.1));
float LAND(vec2 c) { float d = abs(c.x - 12. * sin(c.y * .022 + .6) - 2.) - 18.; float m = f4(c * .022 + SEED), s = smoothstep(0., 24., d + 22. * (m - .5)), q = s * m * 1.75; return floor(2.4 * vn(c * .09) + 7. * smoothstep(.2, .25, q) + 12. * smoothstep(.4, .44, q) + 14. * smoothstep(.56, .6, q) + 12. * smoothstep(.72, .76, q)); }
uvec4 column(vec2 c) { start(c); forest(c, 9., .55, 10, 0., 3., 0.); return MADE; }
int layer(float y) { float k = mod(floor(y), 13.); return k < 3. ? 0xc0643a : k < 4. ? 0xe0c8b0 : k < 6. ? 0xa8462e : k < 7. ? 0xcc9a50 : k < 10. ? 0xc87046 : k < 11. ? 0x8a3a2e : 0xb85836; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 2) return face == 0 ? two(hex(0x4f8a3a), 1.5, step(mod(PX.x, 4.), .5)) : tRing(0x86b85a, 0x4f8a3a); return L < 4. ? tSand(0xc86a34) : face == 1 ? tClay(layer(L - 1.)) * 1.06 : tClay(layer(y)); }
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.6 + .02, 0xffe8cc, 0xbcdeec, 0x66b4e4, 0x2a7cca); }
vec3 mist(vec3 rd) { return hex(0xf0d0b4); }
vec3 paint(vec2 p) { return world(vec3(.5, 10., 32), eye(p, vec3(.02, .03, -1), 1.25), SUN, hex(0xffe0b8) * .92, hex(0xa8c4e4) * .7); }
//// lagoon
#define BLOOM .2
#define SEED 21.4
#define SEA 0x10b8c4
#define THICK 460.
#define CLOUD .44
vec3 SUN = normalize(vec3(.6, .75, -.3));
float LAND(vec2 c) { float a = f4(c * .021 + SEED), d = smoothstep(-30., -260., c.y), h = smoothstep(.42, .78, a + .1 * d + .42 * exp(-dot(c - vec2(-14, 14), c - vec2(-14, 14)) / 260.)); return floor(-5. + 13. * h + 34. * d * smoothstep(.5, .85, a) + 1.5 * vn(c * .15)); }
uvec4 column(vec2 c) { start(c); forest(c, 7., .8, 5, 3., 60., 0.); tree(c - vec2(-7, 4), LAND(vec2(-7, 4)), 5, .2); plant(c, .4, .35, 3., 40.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) return tLeaf(hex(0x4ca836) * (.85 + .3 * ID)); if (what == 2) return face == 0 ? tBark(0x66502c) : tRing(0xb0885a, 0x66502c); if (what == 3) return (at(c).w & 15u) == 1u ? growing(0x62aa3e, ID, PX) : bloomy(ID < .5 ? hex(0xff7ab0) : hex(0xff9a3a), PX); return L < 3. ? tSand(0xe8d8a4) : earth(L, y, face, 0x62aa3e, 0xe8d8a4, 0x8a5f3a, 0x868b92, 99., 99.); }
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.5 + .02, 0xdcf2ff, 0x9cd6ff, 0x48a8f6, 0x1c74e0); }
vec3 mist(vec3 rd) { return hex(0xbfe2fc); }
vec3 paint(vec2 p) { return world(vec3(.5, 9, 34), eye(p, vec3(.04, -.03, -1), 1.2), SUN, hex(0xfff2d8) * .8, hex(0x9cd0f8) * .74); }
//// crimson
#define BLOOM .5
#define LAVA
#define SEED 14.2
#define WATER -99.
#define THICK 130.
#define CLOUD 0.
#define BEAMS 0.
#define SHADE .0
vec3 SUN = normalize(vec3(-.3, .8, -.3));
float LAND(vec2 c) { return shape(c, 12., 6., 7., 90.); }
uvec4 column(vec2 c) { start(c); forest(c, 9., .7, 6, 2., 60., 0.); tree(c - vec2(-6, 5), LAND(vec2(-6, 5)), 6, .5); plant(c, .45, .0, 2., 60.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { vec3 r = tMix(0x7a3438, 0x54201f, .42, .42); if (what == 1) return tLeaf(hex(0x9a1018)); if (what == 2) return two(tBark(0x5c2440), 1.8, fleck(3., .06)); if (what == 3) return hex(0xb82028); return y >= L - 1. && L > 1. ? face == 1 ? tMix(0xa81c24, 0x88202a, .5, .34) : tTop(hex(0xa81c24), r) : r; }
vec3 glows(int what, vec2 c, float L, float y) { float low = exp(-max(y, 0.) / 4.); return what == 1 && h2(c * 1.3 + y * 2.7) > .95 ? tMix(0xff8a3a, 0xfff0a0, .4, .6) * 1.6 : hex(0xff4a10) * .05 * low; }
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.5 + .05, 0xd84a28, 0x8a1c1c, 0x46090f, 0x1e0408); }
vec3 mist(vec3 rd) { return hex(0xb03420); }
vec3 paint(vec2 p) { vec3 ro = vec3(.5, 9.5, 30), rd = eye(p, vec3(.05, -.03, -1), 1.2); WARM_ = hex(0xff7a40); COOL_ = hex(0xff8a60) * .62; SUN_ = SUN; Hit hit; bool found = walk(ro, rd, 500, hit); float wet = rd.y < 0. ? (.6 - ro.y) / rd.y : -1.;
    if (wet > 0. && (!found || wet < hit.t)) { vec3 q = ro + rd * wet; vec2 g = floor(q.xz * 16.) / 16.; float m = .6 * vn(g * .55 + 3.) + .4 * vn(g * 1.7); return mix(mist(rd), ramp(m * 1.15, 0xf04808, 0xff7a14, 0xffc040) * 1.15, exp(-sq(wet / 160.))); }
    if (!found) return heaven(rd); vec3 c = lit(ro, rd, hit, 10.), q = ro + rd * hit.t; c += skin(hit.what, hit.cell, hit.land, hit.y, hit.n.y > .5 ? 1 : 0) * hex(0xff6a20) * 1.5 * exp(-max(q.y - .6, 0.) / 3.5) * (hit.n.y > .5 ? .25 : 1.) * smoothstep(26., 4., abs(river(hit.cell, 12.))); return mix(mist(rd), c, exp(-sq(hit.t / 130.))); }
//// warped
#define BLOOM .5
#define LAVA
#define SEED 17.6
#define SEA 0x0c8a8c
#define THICK 130.
#define CLOUD 0.
#define BEAMS .25
vec3 SUN = normalize(vec3(.4, .7, -.5));
float LAND(vec2 c) { return shape(c, -13., 6., 7., 90.); }
uvec4 column(vec2 c) { start(c); forest(c, 9., .7, 6, 2., 60., 0.); tree(c - vec2(6, 5), LAND(vec2(6, 5)), 6, .5); plant(c, .45, .0, 2., 60.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { vec3 r = tMix(0x7a3438, 0x54201f, .42, .42); if (what == 1) return tLeaf(hex(0x149088)); if (what == 2) return two(tBark(0x3a4a5c), 2.2, fleck(3., .06)); if (what == 3) return hex(0x22b0a0); return y >= L - 1. && L > 1. ? face == 1 ? tMix(0x167f7c, 0x4f8260, .5, .36) : tTop(hex(0x167f7c), r) : r; }
vec3 glows(int what, vec2 c, float L, float y) { return what == 1 && h2(c * 1.3 + y * 2.7) > .95 ? tMix(0xff9a4a, 0xfff0b0, .4, .6) * 1.7 : vec3(0); }
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.6 + .05, 0x3cc4b8, 0x1a7a86, 0x0e3656, 0x0a1838); }
vec3 mist(vec3 rd) { return hex(0x269894); }
vec3 paint(vec2 p) { return world(vec3(.5, 9.5, 30), eye(p, vec3(-.05, -.02, -1), 1.2), SUN, hex(0xa0fff0) * .5, hex(0x6ae0d8) * .6); }
//// endcity
#define BLOOM .4
#define LAVA
#define SEED 9.4
#define WATER -99.
#define THICK 330.
#define CLOUD 0.
#define BEAMS .2
#define TOP 130.
vec3 SUN = normalize(vec3(.62, .62, .2));
float isle(vec2 c) { vec2 d = (c - vec2(2, -52)) / vec2(44, 50); return 1. - length(d) + .5 * (f4(c * .035 + SEED) - .5); }
float pillar(vec2 c) { float best = 0.; for (int i = 0; i < 9; i++) { float k = float(i), a = k * .698 + .35; vec2 o = floor(vec2(2, -58) + vec2(cos(a), sin(a)) * vec2(25, 27)); if (length(c - o) < 2.6 + 1.6 * h1(k + 4.)) best = 16. + 26. * h1(k * 3. + 2.); } return best; }
float LAND(vec2 c) { float p = pillar(c), i = isle(c); if (i < 0.) return -60.; return p > 0. ? floor(p) : floor(7. * smoothstep(0., .5, i) + 2.5 * vn(c * .12)); }
uvec4 column(vec2 c) { start(c); vec2 k = floor(c / 13.), a = floor((k + .25 + .5 * vec2(h2(k + 2.), h2(k + 6.))) * 13.); if (h2(k + 8.) < .45 && pillar(a) == 0. && isle(a) > .12) { float foot = LAND(a); vec2 d = c - a; float s = h2(k + 3.); // chorus: a stem that branches
    if (d == vec2(0)) for (float y = 0.; y < 5. + s * 4.; y++) put(foot + y, true); vec2 w = s < .5 ? vec2(1, 0) : vec2(0, 1); if (d == w || d == w * 2.) put(foot + 4., true); if (d == w * 2.) { put(foot + 5., true); put(foot + 6., true); put(foot + 7., false); } if (d == -w) put(foot + 6., true); if (d == -w * 2.) { put(foot + 6., true); put(foot + 7., true); put(foot + 8., false); } if (d == vec2(0)) put(foot + floor(5. + s * 4.) + 1., false); } return MADE; }
float deep_(vec2 c, float y) { return smoothstep(-3. - 26. * clamp(isle(c) * 2. + .1, 0., 1.) - 5. * h2(c), 1., y); }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) return two(hex(0xd8b0e0), .7, dash(4., 5., .3)); if (what == 2) return two(hex(0x7a5080), 1.35, dash(5., 5., .25)); return (pillar(c) > 0. && y > 6. ? tMix(0x1a1434, 0x3c2a66, .4, .4) * 1.5 : tMix(0xdcd896, 0xe8e6a8, .42, .4)) * deep_(c, y); }
vec3 glows(int what, vec2 c, float L, float y) { if (what > 0) return vec3(0); return (pillar(c) > 0. && y >= L - 1. ? hex(0xff8ae0) * .9 : vec3(0)) + hex(0x8a58cc) * (1. - deep_(c, y)); }
vec3 heaven(vec3 rd) { return ramp(abs(rd.y) * 1.7 + .05, 0xa868e0, 0x6234b0, 0x28125a, 0x0c0624) + starry(rd, 1.) * hex(0xe8d4ff); }
vec3 mist(vec3 rd) { return ramp(abs(rd.y) * 1.7 + .05, 0xa868e0, 0x6234b0, 0x28125a, 0x0c0624); }
vec3 paint(vec2 p) { return world(vec3(.5, 26, 52), eye(p, vec3(.02, -.1, -1), 1.3), SUN, hex(0xf4e4ff) * .8, hex(0xa080e0) * .62); }
//// goldenwood
#define BLOOM .35
#define SEED 6.2
#define SEA 0x4f7f98
#define THICK 220.
#define CLOUD .34
#define BEAMS .7
vec3 SUN = normalize(vec3(.62, .36, -.72));
float LAND(vec2 c) { return shape(c, -13., 5., 8., 60.); }
uvec4 column(vec2 c) { start(c); forest(c, 9., .82, 3, 2., 40., 0.); tree(c - vec2(6, 5), LAND(vec2(6, 5)), 3, .2); plant(c, .4, .15, 2., 40.); return MADE; }
vec3 fall(float k) { return hex(k < .35 ? 0xe89420 : k < .62 ? 0xd8641e : k < .84 ? 0xf0bc38 : 0xc04224); }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) return tLeaf(fall(ID)); if (what == 2) return face == 0 ? two(hex(0xdcd8cc), .22, dash(9., 5., .15)) : tRing(0xd0b880, 0xdcd8cc); if (what == 3) return (at(c).w & 15u) == 1u ? growing(0xa8a040, ID, PX) : bloomy(hex(0xe87a30), PX); return earth(L, y, face, h2(c + 2.) < .2 ? 0xb89038 : 0x98a044, 0xe0cc98, 0x8a5f3a, 0x868b92, 50., 60.); }
vec3 heaven(vec3 rd) { float s = max(dot(rd, SUN), 0.); return ramp(rd.y * 1.6 + .02, 0xffe2b4, 0xffd2a8, 0xa8c4e4, 0x5a90d0) * .97 + hex(0xffdc98) * .25 * pow(s, 6.); }
vec3 mist(vec3 rd) { return blend(0xe4c8ac, 0xffdca0, near_(rd, SUN, 4.)); }
vec3 paint(vec2 p) { return world(vec3(.5, 9.5, 30), eye(p, vec3(-.05, -.04, -1), 1.2), SUN, hex(0xffcf90) * .95, hex(0xb0c0e4) * .74); }
//// mushroom
#define BLOOM .2
#define SEED 19.3
#define SEA 0x3a7ab0
#define THICK 260.
#define CLOUD .36
vec3 SUN = normalize(vec3(-.6, .6, -.35));
float LAND(vec2 c) { return shape(c, 15., 7., 7., 34.); }
uvec4 column(vec2 c) { start(c); forest(c, 10., .6, 7, 2., 50., 0.); forest(c, 14., .5, 8, 2., 50., 1.); tree(c - vec2(-6, 5), LAND(vec2(-6, 5)), 7, .8); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) { bool red = false; vec2 k; float b = ID; red = fract(b * 7.3) < .6; return red ? mix(hex(0xb82626), hex(0xe8e0d4), step(h1(floor(PX.x / 5.) * 3.1 + floor(PX.y / 5.) * 7.3 + KIND), .2) * NEAR) : tStone(0x8f6a4c); } if (what == 2) return two(hex(0xcfc6b6), .88, dash(3., 6., .3)); vec3 d = tDirt(0x8a5f3a); return L < 2. ? tSand(0xe0d0b0) : y >= L - 1. ? face == 1 ? tMix(0x7c6c82, 0x87788d, .5, .4) : tTop(hex(0x7a6a80), d) : d; }
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.6 + .02, 0xffdcd4, 0xd0c8f0, 0x88a0ec, 0x4a6cd4); }
vec3 mist(vec3 rd) { return hex(0xd8c8e0); }
vec3 paint(vec2 p) { return world(vec3(-.5, 9., 30), eye(p, vec3(.05, .0, -1), 1.2), SUN, hex(0xffe8d0) * .84, hex(0xb4b4f0) * .72); }
//// palewood
#define BLOOM .3
#define LAVA
#define SEED 24.1
#define SEA 0x7f8c98
#define THICK 85.
#define CLOUD 0.
#define BEAMS .25
vec3 SUN = normalize(vec3(-.4, .7, -.5));
float LAND(vec2 c) { return shape(c, 15., 4., 5., 40.); }
uvec4 column(vec2 c) { start(c); forest(c, 10., .85, 9, 2., 50., 0.); tree(c - vec2(-6, 5), LAND(vec2(-6, 5)), 9, .4); plant(c, .35, .0, 2., 40.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 1) return tLeaf(hex(0xa4aca8) * (.9 + .2 * ID)); if (what == 2) return tBark(0x5c5654); if (what == 3) return growing(0x8c968a, ID, PX); return earth(L, y, face, 0x8c968a, 0xbcbcb4, 0x746a62, 0x868b92, 99., 99.); }
vec3 glows(int what, vec2 c, float L, float y) { if (what != 2) return vec3(0); vec2 d = abs(PX - 7.5); return h2(c + y * 2.3) > .9 && d.y < 1.6 && d.x > 2. && d.x < 6. ? hex(0xff7a20) * 2.2 : vec3(0); }
vec3 heaven(vec3 rd) { return ramp(rd.y * 1.6 + .02, 0xd0d6d8, 0xb4bec4, 0x8c9aa6, 0x64727f); }
vec3 mist(vec3 rd) { return hex(0xc0c8ca); }
vec3 paint(vec2 p) { return world(vec3(-.5, 7.5, 30), eye(p, vec3(.02, .03, -1), 1.2), SUN, hex(0xf0f0e8) * .42, hex(0xc4ccd4) * .74); }
//// pyramid
#define BLOOM .25
#define SEED 13.7
#define WATER -99.
#define THICK 300.
#define CLOUD .3
vec3 SUN = normalize(vec3(.78, .4, -.35));
float dunes(vec2 c) { return floor(9. * vn(vec2(c.x * .028 + .012 * c.y, c.y * .042) + SEED) + 2.4 * vn(c * .1)); }
float temple(vec2 c) { vec2 d = abs(c - vec2(3, -62)); return 27. - max(d.x, d.y); }
float LAND(vec2 c) { return max(dunes(c), temple(c) > 0. ? temple(c) + 6. : 0.); }
uvec4 column(vec2 c) { start(c); if (temple(c) <= 0.) forest(c, 9., .4, 10, 0., 14., 0.); return MADE; }
vec3 skin(int what, vec2 c, float L, float y, int face) { if (what == 2) return face == 0 ? two(hex(0x4f8a3a), 1.5, step(mod(PX.x, 4.), .5)) : tRing(0x86b85a, 0x4f8a3a); if (temple(c) > 0. && temple(c) + 6. >= L) return face == 1 ? tMix(0xd4c08a, 0xc8b27a, .4, .3) : mod(y, 9.) == 4. ? tClay(0xb8622e) : two(tMix(0xcdb87e, 0xb8a062, .4, .35), .82, step(PX.y, .5)); return tSand(0xdcc88e); }
vec3 heaven(vec3 rd) { float s = max(dot(rd, SUN), 0.); return ramp(rd.y * 1.6 + .02, 0xffdca8, 0xffc8a0, 0xb8b0dc, 0x6488d8) * .97 + hex(0xffdca0) * .22 * pow(s, 6.); }
vec3 mist(vec3 rd) { return blend(0xe8c4ac, 0xffd8a4, near_(rd, SUN, 4.)); }
vec3 paint(vec2 p) { return world(vec3(.5, dunes(vec2(0, 30)) + 5., 30), eye(p, vec3(.02, .05, -1), 1.2), SUN, hex(0xffd098) * .9, hex(0xb0b0e4) * .7); }
