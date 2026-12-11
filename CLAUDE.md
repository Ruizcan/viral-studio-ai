# CLAUDE.md — Guía para Claude Code en este repositorio

Proyecto: **Viral Studio AI**, app Android nativa (Kotlin, Jetpack Compose, Material 3) que
genera animaciones 3D por código con OpenGL ES 3 y las exporta a MP4 1080×1920@30 con
MediaCodec. Interfaz y documentación en **español**.

## Comandos
- Preparar entorno: `bash scripts/setup-environment.sh` (necesita acceso a dl.google.com).
- Pruebas: `./gradlew testDebugUnitTest` · Lint: `./gradlew lintDebug`
  - En Claude Code Cloud el proxy suele devolver 429 al bajar el runtime de Robolectric:
    `bash scripts/fetch-robolectric-runtime.sh ~/.robolectric-jars` y añade
    `-ProbolectricJarsDir=$HOME/.robolectric-jars` a Gradle.
- Verificar APK: `bash scripts/verify-apk.sh <apk> [release]`
- APK: `./gradlew assembleDebug assembleRelease`
- Shaders: `bash scripts/validate-shaders.sh`
- Render de verificación: ver README (`tools/render-preview`).

## Reglas del proyecto
- Todo render depende sólo del **frame** (ver `skills/viral-studio-3d/SKILL.md`). Nada de
  reloj del sistema ni `Math.random()` en evaluación/render; usar `SeededRandom`.
- Mantener `core`, `engine.scene` y `skills` libres de dependencias Android (se prueban en JVM).
- Nada de funciones simuladas, botones decorativos ni resultados falsos.
- Sin secretos en el repositorio, sin servicios de pago. `INTERNET` existe SÓLO para la voz
  Gemini TTS opcional (pide autorización, envía sólo el texto narrado, nunca activa pagos).
  Nada más en la app usa la red; la clave de Gemini nunca va en el código, la APK ni el CI.
- Toda Skill nueva: registrar en `SkillRegistry` + pruebas JVM como `EarthCinematicSkillTest`.
- Si cambias shaders: validar con glslang y revisar el render headless.
- Si cambias la Skill de la Tierra, regenera `skills/viral-studio-3d/examples/earth-cinematic.json`
  copiando `app/build/preview-data/earth-cinematic.json` tras `testDebugUnitTest`.
- Actualizar `PROGRESS.md` y `TEST_RESULTS.md` al terminar cada tarea.

## Entorno cloud
El SDK no viene preinstalado. El entorno "viral-studio-ai" permite `dl.google.com`.
No hay KVM: no se puede ejecutar el emulador; la verificación en Android real se hace con la
APK de GitHub Actions.
