#version 300 es
precision highp float;
// Horneado de texturas procedurales (una vez por proyecto): convierte ruido costoso en
// texturas que luego se muestrean barato en cada frame. Planetas: mapa equirectangular
// sin costuras (ruido 3D sobre la esfera). Resto: texturas repetibles (ruido periódico).
#include "common.glsl"
in vec2 vUv;
out vec4 fragColor;
uniform int uKind;
uniform float uSeed;

vec3 sphereDir(vec2 uv) {
    float phi = uv.x * 2.0 * PI;
    float th = uv.y * PI;
    return vec3(sin(th) * sin(phi), cos(th), sin(th) * cos(phi));
}

// distancia al punto característico más cercano (ruido celular 3D) para cráteres
vec2 cell3(vec3 p) {
    vec3 i = floor(p); vec3 f = fract(p);
    float d1 = 8.0; float id = 0.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
        vec3 g = vec3(float(x), float(y), float(z));
        vec3 o = hash33(i + g + uSeed);
        float d = length(g + o - f);
        if (d < d1) { d1 = d; id = hash13(i + g + 7.0); }
    }
    return vec2(d1, id);
}

float craters(vec3 d, float scale, float amount) {
    vec2 c = cell3(d * scale);
    float r = 0.25 + 0.3 * c.y;
    float x = c.x / r;
    float bowl = x < 1.0 ? -(1.0 - x * x) * 0.6 : 0.0;
    float rim = smoothstep(0.75, 1.0, x) * smoothstep(1.35, 1.0, x) * 0.35;
    return (bowl + rim) * step(1.0 - amount, c.y);
}

vec2 cell2(vec2 p, vec2 period) {
    vec2 i = floor(p); vec2 f = fract(p);
    float d1 = 8.0; float id = 0.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
        vec2 g = vec2(float(x), float(y));
        vec2 cellId = mod(i + g, period);
        vec2 o = vec2(hash12(cellId + uSeed), hash12(cellId * 1.3 + 5.1));
        float d = length(g + o - f);
        if (d < d1) { d1 = d; id = hash12(cellId + 11.0); }
    }
    return vec2(d1, id);
}

