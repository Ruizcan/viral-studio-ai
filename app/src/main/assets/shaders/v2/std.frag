#version 300 es
precision highp float;
precision highp sampler2DShadow;
// Material estándar del motor v2: difuso Lambert + especular GGX, luz hemisférica,
// sombras PCF, Fresnel de borde, nubes animadas, niebla y tonemapping ACES.
// El canal alfa de salida guarda el círculo de confusión (DOF) en la pasada opaca.
#include "common.glsl"
in vec3 vWorld;
in vec3 vNormal;
in vec2 vUv;
in vec3 vObj;
in vec4 vLightPos;
out vec4 fragColor;

uniform vec3 uCamPos;
uniform vec4 uColor;
uniform float uMetallic;
uniform float uRoughness;
uniform vec3 uEmissive;
uniform int uUnlit;
uniform sampler2D uTex;
uniform int uHasTex;
uniform int uTexAlpha;      // 0 nada, 1 máscara especular (océanos), 2 opacidad (anillos)
uniform float uTexScale;
uniform int uTexColored;    // 1 = la textura trae color propio
uniform sampler2D uClouds;
uniform float uCloudAmount;
uniform float uCloudShift;
uniform float uRim;
uniform vec3 uRimColor;
uniform int uDirCount;
uniform vec3 uDirDir[2];
uniform vec3 uDirColor[2];
uniform int uPointCount;
uniform vec4 uPointPos[4];
uniform vec3 uPointColor[4];
uniform vec3 uSky;
uniform vec3 uGround;
uniform sampler2DShadow uShadowMap;
uniform int uShadowOn;
uniform float uShadowTexel;
uniform int uPcf;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uExposure;
uniform float uFocus;
uniform float uAperture;
uniform float uOpacity;
uniform int uTransparent;
uniform int uDoubleSided;

float shadowFactor(vec3 n, vec3 l) {
    if (uShadowOn == 0) return 1.0;
    vec3 p = vLightPos.xyz / vLightPos.w * 0.5 + 0.5;
    if (p.x <= 0.0 || p.x >= 1.0 || p.y <= 0.0 || p.y >= 1.0 || p.z >= 1.0) return 1.0;
    float bias = uShadowTexel * (1.5 + 2.5 * (1.0 - clamp(dot(n, l), 0.0, 1.0)));
    float s = 0.0; float cnt = 0.0;
    for (int x = -2; x <= 2; x++) {
        for (int y = -2; y <= 2; y++) {
            if (abs(x) >= uPcf || abs(y) >= uPcf) continue;
            vec2 o = vec2(float(x), float(y)) * uShadowTexel * 1.2;
            s += texture(uShadowMap, vec3(p.xy + o, p.z - bias));
            cnt += 1.0;
        }
    }
    return s / max(cnt, 1.0);
}

float D_GGX(float nh, float a) { float a2 = a * a; float d = nh * nh * (a2 - 1.0) + 1.0; return a2 / (PI * d * d); }
float V_SmithJoint(float nv, float nl, float a) { float k = a * 0.5; return 0.25 / ((nl * (1.0 - k) + k) * (nv * (1.0 - k) + k)); }

