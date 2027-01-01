#include glass
float box(vec3 q, float half_, float r) { vec3 d = abs(q) - half_ + r; return length(max(d, 0.)) + min(max(d.x, max(d.y, d.z)), 0.) - r; }
vec3 turned(vec3 q, float a, float b) { q.xz = rot(a) * q.xz; q.yz = rot(b) * q.yz; return q; }
vec3 flat_(vec3 ro, vec3 rd, float z) { float t = (z - ro.z) / min(rd.z, -.15); return ro + rd * t; }
//// glasscube
vec3 wall(vec2 p) { ground(0x3f6bff, .05); melt(p, -.4, 1., .55, 0x1c2f9a); melt(p, .45, .8, .5, 0x4a7dff); melt(p, -.35, .05, .45, 0x7fc4ff); melt(p, .35, -.15, .4, 0xb28cff); melt(p, -.1, -.6, .42, 0xff8fc8); melt(p, .45, -1., .45, 0xffb88a); return melted(); }
float map(vec3 q) { q.y += .28; q = turned(turned(q, 0., -.62), .78, 0.); return box(q, .27, .05); }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.55).xy); }
vec3 studio(vec3 rd) { return vec3(.95, .97, 1.) * (2.4 * lamp(rd, vec3(-.5, .8, .5), .25, .3) + 1. * lamp(rd, vec3(.9, .1, .3), .25, .4) + .35 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { vec2 s = (p - vec2(.03, -.62)) * vec2(1., 2.); vec3 c = glass(vec3(p, 1.6), vec3(0, 0, -1), 1.28, .03, vec3(.5, .35, .05), 4.); return c; }
//// glassblocks
vec3 wall(vec2 p) { ground(0x8fd0ff, .05); melt(p, -.4, 1., .55, 0x2f6fe8); melt(p, .45, .8, .5, 0x56b0ff); melt(p, -.35, .05, .45, 0xa6ecff); melt(p, .35, -.25, .4, 0x8af0c8); melt(p, -.3, -.7, .42, 0x3fd09a); melt(p, .45, -1., .45, 0x1a9a8a); return melted(); }
float map(vec3 q) { q.y += .36; q = turned(turned(q, 0., -.615), .7854, 0.); float s = .3; float d = box(q - vec3(0, -s * .5, 0), .142, .03); d = min(d, box(q - vec3(s, -s * .5, 0), .142, .03)); d = min(d, box(q - vec3(0, -s * .5, s), .142, .03)); d = min(d, box(q - vec3(0, s * .5, 0), .142, .03)); d = min(d, box(q - vec3(s, -s * 1.5, s), .142, .03)); d = min(d, box(q - vec3(0, s * 1.5, 0) , .142, .03)); return d; }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.9).xy); }
vec3 studio(vec3 rd) { return vec3(.95, 1., .98) * (2.2 * lamp(rd, vec3(-.5, .8, .5), .25, .3) + 1. * lamp(rd, vec3(.9, .1, .3), .25, .4) + .35 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.8), vec3(0, 0, -1), 1.2, .02, vec3(.9, .15, .35), 5.); }
//// droplets
vec3 wall(vec2 p) { ground(0xff8a5c, .05); melt(p, -.4, 1., .55, 0x3a3fd8); melt(p, .45, .85, .5, 0x8a4df0); melt(p, -.3, .3, .42, 0xf05ab0); melt(p, .4, .1, .4, 0xff6a7a); melt(p, -.2, -.45, .42, 0xff9a50); melt(p, .4, -.9, .45, 0xffd070); return melted(); }
float map(vec3 q) { float d = 9.; for (int i = 0; i < 15; i++) { float k = float(i); vec2 at = vec2(h1(k + 1.7) - .5, (h1(k + 31.3) - .62) * 1.55) * vec2(1.05, 1.); float r = .03 + .12 * pow(h1(k + 77.), 2.2); vec3 s = q - vec3(at, 0.); s.z *= 1.5; d = smin(d, (length(s) - r) * .8, .05); } return d; }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.4).xy); }
vec3 studio(vec3 rd) { return vec3(1) * (2.6 * lamp(rd, vec3(-.5, .8, .6), .16, .12) + .7 * lamp(rd, vec3(.6, -.5, .5), .3, .5) + .3 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { vec3 c = glass(vec3(p, 1.), vec3(0, 0, -1), 1.33, .02, vec3(.1), 3.); return c; }
//// amethyst
#define LAYERS 4
float crystal(vec3 q, vec3 at, float a, float b, float r, float h) { q -= at; q.xy = rot(a) * q.xy; q.yz = rot(b) * q.yz; vec3 s = abs(q); float side = max(s.x * .866 + s.z * .5, s.z) - r; float tip = (side + r) * .78 + (q.y - h) * .62; return max(max(side, tip), -q.y - .3) - .004; }
float map(vec3 q) { float d = crystal(q, vec3(0, -.95, 0), -.06, .1, .15, 1.); d = min(d, crystal(q, vec3(.12, -1., .1), -.46, .2, .1, .72)); d = min(d, crystal(q, vec3(-.14, -1., .05), .42, .1, .115, .82)); d = min(d, crystal(q, vec3(-.1, -1.05, .2), .8, .3, .08, .6)); d = min(d, crystal(q, vec3(.2, -1.1, .16), -.92, .2, .085, .62)); d = min(d, crystal(q, vec3(.05, -1.05, .28), .14, .35, .07, .5)); return d; }
vec3 behind(vec3 ro, vec3 rd) { vec2 p = flat_(ro, rd, -.6).xy; vec2 m = p - vec2(0., -.35); return blend(0x0c0620, 0x2a1060, smoothstep(.9, -.9, p.y)) + hex(0xb06aff) * .75 * exp(-dot(m, m) / .16) + hex(0xff9ae8) * .3 * exp(-dot(m, m) / .04); }
vec3 studio(vec3 rd) { return vec3(.95, .85, 1.) * (2. * lamp(rd, vec3(-.6, .7, .5), .3, .25) + 1.1 * lamp(rd, vec3(.9, .2, .3), .25, .3) + .25 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.6), normalize(vec3(p * .1, -1)), 1.42, .03, vec3(1.1, 2.6, .25), 4.); }
//// emerald
#define LAYERS 1
float map(vec3 q) { q.y += .24; q.xz = rot(.42) * q.xz; q.yz = rot(.16) * q.yz; vec3 s = abs(q); float o = max(max(s.x - .26, s.y - .38), (s.x + s.y) * .7071 - .36), z = s.z; return max(max(max(o, o * .62 + z * .78 - .012), o * .42 + z * .91 - .052), max(o * .22 + z * .975 - .092, z - .118)) - .004; }
vec3 behind(vec3 ro, vec3 rd) { vec2 p = (ro + rd * ((-.5 - ro.z) / min(rd.z, -.15))).xy, m = p - vec2(0., -.22); float side = .5 + .5 * dot(normalize(rd.xy + 1e-4), normalize(vec2(-.5, .8))); return blend(0x02120c, 0x063c28, smoothstep(.9, -1., p.y)) + hex(0x3affa0) * .6 * exp(-dot(m, m) / .12) + hex(0x8affd0) * length(rd.xy) * side * .9; }
vec3 studio(vec3 rd) { return vec3(.9, 1., .95) * (2.2 * lamp(rd, vec3(-.6, .7, .5), .3, .2) + 1.3 * lamp(rd, vec3(.9, .2, .3), .25, .2) + .8 * lamp(rd, vec3(0, -.8, .5), .3, .3) + .2); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.6), vec3(0, 0, -1), 1.5, .02, vec3(2.6, .2, 1.5), 4.); }
//// loops
float ring(vec3 q, vec3 at, float a, float b, float R, float r) { q = turned(q - at, a, b); return length(vec2(length(q.xy) - R, q.z)) - r; }
vec3 wall(vec2 p) { ground(0xf0e6ff, .05); melt(p, -.4, 1., .55, 0xa8b8ff); melt(p, .45, .8, .5, 0xe0c0ff); melt(p, -.3, .1, .45, 0xffe0ec); melt(p, .4, -.2, .4, 0xffc8a8); melt(p, -.3, -.7, .42, 0xff9ac0); melt(p, .45, -1., .45, 0x9a8cff); return melted(); }
float map(vec3 q) { float d = ring(q, vec3(-.1, .1, 0), .5, .3, .24, .05); d = min(d, ring(q, vec3(.12, -.22, 0), -.9, .2, .24, .05)); return min(d, ring(q, vec3(-.12, -.56, 0), .6, -.3, .24, .05)); }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.6).xy); }
vec3 studio(vec3 rd) { return vec3(1, .98, 1) * (2.4 * lamp(rd, vec3(-.5, .8, .5), .25, .3) + 1. * lamp(rd, vec3(.9, .1, .3), .25, .4) + .4 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.6), vec3(0, 0, -1), 1.3, .03, vec3(.1, .25, .05), 4.); }
