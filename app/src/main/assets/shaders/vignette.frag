#version 300 es
precision mediump float;
// Viñeta: se mezcla multiplicando el destino (glBlendFunc(GL_ZERO, GL_SRC_COLOR)).
in vec2 vUv;
out vec4 fragColor;
uniform float uAmount;
uniform float uAspect;
void main() {
    vec2 p = vUv - 0.5;
    p.x *= uAspect;
    float v = 1.0 - uAmount * smoothstep(0.25, 0.85, length(p) * 1.15);
    fragColor = vec4(vec3(v), 1.0);
}
