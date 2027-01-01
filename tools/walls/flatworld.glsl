// A landscape of blocks with sunlight, shadows, water and mist. Each ray walks from column to column. A column is solid up to a height, and there can be
// one more piece floating over it, the crown of a tree.
uniform sampler2D baked;
vec4 column(vec2 cell); vec3 paintTop(vec2 cell, float h); vec3 paintSide(vec2 cell, float h, float y); vec3 sky(vec3 rd); vec3 mist(vec3 rd);
#ifndef WATER
#define WATER 0.
#endif
#ifndef SEA
#define SEA 0x2a7f96
#endif
#ifndef FAR
#define FAR 620
#endif
#ifndef THICK
#define THICK 190.
#endif
#ifndef TOP
#define TOP 90.
#endif
#ifdef BAKE
out vec4 result; void main() { result = column(floor(gl_FragCoord.xy) - vec2(384., 700.)); }
#endif
// How high it's solid, from where to where the piece over it goes, and the ground without trees.
vec4 at(vec2 c) { ivec2 i = ivec2(c) + ivec2(384, 700); return i.x < 0 || i.y < 0 || i.x > 767 || i.y > 767 ? vec4(-60., 0., 0., -60.) : texelFetch(baked, i, 0); }
// Simple textures of my own, 16 by 16 like the game's: one color with a few dashes. Far away they melt into that color.
vec2 PX; float NEAR, KIND; // which pixel of the block's side, how clearly it's to be seen, and one of four ways a block can lie
float dash(float seed, float long_, float much) { float y = PX.y + seed * 31., x = PX.x + floor(16. * h1(y * 1.37 + KIND)) ; float s = floor(x / long_), l = 1. + floor(h1(s * 3.1 + y * 7.7 + KIND) * (long_ - 1.)); return h1(s * 5.3 + y * 2.9 + KIND * 3.) < much && mod(x, long_) < l ? 1. : 0.; }
float fleck(float seed, float much) { return h1(PX.x * 3.17 + PX.y * 11.3 + seed * 5. + KIND * 7.) < much ? 1. : 0.; }
float blot(float seed, float fine, float much) { return vn((PX + KIND * 16.) * fine + seed * 9.) < much ? 1. : 0.; }
vec3 two(vec3 c, float light_, float on) { return mix(c, c * light_, on * NEAR); }
vec3 tGrass(int c) { return two(hex(c), 1.32, dash(1., 8., .2)); }
vec3 tDirt(int c) { return mix(hex(c), hex(c) * 1.1 + .07, fleck(2., .035) * NEAR); }
vec3 tTop(vec3 over, vec3 under) { float e = 2. + floor(h1(PX.x * 1.9 + KIND) * 3.2); return mix(mix(under, over, .2), (15. - PX.y) < e ? over : under, NEAR); }
vec3 tStone(int c) { return two(hex(c), 1.25, dash(3., 7., .34)); }
vec3 tSand(int c) { return two(two(hex(c), 1.16, fleck(4., .045)), .82, fleck(5., .03)); }
vec3 tLeaf(int c) { return two(two(hex(c), .6, dash(6., 4., .24)), 1.3, dash(7., 4., .14)); }
vec3 tSnow() { return mix(vec3(.93, .97, 1.), vec3(.84, .94, 1.), blot(8., .33, .45) * NEAR); }
vec3 tBark(int c) { vec2 q = PX; PX = PX.yx; float d = dash(9., 9., .4); PX = q; return two(hex(c), .5, d); }
vec3 tClay(int c) { return two(hex(c), 1.18, dash(10., 5., .07)); }
vec3 tMix(int a, int b, float fine, float much) { return mix(hex(a), hex(b), mix(much, blot(11., fine, much), NEAR)); }
vec3 tBloom(int c, int light_, int heart_) { vec3 o = hex(c); for (int i = 0; i < 4; i++) { vec2 d = abs(PX - floor(2. + 12. * vec2(h1(float(i) * 7. + KIND), h1(float(i) * 13. + KIND + 3.)))); float m = d.x + d.y; if (m <= 2. && max(d.x, d.y) < 2.) o = mix(o, hex(m < 1. ? heart_ : light_), NEAR); } return o; }
struct Hit { float t; vec3 n; vec2 cell; float h; bool crown; };
bool walk(vec3 ro, vec3 rd, int steps, float top, out Hit hit) {
    vec2 cell = floor(ro.xz), way = sign(rd.xz), inv = 1. / max(abs(rd.xz), 1e-5), side = (way * (cell + .5 - ro.xz) + .5) * inv; float t = 0.; vec3 n = vec3(0, 1, 0);
    if (ro.y > top && rd.y < 0.) { t = (ro.y - top) / -rd.y; vec3 q = ro + rd * t; cell = floor(q.xz); side = (way * (cell + .5 - ro.xz) + .5) * inv; }
    for (int i = 0; i < steps; i++) {
        vec4 c = at(cell); float y = ro.y + rd.y * t, next = min(side.x, side.y), y2 = ro.y + rd.y * next;
        if (y < c.x) { hit = Hit(t, n, cell, c.x, false); return true; }
        if (c.z > c.y && y > c.y && y < c.z) { hit = Hit(t, n, cell, c.z, true); return true; }
        if (rd.y < 0.) { if (c.z > c.y && y >= c.z && y2 < c.z) { hit = Hit((c.z - ro.y) / rd.y, vec3(0, 1, 0), cell, c.z, true); return true; } if (y2 < c.x) { hit = Hit((c.x - ro.y) / rd.y, vec3(0, 1, 0), cell, c.x, false); return true; } }
        else { if (c.z > c.y && y <= c.y && y2 > c.y) { hit = Hit((c.y - ro.y) / rd.y, vec3(0, -1, 0), cell, c.z, true); return true; } if (y > top) return false; }
        if (side.x < side.y) { t = side.x; side.x += inv.x; cell.x += way.x; n = vec3(-way.x, 0, 0); } else { t = side.y; side.y += inv.y; cell.y += way.y; n = vec3(0, 0, -way.y); }
    }
    return false;
}
// How much of the sky the blocks next to it cover, soft across the block.
float full(vec2 c, float y) { vec4 a = at(c); return max(min(a.x - y, 1.), a.z > a.y && a.y < y + 1. ? min(a.z - y, 1.) : 0.); }
float around(vec2 q, float y) { vec2 c = floor(q), f = q - c; float a = 0.; for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) { if (i == 0 && j == 0) continue; float up = full(c + vec2(i, j), y); if (up < .2) continue; vec2 d = vec2(i == 0 ? 0. : i > 0 ? 1. - f.x : f.x, j == 0 ? 0. : j > 0 ? 1. - f.y : f.y); a = max(a, smoothstep(1., 0., length(d)) * up); } return 1. - .5 * a; }
bool CROWN;
vec3 lit(vec3 ro, vec3 rd, Hit hit, vec3 sun, vec3 warm, vec3 cool, float top) {
    vec3 q = ro + rd * hit.t; bool up = hit.n.y > .5; CROWN = hit.crown; PX = floor(fract(abs(hit.n.y) > .5 ? q.xz : vec2(abs(hit.n.x) > .5 ? q.z : q.x, q.y - .0005)) * 16.); NEAR = 1. - smoothstep(38., 125., hit.t); KIND = floor(h2(hit.cell + floor(up ? 0. : q.y - .0005) * 3.) * 4.);
    vec3 c = up ? paintTop(hit.cell, hit.h) : paintSide(hit.cell, hit.h, q.y - .0005); Hit other; float shade = 1., l = max(dot(hit.n, sun), 0.); if (l > 0. && walk(q + hit.n * .01, sun, 90, top, other)) shade = 0.;
    vec4 by = at(hit.cell + hit.n.xz), own = at(hit.cell); float ao = up ? around(q.xz, hit.h) : hit.n.y < -.5 ? .4 : .55 + .45 * smoothstep(0., 2.5, q.y - by.x); if (!hit.crown && own.z > own.y) ao *= .72;
    // The upper edges catch a little more light, so a block never looks like cut paper.
    vec3 f = fract(q); float edge = 1.; if (up) { if (full(hit.cell + vec2(-1, 0), hit.h - 1.) < .5) edge = min(edge, f.x); if (full(hit.cell + vec2(1, 0), hit.h - 1.) < .5) edge = min(edge, 1. - f.x); if (full(hit.cell + vec2(0, -1), hit.h - 1.) < .5) edge = min(edge, f.z); if (full(hit.cell + vec2(0, 1), hit.h - 1.) < .5) edge = min(edge, 1. - f.z); } else edge = hit.h - q.y; edge = (1. - smoothstep(0., .07, edge)) * exp(-hit.t / 60.);
    return c * (warm * l * shade * 2.3 + cool * ao * (.6 + .4 * hit.n.y) + warm * .1 * ao) * (1. + edge * .16);
}
vec3 world(vec3 ro, vec3 rd, vec3 sun, vec3 warm, vec3 cool, float top) {
    Hit hit; bool found = walk(ro, rd, FAR, top, hit); float wet = rd.y < 0. ? (WATER - ro.y) / rd.y : -1.; vec3 c; float t;
    if (wet > 0. && (!found || wet < hit.t)) {
        vec3 q = ro + rd * wet; vec2 w = vec2(vn(q.xz * vec2(.5, 1.6)) + .5 * vn(q.xz * vec2(1.3, 3.7)), vn(q.xz * vec2(.7, 1.9) + 9.)) - vec2(.75, .5); vec3 n = normalize(vec3(w.x * .03, 1, w.y * .03)), r = reflect(rd, n); r.y = abs(r.y); Hit far;
        vec3 m = walk(q + n * .02, r, FAR / 2, top, far) ? mix(mist(r), lit(q, r, far, sun, warm, cool, top), exp(-sq(far.t / THICK))) : sky(r); float f = .05 + .95 * pow(1. - max(dot(-rd, n), 0.), 4.);
        float deep = found ? 1. - exp(-(hit.t - wet) * .42) : 1.; c = mix(mix(found ? lit(ro, rd, hit, sun, warm, cool, top) * .75 : vec3(0), cool * hex(SEA), .25 + .75 * deep), m, f); t = wet; }
    else if (found) { c = lit(ro, rd, hit, sun, warm, cool, top); t = hit.t; }
    else return sky(rd);
    return mix(mist(rd), c, exp(-sq(t / THICK)));
}
vec3 eye(vec2 p, vec3 to, float zoom) { vec3 f = normalize(to), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f); return normalize(f * zoom + r * p.x + u * p.y); }
// Where something in the sky is, seen from the middle of it.
vec2 toward(vec3 rd, vec3 at) { vec3 f = normalize(at), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f); float d = dot(rd, f); return d < .1 ? vec2(9) : vec2(dot(rd, r), dot(rd, u)) / d; }
vec3 squareMoon(vec3 rd, vec3 at, float half_, vec3 c) { vec2 m = toward(rd, at); vec2 a = abs(m); float d = length(max(a - half_ * .9, 0.)) - half_ * .1; float spots = vn(floor(m / half_ * 4.) * .62 + 4.); return c * (smoothstep(.0012, -.0012, d) * (.72 + .3 * spots) + .2 * exp(-max(d, 0.) / (half_ * 2.2)) + .1 * exp(-max(d, 0.) / (half_ * 7.))); }
vec3 starry(vec3 rd, float much) { vec3 c = vec3(0); if (rd.y < .02) return c; vec2 g = rd.xy / max(-rd.z, .1) * 52.; vec2 i = floor(g); if (h2(i + 3.) > .9) { vec2 o = fract(g) - vec2(h2(i + 11.), h2(i + 17.)) * .7 - .15; c += (.2 + .8 * sq(h2(i + 5.))) * exp(-dot(o, o) / (.0008 + .0016 * h2(i + 23.))) * smoothstep(.02, .3, rd.y) * much; } return c; }
// Clouds like the game's: flat and square, but soft in the distance.
float cloudy(vec3 ro, vec3 rd, float high, float cell, float much) { if (rd.y < .015) return 0.; vec2 q = (ro.xz + rd.xz * (high - ro.y) / rd.y) / cell; float far = (high - ro.y) / rd.y; vec2 i = floor(q); return step(1. - much, vn(i * .31 + 2.) * .75 + .25 * vn(i * .9)) * exp(-sq(far / (high * 9.))); }
