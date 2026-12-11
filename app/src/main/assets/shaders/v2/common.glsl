// Funciones comunes del motor v2 (se insertan con #include).
const float PI = 3.14159265;

vec3 toLinear(vec3 c) { return pow(max(c, vec3(0.0)), vec3(2.2)); }
vec3 toSrgb(vec3 c) { return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2)); }

vec3 aces(vec3 x) {
    const float a = 2.51; const float b = 0.03; const float c = 2.43; const float d = 0.59; const float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
vec3 hash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

float noise3(vec3 x) {
    vec3 i = floor(x); vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash13(i), hash13(i + vec3(1, 0, 0)), f.x), mix(hash13(i + vec3(0, 1, 0)), hash13(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash13(i + vec3(0, 0, 1)), hash13(i + vec3(1, 0, 1)), f.x), mix(hash13(i + vec3(0, 1, 1)), hash13(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float fbm3(vec3 p, int oct) {
    float s = 0.0; float a = 0.5; float n = 0.0;
    for (int i = 0; i < 8; i++) {
        if (i >= oct) break;
        s += a * noise3(p); n += a;
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        a *= 0.5;
    }
    return s / n;
}

// Ruido 2D periódico (textura repetible sin costuras): período en celdas.
float pnoise2(vec2 x, vec2 period) {
    vec2 i = floor(x); vec2 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    vec2 i0 = mod(i, period); vec2 i1 = mod(i + 1.0, period);
    float a = hash12(i0); float b = hash12(vec2(i1.x, i0.y));
    float c = hash12(vec2(i0.x, i1.y)); float d = hash12(i1);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float pfbm2(vec2 uv, float baseFreq, int oct) {
    float s = 0.0; float a = 0.5; float n = 0.0; float fr = baseFreq;
    for (int i = 0; i < 8; i++) {
        if (i >= oct) break;
        s += a * pnoise2(uv * fr + float(i) * 13.7, vec2(fr)); n += a;
        fr *= 2.0; a *= 0.5;
    }
    return s / n;
}