vec4 planet(int k, vec2 uv) {
    vec3 d = sphereDir(uv);
    float lat = d.y;
    vec3 s = d + uSeed * 0.013;
    if (k == 0) { // Tierra
        float warp = fbm3(s * 1.2 + 4.0, 4);
        float h = fbm3(s * 1.7 + warp * 0.9, 7);
        float land = smoothstep(0.515, 0.53, h);
        float ice = smoothstep(0.80, 0.9, abs(lat) + (fbm3(s * 6.0, 3) - 0.5) * 0.1);
        float dry = smoothstep(0.15, 0.3, abs(lat)) * smoothstep(0.42, 0.3, abs(lat));
        float det = fbm3(s * 14.0, 4);
        vec3 green = mix(vec3(0.13, 0.32, 0.09), vec3(0.25, 0.42, 0.15), det);
        vec3 desert = mix(vec3(0.62, 0.5, 0.3), vec3(0.78, 0.66, 0.43), det);
        vec3 mount = vec3(0.45, 0.38, 0.3);
        vec3 landC = mix(green, desert, clamp(dry * 1.3 * (0.5 + det), 0.0, 1.0));
        landC = mix(landC, mount, smoothstep(0.62, 0.72, h));
        vec3 ocean = mix(vec3(0.02, 0.08, 0.24), vec3(0.04, 0.24, 0.42), smoothstep(0.42, 0.515, h));
        vec3 c = mix(ocean, landC, land);
        c = mix(c, vec3(0.93, 0.95, 0.98), ice);
        return vec4(c, (1.0 - land) * (1.0 - ice));
    }
    if (k == 1 || k == 3) { // Luna / Mercurio
        float n = fbm3(s * 3.0, 6);
        float mare = smoothstep(0.55, 0.45, fbm3(s * 1.3 + 2.0, 4)) * (k == 1 ? 1.0 : 0.3);
        float cr = craters(d, 6.0, 0.55) + craters(d, 14.0, 0.6) * 0.6 + craters(d, 30.0, 0.7) * 0.35;
        vec3 base = k == 1 ? vec3(0.62, 0.61, 0.58) : vec3(0.56, 0.52, 0.48);
        vec3 c = base * (0.75 + 0.5 * n) * (1.0 - 0.35 * mare) * (1.0 + cr * 0.6);
        return vec4(c, 0.0);
    }
    if (k == 2) { // Marte
        float n = fbm3(s * 2.0, 7);
        float dark = smoothstep(0.5, 0.62, fbm3(s * 1.4 + 9.0, 5));
        float cap = smoothstep(0.88, 0.94, abs(lat));
        vec3 c = mix(vec3(0.72, 0.32, 0.14), vec3(0.85, 0.52, 0.3), n);
        c = mix(c, vec3(0.38, 0.17, 0.09), dark * 0.7);
        c *= 1.0 + craters(d, 9.0, 0.4) * 0.4;
        c = mix(c, vec3(0.95, 0.93, 0.9), cap);
        return vec4(c, 0.0);
    }
    if (k == 4) { // Venus
        float w = fbm3(s * 2.0, 5);
        float b = fbm3(vec3(lat * 6.0 + w * 2.5, w, 0.0) + s * 0.5, 5);
        vec3 c = mix(vec3(0.85, 0.68, 0.4), vec3(0.98, 0.9, 0.7), b);
        return vec4(c, 0.0);
    }
    if (k == 5 || k == 6) { // Júpiter / Saturno: bandas con turbulencia
        float turb = fbm3(s * vec3(3.0, 12.0, 3.0), 6);
        float y = lat + (turb - 0.5) * (k == 5 ? 0.09 : 0.04);
        float bands = sin(y * (k == 5 ? 26.0 : 34.0)) * 0.5 + 0.5;
        float fine = sin(y * 90.0 + turb * 6.0) * 0.5 + 0.5;
        vec3 c;
        if (k == 5) {
            c = mix(vec3(0.62, 0.42, 0.28), vec3(0.93, 0.86, 0.74), bands);
            c = mix(c, vec3(0.78, 0.55, 0.38), fine * 0.25);
            // Gran Mancha Roja
            vec2 gs = vec2((atan(d.x, d.z) - 0.8) * 1.6, (lat + 0.36) * 5.5);
            float spot = smoothstep(1.0, 0.6, length(gs) + (turb - 0.5) * 0.6);
            c = mix(c, vec3(0.72, 0.28, 0.16), spot * 0.85);
        } else {
            c = mix(vec3(0.78, 0.68, 0.5), vec3(0.95, 0.89, 0.72), bands);
            c = mix(c, vec3(0.85, 0.76, 0.55), fine * 0.2);
        }
        return vec4(c, 0.0);
    }
    if (k == 7 || k == 8) { // Urano / Neptuno
        float turb = fbm3(s * vec3(2.0, 8.0, 2.0), 5);
        float bands = sin((lat + (turb - 0.5) * 0.08) * 18.0) * 0.5 + 0.5;
        vec3 c = k == 7 ? mix(vec3(0.55, 0.82, 0.86), vec3(0.7, 0.92, 0.93), bands * 0.6)
                        : mix(vec3(0.16, 0.3, 0.75), vec3(0.3, 0.48, 0.92), bands);
        if (k == 8) {
            vec2 gs = vec2((atan(d.x, d.z) + 1.2) * 1.8, (lat + 0.3) * 6.0);
            c = mix(c, vec3(0.08, 0.14, 0.42), smoothstep(1.0, 0.6, length(gs)) * 0.8);
        }
        return vec4(c, 0.0);
    }
    if (k == 9) { // Sol: granulación
        float g = fbm3(s * 9.0, 5);
        float big = fbm3(s * 2.5 + 3.0, 4);
        vec3 c = mix(vec3(1.0, 0.55, 0.12), vec3(1.0, 0.92, 0.6), g * 0.7 + big * 0.5);
        float spots = smoothstep(0.78, 0.84, fbm3(s * 4.0 + 11.0, 4));
        c *= 1.0 - spots * 0.6;
        return vec4(c, 0.0);
    }
    if (k == 23) { // nebulosa (esférica, escala de grises)
        float n = fbm3(s * 3.0, 6);
        return vec4(vec3(smoothstep(0.4, 0.8, n)), 1.0);
    }
    // nubes (k == 24): cobertura en alfa
    float warp = fbm3(s * 2.0 + 20.0, 4);
    float c = fbm3(s * vec3(3.0, 5.0, 3.0) + warp * 1.5, 7);
    float band = 0.85 + 0.15 * cos(lat * 9.0);
    float cov = smoothstep(0.5, 0.68, c * band);
    return vec4(1.0, 1.0, 1.0, cov);
}

