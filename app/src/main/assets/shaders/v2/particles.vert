#version 300 es
// Partículas analíticas: posición = origen + v·edad + ½·g·edad², con giro opcional.
// Cada partícula renace en bucle: el resultado depende sólo del tiempo (determinista).
layout(location = 0) in vec3 aOrigin;
layout(location = 1) in vec3 aVelocity;
layout(location = 2) in vec2 aBirthSeed;
uniform mat4 uModel;
uniform mat4 uViewProj;
uniform float uTime;
uniform float uLifetime;
uniform float uSize;
uniform vec3 uGravity;
uniform float uSwirl;
uniform float uViewportH;
uniform float uProjY;
out float vAlpha;
out float vSeed;
void main() {
    float age = mod(uTime - aBirthSeed.x, uLifetime);
    float life = age / uLifetime;
    vec3 p = aOrigin + aVelocity * age + 0.5 * uGravity * age * age;
    if (uSwirl != 0.0) {
        float a = radians(uSwirl) * age;
        float c = cos(a); float s = sin(a);
        p.xz = mat2(c, s, -s, c) * p.xz;
    }
    vec4 clip = uViewProj * (uModel * vec4(p, 1.0));
    gl_Position = clip;
    float scale = length(uModel[0].xyz);
    gl_PointSize = clamp(uSize * scale * uProjY * uViewportH * 0.5 / max(clip.w, 0.01) * (0.7 + 0.6 * aBirthSeed.y), 1.0, 256.0);
    vAlpha = smoothstep(0.0, 0.12, life) * (1.0 - smoothstep(0.6, 1.0, life));
    vSeed = aBirthSeed.y;
}
