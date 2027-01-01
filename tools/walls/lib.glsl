#version 300 es
precision highp float; precision highp int;
uniform vec2 size, jitter; uniform vec3 crop;
#ifndef BAKE
out vec4 result;
#endif
// Colors are mixed in light, and by eye (Oklab), so that nothing turns gray on the way.
vec3 hex(int h) { return pow(vec3((h >> 16) & 255, (h >> 8) & 255, h & 255) / 255., vec3(2.2)); }
vec3 lab(vec3 c) { c = max(c, 0.); vec3 l = pow(vec3(dot(c, vec3(.4122214708, .5363325363, .0514459929)), dot(c, vec3(.2119034982, .6806995451, .1073969566)), dot(c, vec3(.0883024619, .2817188376, .6299787005))), vec3(1. / 3.));
    return vec3(dot(l, vec3(.2104542553, .7936177850, -.0040720468)), dot(l, vec3(1.9779984951, -2.4285922050, .4505937099)), dot(l, vec3(.0259040371, .7827717662, -.8086757660))); }
vec3 rgb(vec3 o) { vec3 l = vec3(dot(o, vec3(1., .3963377774, .2158037573)), dot(o, vec3(1., -.1055613458, -.0638541728)), dot(o, vec3(1., -.0894841775, -1.2914855480))); l = l * l * l;
    return max(vec3(dot(l, vec3(4.0767416621, -3.3077115913, .2309699292)), dot(l, vec3(-1.2684380046, 2.6097574011, -.3413193965)), dot(l, vec3(-.0041960863, -.7034186147, 1.7076147010))), 0.); }
vec3 blend(vec3 a, vec3 b, float t) { return rgb(mix(lab(a), lab(b), clamp(t, 0., 1.))); }
vec3 blend(int a, int b, float t) { return blend(hex(a), hex(b), t); }
vec3 ramp(float t, int a, int b, int c) { return t < .5 ? blend(a, b, smoothstep(0., .5, t)) : blend(b, c, smoothstep(.5, 1., t)); }
vec3 ramp(float t, int a, int b, int c, int d) { t = clamp(t, 0., 1.) * 3.; vec3 A = lab(hex(a)), B = lab(hex(b)), C = lab(hex(c)), D = lab(hex(d)); return rgb(mix(mix(mix(A, B, smoothstep(0., 1., t)), C, smoothstep(1., 2., t)), D, smoothstep(2., 3., t))); }
vec3 ramp(float t, int a, int b, int c, int d, int e) { t = clamp(t, 0., 1.) * 4.; return rgb(mix(mix(mix(mix(lab(hex(a)), lab(hex(b)), smoothstep(0., 1., t)), lab(hex(c)), smoothstep(1., 2., t)), lab(hex(d)), smoothstep(2., 3., t)), lab(hex(e)), smoothstep(3., 4., t))); }
vec4 W_; void melt(vec2 p, float x, float y, float r, int c) { vec2 d = p - vec2(x, y); float w = exp(-dot(d, d) / (r * r)); W_ += vec4(lab(hex(c)), 1.) * w; }
void ground(int c, float w) { W_ = vec4(lab(hex(c)), 1.) * w; }
vec3 melted() { return rgb(W_.xyz / W_.w); }
vec3 screen(vec3 a, vec3 b) { return 1. - (1. - min(a, 1.)) * (1. - clamp(b, 0., 1.)); }
float sq(float a) { return a * a; }
mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, -s, s, c); }
float h1(float n) { return fract(sin(n * 127.1) * 43758.5453); }
float h2(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float vn(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * f * (f * (f * 6. - 15.) + 10.); return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y); }
float fbm(vec2 p) { float a = .5, s = 0.; for (int i = 0; i < 6; i++) { s += a * vn(p); p = mat2(1.6, 1.2, -1.2, 1.6) * p + 3.1; a *= .5; } return s; }
float smin(float a, float b, float k) { float h = max(k - abs(a - b), 0.) / k; return min(a, b) - h * h * k * .25; }
float smax(float a, float b, float k) { return -smin(-a, -b, k); }
vec3 tone(vec3 c) { return c / (1. + max(max(c.r, c.g), c.b) * .0) ; }
// Bright light gets white instead of cutting off.
vec3 film(vec3 c) { float m = max(c.r, max(c.g, c.b)); if (m > .8) { float n = .8 + .2 * (1. - exp(-(m - .8) / .2 * 1.)); c = mix(c * n / m, vec3(n), clamp((m - 1.) * .25, 0., .7)); } return c; }
vec3 paint(vec2 p);
#ifndef BAKE
void main() { vec2 q = (gl_FragCoord.xy + jitter - .5 * size) / size.x / crop.z + crop.xy; result = vec4(film(max(paint(q), 0.)), 1.); }
#endif
