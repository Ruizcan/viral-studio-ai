# Progreso

## Fase 1 — APK instalable que genera y exporta una animación 3D real ✅ (código completo)

- [x] Inspección del repositorio y del entorno (sin SDK de Android, sin KVM; red limitada).
- [x] Entorno: Android SDK (cmdline-tools, platform 35/36, build-tools) instalado en
      `/opt/android-sdk`; se creó un entorno cloud que permite `dl.google.com`.
      Script reproducible: `scripts/setup-environment.sh`.
- [x] Proyecto Kotlin + Jetpack Compose + Material 3 (AGP 8.13.2, Kotlin 2.2.21, Gradle 8.14.3).
- [x] Investigación de las Agent Skills de Remotion y adaptación (ver ARCHITECTURE.md).
- [x] Evaluación Three.js / Filament / OpenGL ES → OpenGL ES 3 directo.
- [x] Motor de escenas 3D declarativas (`Scene3D`, JSON) + evaluador puro por frame.
- [x] Animación cinematográfica de la Tierra: iluminación, cámara con keyframes y vibración,
      partículas, atmósfera, amanecer orbital, títulos.
- [x] Exportación real MP4 1080×1920@30 con MediaCodec/MediaMuxer + verificación del archivo.
- [x] Servicio en primer plano (Android 15 `mediaProcessing`), lotes automáticos, cancelación.
- [x] Biblioteca con reproducir/compartir/eliminar.
- [x] GitHub Actions: pruebas, lint, APK debug + release, render de verificación WebGL2.
- [x] 33 pruebas JVM, validación de shaders, render headless de los 360 frames.

## Revisión de la PR #1 (estabilización, sin nuevas funciones)

- [x] Correcciones de Android 15 en el servicio (`startForeground` siempre, `onTimeout`).
- [x] Respaldo de codificación horizontal + rotación para codificadores sin vertical nativo.
- [x] Verificación del MP4 con los valores reales del archivo; liberación de recursos.
- [x] 10 pruebas nuevas (Robolectric API 35 y contrato de Skills): 43 en total.
- [x] `scripts/verify-apk.sh` en CI: firma, SDK, permisos, FGS, 16 KiB, R8.
- [x] CI en Node 24, firma estable entre compilaciones y pre-release `apk-dev` con el `.apk`.

### Pendiente de verificar en dispositivo real

La exportación MediaCodec y el render GLES en Android **no se pudieron ejecutar en este
entorno** (no hay emulador por falta de KVM ni dispositivo conectado). El código compila, el
lint no da errores, los shaders se validan y se renderizan correctamente en WebGL2, pero
falta la primera ejecución en el 2303ERA42L. Ver TEST_RESULTS.md.

## Próximas fases (propuestas)

1. **Prueba en dispositivo** y ajuste de rendimiento (medir fps de exportación; si el
   codificador del dispositivo no soporta 1080×1920, informar y ofrecer 720×1280).
2. **Pruebas instrumentadas** (`androidTest`) de exportación: generar 2 s y verificar el MP4.
3. **Audio**: pista de música/efectos generados proceduralmente (síntesis local) y muxeado AAC.
4. **Generación de guiones con IA local y gratuita**: modelo on-device opcional (p. ej. vía
   MediaPipe LLM Inference o Gemini Nano cuando el dispositivo lo ofrezca) que produzca
   `SkillParams`/`Scene3D` en JSON; sin claves ni servicios de pago obligatorios.
5. Más Skills: sistema solar, agujero negro, ADN, tipografía cinética 3D.
6. Programación de lotes con WorkManager (p. ej. un video diario).
