# Progreso

## QUALITY FIRST · paso 1: consolidar (2026-12-11) — ver `docs/QUALITY_FIRST.md`
- [x] Auditoría: implementado / integrado / servidor / Android / experimental por componente.
      Hallazgo: el motor de composición (V2: ciudad, vehículos, motion graphics, sonido) NO está en la Fábrica.
- [x] Asistente de pruebas en el teléfono: 10 pruebas independientes (Qwen, Gemini guion, Chatterbox,
      Gemini TTS, narrativo, composición, GLES, motion graphics, mezcla, MP4) con tiempo, pico PSS,
      RAM libre, estado térmico, temperatura de batería, errores e informe copiable. Sin descargas.
- [ ] Resultados físicos del usuario en el 2303ERA42L.
- [ ] Paso 2: composición en la Fábrica + gancho hipotético + importación profesional + QC que bloquea.

## Cuotas de Gemini (2026-12-11) — ver `docs/MODELOS.md`
- [x] 429 leído completo (QuotaFailure con todas las infracciones, RetryInfo, ErrorInfo, Help, cabeceras).
- [x] `RESOURCE_EXHAUSTED` sin detalle = límite desconocido: sin hora, sin suponer un minuto, sin reintento automático.
- [x] Hora de recuperación marcada como confirmada (Google) o estimada (app).
- [x] Prueba de disponibilidad independiente por modelo; registro de éxitos, fallos y tokens.
- [x] Idea + guion + storyboard en una solicitud (ahorro por defecto, desactivable).
- [x] Tarjeta de error corta: reanudar con otro proveedor autorizado, probar, copiar diagnóstico sin clave, detalles plegados.
- [x] Límite 0 en `QuotaFailure` = el modelo no tiene cuota gratuita en el proyecto (no «agotado»); sin hora.
- [ ] Verificar en el teléfono con un 429 real.

## Calidad V2 — tráfico (2026-12-11) — ver `docs/CALIDAD_V2.md`
- [x] V1 conservada como referencia (`docs/calidad/v1-trafico.mp4`) y herramienta de comparación
      por fotogramas equivalentes (`tools/render-preview/compare.py`).
- [x] Ciudad procedural (`city`): aceras, árboles, farolas, mobiliario, cruces con semáforos,
      pasos de cebra y stops, manzanas de 4 tipologías, aparcamientos; instanciado y con semilla.
- [x] Vehículos auto/compacto/camioneta/autobús/camión: ruedas que giran con la velocidad,
      dirección en curvas, pilotos de freno, sombras de contacto.
- [x] Gráficos `ruta`, `ondas`, `distancia`; subtítulos dinámicos sin cajas negras; pin unido a su coche.
- [x] Diseño sonoro declarativo (`sound`): música, ambiente y efectos derivados de las acciones,
      cierre sonoro; mezcla en exportación Android y en la vista previa. Silencio final 4,56 s → 0 s.
- [x] Director: ciudad, sonido, nuevos vehículos y gráficos en el vocabulario del plan.
- [ ] Revisión física de V2 por el usuario y exportación 1080×1920 en el teléfono.

## Etapa A consolidada + Android + Etapa B (motion graphics) (2026-12-10) — ver `docs/ETAPA_B.md`

- [x] Consolidar la etapa A:
  - entradas de Gradle para las composiciones;
  - el hueco de 4,5 s era la cola: ahora es de 1,5 s y hay avisos;
  - tiempos WAV ↔ composición comprobados por prueba;
  - alineador tolerante a cifras.
- [x] Android: composiciones de demo en la APK, con
  - importación de JSON y de planes de director;
  - compilación y vista previa con narración y FPS medidos;
  - pestaña Diagnóstico y exportación MP4 con audio;
  - métricas separadas (vista previa, render, tiempo total, memoria pico, temperatura);
  - QC del MP4 exportado.
