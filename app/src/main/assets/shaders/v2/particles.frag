#version 300 es
precision mediump float;
in float vAlpha;
in float vSeed;
out vec4 fragColor;
uniform vec3 uColor;
uniform vec3 uColor2;
uniform float uOpacity;
uniform int uAdditive;
void main() {
    vec2 c = gl_PointCoord * 2.0 - 1.0;
    float r = dot(c, c);
    if (r > 1.0) discard;
    float a = exp(-r * 3.5) * vAlpha * uOpacity;
    vec3 col = mix(uColor, uColor2, vSeed);
    if (uAdditive == 1) fragColor = vec4(col * a, 0.0);
    else fragColor = vec4(col, a);
}
