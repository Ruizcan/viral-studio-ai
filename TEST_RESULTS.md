# Resultados de pruebas

Fecha: 2026-12-08 · Entorno: Claude Code Cloud (Linux x86_64, 4 CPU, sin GPU, sin KVM),
JDK 21 (target 17), AGP 8.13.2, Gradle 8.14.3.

## Resumen

| Verificación | Resultado |
|---|---|
| `./gradlew testDebugUnitTest` | ✅ 33/33 pruebas superadas |
| `./gradlew lintDebug` | ✅ 0 errores, 17 avisos (versiones nuevas de dependencias, orientación fija, `targetSdk` 35 intencionado) |
| `./gradlew assembleDebug` | ✅ `app-debug.apk` |
| `./gradlew assembleRelease` (R8 + recursos reducidos) | ✅ `app-release.apk` ≈ 2.5 MB |
| `scripts/validate-shaders.sh` (glslangValidator, GLSL ES 3.00) | ✅ 13/13 shaders |
| Render WebGL2 headless (Chromium + SwiftShader) de los 360 frames con los shaders reales | ✅ sin errores GL; ver `docs/preview-earth-cinematic.mp4` |
| GitHub Actions *Android build* ([run 48121486418](https://github.com/Ruizcan/viral-studio-ai/actions/runs/48121486418)) | ✅ shaders, pruebas, lint, APK debug + release y video de verificación; artefacto `viral-studio-ai-apk` publicado |
| Ejecución en emulador Android | ⛔ No disponible: el contenedor no tiene `/dev/kvm` |
| Exportación MediaCodec en dispositivo | ⏳ Pendiente de la primera prueba en el 2303ERA42L |

## Pruebas unitarias (JVM)

- `TimelineTest` (13): `interpolate` (clamp/extend/identity, multitramo, validación),
  easings en extremos, Bézier monótona y valor conocido de CSS `ease(0.5)=0.8024`, `spring`
  (inicio, convergencia, sobreoscilación subamortiguada, sin sobreoscilación sobreamortiguada),
  `Sequence`, `SeededRandom` (determinismo, rango, media), `VideoConfig` (TikTok, PTS, dimensiones pares).
- `Mat4Test` (5): identidad, `lookAt`, proyección del centro, rotaciones ortonormales.
- `GeometryTest` (5): esfera unitaria e índices válidos, **todas las caras hacia fuera** (el
  renderer depende de ello para el *culling*), estrellas sobre la esfera, partículas dentro
  del anillo, determinismo.
- `EarthCinematicSkillTest` (9): escenas válidas para 40 semillas × 4 duraciones, ida y
  vuelta JSON, determinismo de la evaluación, variación por semilla, **el planeta siempre en
  cuadro y la cámara fuera de la atmósfera** (20 semillas, todos los frames), amanecer orbital
  presente en ≥ 15/20 semillas, tiempos de título y anillo, parámetros inválidos, escena de
  ejemplo del repositorio válida.
- `PreviewDataExportTest` (1): exporta los datos evaluados para el arnés WebGL2.

## Verificación visual

El arnés `tools/render-preview` reproduce las pasadas de `SceneRenderer` en WebGL2 con los
mismos archivos de shader y los datos que produce el motor Kotlin. Sirvió para detectar y
corregir, antes de llegar al dispositivo: una banda marrón exagerada en el terminador, luces
de ciudades demasiado gruesas, un anillo de partículas casi invisible y un sol que salía
fuera de cuadro (se rediseñó para asomar por el limbo superior). Diferencias conocidas con
Android: los títulos usan Canvas 2D del navegador en lugar de `StaticLayout`.

## Cómo probar en el teléfono

1. Instalar `app-release.apk` del artefacto de GitHub Actions.
2. Pestaña Estudio: comprobar que la vista previa se anima y la línea del codificador indica
   "H.264 1080×1920 @30 FPS disponible".
3. Exportar 1 video de 12 s; la tarjeta de resultado muestra los frames verificados
   (esperado 360/360), la duración y el tamaño. Abrirlo con "Reproducir".
4. Repetir con la pantalla apagada y con un lote de 3.