void main() {
    vec3 n = normalize(vNormal);
    vec3 v = normalize(uCamPos - vWorld);
    if (uDoubleSided == 1 && dot(n, v) < 0.0) n = -n;
    vec2 uv = vUv * uTexScale;
    vec4 tex = uHasTex == 1 ? texture(uTex, uv) : vec4(1.0);
    vec3 base = toLinear(uColor.rgb);
    if (uHasTex == 1) base *= uTexColored == 1 ? toLinear(tex.rgb) : tex.rgb * tex.rgb * 1.25;
    float opacity = uOpacity;
    if (uTexAlpha == 2) opacity *= tex.a;
    float rough = clamp(uRoughness, 0.04, 1.0);
    if (uTexAlpha == 1) rough = mix(rough, 0.18, tex.a);
    float metal = uMetallic;

    float cloud = 0.0;
    if (uCloudAmount > 0.0) {
        cloud = texture(uClouds, vUv + vec2(uCloudShift, 0.0)).a * uCloudAmount;
        // sombra de las nubes sobre la superficie
        float cs = texture(uClouds, vUv + vec2(uCloudShift + 0.004, 0.002)).a * uCloudAmount;
        base *= 1.0 - 0.35 * cs;
    }

    vec3 color;
    if (uUnlit == 1) {
        color = base;
    } else {
        vec3 diffC = base * (1.0 - metal);
        vec3 f0 = mix(vec3(0.04), base, metal);
        float a = rough * rough;
        float nv = max(dot(n, v), 1e-3);
        color = vec3(0.0);
        for (int i = 0; i < 2; i++) {
            if (i >= uDirCount) break;
            vec3 l = normalize(uDirDir[i]);
            float nl = max(dot(n, l), 0.0);
            vec3 h = normalize(l + v);
            float nh = max(dot(n, h), 0.0);
            vec3 F = f0 + (1.0 - f0) * pow(1.0 - max(dot(h, v), 0.0), 5.0);
            vec3 spec = D_GGX(nh, a) * V_SmithJoint(nv, nl, a) * F;
            float sh = i == 0 ? shadowFactor(n, l) : 1.0;
            vec3 lit = (diffC / PI * (1.0 - cloud) + spec * (1.0 - cloud)) * nl;
            // nubes: blancas y difusas, iluminadas con transición suave en el terminador
            lit += vec3(cloud) * smoothstep(-0.15, 0.5, dot(n, l)) / PI * 0.72;
            color += lit * uDirColor[i] * PI * sh;
        }
        for (int i = 0; i < 4; i++) {
            if (i >= uPointCount) break;
            vec3 d = uPointPos[i].xyz - vWorld;
            float dist = length(d);
            vec3 l = d / max(dist, 1e-4);
            float nl = max(dot(n, l), 0.0);
            float att = pow(clamp(1.0 - pow(dist / uPointPos[i].w, 4.0), 0.0, 1.0), 2.0) / (dist * dist + 1.0);
            vec3 h = normalize(l + v);
            vec3 F = f0 + (1.0 - f0) * pow(1.0 - max(dot(h, v), 0.0), 5.0);
            vec3 spec = D_GGX(max(dot(n, h), 0.0), a) * V_SmithJoint(nv, nl, a) * F;
            color += (diffC / PI + spec) * nl * uPointColor[i] * PI * att;
        }
        // ambiente hemisférico + reflejo aproximado del entorno
        vec3 amb = mix(uGround, uSky, n.y * 0.5 + 0.5);
        color += diffC * amb + cloud * amb * 0.6;
        vec3 r = reflect(-v, n);
        vec3 envSpec = mix(uGround, uSky, r.y * 0.5 + 0.5);
        vec3 Fa = f0 + (max(vec3(1.0 - rough), f0) - f0) * pow(1.0 - nv, 5.0);
        color += envSpec * Fa * (1.0 - a * 0.7);
    }
    // borde Fresnel (atmósferas, materiales orgánicos, hologramas)
    if (uRim > 0.0) {
        float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0);
        color += toLinear(uRimColor) * rim * uRim;
    }
    color += uEmissive;
    color = aces(color * uExposure);
    color = toSrgb(color);
    float dist = length(uCamPos - vWorld);
    if (uFogDensity > 0.0) color = mix(color, uFogColor, 1.0 - exp(-uFogDensity * dist));
    if (uTransparent == 1) {
        fragColor = vec4(color, opacity);
    } else {
        float coc = clamp(abs(dist - uFocus) / max(uFocus, 0.1) * uAperture * 2.0, 0.0, 1.0);
        fragColor = vec4(color, coc);
    }
}
