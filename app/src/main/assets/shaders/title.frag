#version 300 es
precision mediump float;
// Texto renderizado con Canvas de Android (alfa premultiplicado).
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform float uOpacity;
void main() {
    fragColor = texture(uTex, vUv) * uOpacity;
}
