#version 300 es
// Vértices estándar del motor v2: variantes SKINNED (esqueleto) e INSTANCED (instancias).
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
#ifdef SKINNED
layout(location = 3) in vec4 aJoints;
layout(location = 4) in vec4 aWeights;
uniform mat4 uJoints[40];
#endif
#ifdef INSTANCED
layout(location = 5) in vec4 aI0;
layout(location = 6) in vec4 aI1;
layout(location = 7) in vec4 aI2;
layout(location = 8) in vec4 aI3;
#endif
uniform mat4 uModel;
uniform mat3 uNormalMat;
uniform mat4 uViewProj;
uniform mat4 uLightViewProj;
out vec3 vWorld;
out vec3 vNormal;
out vec2 vUv;
out vec3 vObj;
out vec4 vLightPos;
void main() {
    vec4 p = vec4(aPos, 1.0);
    vec3 n = aNormal;
#ifdef SKINNED
    mat4 skin = aWeights.x * uJoints[int(aJoints.x)] + aWeights.y * uJoints[int(aJoints.y)]
              + aWeights.z * uJoints[int(aJoints.z)] + aWeights.w * uJoints[int(aJoints.w)];
    p = skin * p;
    n = mat3(skin) * n;
#endif
#ifdef INSTANCED
    mat4 inst = mat4(aI0, aI1, aI2, aI3);
    p = inst * p;
    n = mat3(inst) * n;
#endif
    vec4 w = uModel * p;
    vWorld = w.xyz;
    vNormal = uNormalMat * n;
    vUv = aUv;
    vObj = aPos;
    vLightPos = uLightViewProj * w;
    gl_Position = uViewProj * w;
}
