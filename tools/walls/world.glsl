// A landscape of real blocks: every leaf, log and blade of grass is where the game would put it. The light is followed like in a good shader pack: a soft sun,
// light from the whole sky, beams through the leaves, mist, water that mirrors, and clouds with a body. Textures are simple ones of my own.
uniform highp usampler2D baked; uniform float turn_;
#ifndef WATER
#define WATER 0.
#endif
#ifndef SEA
#define SEA 0x1f7fa0
#endif
#ifndef THICK
#define THICK 210.
#endif
#ifndef TOP
#define TOP 110.
#endif
#ifndef SEED
#define SEED 1.
#endif
#ifndef BEAMS
#define BEAMS .5
#endif
#ifndef CLOUD
#define CLOUD .46
#endif
#ifndef SHADE
#define SHADE 1.
#endif
// How high the land is here; then one bit for each block over it, from the land upward: leaves, and logs; then what grows on it, which tree it is, and a number by chance.
uvec4 column(vec2 cell); vec3 skin(int what, vec2 c, float land, float y, int face); vec3 heaven(vec3 rd); vec3 mist(vec3 rd);
#ifdef BAKE
out uvec4 made; void main() { made = column(floor(gl_FragCoord.xy) - vec2(384., 700.)); }
#endif
uvec4 at(vec2 c) { ivec2 i = ivec2(c) + ivec2(384, 700); return i.x < 0 || i.y < 0 || i.x > 767 || i.y > 767 ? uvec4(68u, 0u, 0u, 0u) : texelFetch(baked, i, 0); }
float landAt(vec2 c) { return float(at(c).x) - 128.; }
float chance(float k) { return fract(h2(gl_FragCoord.xy + k * 17.3) + turn_ * fract(.7548776662 * (k + 1.) + .5698402909 * k * k)); }
// ---- textures, 16 by 16: one color with a few dashes. Far away they melt into that color.
vec2 PX; float NEAR, KIND, ID;
float dash(float seed, float long_, float much) { float y = PX.y + seed * 31., x = PX.x + floor(16. * h1(y * 1.37 + KIND)) ; float s = floor(x / long_), l = 1. + floor(h1(s * 3.1 + y * 7.7 + KIND) * (long_ - 1.)); return h1(s * 5.3 + y * 2.9 + KIND * 3.) < much && mod(x, long_) < l ? 1. : 0.; }
float fleck(float seed, float much) { return h1(PX.x * 3.17 + PX.y * 11.3 + seed * 5. + KIND * 7.) < much ? 1. : 0.; }
float blot(float seed, float fine, float much) { return vn((PX + KIND * 16.) * fine + seed * 9.) < much ? 1. : 0.; }
vec3 two(vec3 c, float light_, float on) { return mix(c, c * light_, on * NEAR); }
vec3 tGrass(int c) { return two(two(hex(c), 1.3, dash(1., 8., .2)), .84, dash(12., 6., .1)); }
vec3 tDirt(int c) { return mix(hex(c), hex(c) * 1.1 + .07, fleck(2., .035) * NEAR); }
vec3 tTop(vec3 over, vec3 under) { float e = 2. + floor(h1(PX.x * 1.9 + KIND) * 3.2); return mix(mix(under, over, .2), (15. - PX.y) < e ? over : under, NEAR); }
vec3 tStone(int c) { return two(hex(c), 1.25, dash(3., 7., .34)); }
vec3 tSand(int c) { return two(two(hex(c), 1.16, fleck(4., .045)), .82, fleck(5., .03)); }
float spot(vec2 px, float seed, float much); float leafSpot(float k) { return max(spot(PX, k, .8), spot(mod(PX + 2., 16.), k + 1., .5)); }
vec3 tSnow() { return mix(vec3(.9, .95, 1.), vec3(.8, .91, 1.), blot(8., .33, .45) * NEAR); }
vec3 tLeaf(vec3 c) { return two(two(c, 1.28, leafSpot(5.)), .74, leafSpot(8.)); }
vec3 tBark(int c) { vec2 q = PX; PX = PX.yx; float d = dash(9., 9., .4); PX = q; return two(hex(c), .5, d); }
vec3 tRing(int c, int bark) { vec2 d = abs(PX - 7.5); float m = max(d.x, d.y); return m > 6.6 ? hex(bark) : two(hex(c), .66, step(1., mod(m + .5, 2.5))); }
vec3 tClay(int c) { return two(hex(c), 1.18, dash(10., 5., .07)); }
vec3 tMix(int a, int b, float fine, float much) { return mix(hex(a), hex(b), mix(much, blot(11., fine, much), NEAR)); }
vec3 tBloom(vec3 c, vec3 light_, vec3 heart_) { vec3 o = c; for (int i = 0; i < 4; i++) { vec2 d = abs(PX - floor(2. + 12. * vec2(h1(float(i) * 7. + KIND), h1(float(i) * 13. + KIND + 3.)))); float m = d.x + d.y; if (m <= 2. && max(d.x, d.y) < 2.) o = mix(o, m < 1. ? heart_ : light_, NEAR); } return o; }
// Leaves have holes, as in the game.
// One clean pattern for all of them: in each of 4 by 4 little squares there's at most one hole, and light and dark spots beside it.
float spot(vec2 px, float seed, float much) { vec2 s = floor(px / 4.), o = px - s * 4.; float a = h1(s.x * 3.1 + s.y * 7.7 + seed * 13.1); if (a > much) return 0.; vec2 at_ = floor(vec2(h1(a * 91.3), h1(a * 57.7)) * vec2(2.99, 3.99)); float l = a < much * .55 ? 1. : 0.; return o.y == at_.y && o.x >= at_.x && o.x <= at_.x + l ? 1. : 0.; }
bool hole(vec2 px) { return spot(px, 3., .62) > .5; }
// What grows: 1 = grass, 2 and more = flowers. Two crossed pictures.
bool sprite(vec2 px, float id, int kind) { if (kind == 1) { float x = floor(px.x), h = 3. + floor(h1(x * 1.7 + id * 19.) * 9.); return x > 0. && x < 15. && h1(x * 3.1 + id * 7.) > .38 && px.y < h; } vec2 d = abs(px - vec2(7., 9.)); return (px.x == 7. && px.y < 8.) || (px.y < 4. && (px.x == 5. || px.x == 9.)) || (d.x + d.y <= 3. && max(d.x, d.y) <= 2.); }
// ---- walking through the blocks
struct Hit { float t; vec3 n; vec2 cell; float y, land; int what; vec2 px; }; // what: 0 = the land, 1 = leaves, 2 = a log, 3 = something that grows
vec2 pixel(vec3 q, vec3 n) { return floor(fract(abs(n.y) > .5 ? q.xz : vec2(abs(n.x) > .5 ? q.z : q.x, q.y)) * 16.); }
bool walk(vec3 ro, vec3 rd, int steps, out Hit hit) {
    vec2 cell = floor(ro.xz), way = sign(rd.xz), inv = 1. / max(abs(rd.xz), 1e-5); float t = 0.; vec3 n = vec3(0, 1, 0);
    if (ro.y > TOP && rd.y < 0.) { t = (ro.y - TOP) / -rd.y; cell = floor((ro + rd * t).xz); } vec2 side = (way * (cell + .5 - ro.xz) + .5) * inv; float up = rd.y > 0. ? 1. : -1.;
    for (int i = 0; i < steps; i++) {
        uvec4 c = at(cell); float L = float(c.x) - 128., y = ro.y + rd.y * t, next = min(side.x, side.y), y2 = ro.y + rd.y * next;
        if (y < L - 1e-4) { hit = Hit(t, n, cell, floor(y), L, 0, pixel(ro + rd * t, n)); return true; }
        uint all = c.y | c.z; int grows = int(c.w & 15u);
        if ((all != 0u || grows > 0) && min(y, y2) < L + 32. && max(y, y2) > L) {
            float v = floor(y - L + up * 1e-4), s = t; vec3 m = n;
            for (int j = 0; j < 34; j++) {
                if (v >= 0. && v < 32.) { uint bit = 1u << uint(v); if ((all & bit) != 0u) { vec3 q = ro + rd * s; vec2 px = pixel(q - m * 1e-3 * abs(m.y), m); if (abs(m.y) < .5) px.y = floor(clamp((q.y - L - v) * 16., 0., 15.)); bool wood = (c.z & bit) != 0u; if (wood || !hole(px)) { hit = Hit(s, m, cell, v + L, L, wood ? 2 : 1, px); return true; } }
                    else if (v == 0. && grows > 0) { vec2 o = ro.xz - cell; float a = (o.y - o.x) / (rd.x - rd.z), b = (1. - o.x - o.y) / (rd.x + rd.z); if (b < a) { float k = a; a = b; b = k; } for (int k = 0; k < 2; k++) { float e = k == 0 ? a : b; if (e > s && e < next) { vec3 q = ro + rd * e; if (q.y > L && q.y < L + 1.) { vec2 px = floor(vec2(q.x - cell.x, q.y - L) * 16.); if (sprite(px, float(c.w >> 8u & 255u) / 255., grows)) { hit = Hit(e, vec3(0, 1, 0), cell, L, L, 3, px); return true; } } } } } }
                float e = (L + v + (up > 0. ? 1. : 0.) - ro.y) / rd.y; if (e >= next) break; s = e; m = vec3(0, -up, 0); v += up; if (v < 0. || v > 32.) break; } }
        if (y2 < L) { float e = (L - ro.y) / rd.y; vec3 q = ro + rd * e; hit = Hit(e, vec3(0, 1, 0), cell, L - 1., L, 0, floor(fract(q.xz) * 16.)); return true; }
        if (rd.y > 0. && y > TOP) return false;
        if (side.x < side.y) { t = side.x; side.x += inv.x; cell.x += way.x; n = vec3(-way.x, 0, 0); } else { t = side.y; side.y += inv.y; cell.y += way.y; n = vec3(0, 0, -way.y); }
    }
    return false;
}
// ---- clouds: flat blocks with a body. Where a ray only grazes one, it shows through.
vec3 SUN_; vec3 WARM_, COOL_;
#ifndef HIGH
#define HIGH 118.
#endif
bool cloudAt(vec2 i) { return vn(i * .29 + SEED * 3.) * .72 + .28 * vn(i * .83 + SEED) > 1. - CLOUD; }
vec4 clouds(vec3 ro, vec3 rd) {
    if (rd.y < .012 || CLOUD <= 0.) return vec4(0); const float S = 13., B = 7.; float a = (HIGH - ro.y) / rd.y, b = (HIGH + B - ro.y) / rd.y; vec2 o = ro.xz / S + vec2(.44, 0), d = rd.xz / S, cell = floor(o + d * a), way = sign(d), inv = 1. / max(abs(d), 1e-6), side = (way * (cell + .5 - o) + .5) * inv; float t = a, through_ = 0., first = -1., glow = 0.; vec3 n = vec3(0, -1, 0), m = n;
    for (int i = 0; i < 48; i++) { float next = min(min(side.x, side.y), b); if (cloudAt(cell)) { if (first < 0.) { first = t; m = n; } through_ += next - t; } if (next >= b) break; if (side.x < side.y) { t = side.x; side.x += inv.x; cell.x += way.x; n = vec3(-way.x, 0, 0); } else { t = side.y; side.y += inv.y; cell.y += way.y; n = vec3(0, 0, -way.y); } }
    if (first < 0.) return vec4(0); vec3 q = ro + rd * first; float up = clamp((q.y - HIGH) / B, 0., 1.), s = max(dot(rd, SUN_), 0.), l = m.y < -.5 ? .66 : .7 + .3 * max(dot(m, normalize(SUN_ + vec3(0, .3, 0))), 0.);
    vec3 c = WARM_ * (l * (.72 + .3 * up) + .5 * pow(s, 6.) * exp(-through_ / 26.)) * .82 + COOL_ * (.38 + .16 * up); float far = exp(-sq(first / 1100.)); return vec4(c, (1. - exp(-through_ / 5.)) * .94 * far); }
