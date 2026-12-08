#version 300 es
layout(location = 0) in vec2 aPos;
uniform vec2 uHalfSize;
uniform vec2 uCenter;
out vec2 vUv;
void main() {
    vUv = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5);
    gl_Position = vec4(uCenter + aPos * uHalfSize, 0.0, 1.0);
}