- [x] Optimización con instanciado `pila`: 1005 → 323 llamadas de dibujo (−68 %) y 7,86 → 3,28 ms por fotograma en la JVM.
- [x] Motion graphics declarativos (17 tipos) y continuidad entre planos.
- [x] Grupos secuenciales/simultáneos, easing y `apagar`.
- [x] Subtítulos por palabra con Whisper, o marcados como estimados.
- [x] QC de movimiento (acción real frente a sólo cámara/subtítulos, encuadre, texto) y QC de píxeles.
- [x] Tres demos con los mismos componentes, renderizadas a MP4 con storyboard.
- [x] Director mínimo experimental (plan compacto → compilador) con diagnóstico de recursos.
- [ ] Medición física en el teléfono, director con Gemini/Qwen reales, videos de referencia (no recibidos), música/SFX, etapas C–I.

## Calidad audiovisual · Etapa A: auditoría + composición universal (2026-12-10)

- [x] Auditoría del motor (`docs/AUDITORIA_MOTOR.md`): dos motores, estado por punto, 6 causas
      de videos estáticos y plan por etapas A–I.
- [x] Composición declarativa universal (`engine/compose/`, `docs/COMPOSICION.md`):
  - entidades con jerarquía y capas;
  - recursos de biblioteca, arquetipos procedurales originales, modelos GLB y formas;
  - restricción de seguir una trayectoria con perfil de velocidad;
  - carreteras generadas;
  - 8 operaciones ancladas a palabras de la narración;
  - 11 tipos de plano resueltos por sujeto, con detección de oclusiones;
  - etiquetas, contadores y subtítulos.
- [x] Compilador determinista a `VideoProject`:
  - entidades definidas una sola vez y tiempo continuo entre planos;
  - simplificación de keyframes (15,7 MB → 1,1 MB en la demo);
  - informe de tiempos estimados frente a medidos.
- [x] Demo de tráfico con voz real de Chatterbox y tiempos medidos con Whisper, renderizada a MP4.
- [ ] Videos de referencia: no llegaron a la sesión (ni adjuntos ni en el repositorio).
- [ ] Etapas B–I, pruebas de aceptación A–E y medición en el Xiaomi.

## Gestión de modelos de IA y cuotas (2026-12-10) — ver `docs/MODELOS.md`

- [x] Modelo de guion y modelo de voz elegidos por separado en Crear:
  - guion: gemini-3.8-flash, gemini-3.5-flash-lite o Qwen local;
  - voz: gemini-3.8-flash-tts, gemini-3.8-flash-lite-tts o Chatterbox.
  - Los seis se comprobaron en la documentación oficial.
- [x] Modelos retirados o a punto de retirarse (2.5 TTS, 3.1 TTS preview, 2.5 Flash/Pro):
  - no se ofrecen y los ajustes antiguos migran a su sustituto;
  - el servidor propio ya no permite gemini-2.5-flash-lite.
- [x] Interpretación del 429 en los dos formatos (`QuotaFailure`/`RetryInfo` y
      `quota_exceeded`/`rate_limit_exceeded`):
  - distingue cuota diaria, por minuto, de tokens, pago (402) y nivel gratuito bloqueado (403);
  - la cuota diaria muestra la hora local del reinicio.
- [x] Registro de solicitudes por modelo, etapa y video (`UsageLedger`), resumido en el
      diagnóstico. Estado por modelo: un modelo agotado no recibe solicitudes que fallarían.
- [x] Límite por minuto: una espera automática con el MISMO modelo. Nunca se cambia de modelo
      ni se activa un pago sin acción del usuario.
- [x] Pausa sin perder progreso:
  - el lote se pausa si se agota el guion (antes marcaba error) o la voz;
  - la tarjeta ofrece continuar con otro modelo gratuito y autorizado que elige el usuario;
  - guiones, storyboards, narraciones en caché y videos se conservan.
- [x] Narración completa de Gemini en una sola solicitud:
  - cada frase lleva su estilo de actuación;
  - la división en frases se elige con programación dinámica sobre las pausas reales;
  - si el servicio lo rechaza, vuelve a narrar frase a frase.
- [x] Error de voz frente a error de guion: se corrigieron tres confusiones (ver `docs/MODELOS.md`).
- [ ] Probar con Gemini real: formato de varias frases y cuerpos 429 reales. No hay clave en
      este entorno.
- [ ] Probar en el teléfono.

## Producción audiovisual por planos (2026-12-10) — ver `docs/PRODUCCION.md`

- [x] Actuación separada del texto (`[whispers]`, `[dramatic pause]`, `[deadpan]`…): nunca se leen.
      Cada pausa es silencio real. Gemini recibe un estilo expresivo; Chatterbox, texto limpio y
      valores neutros; Android, sólo velocidad y tono. Las limitaciones se informan.
