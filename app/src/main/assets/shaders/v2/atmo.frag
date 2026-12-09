#version 300 es
precision highp float;
// Halo atmosférico: cáscara ligeramente mayor que el planeta; se dibujan sus caras
// traseras con mezcla aditiva. Más intenso en el borde y en el lado iluminado.
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUv;
in vec3 vObj;
in vec4 vLightPos;
out vec4 fragColor;
uniform vec3 uCamPos;
uniform vec3 uAtmoColor;
uniform float uStrength;
uniform vec3 uLightDir;
uniform int uHasLight;
void main() {
    vec3 n = normalize(vNormal);
    vec3 v = normalize(uCamPos - vWorld);
    float ndv = abs(dot(n, v));
    float rim = pow(1.0 - ndv, 1.6) * smoothstep(0.0, 0.3, ndv);
    float lit = uHasLight == 1 ? clamp(dot(n, normalize(uLightDir)) * 0.7 + 0.45, 0.08, 1.0) : 1.0;
    fragColor = vec4(uAtmoColor * rim * lit * uStrength * 1.3, 0.0);
}