vec3 above(vec3 ro, vec3 rd) { vec3 c = heaven(rd); vec4 k = clouds(ro, rd); return mix(c, k.rgb, k.a); }
// ---- light
vec3 round_(vec3 n, float a, float b) { float r = sqrt(a), k = 6.28318 * b; vec3 u = normalize(cross(n, abs(n.y) > .5 ? vec3(1, 0, 0) : vec3(0, 1, 0))), v = cross(n, u); return normalize(u * r * cos(k) + v * r * sin(k) + n * sqrt(1. - a)); }
vec3 glows(int what, vec2 c, float land, float y);
vec3 surface(vec3 ro, vec3 rd, Hit hit, out vec3 glow) {
    PX = hit.px; NEAR = 1. - smoothstep(45., 150., hit.t); KIND = floor(h2(hit.cell + hit.y * 3.) * 4.); ID = float(at(hit.cell).w >> 8u & 255u) / 255.; int face = hit.n.y > .5 ? 1 : hit.n.y < -.5 ? -1 : 0; glow = glows(hit.what, hit.cell, hit.land, hit.y); return skin(hit.what, hit.cell, hit.land, hit.y, face); }
vec3 lit(vec3 ro, vec3 rd, Hit hit, float k) {
    vec3 q = ro + rd * hit.t, glow, c = surface(ro, rd, hit, glow); Hit other; vec3 sun = normalize(SUN_ + .022 * (vec3(chance(k), chance(k + 1.), chance(k + 2.)) - .5)); float l = max(dot(hit.n, sun), 0.); if (hit.what == 1) l = .4 + .6 * l; if (hit.what == 3) l = .75; vec3 from = q + hit.n * (hit.what == 1 && dot(hit.n, sun) <= 0. ? -.02 : .004);
    float shade = l <= 0. ? 0. : !walk(from, sun, 140, other) ? 1. : other.what == 1 ? (hit.what == 1 ? .42 : .2) : other.what == 3 ? .45 : 0.; vec3 a = round_(hit.n, chance(k + 3.), chance(k + 4.)), g, sky; if (a.y < 0. && hit.n.y >= 0.) { }
    if (walk(q + hit.n * .004, a, 36, other)) { vec3 b = surface(q, a, other, g); sky = b * (COOL_ * .34 + WARM_ * .2 * max(SUN_.y + .25, 0.)) + g * 1.6; } else sky = a.y < -.02 ? COOL_ * .3 : mix(min(heaven(normalize(a + vec3(0, .12, 0))), 1.1), COOL_, .5);
    // A pixel's own little bump catches the sun, which makes the textures feel like a surface.
    return c * (WARM_ * l * shade * 2.1 * SHADE + sky * (hit.what == 1 ? 1.3 : 1.05)) + glow; }
