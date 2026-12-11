#version 300 es
precision mediump float;
in vec3 vCol;
in float vAlpha;
out vec4 fragColor;
void main() {
    vec2 d = gl_PointCoord - 0.5;
    float r = length(d) * 2.0;
    if (r > 1.0) discard;
    float a = exp(-r * r * 3.5);
    fragColor = vec4(vCol * a * vAlpha * 1.4, 1.0);
}
