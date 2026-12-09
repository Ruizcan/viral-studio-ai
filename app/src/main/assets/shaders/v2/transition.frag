#version 300 es
precision highp float;
// Transiciones entre dos escenas ya postprocesadas (A sale, B entra).
#include "common.glsl"
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uA;
uniform sampler2D uB;
uniform int uType;       // 0 fade, 1 crossfade, 2 wipe, 3 slide, 4 zoom, 5 flash, 6 blur
uniform float uProgress;
uniform vec2 uDirVec;
uniform vec3 uColor;
uniform vec2 uTexel;

vec3 blurred(sampler2D t, vec2 uv, float r) {
    vec3 c = vec3(0.0);
    for (int i = 0; i < 12; i++) {
        float a = float(i) * 2.39996;
        float rr = sqrt((float(i) + 0.5) / 12.0) * r;
        c += texture(t, uv + vec2(cos(a), sin(a)) * rr * uTexel).rgb;
    }
    return c / 12.0;
}

void main() {
    float p = clamp(uProgress, 0.0, 1.0);
    float e = p * p * (3.0 - 2.0 * p);
    vec3 a = texture(uA, vUv).rgb;
    vec3 b = texture(uB, vUv).rgb;
    vec3 c;
    if (uType == 0) {
        c = p < 0.5 ? mix(a, uColor, p * 2.0) : mix(uColor, b, (p - 0.5) * 2.0);
    } else if (uType == 1) {
        c = mix(a, b, e);
    } else if (uType == 2) {
        // barrido con borde suave en la dirección indicada
        float x = dot(vUv - 0.5, -uDirVec) + 0.5;
        float edge = smoothstep(e - 0.04, e + 0.04, 1.0 - x);
        c = mix(b, a, edge);
        c += vec3(1.0) * (1.0 - abs(edge * 2.0 - 1.0)) * 0.15;
    } else if (uType == 3) {
        vec2 off = uDirVec * e;
        vec2 ua = vUv - off;
        vec2 ub = vUv - off + uDirVec;
        bool inA = all(greaterThanEqual(ua, vec2(0.0))) && all(lessThanEqual(ua, vec2(1.0)));
        c = inA ? texture(uA, ua).rgb : texture(uB, ub).rgb;
    } else if (uType == 4) {
        vec2 ca = (vUv - 0.5) / (1.0 + e * 1.5) + 0.5;
        vec2 cb = (vUv - 0.5) * (1.6 - 0.6 * e) + 0.5;
        vec3 za = blurred(uA, ca, e * 18.0);
        vec3 zb = texture(uB, clamp(cb, 0.0, 1.0)).rgb;
        c = mix(za, zb, smoothstep(0.35, 0.75, p));
    } else if (uType == 5) {
        float f = 1.0 - abs(p * 2.0 - 1.0);
        c = mix(p < 0.5 ? a : b, uColor, pow(f, 0.6));
    } else if (uType == 6) {
        float r = (1.0 - abs(p * 2.0 - 1.0)) * 26.0;
        c = mix(blurred(uA, vUv, r), blurred(uB, vUv, r), e);
    } else {
        c = p < 0.5 ? a : b;
    }
    fragColor = vec4(c, 1.0);
}
