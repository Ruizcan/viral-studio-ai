#version 300 es
// Partículas orbitales: la posición se calcula a partir del tiempo (render determinista).
layout(location = 0) in vec4 aOrbit; // radio, ángulo inicial, velocidad angular, altura
layout(location = 1) in vec2 aLook;  // tamaño relativo, mezcla de color
uniform mat4 uModel;
uniform mat4 uViewProj;
uniform float uTime;
uniform float uSizePx;
uniform float uResScale;
uniform float uOpacity;
uniform vec3 uColorA;
uniform vec3 uColorB;
out vec3 vCol;
out float vAlpha;
void main() {
    float a = aOrbit.y + aOrbit.z * uTime;
    vec3 p = vec3(cos(a) * aOrbit.x, aOrbit.w, sin(a) * aOrbit.x);
    vec4 clip = uViewProj * uModel * vec4(p, 1.0);
    gl_Position = clip;
    float size = aLook.x * uSizePx * uResScale * 4.0 / max(clip.w, 0.05);
    gl_PointSize = clamp(size, 1.5, 64.0);
    vCol = mix(uColorA, uColorB, aLook.y);
    vAlpha = uOpacity * (0.7 + 0.3 * sin(uTime * 3.0 + aOrbit.y * 20.0));
}
