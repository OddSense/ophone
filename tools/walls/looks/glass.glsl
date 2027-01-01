#include glass
// A long ribbon of glass: thick in the middle, with round edges.
float ribbon(vec3 q, vec2 at, float turn, float wide, float bend, float k, float ph, float z0, float tilt, float thick) {
    vec2 s = rot(turn) * (q.xy - at); float v = s.y - bend * sin(s.x * k + ph), w = wide * (1. + .3 * sin(s.x * k * .6 + ph * 2.)), e = (abs(v) - w) * .8;
    float z = q.z - z0 - tilt * v - .06 * sin(s.x * 2.3 + ph), h = thick * (1. - .55 * sq(clamp(v / w, -1., 1.))); float r = min(h, .03) * .95;
    vec2 d = vec2(e, (abs(z) - h) * .85) + r; return min(max(d.x, d.y), 0.) + length(max(d, 0.)) - r;
}
vec3 flat_(vec3 ro, vec3 rd, float z) { float t = (z - ro.z) / min(rd.z, -.15); return ro + rd * t; }
//// tide
vec3 wall(vec2 p) { ground(0x0a4fd0, .05); melt(p, -.4, 1., .55, 0x06287f); melt(p, .45, .75, .5, 0x1a78f2); melt(p, -.35, .2, .5, 0x2f9bff); melt(p, .4, -.1, .45, 0x0d55dd); melt(p, -.2, -.7, .5, 0x052a86); melt(p, .45, -.95, .45, 0x35c8f5); return melted(); }
float map(vec3 q) { return min(min(ribbon(q, vec2(.05, -.25), .85, .17, .12, 2.6, .4, .1, .35, .07), ribbon(q, vec2(-.1, -.62), .62, .11, .1, 3., 2.2, .42, -.4, .05)), ribbon(q, vec2(.28, -.78), 1.1, .1, .09, 2.7, 4., -.2, .5, .06)); }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.45).xy); }
vec3 studio(vec3 rd) { return vec3(.75, .93, 1.) * (2.6 * lamp(rd, vec3(-.5, .8, .5), .3, .35) + 1.2 * lamp(rd, vec3(.9, .1, .3), .25, .4) + .25 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.6), normalize(vec3(p * .08, -1)), 1.32, .022, vec3(1.6, .5, .05), 4.); }
//// dawnglass
vec3 wall(vec2 p) { ground(0xffb07a, .05); melt(p, -.3, 1., .5, 0x6f7bff); melt(p, .4, .9, .45, 0xa98bff); melt(p, .3, .35, .42, 0xff8fb8); melt(p, -.4, .2, .45, 0x8ab6ff); melt(p, 0., -.3, .42, 0xffb38a); melt(p, .45, -.6, .4, 0xff6f6a); melt(p, -.4, -.85, .45, 0xffd58a); return melted(); }
float map(vec3 q) { return min(min(ribbon(q, vec2(-.05, -.15), -.75, .2, .1, 2.3, .9, .05, .3, .08), ribbon(q, vec2(.1, -.62), -.55, .13, .12, 2.8, 2.6, .4, -.35, .05)), ribbon(q, vec2(-.3, -.85), -1., .09, .08, 3., 4.4, -.2, .4, .05)); }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.5).xy); }
vec3 studio(vec3 rd) { return vec3(1., .96, .93) * (2.8 * lamp(rd, vec3(.5, .8, .5), .3, .35) + 1.3 * lamp(rd, vec3(-.9, .1, .3), .25, .4) + .3 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.6), normalize(vec3(p * .08, -1)), 1.33, .026, vec3(.05, .35, .5), 4.); }
//// hero_five
vec3 wall(vec2 p) { ground(0x0a3fc0, .04); melt(p, -.45, 1.05, .55, 0x04185c); melt(p, .5, .85, .5, 0x0e49c8); melt(p, -.4, .35, .42, 0x1f8cff); melt(p, .35, .15, .36, 0x0730a0); melt(p, -.1, -.2, .34, 0x6fd0ff); melt(p, .5, -.5, .4, 0x1450e0); melt(p, -.45, -.75, .42, 0x03206e); melt(p, .3, -1.05, .42, 0x38c8ff); return melted(); }
float sheet(vec3 q, vec2 at, float turn, float wide, float bend, float k, float ph, float z0, float curl, float thick) { vec2 s = rot(turn) * (q.xy - at); float v = s.y - bend * sin(s.x * k + ph), w = wide * (1. + .22 * sin(s.x * k * .7 + ph)), e = (abs(v) - w) * .78, u = clamp(v / w, -1.2, 1.2); float z = q.z - z0 - curl * u * u - .08 * smoothstep(-1.15, -.5, s.x) * sin(s.x * 2. + ph * 2.), h = thick * (1. - .3 * u * u), r = min(h, .05) * .96; vec2 d = vec2(e, (abs(z) - h) * .7) + r; return min(max(d.x, d.y), 0.) + length(max(d, 0.)) - r; }
float map(vec3 q) { return min(sheet(q, vec2(.02, -.08), .95, .2, .16, 2.3, .5, .1, .16, .05), sheet(q, vec2(.05, -.62), .5, .17, .13, 2.6, 2.4, -.35, -.14, .05)); }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.8).xy); }
vec3 studio(vec3 rd) { return vec3(.8, .94, 1.) * (3.2 * lamp(rd, vec3(-.5, .8, .45), .28, .3) + 1.5 * lamp(rd, vec3(.9, .15, .3), .22, .35) + .35 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { p = p * .9 + vec2(.046, .1); return glass(vec3(p, 1.8), normalize(vec3(p * .06, -1)), 1.42, .03, vec3(1.1, .35, .02), 5.); }
//// hero_six
vec3 wall(vec2 p) { ground(0x2b1a9c, .04); melt(p, -.45, 1.05, .55, 0x0c0c4a); melt(p, .5, .85, .5, 0x3a24b0); melt(p, -.4, .3, .42, 0x6a4cff); melt(p, .4, .05, .38, 0xd04cf0); melt(p, -.15, -.3, .36, 0xff6aa8); melt(p, .5, -.6, .4, 0xff8a5a); melt(p, -.45, -.85, .42, 0x8a2ad8); melt(p, .2, -1.1, .42, 0xffc06a); return melted(); }
float map(vec3 q) { float d = length((q - vec3(.24, .02, 0)) * vec3(1, 1, 1.9)) - .27; d = smin(d, length((q - vec3(-.16, -.34, .05)) * vec3(1, 1, 1.9)) - .25, .12); d = smin(d, length((q - vec3(.2, -.72, 0)) * vec3(1, 1, 1.9)) - .29, .12); return d * .52; }
vec3 behind(vec3 ro, vec3 rd) { return wall(flat_(ro, rd, -.5).xy); }
vec3 studio(vec3 rd) { return vec3(1., .95, 1.) * (2.8 * lamp(rd, vec3(-.5, .8, .5), .2, .2) + 1.2 * lamp(rd, vec3(.9, .1, .3), .2, .35) + .3 * (rd.y * .5 + .5)); }
vec3 paint(vec2 p) { return glass(vec3(p, 1.6), vec3(0, 0, -1), 1.38, .035, vec3(.12, .2, .02), 4.); }
