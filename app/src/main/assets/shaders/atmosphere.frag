#version 300 es
precision highp float;
// Halo atmosférico: se dibujan las caras traseras de una esfera ligeramente mayor que el
// planeta con mezcla aditiva. uEdge = |N·V| en el limbo del planeta (depende del grosor).
in vec3 vObj;
in vec3 vNormal;
in vec3 vWorldPos;
out vec4 fragColor;
uniform vec3 uSunDir;
uniform vec3 uCamPos;
uniform vec3 uAtmo;
uniform float uEdge;
uniform float uIntensity;
void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);
    float ndv = -dot(N, V);
    float g = pow(smoothstep(0.0, uEdge, ndv), 1.8);
    float s = dot(N, normalize(uSunDir));
    float lit = smoothstep(-0.4, 0.5, s);
    vec3 col = uAtmo * g * (0.05 + lit * 1.25);
    col += vec3(1.0, 0.45, 0.2) * g * exp(-pow(s * 4.0, 2.0)) * 0.35;
    fragColor = vec4(col * uIntensity, 1.0);
}
