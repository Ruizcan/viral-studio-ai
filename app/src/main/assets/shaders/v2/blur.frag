#version 300 es
precision mediump float;
// Desenfoque gaussiano separable de 9 muestras (5 lecturas con filtrado lineal).
// Conserva el alfa (círculo de confusión) para la profundidad de campo.
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform vec2 uDir;
void main() {
    vec4 c = texture(uTex, vUv) * 0.2270270270;
    c += texture(uTex, vUv + uDir * 1.3846153846) * 0.3162162162;
    c += texture(uTex, vUv - uDir * 1.3846153846) * 0.3162162162;
    c += texture(uTex, vUv + uDir * 3.2307692308) * 0.0702702703;
    c += texture(uTex, vUv - uDir * 3.2307692308) * 0.0702702703;
    fragColor = c;
}
