# Arquitectura de Viral Studio AI

## Principio rector (adaptado de Remotion)

Remotion define un video como **una función pura del número de frame**: React renderiza el
componente para `useCurrentFrame()` y un navegador headless captura cada frame. Sus Agent
Skills (`remotion-dev/skills`, organizadas como `SKILL.md` + archivos de reglas por tema)
enseñan a los agentes a respetar ese modelo: nada de animaciones CSS ni del reloj, todo con
`interpolate()`, `spring()`, `Easing`, `<Sequence>` y `random(seed)`; la configuración de video
(`fps`, tamaño, duración) siempre explícita.

Viral Studio traslada ese modelo a Android nativo:

```
SkillParams ──► SceneSkill.build() ──► Scene3D (datos, JSON)
                                         │
                       frame ──► SceneEvaluator.evaluate() ──► FrameState (puro, testeable en JVM)
                                                                 │
                                         SceneRenderer (OpenGL ES 3) ──► vista previa (GLSurfaceView)
                                                                 └────► exportador (EGL → MediaCodec → MP4)
```

| Capa | Paquete | Dependencias Android |
|---|---|---|
| Tiempo y animación (`interpolate`, `spring`, `Easing`, `Sequence`, `SeededRandom`, `VideoConfig`) | `core.timeline` | ninguna |
| Matemáticas (`Vec3`, `Mat4` column-major) | `core.math` | ninguna |
| Escena declarativa + evaluador + geometría procedural | `engine.scene` | ninguna |
| Render OpenGL ES 3.0 | `engine.gl` | GLES30, Canvas (títulos) |
| Exportación (EGL grabable, MediaCodec, MediaMuxer, MediaStore) | `export` | sí |
| Skills | `skills` | ninguna |
| Interfaz Compose + Material 3 | `ui`, `preview`, `data` | sí |

Las tres primeras capas y las Skills son Kotlin puro: se prueban en la JVM sin emulador.

## Evaluación de motores gráficos

| Criterio | Three.js (WebView) | Filament | **OpenGL ES 3 directo** |
|---|---|---|---|
| Render offscreen a la Surface de MediaCodec | No directo: requiere capturar el WebView (`readPixels`/bitmap por frame) y recodificar → lento y con copias CPU | Posible (SwapChain sobre Surface), pero con su propio bucle y gestión de tiempo | **Nativo**: EGL `RECORDABLE` + `eglPresentationTimeANDROID` |
| Determinismo por frame | Depende del bucle de JS/WebView | Configurable | Total: el frame es un parámetro |
| Tamaño en APK | WebView del sistema + JS | ~3–6 MB de librerías nativas por ABI | 0 bytes extra (sin librerías nativas propias) |
| Materiales PBR, glTF | Excelente | Excelente | A mano (shaders propios) |
| Gama media / bajo consumo | Sobrecarga del WebView | Bueno (Vulkan/GLES) | Muy bueno: control total |
| Funcionamiento sin conexión | Sí (assets locales) | Sí | Sí |

**Decisión:** OpenGL ES 3.0 directo. El requisito central es *exportar MP4 real en el
teléfono*, y la ruta más corta, eficiente y fiable es dibujar con GLES en la Surface de
entrada del codificador H.264 (sin copias, sin WebView). El contenido actual (planeta,
atmósfera, partículas) es procedural y no necesita glTF ni PBR completo. Filament queda como
opción futura si se necesitan modelos glTF complejos; puede convivir porque la escena es
declarativa y el renderer es intercambiable. Three.js se descarta para exportación, aunque
sus shaders GLSL ES 3.00 son compatibles con WebGL2: lo aprovechamos para **verificar** el
render en CI con Chromium headless (`tools/render-preview`).

## Pipeline de render (`SceneRenderer`)

1. Fondo: degradado + nebulosa fbm con parallax de cámara y *dithering*.
2. Estrellas: `GL_POINTS`, sólo rotación de cámara (en el infinito), parpadeo por tiempo.
3. Planeta: esfera UV 128×64; continentes/relieve fbm 3D en espacio objeto, océano con
   especular Blinn-Phong, hielo polar, desiertos, nubes animadas, luces urbanas nocturnas,
   Fresnel atmosférico; ACES + gamma.
4. Partículas: anillo orbital con velocidades keplerianas calculadas en el vertex shader.
5. Atmósfera: caras traseras de una esfera mayor, mezcla aditiva, tinte cálido en el terminador.
6. Sol: núcleo, halo, destello anamórfico y "ghosts"; visibilidad calculada en Kotlin por
   la distancia del rayo cámara→sol al planeta (eclipse y amanecer orbital).
7. Viñeta multiplicativa.
8. Títulos: texto rasterizado con `StaticLayout` (tipografía del sistema, acentos, emojis),
   entrada con `spring`.

## Exportación (`VideoExporter`)

- Selección de codificador AVC que admita `COLOR_FormatSurface` y 1080×1920@30 (preferencia
  por hardware), perfil High si existe (con reintento sin perfil si el códec lo rechaza).
- Respaldo para codificadores sin vertical nativo: la escena se dibuja en un framebuffer
  1080×1920 (`RenderTarget`), se copia girada 90° antihoraria (`blit_rotate.frag`) a la Surface
  1920×1080 y `MediaMuxer.setOrientationHint(90)` marca la rotación horaria de reproducción.
- 12 Mbps aprox. (0.2 bpp), GOP 1 s.
- Bucle: `drain` → `render(frame)` → `eglPresentationTimeANDROID(frame/fps)` → `swapBuffers`.
- Tras `signalEndOfInputStream`, se drena hasta EOS con límite de tiempo.
- Verificación: MediaExtractor cuenta las muestras reales del MP4 y lee duración, tamaño y
  rotación; la interfaz muestra estos valores leídos del archivo, no los solicitados.
- `ExportService`: servicio en primer plano `mediaProcessing` (API 35) / `dataSync` (≤34),
  wake lock parcial, notificación con progreso y botón Cancelar, lotes de hasta 5 videos.
  Llama siempre a `startForeground()` tras `startForegroundService()` e implementa
  `onTimeout()` (límite de 6 h de Android 15).
- Durante la exportación la vista previa se congela (`RENDERMODE_WHEN_DIRTY`) para no
  competir por la GPU.
- Guardado en `Movies/ViralStudio` vía MediaStore (`IS_PENDING`), sin permisos de almacenamiento.

## Skills

- **Skill de app** (`SceneSkill`): código Kotlin que convierte `SkillParams` en `Scene3D`.
  Ejemplo: `EarthCinematicSkill`. Se registran en `SkillRegistry`.
- **Skill para agentes** (`skills/viral-studio-3d/SKILL.md` + `rules/`): conocimiento para que
  un agente de IA escriba nuevas Skills/escenas que respeten el modelo por frames. Es el
  equivalente directo de las Agent Skills de Remotion.
- `Scene3D` es serializable a JSON: es el contrato para la futura generación automática de
  escenas por IA en el dispositivo.

## Decisiones de plataforma

- `minSdk` 29 (MediaStore con `RELATIVE_PATH`, `loadThumbnail`), `targetSdk` 35 (Android 15),
  `compileSdk` 36.
- Sin permiso `INTERNET`: la app es completamente local.
- Vista previa a 540×960 (`setFixedSize`) para fluidez en gama media; exportación siempre a
  resolución completa, sin límite de tiempo real.
