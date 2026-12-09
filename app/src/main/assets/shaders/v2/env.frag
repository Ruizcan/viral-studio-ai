#version 300 es
precision highp float;
// Fondo/entorno procedural: espacio (estrellas + nebulosa), degradado, cielo con sol,
// estudio o imagen. Las estrellas dependen de la dirección de vista: giran con la cámara.
#include "common.glsl"
in vec2 vUv;
out vec4 fragColor;
uniform mat4 uInvViewProj;
uniform int uType;
uniform vec3 uTop;
uniform vec3 uBottom;
uniform vec3 uHorizon;
uniform float uStars;
uniform float uNebula;
uniform vec3 uNebulaColor;
uniform float uSeed;
uniform vec3 uSunDir;
uniform sampler2D uImage;
uniform int uHasImage;
uniform float uImageAspect;
uniform float uScreenAspect;
uniform float uAperture;

vec3 starLayer(vec3 d, float scale, float density) {
    vec3 p = d * scale;
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 c = vec3(0.0);
    vec3 h = hash33(i + uSeed);
    if (h.x < density) {
        vec3 pos = 0.2 + 0.6 * hash33(i * 1.7 + 3.1 + uSeed);
        float dd = length(f - pos);
        float size = 0.03 + 0.07 * h.y * h.y;
        float b = smoothstep(size, 0.0, dd);
        vec3 tint = mix(vec3(0.75, 0.85, 1.0), vec3(1.0, 0.85, 0.7), h.z);
        c = tint * b * (0.35 + 1.6 * h.y * h.y * h.y);
    }
    return c;
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec4 a = uInvViewProj * vec4(ndc, -1.0, 1.0);
    vec4 b = uInvViewProj * vec4(ndc, 1.0, 1.0);
    vec3 d = normalize(b.xyz / b.w - a.xyz / a.w);
    vec3 col;
    if (uType == 0) {
        col = mix(uBottom, uTop, clamp(d.y * 0.5 + 0.5, 0.0, 1.0));
        if (uNebula > 0.0) {
            float n = fbm3(d * 2.2 + uSeed, 5);
            float n2 = fbm3(d * 4.5 - uSeed, 4);
            float neb = smoothstep(0.45, 0.85, n) * (0.6 + 0.4 * n2);
            col += uNebulaColor * neb * uNebula * 0.9 + mix(uNebulaColor, vec3(0.2, 0.5, 1.0), 0.5) * smoothstep(0.55, 0.9, n2) * uNebula * 0.25;
        }
        if (uStars > 0.0) {
            col += starLayer(d, 90.0, 0.22 * uStars) + starLayer(d, 180.0, 0.3 * uStars) * 0.7 + starLayer(d, 340.0, 0.35 * uStars) * 0.45;
        }
    } else if (uType == 1 || uType == 2) {
        float y = d.y;
        col = y > 0.0 ? mix(uHorizon, uTop, pow(clamp(y, 0.0, 1.0), 0.55)) : mix(uHorizon, uBottom, pow(clamp(-y * 3.0, 0.0, 1.0), 0.6));
        if (uType == 2) {
            vec3 s = normalize(uSunDir);
            float sd = max(dot(d, s), 0.0);
            col += vec3(1.0, 0.85, 0.6) * (pow(sd, 600.0) * 3.0 + pow(sd, 40.0) * 0.35 + pow(sd, 6.0) * 0.12);
        }
        if (uStars > 0.0 && y > 0.0) {
            col += (starLayer(d, 120.0, 0.25 * uStars) + starLayer(d, 260.0, 0.3 * uStars) * 0.6) * smoothstep(0.0, 0.3, y);
        }
    } else if (uType == 3) {
        float r = length((vUv - vec2(0.5, 0.45)) * vec2(uScreenAspect, 1.0));
        col = mix(uTop, uBottom, smoothstep(0.0, 0.9, r));
        col += uHorizon * 0.25 * smoothstep(0.6, 0.0, r);
    } else {
        col = uBottom;
        if (uHasImage == 1) {
            vec2 uv = vUv;
            // encuadre "cover": rellena la pantalla sin deformar
            float ratio = uImageAspect / uScreenAspect;
            if (ratio > 1.0) uv.x = (uv.x - 0.5) / ratio + 0.5; else uv.y = (uv.y - 0.5) * ratio + 0.5;
            col = texture(uImage, vec2(uv.x, 1.0 - uv.y)).rgb;
        }
    }
    // ruido de tramado para evitar bandas en los degradados
    col += (hash12(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(col, uAperture > 0.0 ? 1.0 : 0.0);
}
