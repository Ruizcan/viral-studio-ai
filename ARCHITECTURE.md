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

## Fase 2 — motor de proyectos JSON (v2)

```
VideoProject (JSON) ─► ProjectLoader ─► ProjectResolver ─► ProjectValidator
                                              │ (biblioteca, componentes, modelos glTF)
                                              ▼
                       ProjectTimeline (escenas, secuencias anidadas, transiciones)
                                              ▼
              ProjectEvaluator.evaluate(frame) ─► FrameScene (puro, JVM, determinista)
                                              ▼
     ProjectRenderer (Android, GLES 3)   ·   harness-v2.js (WebGL2, verificación en CI)
                 └──── mismos shaders: assets/shaders/v2 (common.glsl + #include) ────┘
```

- `engine.project` no depende de Android: todo se prueba en JVM. El orden de evaluación es
  sólo función del frame (keyframes, easings, `spring`, `SeededRandom`).
- **Pasadas de render**: horneado de texturas procedurales (una vez, con mipmaps) → mapa de
  sombras con comparación por hardware (PCF) → pasada MSAA (entorno, opacos, atmósferas
  aditivas, transparentes ordenados, partículas) → *resolve* → DOF (4 pasadas a ½ resolución,
  CoC en el alfa) → bloom (¼ resolución) → composición (exposición, contraste, viñeta, grano)
  → textos (rasterizados con `StaticLayout`, alfa premultiplicado) → shader de transición
  cuando dos escenas se solapan.
- **Niveles de calidad** (`QualityLevel`): bajo (sin MSAA, sin DOF, 75 % de resolución
  interna), medio (MSAA 4×, DOF) y alto (sombras 2048, PCF 3×3, más detalle).
- **Recursos** (`GpuCache`): mallas compartidas (VBO/IBO únicos, VAO instanciado reutilizable
  con `glBufferSubData`), texturas horneadas e imágenes cacheadas por clave, LRU de 48 textos,
  objetivos de render reutilizados entre frames y `glInvalidateFramebuffer` tras el *resolve*.
  `prepare()` precarga todo antes de enlazar un FBO; entre videos de un lote se reutiliza el
  renderer si la calidad no cambia.
- **Exportación**: `VideoExporter` trabaja con cualquier `FrameSource` (Skill de la fase 1 o
  proyecto v2) y mide por separado evaluación (CPU), envío a GPU, `eglSwapBuffers` (espera
  real de la GPU) y vaciado del codificador; así se identifica el cuello de botella en el
  teléfono. Control térmico: cada 15 frames lee `PowerManager.currentThermalStatus`; desde
  SEVERE pausa en tramos de 2 s (máx. 120 s por episodio).
- **Generadores** (`generator/`): interfaz `ProjectGenerator` con `usesLanguageModel`.
  `TemplateGenerator` (plantillas, declara que no es IA), `LocalLlmGenerator` (no
  disponible; punto de enganche para un modelo local futuro, ver docs/LOCAL_LLM.md) y
  `AgentPrompt` (paquete de instrucciones para un asistente externo). Cualquier generador
  futuro debe producir JSON que pase el mismo validador.
