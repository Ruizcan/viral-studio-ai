#version 300 es
precision mediump float;
// Extrae las zonas brillantes (bloom) reduciendo resolución con un filtro de 4 muestras.
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform vec2 uTexel;
uniform float uThreshold;
void main() {
    vec3 c = texture(uTex, vUv + uTexel * vec2(-0.5, -0.5)).rgb + texture(uTex, vUv + uTexel * vec2(0.5, -0.5)).rgb
           + texture(uTex, vUv + uTexel * vec2(-0.5, 0.5)).rgb + texture(uTex, vUv + uTexel * vec2(0.5, 0.5)).rgb;
    c *= 0.25;
    // Luminancia con rodilla cuadrática: sólo los puntos casi blancos brillan con fuerza,
    // así los cielos claros y los fondos pastel no se lavan.
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float x = clamp((l - uThreshold) / max(1.0 - uThreshold, 1e-3), 0.0, 1.0);
    float k = x * x;
    fragColor = vec4(c * k, 1.0);
}