vec3 shafts(vec3 ro, vec3 rd, float t, float k) { float s = max(dot(rd, SUN_), 0.), u = min(t, 130.) * chance(k); Hit h; if (BEAMS <= 0.) return vec3(0); float free = walk(ro + rd * u, SUN_, 110, h) ? 0. : 1.; return WARM_ * free * BEAMS * (.06 + .5 * pow(s, 7.) + .16 * s * s) * (1. - exp(-min(t, 130.) / 75.)); }
vec3 world(vec3 ro, vec3 rd, vec3 sun, vec3 warm, vec3 cool) {
    SUN_ = sun; WARM_ = warm; COOL_ = cool; Hit hit; bool found = walk(ro, rd, 760, hit); float wet = rd.y < 0. ? (WATER - ro.y) / rd.y : -1.; vec3 c; float t = found ? hit.t : 2000.;
    if (wet > 0. && (!found || wet < hit.t)) {
        vec3 q = ro + rd * wet; float calm = 1. / (1. + wet * .02); vec2 a = vec2(.55, 1.5), w = vec2(vn(q.xz * a) + .5 * vn(q.xz * a * 2.7 + 5.) + .25 * vn(q.xz * a * 6. + 2.), vn(q.xz * a * 1.2 + 9.) + .5 * vn(q.xz * a * 3.1 + 1.)) - vec2(.87, .75); vec3 n = normalize(vec3(w.x * .05 * calm, 1, w.y * .07 * calm)), r = reflect(rd, n); r.y = abs(r.y) + .002; Hit far; vec3 m;
        if (walk(q + vec3(0, .01, 0), r, 300, far)) m = mix(mist(r), lit(q, r, far, 10.), exp(-sq((far.t + wet * .5) / THICK))); else m = above(q, r);
        float f = .04 + .96 * pow(1. - max(dot(-rd, n), 0.), 5.), deep = found ? (hit.t - wet) : 30.; vec3 under_ = vec3(0); if (found) under_ = lit(ro, rd, hit, 20.) * exp(-deep * vec3(.55, .2, .13)); under_ += hex(SEA) * (COOL_ * .5 + WARM_ * .35 * max(SUN_.y + .2, 0.)) * (1. - exp(-deep * .3));
        // Foam where the water touches a block.
        vec2 e = fract(q.xz), cell = floor(q.xz); float edge = 1.; if (landAt(cell + vec2(-1, 0)) > WATER) edge = min(edge, e.x); if (landAt(cell + vec2(1, 0)) > WATER) edge = min(edge, 1. - e.x); if (landAt(cell + vec2(0, -1)) > WATER) edge = min(edge, e.y); if (landAt(cell + vec2(0, 1)) > WATER) edge = min(edge, 1. - e.y); float foam = smoothstep(.34, .0, edge + .16 * vn(q.xz * 5.)) * exp(-wet / 70.);
        c = mix(under_, m, f); c = mix(c, WARM_ * .55 + COOL_ * .5, foam * .55); c += WARM_ * .9 * pow(max(dot(r, sun), 0.), 420.) * 2.; t = wet; }
    else if (found) c = lit(ro, rd, hit, 20.);
    else return above(ro, rd) + shafts(ro, rd, 130., 30.) * .55;
    return mix(mist(rd), c, exp(-sq(t / THICK))) + shafts(ro, rd, t, 30.); }
