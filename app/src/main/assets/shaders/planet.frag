#version 300 es
precision highp float;
// Tierra procedural: continentes y relieve por fbm 3D en espacio objeto (giran con el
// planeta), océanos con reflejo especular, casquetes polares, nubes animadas, luces de
// ciudades en el lado nocturno, dispersión en el terminador y borde atmosférico (Fresnel).
in vec3 vObj;
in vec3 vNormal;
in vec3 vWorldPos;
out vec4 fragColor;

uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform float uSunIntensity;
uniform vec3 uCamPos;
uniform float uTime;
uniform float uSeed;
uniform float uCloudCoverage;
uniform float uCityLights;
uniform float uExposure;
uniform vec3 uOceanDeep;
uniform vec3 uOceanShallow;
uniform vec3 uLandLow;
uniform vec3 uLandHigh;
uniform vec3 uAtmo;

float hash(vec3 p) {
    p = fract(p * 0.3183099 + vec3(0.1, 0.2, 0.3) + uSeed * 0.0137);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i + vec3(0, 0, 0)), hash(i + vec3(1, 0, 0)), f.x),
                   mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x),
                   mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float fbm(vec3 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 6; i++) {
        s += a * noise(p);
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        a *= 0.5;
    }
    return s;
}
vec3 toLinear(vec3 c) { return pow(c, vec3(2.2)); }
vec3 aces(vec3 x) {
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uSunDir);
    vec3 p = normalize(vObj);

    // --- Relieve y continentes ---
    float h = fbm(p * 2.2);
    float warp = fbm(p * 4.0 + vec3(h * 2.0));
    h = mix(h, warp, 0.35);
    const float sea = 0.53;
    float land = smoothstep(sea, sea + 0.008, h);
    float lat = abs(p.y);
    float ice = smoothstep(0.80, 0.88, lat + (h - 0.5) * 0.3);

    vec3 ocean = mix(toLinear(uOceanDeep), toLinear(uOceanShallow), smoothstep(sea - 0.10, sea, h));
    float elev = clamp((h - sea) / 0.22, 0.0, 1.0);
    vec3 terrain = mix(toLinear(uLandLow), toLinear(uLandHigh), elev);
    float desert = smoothstep(0.55, 0.72, fbm(p * 3.0 + vec3(7.0))) * (1.0 - smoothstep(0.15, 0.45, lat));
    terrain = mix(terrain, toLinear(vec3(0.78, 0.63, 0.42)), desert * 0.75);
    vec3 albedo = mix(ocean, terrain, land);
    albedo = mix(albedo, vec3(0.85, 0.9, 0.95), ice);

    // --- Nubes (capa animada independiente de la rotación del planeta) ---
    vec3 cp = p;
    float ca = uTime * 0.025;
    cp.xz = mat2(cos(ca), -sin(ca), sin(ca), cos(ca)) * cp.xz;
    float cn = fbm(cp * 3.2 + vec3(0.0, uTime * 0.01, 0.0));
    float clouds = smoothstep(1.0 - uCloudCoverage, 1.0 - uCloudCoverage + 0.22, cn) * 0.95;

    // --- Iluminación ---
    float NdL = dot(N, L);
    float diff = max(NdL, 0.0);
    float day = smoothstep(-0.12, 0.2, NdL);
    vec3 sun = uSunColor * uSunIntensity;
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 70.0) * (1.0 - land) * (1.0 - clouds) * (1.0 - ice);

    vec3 col = albedo * (0.012 + diff * sun);
    col += sun * spec * 1.6 * day;
    vec3 cloudCol = vec3(0.95) * (0.01 + diff * sun);
    col = mix(col, cloudCol, clouds);

    // Luces de ciudades en el lado nocturno: regiones pobladas (baja frecuencia) con núcleos
    // urbanos finos (alta frecuencia), más densas cerca de la costa.
    float pop = smoothstep(0.42, 0.72, fbm(p * 5.0 + vec3(3.0)));
    float coast = mix(0.45, 1.0, 1.0 - smoothstep(sea, sea + 0.07, h));
    float cityN = noise(p * 190.0) * 0.6 + noise(p * 64.0) * 0.5;
    float city = pow(smoothstep(0.55, 0.95, cityN), 2.0) * pop * coast * land * (1.0 - ice) * (1.0 - clouds * 0.85);
    col += vec3(1.0, 0.64, 0.30) * city * (1.0 - day) * 1.6 * uCityLights;

    // Nubes tenuemente visibles de noche (luz de luna / airglow).
    col += vec3(0.010, 0.014, 0.024) * clouds * (1.0 - day);

    // Borde atmosférico (Fresnel) más intenso en el lado iluminado.
    float fres = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    col += toLinear(uAtmo) * fres * (0.08 + 1.3 * smoothstep(-0.3, 0.7, NdL));

    col = aces(col * uExposure);
    fragColor = vec4(pow(col, vec3(1.0 / 2.2)), 1.0);
}
