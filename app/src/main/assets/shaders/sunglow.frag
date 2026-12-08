#version 300 es
precision highp float;
// Sol en pantalla: núcleo, halo, destello anamórfico horizontal y "ghost" de lente.
in vec2 vUv;
out vec4 fragColor;
uniform vec2 uSun;
uniform float uAspect;
uniform float uVisibility;
uniform float uGlow;
uniform vec3 uColor;
void main() {
    vec2 p = vUv * 2.0 - 1.0;
    vec2 d = p - uSun;
    d.x *= uAspect;
    float r = length(d);
    float core = exp(-r * 22.0) * 1.6;
    float halo = exp(-r * 3.2) * 0.30;
    float streak = exp(-abs(d.y) * 110.0) * exp(-abs(d.x) * 1.4) * 0.5;
    vec2 g = p + uSun * 0.55;
    g.x *= uAspect;
    float ghost = smoothstep(0.10, 0.0, length(g)) * 0.07;
    vec2 g2 = p + uSun * 1.1;
    g2.x *= uAspect;
    float ghost2 = smoothstep(0.05, 0.0, length(g2)) * 0.05;
    vec3 c = uColor * (core + halo + streak) + vec3(0.35, 0.65, 1.0) * (ghost + ghost2);
    fragColor = vec4(c * uVisibility * uGlow, 1.0);
}
