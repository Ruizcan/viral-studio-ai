#version 300 es
precision highp float;
// Postproceso final de una escena: profundidad de campo (mezcla con la versión desenfocada
// según el círculo de confusión guardado en alfa), bloom, gradación de color, viñeta y grano.
#include "common.glsl"
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uScene;
uniform sampler2D uBlurred;
uniform sampler2D uBloom;
uniform int uDof;
uniform int uBloomOn;
uniform float uBloomStrength;
uniform float uExposure;
uniform float uSaturation;
uniform float uContrast;
uniform float uVignette;
uniform float uGrain;
uniform vec3 uTint;
uniform float uFrame;
uniform float uAspect;
void main() {
    vec4 s = texture(uScene, vUv);
    vec3 c = s.rgb;
    if (uDof == 1) {
        vec4 b = texture(uBlurred, vUv);
        float coc = max(s.a, b.a * 0.8);
        c = mix(c, b.rgb, smoothstep(0.05, 0.6, coc));
    }
    if (uBloomOn == 1) {
        vec3 bl = texture(uBloom, vUv).rgb;
        c += bl * uBloomStrength * 1.6;
    }
    c *= uExposure;
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(l), c, uSaturation);
    c = (c - 0.5) * uContrast + 0.5;
    c *= uTint;
    vec2 q = (vUv - 0.5) * vec2(uAspect, 1.0);
    c *= 1.0 - uVignette * smoothstep(0.25, 0.85, length(q) * 1.15);
    if (uGrain > 0.0) c += (hash12(vUv * 1931.0 + uFrame * 17.13) - 0.5) * uGrain;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
