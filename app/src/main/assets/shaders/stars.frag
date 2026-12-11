#version 300 es
precision mediump float;
in float vBright;
in float vTint;
out vec4 fragColor;
void main() {
    vec2 d = gl_PointCoord - 0.5;
    float r = length(d) * 2.0;
    if (r > 1.0) discard;
    float a = exp(-r * r * 4.0);
    vec3 col = mix(vec3(0.72, 0.82, 1.0), vec3(1.0, 0.86, 0.72), vTint);
    fragColor = vec4(col * vBright * a, 1.0);
}
