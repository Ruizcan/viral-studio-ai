#version 300 es
precision highp float;
// Fondo espacial: degradado + nebulosa procedural (fbm 2D) con parallax de cámara.
in vec2 vUv;
out vec4 fragColor;
uniform vec3 uTop;
uniform vec3 uBottom;
uniform vec3 uNebula;
uniform float uNebulaIntensity;
uniform float uTime;
uniform float uSeed;
uniform float uAspect;
uniform vec2 uParallax;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float fbm(vec2 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        s += a * noise(p);
        p = p * 2.02 + vec2(3.1, 1.7);
        a *= 0.5;
    }
    return s;
}
void main() {
    vec3 c = mix(uBottom, uTop, vUv.y);
    vec2 p = vec2((vUv.x - 0.5) * uAspect, vUv.y - 0.5) * 2.4 + uParallax + vec2(uSeed * 0.37, uSeed * 0.11);
    float n = fbm(p + vec2(uTime * 0.008, 0.0));
    float n2 = fbm(p * 2.3 - vec2(n * 1.5));
    float neb = smoothstep(0.42, 0.95, n * 0.55 + n2 * 0.65);
    c += uNebula * neb * uNebulaIntensity;
    c += uNebula.bgr * 0.45 * pow(n2, 4.0) * uNebulaIntensity;
    // Dithering para evitar bandas en los degradados tras la compresión H.264.
    c += (hash(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(c, 1.0);
}
