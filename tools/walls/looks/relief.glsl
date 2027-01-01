#include flatworld
// Blocks seen from straight above or at a slant, like a wall of soft tiles in low light.
vec3 sky(vec3 rd) { return vec3(0); }
vec3 mist(vec3 rd) { return vec3(0); }
vec3 slant(vec2 p, float zoom, float turn, float down, float far) { return vec3(0); }
vec3 tiles(vec2 p, float size, float turn, float down, vec3 sun, vec3 warm, vec3 cool, float top, out Hit hit, out bool found) {
    vec3 f = normalize(vec3(sin(turn) * cos(down), -sin(down), -cos(turn) * cos(down))), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f); vec3 ro = (r * p.x + u * p.y) * size - f * 120.; ro.xz -= vec2(0., 300.) * 0.; found = walk(ro, f, 420, top, hit); return found ? lit(ro, f, hit, sun, warm, cool, top) : vec3(0); }
//// bluesteps
vec4 column(vec2 c) { float h = floor(7. + 4.5 * sin(c.x * .21 + sin(c.y * .13) * 1.3) + 4. * sin(c.y * .17 + c.x * .07)); return vec4(h, 0., 0., h); }
vec3 paintTop(vec2 c, float h) { return ramp(h / 15., 0x0a2a9a, 0x1f62f0, 0x5ab0ff, 0xd0f0ff); }
vec3 paintSide(vec2 c, float h, float y) { return ramp(y / 15., 0x061a6a, 0x1a50d8, 0x4a9cff, 0xb0e0ff); }
vec3 paint(vec2 p) { Hit h; bool f; return tiles(p, 30., .7854, .6155, normalize(vec3(-.35, .8, .45)), vec3(1, .97, .92) * .42, vec3(.75, .86, 1.) * .62, 18., h, f); }
//// sunsteps
vec4 column(vec2 c) { float h = floor(7. + 5. * sin(length(c - vec2(6, 22)) * .24)); return vec4(h, 0., 0., h); }
vec3 paintTop(vec2 c, float h) { return ramp(h / 13., 0xb01a6a, 0xff4f6a, 0xff9a50, 0xffe090); }
vec3 paintSide(vec2 c, float h, float y) { return ramp(y / 13., 0x7a1060, 0xe03a68, 0xff7a48, 0xffc870); }
vec3 paint(vec2 p) { Hit h; bool f; return tiles(p, 30., .7854, .6155, normalize(vec3(-.35, .8, .45)), vec3(1, .97, .92) * .42, vec3(1., .86, .9) * .62, 18., h, f); }
//// whitetiles
vec4 column(vec2 c) { float h = floor(h2(c + 3.) * 3.9) * .22 + .5 * vn(c * .13); return vec4(h, 0., 0., h); }
vec3 paintTop(vec2 c, float h) { return hex(0xf0f0f3); }
vec3 paintSide(vec2 c, float h, float y) { return hex(0xe6e7ec); }
vec3 paint(vec2 p) { Hit h; bool f; return tiles(p, 8.5, .0, 1.56, normalize(vec3(-.6, .8, .5)), vec3(1, .95, .88) * .2, vec3(.84, .89, 1.) * .66, 2.5, h, f); }
//// midnighttiles
vec4 column(vec2 c) { float h = floor(h2(c + 8.) * 3.9) * .22 + .6 * vn(c * .13 + 4.); return vec4(h, 0., 0., h); }
vec3 paintTop(vec2 c, float h) { return h2(c + 41.) > .965 ? hex(0x6ab0ff) * 2.2 : hex(0x23252e); }
vec3 paintSide(vec2 c, float h, float y) { return hex(0x1c1e26); }
vec3 paint(vec2 p) { Hit h; bool f; vec3 c = tiles(p, 8.5, .0, 1.56, normalize(vec3(-.7, .55, .6)), vec3(.8, .9, 1.) * .62, vec3(.7, .8, 1.) * .35, 2.5, h, f); return c; }
//// jade
vec4 column(vec2 c) { float h = floor(6. + 5. * (fbm(c * .07 + 3.) * 2. - .8) * 1.6); return vec4(h, 0., 0., h); }
vec3 paintTop(vec2 c, float h) { return ramp(h / 12., 0x063c34, 0x0f8a6a, 0x5ad89a, 0xe0ffd0); }
vec3 paintSide(vec2 c, float h, float y) { return ramp(y / 12., 0x04302c, 0x0c7860, 0x48c48c, 0xc0f0b8); }
vec3 paint(vec2 p) { Hit h; bool f; return tiles(p, 30., .7854, .6155, normalize(vec3(-.35, .8, .45)), vec3(1, .97, .9) * .42, vec3(.8, 1., .95) * .6, 18., h, f); }
