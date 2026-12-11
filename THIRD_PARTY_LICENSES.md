# Licencias de terceros

## Incluido en la APK

| Componente | Versión | Licencia |
|---|---|---|
| AndroidX Core, Activity, Lifecycle | 1.17.0 / 1.11.0 / 2.9.4 | Apache License 2.0 |
| Jetpack Compose (BOM) + Material 3 + Material Icons Extended | BOM 2025.10.01 | Apache License 2.0 |
| Kotlin Standard Library (+ kotlin-reflect, requerido por LiteRT-LM) | 2.4.21 | Apache License 2.0 |
| LiteRT-LM (`com.google.ai.edge.litertlm:litertlm-android`) | 0.20.1 | Apache License 2.0 |
| LiteRT (`com.google.ai.edge.litert:litert`, `litert-api`) | 2.4.1 | Apache License 2.0 |
| Gson (dependencia de LiteRT-LM) | — | Apache License 2.0 |
| Play AI Delivery / Asset Delivery / Core Common, Play Services Tasks/Basement, WorkManager (dependencias transitivas de LiteRT; no se usan) | 0.1.1-alpha01 / 2.3.0 / 2.0.4 / 18.x / 2.9.1 | Play Core Software Development Kit Terms of Service / Android SDK License / Apache License 2.0 |
| kotlinx.serialization (JSON) | 1.9.0 | Apache License 2.0 |
| kotlinx.coroutines | 1.10.2 | Apache License 2.0 |
| Tipografía Inter (subconjunto latino en `res/font`, sin modificar el diseño) | 4.1 | SIL Open Font License 1.1 (texto en `assets/licenses/Inter-OFL.txt`) |

LiteRT-LM y LiteRT incluyen las librerías nativas `liblitertlm_jni.so`, `libLiteRt.so`,
`libLiteRtClGlAccelerator.so` y `liblitert_jni.so` (arm64-v8a; LiteRT también armeabi-v7a),
alineadas a 16 KiB. Sus avisos de terceros (`THIRD_PARTY_NOTICE.txt` del AAR) se aplican.

Compose incluye la librería nativa `libandroidx.graphics.path.so` (androidx.graphics:graphics-path,
Apache License 2.0), alineada a 16 KiB (verificado con `scripts/verify-apk.sh`).

APIs de la plataforma Android usadas (sin dependencias adicionales): OpenGL ES 3.0, EGL14,
MediaCodec, MediaMuxer, MediaExtractor, MediaStore.

**Recursos gráficos:** ninguno de terceros. La biblioteca 3D (`assets/library/*.json`) y los
modelos `robot.glb`, `persona.glb` y `esqueleto.glb` son originales, generados por código en
este repositorio (`GlbWriter`, prueba `ProjectHarnessExportTest`). No se incluye ningún modelo
de lenguaje (el usuario importa el suyo; su licencia es la del modelo elegido). Los archivos que el usuario importa desde su teléfono son responsabilidad suya y
no se redistribuyen. El planeta, las nubes, las luces de ciudades, la
nebulosa, las estrellas y las partículas se generan proceduralmente en los shaders y en
Kotlin. Los íconos de la app son vectores propios. Los títulos usan la tipografía del sistema
del dispositivo.

## Herramientas de desarrollo / CI (no se distribuyen en la APK)

| Herramienta | Uso | Licencia |
|---|---|---|
| Gradle + Gradle Wrapper 8.14.3 | Compilación | Apache License 2.0 |
| Android Gradle Plugin 8.13.2, Android SDK | Compilación | Apache License 2.0 / Android SDK License |
| JUnit 4.13.2 | Pruebas | Eclipse Public License 1.0 |
| Robolectric 4.16 (+ runtime android-all-instrumented 15) | Pruebas del framework Android en JVM | MIT (Robolectric) / Apache 2.0 (AOSP) |
| AndroidX Test Core 1.7.0 | Pruebas | Apache License 2.0 |
| glslang (glslangValidator) | Validación de shaders | BSD-3-Clause y otras permisivas |
| Playwright + Chromium | Render de verificación WebGL2 | Apache License 2.0 / BSD |
| Python `jsonschema` | Validar los proyectos JSON en CI | MIT |
| FFmpeg | Ensamblar el MP4 de vista previa en CI | LGPL 2.1+ / GPL según compilación |
| GitHub Actions (`actions/*`, `gradle/actions`) | CI | MIT |

## Referencias conceptuales

- **Remotion Agent Skills** (`github.com/remotion-dev/skills`): se adaptaron sus *principios*
  (animación basada en frames, `interpolate`, `spring`, `Sequence`, aleatoriedad con semilla,
  estructura `SKILL.md` + reglas). No se copió código ni texto de Remotion. Las funciones
  `interpolate`, `spring` y `Easing.bezier` son implementaciones propias en Kotlin de los
  mismos conceptos matemáticos (interpolación lineal por tramos, oscilador armónico
  amortiguado, curvas Bézier cúbicas).
- Mapeo tonal ACES: aproximación analítica de Krzysztof Narkowicz (fórmula de dominio público).
