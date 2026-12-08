#version 300 es
precision mediump float;
// Copia girada 90° antihorario: el píxel (s, t) del destino horizontal toma la muestra
// (t, 1 - s) de la imagen vertical. El reproductor aplica +90° (horario) al mostrarla.
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
void main() {
    fragColor = vec4(texture(uTex, vec2(vUv.y, 1.0 - vUv.x)).rgb, 1.0);
}
