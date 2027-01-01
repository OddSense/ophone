// Real glass: light bends going in and coming out, a little differently for each color, and the edges mirror the lamps of a studio.
float map(vec3 q); vec3 behind(vec3 ro, vec3 rd); vec3 studio(vec3 rd);
#ifndef SPEED
#define SPEED .8
#endif
#ifndef LAYERS
#define LAYERS 3
#endif
vec3 nrm(vec3 q) { vec2 e = vec2(1, -1) * .0012; return normalize(e.xyy * map(q + e.xyy) + e.yyx * map(q + e.yyx) + e.yxy * map(q + e.yxy) + e.xxx * map(q + e.xxx)); }
float march(vec3 ro, vec3 rd, float side, float far) { float t = 0.; for (int i = 0; i < 220; i++) { float d = map(ro + rd * t) * side; if (d < .0003) return t; t += d * SPEED; if (t > far) break; } return -1.; }
vec3 through(vec3 ro, vec3 rd, float ior, vec3 eats, float far) {
    vec3 left = vec3(1), sum = vec3(0);
    for (int k = 0; k < LAYERS; k++) {
        float t = march(ro, rd, 1., far); if (t < 0.) break;
        vec3 q = ro + rd * t, n = nrm(q); float c = clamp(-dot(rd, n), 0., 1.), f = .04 + .96 * pow(1. - c, 5.);
        sum += left * f * studio(reflect(rd, n)); left *= 1. - f;
        rd = refract(rd, n, 1. / ior); q -= n * .003;
        for (int b = 0; b < 3; b++) {
            float s = max(march(q, rd, -1., far), 0.); q += rd * s; left *= exp(-eats * s); vec3 m = -nrm(q), o = refract(rd, m, ior);
            if (dot(o, o) > .01) { float g = .04 + .96 * pow(1. - clamp(-dot(rd, m), 0., 1.), 5.); sum += left * g * .35 * studio(reflect(rd, m)); left *= 1. - g * .5; rd = o; q -= m * .006; break; }
            rd = reflect(rd, m); q += m * .003;
        }
        ro = q;
    }
    return sum + left * behind(ro, rd);
}
vec3 glass(vec3 ro, vec3 rd, float ior, float split, vec3 eats, float far) { return vec3(through(ro, rd, ior - split, eats, far).r, through(ro, rd, ior, eats, far).g, through(ro, rd, ior + split, eats, far).b); }
float lamp(vec3 rd, vec3 to, float wide, float soft) { return smoothstep(cos(wide + soft), cos(wide), dot(rd, normalize(to))); }