- [x] Storyboard por plano con todos los campos pedidos. Cada plano se ancla a una frase (no a una
      palabra suelta) y la duración sale de la voz real.
- [x] Motor de composición:
  - capas con paralaje, máscaras, claves por frase y articulaciones;
  - multitudes y personaje–objeto;
  - fondo independiente, luz y cámara lenta;
  - 11 tipos de plano con intención y transiciones narrativas.
- [x] Decorados nuevos: interior de bus con paisaje en movimiento, fila de banco, dormitorio
      cenital, parque con arbustos. Objetos nuevos: reloj de pulsera y analógico, lupa,
      binoculares, pájaros, palomas y otros.
- [x] Diseño sonoro sintetizado: ambientes, efectos por palabra y música documental que calla antes
      del remate.
- [x] 15 skills audiovisuales, `CreativeDirector` (formato automático y pregunta inicial
      obligatoria en los hipotéticos), `ShotComposer` (sólo operaciones validadas),
      `StoryboardDrafter` (storyboard sin IA), `CreativeCritic` (un JSON válido no basta),
      `ProductionGenerator` (Gemini: storyboard completo; Qwen: sólo el guion; guion pegado: sin IA).
- [x] App:
  - botón «Producción creativa» en Crear;
  - «El humano sin teléfono» como primera demostración;
  - el render y la exportación usan la producción.
- [x] Prueba de aceptación: `docs/referencia/humano-sin-telefono.mp4`.
  - 7 planos, 37,4 s, voz real de Chatterbox LATAM.
  - Subtítulos alineados: desfase medio −65 ms.
- [x] Qwen 2.5-1.5B medido con producciones: no alcanza la calidad pedida (0/7 aprobadas, el
      crítico explica el motivo). Detalle en el documento.
- [ ] Gemini como guionista de producciones: falta probarlo con tu clave y comparar con Qwen.
- [ ] Teléfono: render de producciones (velocidad, memoria), escucha, botón «Producción creativa».

## Rediseño monocromático de la interfaz (2026-12-10)

- [x] Sistema de diseño propio (`ui/design/`): paleta #0C0C0C/#191919/#292929/#B3B3B3/#FFFFFF,
      rojo/ámbar/verde sólo para estados, Inter (OFL) en 4 pesos, componentes personalizados.
- [x] Navegación Inicio / Crear / Voz / Biblioteca + Configuración avanzada con los diagnósticos.
- [x] Crear compacto con secciones plegables; Voz como estudio de narración con tomas y forma
      de onda leída del WAV; Biblioteca con miniaturas verticales reales de MediaStore.
- [x] Editor con vista previa grande y línea temporal de escenas (tocar/arrastrar para buscar).
- [x] Pantallas secundarias rediseñadas: modelo de IA, estudio de escenas, recursos, proyectos,
      revisión de guion, comparaciones de voz. Icono de lanzador monocromo.
- [x] Sin cambios en motores, shaders, exportación, IA, voces ni datos guardados.
- [ ] Probar en el teléfono: legibilidad, fluidez, miniaturas reales, formas de onda y que
      modelos/proyectos/ajustes instalados sigan presentes tras actualizar.

## Narrativa: director, calidad del guion, voz por fragmento y dirección visual (2026-12-10)

- [x] `NarrativeDirector`: 9 formatos y 7 tipos de gancho elegidos por idea, categoría y duración;
      variedad dentro del lote; hipotéticos con pregunta sólo como gancho y momentos de tiempo
      sólo cuando encajan; ficción marcada.
- [x] Prompts compactos con un ejemplo de OTRO tema por formato (medido: el modelo de 1,5 B
      obedece mejor a un ejemplo que a reglas abstractas); marcas de tiempo, énfasis y voz los
      decide el código.
- [x] `ScriptQuality`: control de calidad antes de la voz y reparación sólo de las líneas marcadas;
      borrador sin ejemplo si el primero copia o falla en la mitad de las líneas.
- [x] `VoiceDirector`: 12 intenciones con intensidad, ritmo, pausas y énfasis por fragmento;
      mapeo a los controles REALES de Gemini, Chatterbox y Android; pausas como silencio real.
