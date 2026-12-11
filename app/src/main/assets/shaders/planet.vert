#version 300 es
// Vértice compartido por el planeta y su capa atmosférica (uShellScale > 1).
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uModel;
uniform mat4 uViewProj;
uniform mat3 uNormalMat;
uniform float uShellScale;
out vec3 vObj;
out vec3 vNormal;
out vec3 vWorldPos;
void main() {
    vec4 w = uModel * vec4(aPos * uShellScale, 1.0);
    vWorldPos = w.xyz;
    vNormal = uNormalMat * aPos;
    vObj = aPos;
    gl_Position = uViewProj * w;
}