vec4 tiled(int k, vec2 uv) {
    float n = pfbm2(uv, 4.0, 5);
    if (k == 10) { // cerebro: circunvoluciones
        float w = pfbm2(uv, 3.0, 4);
        float r = abs(sin((pfbm2(uv + w * 0.3, 5.0, 4)) * 38.0));
        return vec4(vec3(0.62 + 0.38 * smoothstep(0.05, 0.5, r)) * (0.9 + 0.1 * n), 1.0);
    }
    if (k == 11) { // piel: poros y venas suaves
        float v = 1.0 - smoothstep(0.0, 0.06, abs(pfbm2(uv, 3.0, 5) - 0.5));
        return vec4(vec3(0.88 + 0.12 * n) * vec3(1.0, 1.0 - v * 0.25, 1.0 - v * 0.2), 1.0);
    }
    if (k == 12) { // madera
        float g = pfbm2(uv * vec2(1.0, 0.25), 6.0, 4);
        float rings = sin((uv.x + g * 0.6) * 2.0 * PI * 8.0) * 0.5 + 0.5;
        return vec4(vec3(0.7 + 0.25 * rings + 0.1 * n), 1.0);
    }
    if (k == 13) { // mármol
        float vein = abs(sin((uv.x + uv.y + pfbm2(uv, 3.0, 6) * 1.5) * PI * 3.0));
        return vec4(vec3(0.82 + 0.18 * pow(vein, 0.3)) * (0.95 + 0.05 * n), 1.0);
    }
    if (k == 14 || k == 26) { // roca / lava
        vec2 c = cell2(uv * 6.0, vec2(6.0));
        float crack = smoothstep(0.0, 0.08, c.x);
        float v = (0.6 + 0.4 * n) * (0.75 + 0.25 * c.y) * mix(0.55, 1.0, crack);
        if (k == 26) v = mix(1.4, 0.25 + 0.2 * n, crack);
        return vec4(vec3(v), 1.0);
    }
    if (k == 15) { // arena: ondulaciones
        float rip = sin((uv.y + pfbm2(uv, 4.0, 3) * 0.2) * PI * 40.0) * 0.5 + 0.5;
        return vec4(vec3(0.85 + 0.1 * rip + 0.08 * pnoise2(uv * 128.0, vec2(128.0))), 1.0);
    }
    if (k == 16) { // hierba
        float blades = pnoise2(uv * vec2(256.0, 64.0), vec2(256.0, 64.0));
        return vec4(vec3(0.7 + 0.25 * n + 0.15 * blades) * vec3(0.95, 1.05, 0.9), 1.0);
    }
    if (k == 17) { // agua: ondas
        float w1 = sin((uv.x * 6.0 + pfbm2(uv, 4.0, 4)) * 2.0 * PI);
        float w2 = sin((uv.y * 9.0 + pfbm2(uv + 3.0, 4.0, 4)) * 2.0 * PI);
        return vec4(vec3(0.85 + 0.08 * w1 * w2 + 0.1 * n), 1.0);
    }
    if (k == 18) { // hojas
        vec2 c = cell2(uv * 10.0, vec2(10.0));
        return vec4(vec3(0.65 + 0.35 * c.y) * (0.8 + 0.2 * smoothstep(0.0, 0.2, c.x)), 1.0);
    }
    if (k == 19) { // metal cepillado
        float br = pnoise2(uv * vec2(4.0, 512.0), vec2(4.0, 512.0));
        return vec4(vec3(0.82 + 0.12 * br + 0.06 * n), 1.0);
    }
    if (k == 20) { // ajedrez
        vec2 g = floor(uv * 8.0);
        return vec4(vec3(mod(g.x + g.y, 2.0) < 1.0 ? 0.7 : 1.0), 1.0);
    }
    if (k == 21) { // rayas
        return vec4(vec3(0.72 + 0.28 * smoothstep(0.35, 0.65, sin(uv.y * 2.0 * PI * 4.0) * 0.5 + 0.5)), 1.0);
    }
    if (k == 25) { // anillos (uv.x = radio): bandas y divisiones, opacidad en alfa
        float r = uv.x;
        float bands = pnoise2(vec2(r * 220.0, 0.5), vec2(220.0, 1.0)) * 0.6 + pnoise2(vec2(r * 40.0, 0.5), vec2(40.0, 1.0)) * 0.4;
        float alpha = smoothstep(0.0, 0.05, r) * smoothstep(1.0, 0.93, r) * (0.45 + 0.55 * bands);
        alpha *= 1.0 - smoothstep(0.015, 0.0, abs(r - 0.62)) * 0.95; // división de Cassini
        alpha *= 1.0 - 0.6 * smoothstep(0.3, 0.0, r);
        return vec4(vec3(0.75 + 0.25 * bands), alpha);
    }
    if (k == 27) { // tela
        float wv = sin(uv.x * PI * 160.0) * sin(uv.y * PI * 160.0);
        return vec4(vec3(0.85 + 0.08 * wv + 0.07 * n), 1.0);
    }
    if (k == 28) { // corteza
        float v = pfbm2(uv * vec2(6.0, 1.0), 3.0, 5);
        return vec4(vec3(0.55 + 0.45 * smoothstep(0.3, 0.7, v)), 1.0);
    }
    if (k == 29) { // nieve
        return vec4(vec3(0.92 + 0.08 * n) * vec3(0.97, 0.98, 1.0), 1.0);
    }
    if (k == 30) { // grasa: adipocitos (celdas grandes, membrana fina más oscura)
        vec2 c = cell2(uv * 7.0, vec2(7.0));
        vec2 c2 = cell2(uv * 7.0 + 0.5, vec2(7.0));
        float edge = smoothstep(0.02, 0.1, c2.x - c.x + 0.05);
        float wall = 1.0 - smoothstep(0.0, 0.07, abs(c2.x - c.x));
        return vec4(vec3(0.97 + 0.03 * c.y) * mix(1.0, 0.72, wall) * (0.96 + 0.04 * n) * mix(0.9, 1.0, edge), 1.0);
    }
    if (k == 31) { // colágeno: haces de fibras onduladas
        float w = pfbm2(uv, 3.0, 4);
        float f = sin((uv.y * 22.0 + sin(uv.x * 2.0 * PI * 3.0 + w * 4.0) * 0.6 + w * 2.0) * 2.0 * PI);
        float fine = pnoise2(uv * vec2(32.0, 256.0), vec2(32.0, 256.0));
        return vec4(vec3(0.78 + 0.14 * smoothstep(-0.3, 0.9, f) + 0.08 * fine), 1.0);
    }
    if (k == 32) { // músculo esquelético: estrías transversales y fibras
        float fib = smoothstep(0.0, 0.08, abs(fract(uv.y * 14.0 + pfbm2(uv, 2.0, 3) * 0.6) - 0.5) - 0.42);
        float str = sin(uv.x * 2.0 * PI * 90.0) * 0.5 + 0.5;
        return vec4(vec3(0.8 + 0.12 * str + 0.06 * n) * mix(0.75, 1.0, fib), 1.0);
    }
    if (k == 33) { // epitelio: células poligonales con núcleo
        vec2 c = cell2(uv * 14.0, vec2(14.0));
        vec2 c2 = cell2(uv * 14.0 + 0.37, vec2(14.0));
        float wall = 1.0 - smoothstep(0.0, 0.06, abs(c2.x - c.x));
        float nucleus = 1.0 - smoothstep(0.12, 0.18, c.x);
        vec3 col = vec3(0.92 + 0.08 * c.y);
        col = mix(col, vec3(0.55, 0.45, 0.7), nucleus * 0.55);
        return vec4(col * mix(1.0, 0.78, wall), 1.0);
    }
    if (k == 34) { // hueso esponjoso / osteonas: anillos concéntricos y poros
        vec2 c = cell2(uv * 5.0, vec2(5.0));
        float rings = sin(c.x * 60.0) * 0.5 + 0.5;
        float canal = 1.0 - smoothstep(0.05, 0.09, c.x);
        return vec4(vec3(0.86 + 0.1 * rings * (1.0 - c.x) + 0.04 * n) * mix(1.0, 0.55, canal), 1.0);
    }
    if (k == 35) { // sombra de contacto (disco: uv.x = radio): negro con opacidad radial suave
        float r = uv.x;
        float a = (1.0 - smoothstep(0.0, 0.97, r)) * smoothstep(0.0, 0.02, r);
        return vec4(vec3(0.0), a * a * (3.0 - 2.0 * a));
    }
    // ruido genérico (22)
    return vec4(vec3(0.75 + 0.25 * n), 1.0);
}

void main() {
    int k = uKind;
    bool sph = (k >= 0 && k <= 9) || k == 23 || k == 24;
    fragColor = sph ? planet(k, vUv) : tiled(k, vUv);
}