- [x] `VisualDirector`: plano, movimiento, transición, efecto y cambio de expresión sincronizado
      con la palabra con énfasis; variedad de acciones; médico con el recurso que nombra la frase.
- [x] Guion compacto con `PLAN:`, `rol=` y `VOZ:`; proyecto con `story`, `role` y `voice`.
- [x] «Probar solo el guion»: escena por escena, editar, regenerar escena, escuchar narración,
      comparar interpretaciones, avisos de calidad y aprobar antes de renderizar.
- [x] Pruebas reales con Qwen en PC (14 guiones) y medición de Chatterbox por intención
      (`docs/pruebas/narrativa-qwen-2026-12-10.md`, `docs/NARRATIVA.md`).
- [ ] Escuchar en el teléfono Gemini y Chatterbox con intenciones (Chatterbox: en PC el efecto no
      supera la variación entre semillas; no se declara que funcione).
- [ ] Medir en el teléfono el tiempo extra de las llamadas de calidad (2–4 llamadas por guion).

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

### Resultado en el 2303ERA42L (informado por el usuario)
Exportación correcta: 1080×1920, 30 FPS, 12 s, 360/360 frames verificados, render 52,6 s,
≈17,7 MB; la vista previa funciona.

### (Histórico) Pendiente de verificar en dispositivo real

La exportación MediaCodec y el render GLES en Android **no se pudieron ejecutar en este
entorno** (no hay emulador por falta de KVM ni dispositivo conectado). El código compila, el
lint no da errores, los shaders se validan y se renderizan correctamente en WebGL2, pero
falta la primera ejecución en el 2303ERA42L. Ver TEST_RESULTS.md.

## Fase 2 — motor universal de proyectos JSON (código completo, pendiente de prueba física)

- [x] Motor de escenas v2 dirigido por datos: objetos procedurales, glTF/GLB con esqueletos
      y clips, materiales/texturas, luces y sombras suaves, cámaras animadas, partículas,
      jerarquías, textos animados, entornos, transiciones.
- [x] Línea de tiempo tipo Remotion: escenas con duración propia, keyframes, easings,
      secuencias anidadas, componentes reutilizables, duraciones 15/30/60/90 s.
- [x] Biblioteca 3D original/procedural en 10 categorías + importación desde el teléfono.
- [x] Skill `viral-studio-3d` ampliada: esquema JSON generado desde el código, reglas de
      composición, ejemplos validados (`scripts/validate-projects.py`).
- [x] Investigación de LLM locales gratuitos (`docs/LOCAL_LLM.md`); arquitectura de
      generadores con LLM local marcado como no disponible; plantilla honesta (sin IA).
- [x] 4 demos multiescena (Tierra, cuerpo sin dormir, sistema solar, robot).
- [x] Calidad: MSAA, sombras PCF, DOF, bloom, gradación, transiciones; niveles bajo/medio/alto.
- [x] Optimización: caché de recursos, instanciado, reutilización de buffers/objetivos,
      precarga, liberación, control térmico, medición de tiempos por fase, lotes.
- [x] UI: pestañas Proyectos y Recursos (idea, importar JSON, estilo, duración, escenas,
      textos, vista previa, render, guardar/compartir).
- [x] CI: validación del esquema y hojas de contactos de las 4 demos con los shaders reales.
- [ ] **Prueba en el teléfono** del renderer GLES v2 (ver TEST_RESULTS.md).

## Fase 3 — fábrica de videos narrativos 2D/2.5D y médicos 3D (en curso)

- [x] **Etapa 1** (`3ce2709`): motor narrativo 2D/2.5D por capas (personajes modulares con
      ropa, expresiones, brazos y piernas articulados; 13 escenarios; muebles, objetos,
      vehículos y naturaleza; 20+ acciones con parpadeo, respiración y boca; cámaras, paralaje,
      transiciones, luz, partículas, sombras y efectos de terror). 3 demos narrativas.
- [x] **Etapa 2** (`0d17f5d`): narración con el TTS del sistema (voz/tono/velocidad), la voz
      fija la duración de cada escena, subtítulos narrativos sincronizados, música y efectos
      procedurales, mezcla y pista AAC en el MP4. Evaluación de voces en `docs/VOICE.md`.
