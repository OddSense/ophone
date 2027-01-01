// Dark, with the light only where something large turns away from it.
vec3 pic;
void arc(vec2 p, vec2 at, float r, float look_, float open, int near, int far, float much, float wide) {
    vec2 s = p - at; float d = r - length(s), a = atan(s.y, s.x) - look_; a = atan(sin(a), cos(a)); float lit = exp(-sq(a / open)), in_ = smoothstep(-.0012, .0012, d);
    vec3 body = blend(near, far, 1. - exp(-max(d, 0.) / wide)) * lit * much * (exp(-max(d, 0.) / (wide * 1.1)) + .6 * exp(-max(d, 0.) / (wide * .12))); body += lit * much * .7 * exp(-sq(d / .0035)) * vec3(1., .95, .9);
    pic = mix(pic * (1. + 0.), body, in_) + (1. - in_) * blend(far, near, .3) * lit * much * .16 * exp(-max(-d, 0.) / (wide * .7));
}
//// orangeglow
vec3 paint(vec2 p) { pic = blend(0x0a0604, 0x020202, smoothstep(-.6, .8, p.y));
    arc(p, vec2(.55, .35), .78, 3.6, .75, 0xffc27a, 0xd94a08, .9, .2); arc(p, vec2(-.62, -.62), .85, .75, .7, 0xffa24d, 0xb33305, .95, .24); arc(p, vec2(.5, -1.25), .72, 2.2, .6, 0xffe0b0, 0xe0641a, .8, .16); return pic; }
//// deepblueglow
vec3 paint(vec2 p) { pic = blend(0x03060f, 0x010206, smoothstep(-.6, .8, p.y));
    arc(p, vec2(-.5, .3), .8, -.5, .75, 0xa6ccff, 0x1f4fd8, .9, .2); arc(p, vec2(.66, -.55), .82, 2.4, .7, 0x7fb0ff, 0x12319c, .95, .24); arc(p, vec2(-.42, -1.2), .7, .95, .6, 0xd4e6ff, 0x3a6df0, .8, .16); return pic; }
//// silverglow
vec3 paint(vec2 p) { pic = blend(0xd4d6db, 0xf2f3f6, smoothstep(-1., 1., p.y)) * .82;
    for (int i = 0; i < 4; i++) { float k = float(i); vec2 at = i == 0 ? vec2(.6, .25) : i == 1 ? vec2(-.55, -.35) : i == 2 ? vec2(.55, -.95) : vec2(-.45, -1.3); float r = i == 0 ? .78 : i == 1 ? .74 : i == 2 ? .62 : .6, d = r - length(p - at); vec2 n = normalize(p - at); float l = .5 + .5 * dot(n, normalize(vec2(i % 2 == 0 ? -.8 : .8, .7)));
        pic *= 1. - .35 * exp(-max(-d, 0.) / .07); vec3 c = mix(hex(0x7d8088), hex(0xffffff), smoothstep(0., 1., l) * exp(-max(d, 0.) / .32) + .18); c += .35 * exp(-sq(d / .005)) * l; pic = mix(pic, c, smoothstep(-.0012, .0012, d)); } return pic; }
//// eclipse
vec3 paint(vec2 p) { vec2 m = p - vec2(0., -.18); float r = length(m), a = atan(m.y, m.x), R = .33; float ray = .6 + .4 * vn(vec2(a * 3.2 + 8., 1.3)) + .25 * vn(vec2(a * 11. + 40., r * 2.)); vec3 c = blend(0x02030a, 0x050816, smoothstep(1., -1., p.y)); float o = max(r - R, 0.);
    c += hex(0x9fc0ff) * (.85 * exp(-o / .018) + .3 * ray * exp(-o / .09) + .05 * ray * exp(-o / .28)); c += vec3(1., .92, .8) * 1.6 * exp(-dot(m - .333 * vec2(.62, .785), m - .333 * vec2(.62, .785)) / .0016) + hex(0xfff0d8) * .22 * exp(-length(m - .333 * vec2(.62, .785)) / .07);
    for (int i = 0; i < 90; i++) { vec2 s = vec2(h1(float(i)) - .5, (h1(float(i) + 200.) - .5) * 2.16); c += .5 * h1(float(i) + 77.) * exp(-dot(p - s, p - s) / sq(.0008 + .0009 * h1(float(i) + 9.))); } return mix(hex(0x010104), c, smoothstep(R - .0012, R + .0012, r)); }
//// horizon
vec3 paint(vec2 p) { vec2 m = p - vec2(0., -2.35); float r = length(m) - 1.85; vec3 c = blend(0x02030c, 0x050b24, smoothstep(.9, -.5, p.y)); float side = exp(-sq((p.x - .12) / .55)), o = max(r, 0.); vec3 air = ramp(clamp(r / .5, 0., 1.), 0xffffff, 0x7ad0ff, 0x2a5cff, 0x0a1a6a);
    c += air * side * (1.3 * exp(-o / .012) + .55 * exp(-o / .09) + .22 * exp(-o / .3)); for (int i = 0; i < 110; i++) { vec2 s = vec2(h1(float(i) + 3.) - .5, h1(float(i) + 300.) * 1.5 - .42); c += .45 * h1(float(i) + 77.) * exp(-dot(p - s, p - s) / sq(.0008 + .0009 * h1(float(i) + 9.))); }
    float in2 = min(r, 0.); vec3 in_ = hex(0x020512) + hex(0x2a6cff) * side * (.7 * exp(in2 / .012) + .2 * exp(in2 / .08)); return mix(in_, c, smoothstep(-.0015, .0015, r)); }