vec3 eye(vec2 p, vec3 to, float zoom) { vec3 f = normalize(to), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f); return normalize(f * zoom + r * p.x + u * p.y); }
// ---- the sky
vec2 toward(vec3 rd, vec3 at_) { vec3 f = normalize(at_), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f); float d = dot(rd, f); return d < .1 ? vec2(9) : vec2(dot(rd, r), dot(rd, u)) / d; }
float squareDisc(vec3 rd, vec3 at_, float half_) { vec2 a = abs(toward(rd, at_)); return length(max(a - half_ * .9, 0.)) - half_ * .1; }
vec3 squareMoon(vec3 rd, vec3 at_, float half_, vec3 c) { vec2 m = toward(rd, at_); float d = squareDisc(rd, at_, half_), spots = vn(floor(m / half_ * 4.) * .62 + 4.); return c * (smoothstep(.0012, -.0012, d) * (.74 + .3 * spots) + .2 * exp(-max(d, 0.) / (half_ * 2.)) + .1 * exp(-max(d, 0.) / (half_ * 6.))); }
vec3 starry(vec3 rd, float much) { vec3 c = vec3(0); if (rd.y < .02) return c; vec2 g = rd.xy / max(-rd.z, .1) * 52.; vec2 i = floor(g); if (h2(i + 3.) > .9) { vec2 o = fract(g) - vec2(h2(i + 11.), h2(i + 17.)) * .7 - .15; c += (.2 + .8 * sq(h2(i + 5.))) * exp(-dot(o, o) / (.0008 + .0016 * h2(i + 23.))) * smoothstep(.02, .3, rd.y) * much; } return c; }
float near_(vec3 rd, vec3 sun, float much) { return pow(max(dot(normalize(rd * vec3(1, .2, 1)), normalize(sun * vec3(1, .2, 1))), 0.), much); }