- [x] **Etapa 3** (`beeef4a`): biblioteca histológica (24), instrumental (9) y anatomía
      ampliada; texturas de tejido; estilo «medico» (turquesa, estudio, macro); subtítulo
      médico; 3 demos médicas con fuentes (cicatrización, foliculitis, nervio).
- [x] **Etapa 4**: IA local con LiteRT-LM (CPU, modelo importado por el usuario), «guion
      compacto», compiladores deterministas narrativo y médico con alternativas y avisos,
      base de conocimiento médica con fuentes y filtro de cifras no verificadas. Ver
      `docs/LOCAL_LLM.md`. Kotlin actualizado a 2.4.21 (lo exige LiteRT-LM).
- [x] **Etapa 4** confirmada en CI (`bede54a`, run de la PR).
- [x] **Etapa 5** (código completo, sin probar en el teléfono): pestaña **Fábrica** como
      pantalla principal (tipo, idea o ideas automáticas de la IA local, duración 15/30/60/90,
      voz latina con velocidad/tono y prueba de escucha, estilo y altura de subtítulos,
      calidad, música, 1–10 videos). «Generar video» ejecuta sin pasos manuales las 10 etapas
      (idea → guion → escenas → recursos → dirección → narración → subtítulos → render →
      audio → MP4) en el servicio en primer plano: la IA se carga una vez, escribe todos los
      guiones (cada uno con enfoque distinto y evitando repetir títulos) y se libera antes de
      la voz y el render. El lote se guarda tras cada paso (`factory/batch.json`): se puede
      continuar tras un cierre o reintentar sólo los fallidos sin repetir la IA. Panel de
      progreso (video/etapa, total, tiempo, ETA medido, modelo, memoria, temperatura, fps,
      errores), espera por temperatura y comprobación de espacio entre videos. Pantalla de
      modelo (recomendado, página oficial, tamaño, formato, RAM, licencia, estado, velocidad
      medida con «Probar modelo»), descarga desde el navegador del teléfono e importación.
      «Copiar diagnóstico completo» (dispositivo, modelo y tokens/s, memoria, tiempos de
      guion/voz/render/audio, avisos y errores). Guía: `docs/INSTALACION_MODELO_Y_VOCES.md`.
      CI conserva la última APK publicada (etapa 3, `beeef4a`) como `v0.2.3-fase3-etapa3`.
- [x] **Etapa 5.1 — corrección del fallo «El guion no contiene escenas utilizables»**
      (informado en el 2303ERA42L con Qwen2.5-1.5B q8). Causa reproducida con el mismo archivo
      y motor en PC: la restricción por regex de LiteRT-LM cortaba la salida en «TITULO:».
      Nueva generación por etapas (prosa → escenas → dirección con listas cortas → compilación
      determinista), analizador tolerante, recuperación dirigida con reintentos limitados,
      auditoría completa por video, memoria máxima medida durante la inferencia, «Probar solo
      el guion» con vista de escenas y «Renderizar este guion». Herramienta `tools/llm-probe`.
- [x] **Etapa 5.2 — velocidad de la IA en el teléfono.** El usuario confirmó que la IA ya
      genera un guion válido en el 2303ERA42L: 5 escenas, pico de 2070 MB. Pero tardó 13 min:
      la generación iba a 2,1 → 0,8 tok/s. Cambios:
      - *wake lock* y pantalla encendida durante las pruebas de IA y la fábrica;
      - la auditoría registra los hilos, la pantalla, el plano, el estado térmico y la CPU;
      - selector de hilos de CPU (Auto/2/4/6);
      - prompt con frases afirmativas (antes salía casi todo preguntas).
- [x] **Voz profesional — etapas A, B y D** (`docs/VOZ.md`). Proveedores modulares
      (`voice/`): Android TTS, Gemini TTS (en línea, opcional), Chatterbox LATAM (sin
      conexión: investigación en curso, todavía no instalable) y narración importada
      (WAV/MP3/M4A). Pestaña **Voz** para probar voces sin generar video, con prueba de
      15 s medida. Director de narración con 5 estilos. Posproceso: recorte de silencios,
      normalización y limitador. Caché de narraciones. Si se agota la cuota, la fábrica se
      pausa y se puede seguir con otro motor; nunca se cambia de voz en silencio. Proxy
      opcional Cloudflare Worker (`tools/gemini-proxy`) para que la clave no vaya en la APK.
      Permiso `INTERNET` sólo para Gemini (HTTPS). **Sin probar en el teléfono.**
