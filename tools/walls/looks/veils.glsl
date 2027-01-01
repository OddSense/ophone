// Hundreds of thin lines of light next to each other. Where they fold, they get bright by themselves, like silk.
#ifndef LINES
#define LINES 220
#endif
float heart(float d, float w) { d /= w; return exp(-d * d); }
//// silkblue
float at(float x, float t, float k) { return -.15 + .5 * sin(x * 2.1 + t * 2.3 + k) * (.5 + .5 * sin(t * 1.4 + k)) + .22 * sin(x * 3.7 - t * 3.1 + k * 2.) + (t - .5) * .5; }
vec3 paint(vec2 p) { vec3 sum = vec3(0); vec2 s = rot(.5) * p; for (int i = 0; i < LINES; i++) { float t = (float(i) + .5) / float(LINES); float y = at(s.x, t, .6); sum += heart(s.y - y, .0055) * ramp(t, 0x1746ff, 0x2aa6ff, 0x7fe6ff, 0xb58cff) * (.25 + .75 * t); }
    vec3 back = blend(0x02040f, 0x061344, smoothstep(.9, -.8, p.y)); return back + sum * .055; }
//// embers
float at(float x, float t, float k) { return -.2 + .42 * sin(x * 2.4 + t * 2. + k) + .2 * sin(x * 4.1 - t * 2.6 + k) * (1. - t) + (t - .5) * .3; }
vec3 paint(vec2 p) { vec3 sum = vec3(0); vec2 s = rot(-.6) * p; for (int i = 0; i < LINES; i++) { float t = (float(i) + .5) / float(LINES); float y = at(s.x, t, 2.1); sum += heart(s.y - y, .0055) * ramp(t, 0xff2f5e, 0xff6a2a, 0xffc04a, 0xff5ad0) * (.25 + .75 * t); }
    return blend(0x050204, 0x240810, smoothstep(.9, -.8, p.y)) + sum * .055; }
//// auroraveil
float at(float x, float t, float k) { return .1 + .34 * sin(x * 2.6 + t * 1.8 + k) + .16 * sin(x * 5.3 - t * 2.7 + k) + (t - .5) * .55; }
vec3 paint(vec2 p) { vec3 sum = vec3(0); vec2 s = rot(1.15) * (p - vec2(-.05, -.25)); for (int i = 0; i < LINES; i++) { float t = (float(i) + .5) / float(LINES); sum += heart(s.y - at(s.x, t, .3), .006) * ramp(t, 0x00e0a0, 0x3affc8, 0x36a8ff, 0xa04dff) * (.3 + .7 * t); }
    return blend(0x010508, 0x031a24, smoothstep(.9, -.8, p.y)) + sum * .05; }
//// pearl
float at(float x, float t, float k) { return -.1 + .38 * sin(x * 2.3 + t * 2.1 + k) + .2 * sin(x * 4.2 - t * 2.8 + k) + (t - .5) * .5; }
vec3 paint(vec2 p) { vec3 eat = vec3(0); vec2 s = rot(.62) * (p - vec2(0, -.1)); for (int i = 0; i < LINES; i++) { float t = (float(i) + .5) / float(LINES); vec3 c = 1. - ramp(t, 0x6f9cff, 0xff8ac8, 0xffb070, 0x70d8cc); eat += heart(s.y - at(s.x, t, .7), .006) * c + .8 * heart(s.y + .52 - at(s.x * 1.1, t, 3.4), .006) * (1. - ramp(t, 0xa88cff, 0x70b8ff, 0x80e0d0, 0xffc890)); }
    return blend(0xf4f5fb, 0xdfe5f4, smoothstep(.9, -.9, p.y)) * exp(-eat * .085); }
//// violetveil
float at(float x, float t, float k) { return -.12 + .4 * sin(x * 2.3 + t * 2.2 + k) + .2 * sin(x * 4.4 - t * 3. + k) + (t - .5) * .45; }
vec3 paint(vec2 p) { vec3 sum = vec3(0); vec2 s = rot(-.55) * (p - vec2(0, -.1)); for (int i = 0; i < LINES; i++) { float t = (float(i) + .5) / float(LINES); sum += heart(s.y - at(s.x, t, .4), .0055) * ramp(t, 0x4a2bff, 0x9a3dff, 0xff4fc8, 0xffa8e0) * (.3 + .7 * t) + .6 * heart(s.y + .5 - at(s.x * 1.1, t, 3.2), .006) * ramp(t, 0x2a4bff, 0x6a3dff, 0xc04fff, 0xff8ad0) * (.3 + .7 * t); }
    return blend(0x04010c, 0x180636, smoothstep(.9, -.8, p.y)) + sum * .05; }
//// emeraldveil
float at(float x, float t, float k) { return -.3 + .4 * sin(x * 2.3 - t * 2.1 + k) + .24 * sin(x * 3.3 + t * 3.4 + k) * t + (t - .5) * .6; }
vec3 paint(vec2 p) { vec3 sum = vec3(0); vec2 s = rot(.7) * p; for (int i = 0; i < LINES; i++) { float t = (float(i) + .5) / float(LINES); sum += heart(s.y - at(s.x, t, .9), .006) * ramp(t, 0x0a6a3a, 0x1fd06a, 0x9affa0, 0xf0ffb0) * (.3 + .7 * t); }
    return blend(0x010604, 0x04241a, smoothstep(.9, -.8, p.y)) + sum * .05; }
