#version 300 es
// Estrellas como GL_POINTS con parpadeo determinista dependiente del tiempo.
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aData; // brillo, tamaño, tinte
uniform mat4 uViewProj;
uniform float uTime;
uniform float uPointScale;
uniform float uTwinkle;
out float vBright;
out float vTint;
void main() {
    gl_Position = uViewProj * vec4(aPos, 1.0);
    float tw = 1.0 - uTwinkle * 0.4 * (0.5 + 0.5 * sin(uTime * (1.5 + aData.z * 4.0) + aData.z * 91.0));
    vBright = aData.x * tw;
    vTint = aData.z;
    gl_PointSize = (1.3 + aData.y * 4.0) * uPointScale;
}