- [x] **Voz — etapa C (Chatterbox LATAM en Android), parte de código**: conversión propia de los pesos
      oficiales `es-mx-latam` a ONNX + int8 (`tools/chatterbox-export`), paquete importable de ≈ 810 MB
      con SHA-256, motor Kotlin + ONNX Runtime (`voice/chatterbox`), tokenizador idéntico al original,
      importación y calidad (10/6 pasos) en la pestaña Voz. Probado en PC con `tools/voice-probe`.
- [x] **Chatterbox en el teléfono — corrección del primer fallo físico** («ExceptionInInitializerError» /
      «k6.f»). Retrace: `k6.f` = `CbTokenizer`, cuyo regex usaba `UNICODE_CHARACTER_CLASS`, no admitido en
      Android. Tokenizador reescrito sin regex (mismos ids), «Prueba por etapas» A–I en la pestaña Voz con
      informe completo (excepción, cadena de causas, etapa, versión, commit, memoria), botón «Reiniciar la
      app» tras un fallo de inicialización, Chatterbox no se carga si Qwen sigue abierto, comprobación de
      entradas/salidas de los modelos y de las voces, APK de diagnóstico sin ofuscar y `mapping.txt` como
      artefacto privado en CI. En el teléfono pasaron A–F; en G el proceso murió sin excepción Java →
      añadido registro paso a paso en G y lectura del motivo de cierre de Android (y del tombstone nativo).
      ✅ Segunda prueba física: generó y reprodujo 7,3 s de voz sin Internet (208 s en total).
      Pendiente: calidad («un poco robótica», comparación A/B enviada), velocidad (28 × tiempo real) y
      memoria (Android cerró una vez la app por memoria baja con PSS 1,59 GB).
- [x] **Arquitectura híbrida** (`docs/HIBRIDO.md`, sin probar en el teléfono): proveedores de guion
      `QwenLocalScriptProvider` / `GeminiScriptProvider` independientes de la voz; modos Profesional,
      Autónomo y Personalizado; límite diario propio para la cuota gratuita de Gemini; nunca cambia de
      proveedor solo. Seis skills narrativas en `assets/narrative-skills` con selección por guion (no se
      envía la biblioteca entera). 100 guiones originales de referencia y 79 hechos con fuente
      (`tools/narrative-library`). `ClaimGuard` clasifica cada línea (hecho/hipótesis/ficción/humor/
      opinión) y bloquea la exportación automática si queda un dato sin respaldo (estado «revisión»).
      `ComedyEngine`: remates alternativos puntuados. Worker gratuito ampliado a `generateContent`.
      Investigación Chatterbox: el checkpoint LATAM original en PyTorch tampoco responde a
      `exaggeration` (efecto ≤ ruido de semilla); no se declara control emocional.
- [ ] **Híbrido en el teléfono**: Gemini guionista con tu clave, comparación Qwen vs Gemini con
      la misma idea, comparación de voces Gemini TTS y escucha.
- [ ] **Voz — etapa C en el teléfono**: prueba de 15 s (carga, velocidad, memoria, temperatura, escucha).
- [ ] **Prueba física** de TTS, AAC, subtítulos, render médico/narrativo e IA local en el teléfono.

## Próximas fases (propuestas, histórico de la fase 2)

1. **Prueba en dispositivo** y ajuste de rendimiento (medir fps de exportación; si el
   codificador del dispositivo no soporta 1080×1920, informar y ofrecer 720×1280).
2. **Pruebas instrumentadas** (`androidTest`) de exportación: generar 2 s y verificar el MP4.
3. **Audio**: pista de música/efectos generados proceduralmente (síntesis local) y muxeado AAC.
4. **Generación con IA local y gratuita** (descargable opcional, ver docs/LOCAL_LLM.md):
   storyboard compacto con gramática + compilador determinista a `VideoProject`.
5. Ajustes según los tiempos por fase medidos en el teléfono.
6. Programación de lotes con WorkManager (p. ej. un video diario).
