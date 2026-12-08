# Viral Studio AI

Estudio autónomo de producción de videos 3D para Android. Genera **en el propio teléfono**
animaciones 3D originales mediante código (OpenGL ES 3) y las exporta como **MP4 vertical
1080 × 1920 a 30 FPS** listo para TikTok. Sin conexión, sin cuentas, sin suscripciones y sin
servicios de pago.

![Hoja de contactos del render](docs/preview-contact-sheet.png)

> La imagen y `docs/preview-earth-cinematic.mp4` proceden del arnés de verificación WebGL2,
> que ejecuta los **mismos shaders y datos de escena** que la app (ver `tools/render-preview`).

## Qué hace hoy (fase 1)

- **Skill "Tierra cinematográfica"**: aproximación desde el espacio profundo, primer plano del
  lado nocturno con luces de ciudades, nubes animadas, atmósfera, anillo de partículas
  orbitales y un **amanecer orbital** en el que el sol asoma tras el limbo. Títulos animados.
- **Parámetros editables**: título, subtítulo, duración (5–60 s), densidad de partículas,
  nubes y semilla (cada semilla cambia órbita, luz y paleta de forma determinista).
- **Vista previa en tiempo real** (540×960) con reproducir/pausar y búsqueda por frame,
  usando el mismo renderer que la exportación.
- **Exportación real a MP4** H.264 (MediaCodec + MediaMuxer, render directo a la Surface del
  codificador, sin copias a CPU). El archivo se **verifica** releyéndolo con MediaExtractor
  (número de frames reales) y se guarda en `Películas/ViralStudio`.
- **Automatización por lotes**: genera de 1 a 5 videos seguidos, uno por semilla, en un
  servicio en primer plano (tipo `mediaProcessing` en Android 15) que sigue funcionando con
  la pantalla apagada.
- **Biblioteca**: ver, compartir (TikTok u otras apps) y eliminar los videos generados.

## Instalar la APK

1. Ve a la pestaña **Actions** del repositorio → ejecución más reciente de *Android build*.
2. Descarga el artefacto `viral-studio-ai-apk` y descomprímelo.
3. Instala `app-release.apk` (2–3 MB, optimizada con R8) en el teléfono. También se incluye
   `app-debug.apk` (más grande, con símbolos de depuración; id `com.viralstudio.ai.debug`).

Ambas APK se firman con la clave de depuración generada en el runner de CI (no hay secretos
en el repositorio). Por eso, al instalar una compilación de otra ejecución puede ser
necesario desinstalar la anterior. No es una firma válida para Google Play.

Requisitos: Android 10+ (API 29) con OpenGL ES 3.0. Optimizada y con `targetSdk` 35
(Android 15) para el dispositivo 2303ERA42L.

## Compilar

```bash
bash scripts/setup-environment.sh     # SDK de Android, licencias, herramientas
./gradlew testDebugUnitTest            # pruebas JVM
./gradlew assembleDebug assembleRelease
bash scripts/validate-shaders.sh       # validación GLSL ES 3.00 con glslang
```

Verificación visual sin dispositivo:

```bash
./gradlew testDebugUnitTest            # genera app/build/preview-data/scene.json
npm i --no-save --prefix tools/render-preview playwright@1   # si no está instalado
NODE_PATH=tools/render-preview/node_modules node tools/render-preview/render.js \
  app/build/preview-data/scene.json tools/render-preview/out 540 960 1
```

## Documentación

- [ARCHITECTURE.md](ARCHITECTURE.md) — diseño del motor, evaluación de motores gráficos, Skills.
- [PROGRESS.md](PROGRESS.md) — estado y próximos pasos.
- [TEST_RESULTS.md](TEST_RESULTS.md) — qué se probó y cómo.
- [skills/viral-studio-3d/SKILL.md](skills/viral-studio-3d/SKILL.md) — Skill para agentes.
- [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)
