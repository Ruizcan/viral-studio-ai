# Resultados de pruebas

Última actualización: 2026-12-10 (Etapa A consolidada + Android + Etapa B).
Entorno local: Claude Code Cloud (Linux x86_64, 4 CPU, sin GPU, **sin KVM → sin emulador**).

## QUALITY FIRST · asistente de pruebas (2026-12-11)
- `testDebugUnitTest` + `:narrative-jvm:test` + `lintDebug`: **app 181 pruebas (2 omitidas) + narrative-jvm 45 (3 omitidas), 0 fallos**; lint sin errores.
- Nueva `TestBenchTest` (Robolectric): «Motor de composición» compila todas las composiciones incluidas (OK);
  «Mezcla de audio» mide la mezcla real de la V2 y guarda el WAV; Qwen, Chatterbox y las dos de Gemini quedan
  OMITIDAS con su motivo cuando falta modelo/paquete/clave (nunca descargan); el informe marca SIN EJECUTAR
  lo que no se ejecutó. `AudioStats`: pico, RMS, recortes y silencios inicial/final.
- Captura Robolectric de la pantalla (`build/ui-shots/7-pruebas.png`).
- **Pendiente**: ejecutar las 10 pruebas en el 2303ERA42L (GPU, codificador, modelos y temperatura reales).

## Cuotas de Gemini (2026-12-11)
- Revisión «límite 0»: `testDebugUnitTest` + `:narrative-jvm:test`: **178 pruebas, 0 fallos, 2 omitidas**.
  Nueva `zeroLimitMeansNoFreeQuotaNotExhausted` (límite 0 → sin cuota gratuita, bloqueado, sin hora aunque haya RetryInfo).
- `./gradlew testDebugUnitTest lintDebug :narrative-jvm:test`: **177 pruebas, 0 fallos, 2 omitidas**; lint sin errores.
- Nuevas en `ModelQuotaTest`: RESOURCE_EXHAUSTED sin detalle → desconocido sin hora (estado «en duda», se levanta con una
  prueba correcta o al día siguiente); payload completo con 2 infracciones, ErrorInfo, Help, Retry-After y x-ratelimit;
  hora estimada vs confirmada; éxitos, fallos y tokens por modelo; cabeceras con secretos descartadas.
- `GeminiTextTest`: una sola solicitud con idea + guion + dirección; la corrección aparte sólo si se desactiva el ahorro.
- **No probado en el teléfono** (no hay clave ni dispositivo aquí).

## Calidad V2 (2026-12-11)
- `./gradlew testDebugUnitTest lintDebug --rerun-tasks`: **173 pruebas, 0 fallos, 2 omitidas**; lint sin errores.
- Nuevas: `SoundPlanTest` (7: efectos audibles, frenada en el instante del frenazo y al reducir
  velocidad, cierre, validación, mezcla determinista sin cola silenciosa), director con ciudad/sonido/
  gráficos nuevos, ruta progresiva y distancia medida en el mundo (`MotionGraphicsTest`).
- Shaders validados con glslang (incluye la textura `sombra`).
- V2 render del arnés (540×960): 560 fotogramas, 18,66 s, 0 s de silencio (V1: 4,56 s), −18,3 LUFS;
  MotionQc 100 % acción, 0 avisos; 781 draw calls máx.
- **No probado en el teléfono**: exportación 1080×1920 de V2 y vista previa con mezcla.

## Etapa A consolidada + Android + Etapa B (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| Composiciones (`CompositionCompilerTest`, `MotionGraphicsTest` y `DirectorPlanTest`) | local | ✅ |
| Las composiciones de la APK son idénticas a las de la Skill y su WAV dura lo mismo que el video (±0,05 s) | local | ✅ |
| Las transiciones no desplazan la narración: cada plano empieza con su frase y la línea de tiempo dura lo que la voz | local | ✅ (antes de esta corrección, un fundido acortaba la demo 2 en 0,4 s) |
| El velocímetro cae exactamente con la frenada | local | ✅ |
| Subtítulos por palabra: tiempos medidos, grupos cortos y zona segura; sin tiempos se marcan como estimados | local | ✅ |
| Grupos secuenciales y simultáneos; validación de gráficos | local | ✅ |
| QC: el movimiento de cámara solo no cuenta como acción; la frenada se detecta como movimiento y luego quietud | local | ✅ |
| QC de las 3 demos | local | ✅ acción ≥ 60 % (100 / 68 / 94 %), ≤ 2,5 s sin acción, 0 avisos |
| Coste de render (`renderCostAudit`) | local | ✅ ≤ 1500 llamadas de dibujo; tráfico 1005 → 323 |
| Plan de director escrito a mano | local | ✅ se expande, diagnostica recursos y referencias, compila y valida |
| Esquema JSON regenerado desde el modelo (`SchemaExportTest`) | local | ✅ |
| Regresión completa app + `narrative-jvm` (`--rerun-tasks`) + `lintDebug` | local | ✅ 209 pruebas, 0 fallos (5 omitidas, sólo con su opción) |
| 3 MP4 renderizados sin pantalla con los mismos shaders, con narración de Chatterbox y storyboards | PC | ✅ `docs/etapa-b/` |
| Vista previa, exportación, métricas y QC del MP4 en Android | — | ⏳ implementado, sin probar en el teléfono |
| Director con Gemini/Qwen reales | — | ⏳ sin clave ni modelo en este entorno |
| Videos de referencia | — | ⏳ no recibidos |

## Calidad audiovisual · Etapa A (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| `CompositionCompilerTest` (7 pruebas): la demo compila a un proyecto válido (resolver + validador) y evaluable de principio a fin; determinismo byte a byte; `detener` detiene de verdad el coche y la recta se queda en pocos keyframes; tiempo continuo entre planos; errores por referencias, operaciones, planos, frases de anclaje y ciclos; tiempos medidos frente a estimados (y avisado); la cámara esquiva un edificio interpuesto | local | ✅ 7/7 |
| Narración real de la demo: Chatterbox LATAM (es_m1) + alineación de palabras con faster-whisper | PC | ✅ 5 frases, 17,2 s, 61/61 palabras alineadas |
| Render sin pantalla (mismos shaders, WebGL2/SwiftShader) y revisión de fotogramas | PC | ✅ tras 3 iteraciones de corrección (ver `docs/AUDITORIA_MOTOR.md` §5) |
| Video completo `docs/etapa-a/trafico-mapa-540p.mp4` (650 fotogramas renderizados uno a uno + narración) y hoja de planos `docs/etapa-a/trafico-mapa-planos.png` | PC | ✅ 21,7 s; tras 5 iteraciones de corrección |
| Regresión completa app + `narrative-jvm` (`--rerun-tasks`) | local | ✅ 187 pruebas, 0 fallos (5 omitidas, sólo con su opción) |
| `lintDebug` | local | ✅ |
| Comparación con los videos de referencia | — | ⏳ los videos no llegaron a la sesión |
| Teléfono | — | ⏳ pendiente |

## Gestión de modelos de IA y cuotas (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| Disponibilidad de los 6 modelos en la documentación oficial (models, deprecations, rate-limits, api-errors) | web | ✅ los 4 de Gemini existen y son gratuitos; 2.5/3.1 TTS se cierran el 2026-12-18 y no se usan |
| `ModelQuotaTest` (7 pruebas): catálogo exacto y sin retirados; migración de ajustes; 429 estándar (`QuotaFailure` diario/minuto/tokens + `RetryInfo`); códigos de la Interactions API; 402 y 403 bloquean; reinicio a medianoche del Pacífico (incluido cambio de horario); **error de voz nombrado como voz y de guion como guion, con su modelo**; registro por modelo/etapa/video; un 429 diario de la voz no afecta al guion; cuerpo de narración completa con estilo por frase | local | ✅ 7/7 |
| `VoicePipelineTest`: división con pausas de coma y ritmo irregular → cortes en las pausas entre frases (±60 ms) | local | ✅ |
| **Prueba física de la división** (`WholeNarrationSplitTest`): 4 narraciones reales de Chatterbox LATAM generadas de UNA vez (es_m1, es_mx_f1), verdad medida con Whisper | PC | ✅ 9/9 cortes dentro de la pausa real (`docs/referencia/division-narracion-completa.txt`) |
| Captura de Crear con los selectores de guion y de voz (`UiShotsTest`) | local | ✅ `docs/ui-modelos.png` |
| Regresión completa app + `narrative-jvm` (`--rerun-tasks`) | local | ✅ 178 pruebas, 0 fallos (4 omitidas: capturas y pruebas con voz real, sólo con su opción) |
| `lintDebug` · `assembleRelease` · `verify-apk.sh` | local | ✅ release 70 232 133 bytes |
| Gemini real: narración de varias frases en una solicitud y cuerpos 429 reales | — | ⏳ sin clave en este entorno (si rechaza el formato, la app narra frase a frase) |
| Teléfono | — | ⏳ pendiente |

## Producción audiovisual por planos (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| `ProductionTest`: etiquetas fuera del texto hablado; pausas dramáticas y cómicas reales; una palabra repetida («En») rechazada como ancla; producción de referencia válida e ida y vuelta por JSON; fotogramas clave de los 7 planos | local | ✅ 4/4 |
| `CreativeTest`: formato elegido por la idea; pregunta inicial obligatoria; 15 skills completas; prompt < 5000 caracteres (cabe en los 4096 tokens de Qwen); crítico aprueba la referencia y rechaza planos idénticos / «sólo hablando»; borrador de IA → composición válida; objeto inexistente informado; **historia de un gato que el motor no sabe dibujar → rechazada**; storyboard automático del guion pegado | local | ✅ 4/4 |
| `ProductionGeneratorTest` (respuestas fijas de prueba): guion pegado sin IA; copia del ejemplo → corrección con el motivo → aprobado; JSON ilegible nunca se aprueba | local | ✅ 3/3 |
| Video de referencia «El humano sin teléfono» (`ReferenceRenderTest`, voz real Chatterbox LATAM `es_m1` en PyTorch, 16 líneas) | PC | ✅ 37,4 s, 1121 frames 1080×1920@30, H.264 + AAC, −19,6 LUFS |
| Inteligibilidad de la voz (faster-whisper small por línea) | PC | ✅ 94/94 palabras reconocidas |
| Sincronía de subtítulos (Whisper sobre la mezcla final vs tiempos del render) | PC | ✅ desfase medio −65 ms · p90 170 ms · máx. 1,0 s (palabra tras la pausa dramática) |
| Qwen 2.5-1.5B q8 escribiendo el storyboard completo en JSON (3 ideas) | PC | ❌ 0/3 legibles (comas sobrantes, truncado, listas del catálogo copiadas, ejemplo copiado) |
| Qwen 2.5-1.5B q8 escribiendo sólo el guion actuado (4 ideas) | PC | ❌ 0/4 aprobados por el crítico (demasiado largos, frases repetidas, nombres al azar, acotaciones, sin sentido) · 11–16 tok/s · pico 2,4 GB |
| Composición automática de guiones pegados (terror «pasillo», parodia «lunes») revisada a ojo | PC | ✅ tras 6 correcciones del compositor/crítico (ver `docs/PRODUCCION.md`) |
| Video automático «pasillo» con voz real Chatterbox `es_mx_f1` | PC | ✅ 25,1 s · 11/11 líneas reconocidas por Whisper |
| Regresión completa app + `narrative-jvm` | local | ✅ 169 pruebas, 0 fallos (3 omitidas: capturas y renders con voz, sólo con su opción) |
| `lintDebug` · `assembleRelease` · `verify-apk.sh` | local | ✅ release 70 182 981 bytes; serializadores de producción y asset incluidos |
| Gemini como guionista de producciones | — | ⏳ sin probar (no hay clave en este entorno) |
| Teléfono (render, memoria, escucha, botón «Producción creativa», demo) | — | ⏳ pendiente |

## Rediseño de la interfaz (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| Compilación de todas las pantallas nuevas | local | ✅ |
| `UiShotsTest` (Robolectric, gráficos nativos, 393×852 dp): Inicio, Crear, Voz, Biblioteca, Configuración avanzada, Estudio de escenas se componen sin errores; capturas revisadas a ojo (`docs/ui-rediseno.png`) | local | ✅ 6 pantallas (sólo con `-Pui.shots=true`) |
| `WavPeaksTest` (silencio/sonido en orden con un bloque extra en el WAV; tramos de > 1 MB alineados — fallo real encontrado y corregido: se leía el tramo anterior; WAV 24 bits y MP3 → sin forma de onda) | local | ✅ 3/3 |
| Regresión completa app + `narrative-jvm` | local | ✅ 156 pruebas, 0 fallos (1 omitida: capturas sin la opción) |
| `lintDebug` | local | ✅ sin errores |
| `assembleRelease` · `assembleDiagnostic` · `verify-apk.sh` (release) | local | ✅ release 69 964 928 bytes · diagnóstico 117 956 312 bytes · Inter incluida |
| Teléfono (aspecto real, fluidez, miniaturas, formas de onda, datos conservados al actualizar) | — | ⏳ pendiente |

## Arquitectura híbrida (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| `SkillLibraryTest` (6 skills y 100 referencias cargan; variedad de estructuras y ganchos; **cada** línea `[h:…]` de la biblioteca tiene respaldo; la ficción de la biblioteca no se bloquea; afirmaciones médicas inventadas, cifras erróneas y «opiniones» científicas se bloquean; corrección con hechos; selección parcial; puntuación de remates) | local | ✅ 8/8 |
| `GeminiTextTest` con transporte falso, sin red (petición con esquema / con búsqueda; respuesta con razonamiento y fuentes web; límite diario corta **antes** de la red; guion con hecho respaldado en 1 petición conservando la dirección; cifra médica inventada etiquetada «opinión» queda bloqueada) | local | ✅ 5/5 |
| Fallo real encontrado por esas pruebas: «elimina el 90 por ciento de las toxinas del hígado» se aprobaba como opinión → `ClaimGuard` reconoce «por ciento», días/kilos/vasos y efectos seguros sobre la salud | local | ✅ corregido |
| `StagedScriptTest` (respuestas REALES de Qwen; ahora con la llamada de remates de humor) | local | ✅ |
| Regresión completa app + `narrative-jvm` | local | ✅ |
| `tools/gemini-proxy/worker.js` sintaxis (`node --check`) | local | ✅ (sin desplegar desde aquí) |
| Chatterbox original PyTorch, misma frase/voz/semilla, exaggeration 0,25–2,0 vs semillas 8–10 | PC | efecto de exaggeration ≤ variación por semilla (tabla en `docs/HIBRIDO.md`) |
| Gemini real (guion y TTS) | — | ⏳ no ejecutado: requiere tu clave; no se guarda en el entorno |
| Teléfono | — | ⏳ pendiente |

## Sistema narrativo (2026-12-10)

| Verificación | Dónde | Resultado |
|---|---|---|
| `StoryDirectionTest` (misma idea en 6 categorías → ≥ 4 formatos y ≥ 5 arcos de voz distintos; hipotéticos con 1 pregunta y momentos en orden; variedad en lote; QC de preguntas, repeticiones, cliché, revelación prematura, humor explicado, cifras; marcas de tiempo corregidas sin modelo; la reparación sólo toca lo marcado; énfasis tomado del texto; cambio visual sincronizado; `PLAN`/`rol`/`VOZ` compilan y validan) | local | ✅ 9/9 |
| `StagedScriptTest` adaptado (las respuestas REALES anteriores de Qwen siguen compilando) | local | ✅ |
| Regresión completa app + `narrative-jvm` | local | ✅ 139/139 |
| `lintDebug` · `assembleRelease` · `assembleDiagnostic` · `verify-apk.sh` | local | ✅ release 69 511 483 bytes · diagnóstico 117 429 367 bytes |
| Qwen2.5-1.5B real: «Un hombre que no puede dejar de estornudar» en humor, terror, curiosidad, educativo e historia | PC | ✅ 5 formatos distintos (situación cómica, misterio, explicación científica ×2, giro inesperado) con arcos de voz distintos · ❌ inventa fisiología en divulgación (se avisa siempre) · ⚠️ humor flojo |
| Qwen real: 5 ideas hipotéticas | PC | ronda 2: ❌ copiaba el ejemplo «nunca dormir» en 3 ideas (detectado por el QC) → ejemplos nuevos + borrador sin ejemplo → ronda 3–4: ✅ temas propios, 1 pregunta, momentos en orden; 2 líneas copiadas en 1 de 5 (señaladas) |
| Coste de la IA por guion | PC | 2–4 llamadas · ≈ 360–420 tokens de entrada y 120–230 de salida por llamada · 7–25 s por llamada en PC |
| Chatterbox: misma frase con 8 intenciones (exaggeration/cfg reales) | PC | duración 6,2–7,0 s, tono medio 218–242 Hz; con ajustes neutros y otra semilla 5,8–6,2 s y 214–242 Hz → **diferencias del orden de la semilla: no demostrado** |
| Gemini con intenciones | — | ⏳ no probado (sin clave en el entorno); falta escucharlo en el teléfono |
| Interpretación emocional percibida | teléfono | ⏳ pendiente de escucha del usuario |

## Chatterbox en el teléfono — fallo físico y corrección

Informe del usuario (2303ERA42L, Android 15): «No se pudo cargar Chatterbox: ExceptionInInitializerError» y
después «k6.f».

| Verificación | Dónde | Resultado |
|---|---|---|
| Retrace con `mapping.txt` de la release | local | `k6.f` = `com.viralstudio.ai.voice.chatterbox.CbTokenizer` |
| Causa | — | Su inicializador estático hacía `Pattern.compile(…, Pattern.UNICODE_CHARACTER_CLASS)`. Android no admite ese indicador, así que la clase falló al inicializarse y el segundo intento dio `NoClassDefFoundError`. Las 4 sesiones ONNX ya se habían creado: ONNX Runtime funcionaba |
| Auditoría nativa (`readelf` NEEDED) | local | ✅ sin `libc++_shared.so` (todo enlaza libc++ estática) · ORT sólo usa libs del sistema · sin conflicto con LiteRT-LM · alineación de 16 KiB correcta |
| Tokenizador sin regex: mismos ids que el original (7 frases + autoprueba) y prueba que prohíbe `UNICODE_CHARACTER_CLASS`/`Pattern.compile` en el motor | local | ✅ |
| Regresión completa app + `narrative-jvm` | local | ✅ 128/128 |
| `lintDebug` · `assembleRelease` · `assembleDiagnostic` + `verify-apk.sh` | local | ✅ release 69 396 795 bytes · diagnóstico sin ofuscar 117 183 607 bytes · mismo `applicationId`, `versionCode` y certificado (se instala encima sin perder datos) |
| Motor Kotlin con el tokenizador nuevo y el paquete de CI, frase de prueba de la app | PC, 4 hilos | ✅ es_m1 6,6 s de audio · es_mx_f1 7,2 s · Whisper transcribe la frase completa en las dos |
| Prueba por etapas en el 2303ERA42L (commit d8990e7) | teléfono | ✅ A bibliotecas 0,01 s · B ORT 1.32.0 · C 9 archivos íntegros 1,5 s · D tokenizador 37 ids idénticos · E 4 modelos 8,9 s · F 2 voces · ❌ **G: el proceso murió sin excepción Java** (fallo nativo o cierre por el sistema, sin dato de cuál) |
| Memoria nativa de ORT con el paquete (PC, 6 hilos, Python ORT 1.32) | PC | pico ≈ 1,44 GB (4 sesiones ≈ 1,0 GB + caché KV + decodificador); sin arena 1,44 GB; sin preempaquetado 1,42 GB (sin mejora demostrable) · JVM+ORT con el motor Kotlin: 1,8 GB |
| Lectura del motivo de cierre (ApplicationExitInfo) y del tombstone nativo: `TombstoneTest` | local | ✅ 2/2 |
| Regresión completa app + `narrative-jvm` | local | ✅ 130/130 · lint, release y diagnóstico verificados |
| Motivo del cierre anterior (registro de Android) | teléfono | **MEMORIA BAJA**: Android cerró la app con PSS 1592 MB (RAM libre al empezar: 2,7 GB) |
| **Prueba por etapas A–I en el 2303ERA42L (commit 1d8a68c)** | teléfono | ✅ **Chatterbox LATAM sin Internet generó y reprodujo 7,3 s de audio** (es_mx_f1). Carga 8,9 s · LM 184 tokens en 34,8 s (5,3 tok/s) · decodificador 10 pasos 164,6 s · total 208 s (≈ 28 × tiempo real) · temperatura MODERADO |
| Calidad percibida en el teléfono | usuario | ⚠️ «suena un poco robótica» |
| Efecto de int8 en el decodificador, mismos tokens y mismo ruido, frente a ONNX fp32 | PC | |Δ log-mel| medio 0,058 (estimador 0,053, codificador 0,014); dos semillas de ruido en fp32 difieren 0,438 → int8 cambia el audio 8 veces menos que la variación normal: no explica el tono robótico |
| 6 pasos frente a 10 | PC | |Δ| 0,083 (muy por debajo de 0,438) · estimador −40 % de tiempo |

## Fase 1 en el teléfono (informado por el usuario, 2303ERA42L)
✅ Exportación 1080×1920 · 30 FPS · 12 s · 360/360 frames verificados · render 52,6 s ·
≈17,7 MB · vista previa correcta.

## Voz — etapa C: Chatterbox LATAM

| Verificación | Dónde | Resultado |
|---|---|---|
| Modelo oficial LATAM en PyTorch fp32 (referencia), frase de 12,3 s | PC x86, 4 hilos | ✅ carga 8,6 s · síntesis 43,6 s (RTF 3,6) · pico 7,4 GB |
| Transformador reescrito con caché KV vs. original | PC | ✅ diferencia máxima 3·10⁻⁵ (prellenado y paso a paso) |
| ONNX Runtime: LM fp32 / int8 (paso con caché de 240) | PC, 4 hilos | 17 / 38 tok/s (25 tok/s = tiempo real); int8 515 MB |
| Transcripción automática (Whisper small) de PyTorch, ONNX fp32, ONNX int8, 10/6/4 pasos, referencia recortada y voz masculina | PC | ✅ frase completa reconocida en todas (diferencias menores, p. ej. «una» por «unas») |
| Motor Kotlin de la app (`tools/voice-probe`) con el paquete real | PC, 4 hilos | ✅ carga 2,4 s · 314 tokens a 30,8 tok/s · decodificador 16,3 s · 12,5 s de audio · transcripción completa |
| `ChatterboxTokenizerTest`: ids idénticos al tokenizador original en 7 frases (acentos, ñ, ¿¡, «», etiquetas [laughter]) · muestreo · float16 · manifiesto | local | ✅ 3/3 |
| Regresión completa app + `narrative-jvm` | local | ✅ 127/127 |
| `lintDebug` · `assembleRelease` + `verify-apk.sh` | local | ✅ 0 errores · 69 364 027 bytes (ONNX Runtime arm64 +36 MB) · `libonnxruntime.so` alineada a 16 KiB |
| Paquete generado en GitHub Actions desde pesos fijados (`voice-package.yml`) y prueba con el motor Kotlin | CI (AMD EPYC, 2 hilos) | ✅ 3 semillas: 7,1 / 7,0 / 8,2 s, mismos tokens que en el PC Intel; 20 tok/s; decodificador 35–41 s. Publicado en la pre-release `voz-chatterbox-latam-v1` |
| Primera versión (int8 sin `reduce_range`) en el runner | CI | ❌ frase de ≈ 7 s salió de 14,7 s → corregido con `reduce_range` + reintento en la app |
| Naturalidad de la voz | — | ⛔ Sólo escuchando (muestras enviadas al usuario) |
| **Importación, velocidad, memoria y temperatura en el 2303ERA42L** | — | ⛔ **Pendiente de la prueba física** |

## Voz profesional — etapas A, B y D

| Verificación | Dónde | Resultado |
|---|---|---|
| `VoicePipelineTest` (director, texto Gemini, posproceso, limitador, pausas, división de narración importada, petición/respuesta/errores/voces de Gemini, caché) | local | ✅ 12/12 |
| Regresión completa app + `narrative-jvm` | local | ✅ 124/124 |
| `lintDebug` · `assembleRelease` + `verify-apk.sh` | local | ✅ 0 errores (49 avisos) · 32 741 477 bytes · OK (INTERNET permitido, sin tráfico en claro) |
| Proxy `tools/gemini-proxy/worker.js` con Gemini simulado en node (token inválido / válido / modelo no permitido / ruta no permitida / voces) | local | ✅ 401 · 200 · 400 · 404 · 200 |
| Llamada real a Gemini TTS | — | ⛔ No probada: aquí no hay clave (y no debe haberla). **Pendiente en el teléfono** |
| Calidad y naturalidad de cualquier voz | — | ⛔ Sólo se puede juzgar escuchando en el teléfono |
| Chatterbox LATAM en Android | — | ⛔ Etapa C en curso; el motor aparece como «No instalado» |

## Etapa 5.2 — velocidad de la IA local en el teléfono

| Verificación | Dónde | Resultado |
|---|---|---|
| «Probar solo el guion» con Qwen2.5-1.5B q8 (idea «Qué pasa si duras 24 horas sin dormir») | teléfono (usuario) | ✅ guion válido, 5 escenas compiladas · pico PSS 2070 MB · mínimo libre 2448/7707 MB |
| Velocidad en ese teléfono | teléfono (usuario) | ❌ 13,4 min: generación 2,1 → 0,8 tok/s; lectura 14–21 tok/s |
| Hilos de CPU en PC x86 de 4 núcleos (generación / lectura, tok/s) | `tools/llm-probe` modo `speed` | 1 hilo 5,2/31 · 2 hilos 10,1/84 · 4 hilos 15,1/157 · automático 14,0/146 |
| Nuevo prompt (frases afirmativas) con el modelo real, 3 ideas | PC | ✅ 3/3 válidos, 6 escenas cada uno; narración en lugar de preguntas |
| Pruebas app (regresión completa) | local | ✅ 95/95 |
| `lintDebug` · `assembleRelease` + `verify-apk.sh` | local | ✅ 0 errores (35 avisos) · 32 643 141 bytes · OK |
| Firma estable en CI: el run de `996d8ba` no guardaba la clave (Gradle no la creaba en `~/.android/debug.keystore` del runner: «Path Validation Error»); ahora la crea el propio workflow y Gradle firma con ella | GitHub Actions | ✅ «Cache saved with key: android-debug-keystore-v2-publish» (certificado `d9d738809bdb4531…`) |
| **Velocidad con pantalla encendida + *wake lock* y video completo en el teléfono** | — | ⛔ **Pendiente de la prueba física del usuario** |

## Etapa 5.1 — fallo «El guion no contiene escenas utilizables»

| Verificación | Dónde | Resultado |
|---|---|---|
| Error informado en el teléfono (2303ERA42L, Qwen2.5-1.5B q8 `.litertlm`) | teléfono (usuario) | ❌ → causa encontrada |
| Reproducción con el MISMO archivo del modelo y LiteRT-LM 0.20.1 (JVM) en PC | `tools/llm-probe` | ✅ reproducido: con la regex la respuesta es `TITULO:` (5 tokens); sin ella, guion completo |
| Plantilla de chat del `.litertlm` (ChatML de Qwen, fin `<|im_end|>`) | inspección del archivo | ✅ correcta |
| Generación por etapas con el modelo real (versión final) | PC, CPU x86 | ✅ 2/2 narrativas (6 escenas) y 2/2 médicas (5 escenas); 2–3 llamadas; 16–19 tok/s; 25–50 s por guion; pico ≈ 2,2 GB |
| Proyecto narrativo generado por Qwen renderizado (hoja de contactos Java2D) | PC | ✅ escenas reales con lugar, personaje, acción y subtítulos |
| Pruebas nuevas `StagedScriptTest` (respuestas REALES de Qwen + vacías, truncadas, JSON, markdown, parciales, ids inexistentes, escenas sin recursos, narrativo 2D, médico 3D, tamaño del prompt) | local | ✅ 13/13 |
| Pruebas app (regresión completa) | local | ✅ 95/95 |
| Pruebas `:narrative-jvm` | local | ✅ 17/17 (la de hoja externa sólo actúa con `NARRATIVE_PREVIEW_FILE`) |
| `lintDebug` · `assembleRelease` + `verify-apk.sh` · shaders · proyectos | local | ✅ 0 errores (33 avisos) · 32 626 757 bytes · OK · OK |
| **Guion → video completo en el teléfono, velocidad y memoria reales** | — | ⛔ **Pendiente de la prueba física del usuario** |

## Fase 3, etapa 5 (Fábrica) — resumen

| Verificación | Dónde | Resultado |
|---|---|---|
| Pruebas app (JVM + Robolectric), incluidas 5 nuevas de la Fábrica | local | ✅ 83/83 |
| Pruebas `:narrative-jvm` (regresión) | local | ✅ 16/16 |
| Lote: validación de la petición, reparto de ideas, guardado/carga, «reintentar fallidos» sin repetir la IA | local | ✅ |
| ETA: sin datos medidos no se muestra; con datos se calcula con los fps y tiempos reales | local | ✅ |
| Ideas automáticas: análisis de la respuesta, sin duplicados (modelo de prueba sólo en pruebas) | local | ✅ |
| Servicio de fábrica **sin modelo instalado**: cada video falla con «No hay modelo de IA instalado…», el lote termina y el diagnóstico lo recoge (no se simula nada) | local (Robolectric) | ✅ |
| `lintDebug` | local | ✅ 0 errores (33 avisos) |
| `assembleRelease` + `verify-apk.sh` | local | ✅ 32 593 989 bytes |
| Shaders (glslang) y proyectos contra el esquema | local | ✅ |
| CI de la etapa 4 (`bede54a`): compilación y pruebas del run de la PR | GitHub Actions | ✅ (el run de push se canceló al subir la etapa 5) |
| Primera prueba en el teléfono (usuario): la pantalla «Modelo de IA» dejaba «Importar» y «Probar modelo» tapados por la barra inferior → corregido (se respeta el margen de la barra y los botones van arriba) | teléfono | 🔧 corregido, pendiente de reconfirmar |
| **Idea → MP4 completo en el teléfono (IA local, voz, subtítulos, render, AAC)** | — | ⛔ **No probado**: no hay emulador en este entorno |

## Fase 3 (etapas 1–4) — resumen

| Verificación | Dónde | Resultado |
|---|---|---|
| Pruebas app (JVM + Robolectric) | local | ✅ 78/78 |
| Pruebas módulo JVM `:narrative-jvm` (motor narrativo, audio, subtítulos, compilador de guiones) | local | ✅ 16/16 |
| Compilador narrativo con salida «ruidosa» (charla, erratas, recursos inexistentes) → proyecto válido + avisos | local | ✅ |
| Compilador médico: tema sin fuentes rechazado; frases con cifras no verificadas eliminadas; proyecto resuelto y validado | local | ✅ |
| Reintento del generador con errores (modelo de prueba con respuestas fijas, sólo en pruebas) | local | ✅ |
| Guiones de ejemplo y proyecto médico compilado renderizados (Java2D / WebGL2) y revisados a ojo | local | ✅ |
| `lintDebug` | local | ✅ 0 errores (30 avisos) |
| `assembleRelease` + `verify-apk.sh` (16 KiB, sin INTERNET ni permisos extra) | local | ✅ 32 318 585 bytes |
| Shaders (glslang) y proyectos contra el esquema | local | ✅ |
| CI de la etapa 3 (`beeef4a`) | GitHub Actions | ✅ |
| **IA local (carga del modelo, velocidad, RAM, calidad de guiones)** | — | ⛔ **No probado**: requiere el teléfono y un modelo `.litertlm` |
| **TTS real, pista AAC, subtítulos sobre GL y render médico/narrativo en Android** | — | ⛔ **No probado en el teléfono** |

## Fase 2 — resumen

| Verificación | Dónde | Resultado |
|---|---|---|
| Pruebas JVM + Robolectric | local (CI al subir) | ✅ 70/70 |
| `ProjectEngineTest` (11), `CharacterAssetsTest` (4), `ShapesTest` (2), `GeneratorAndLoaderTest` (8), `SchemaExportTest` (1), `ProjectHarnessExportTest` (1) | local | ✅ nuevas en fase 2 |
| Pruebas de la fase 1 (Timeline, Mat4, Geometry, EarthCinematicSkill, SkillContract, ExportService, PreviewData) | local | ✅ sin regresiones (43/43) |
| Esquema JSON generado desde el código = archivo de la Skill | local | ✅ |
| Demos de la app y ejemplos de la Skill contra el esquema (`validate-projects.py`, jsonschema) | local y CI | ✅ 4 + 4 |
| Shaders v1 + v2 con glslang (GLSL ES 3.00) | local y CI | ✅ |
| Render WebGL2 de las 4 demos con los shaders v2 reales (frames evaluados por el motor Kotlin) | local y CI | ✅ sin errores GL; revisado a ojo en hojas de contactos |
| `lintDebug` | local | ✅ 0 errores |
| `assembleDebug` / `assembleRelease` | local | ✅ |
| **Renderer GLES v2 en Android** (vista previa y exportación de proyectos) | — | ⛔ **No ejecutado**: requiere el teléfono |
| Importación de archivos (SAF), rasterizado de textos con `StaticLayout`, MSAA/sombras en la GPU Mali, control térmico, memoria y tiempos reales | — | ⏳ **Pendiente de prueba física** |

CI de la fase 2 (commit `b49892b`): [push 48202016744](https://github.com/Ruizcan/viral-studio-ai/actions/runs/48202016744)
✅ todos los pasos (shaders, esquema, 70 pruebas, lint, APK, verificación, renders v1 y v2).
Releases: [`v0.1.0-fase1`](https://github.com/Ruizcan/viral-studio-ai/releases/tag/v0.1.0-fase1)
conserva los binarios exactos probados en el teléfono (release 2 514 300 bytes, SHA256
comprobado) y [`apk-dev`](https://github.com/Ruizcan/viral-studio-ai/releases/tag/apk-dev)
contiene la fase 2 (`ViralStudioAI-release.apk`, 3 154 613 bytes).

Qué cubren las pruebas nuevas: carga y validación de proyectos (errores con ruta JSON),
determinismo por frame, cámaras/keyframes/easings, secuencias anidadas y transiciones,
duraciones 15/30/60/90 s, catálogo completo de la biblioteca, modelos GLB con esqueleto y
clips, el generador por plantillas (proyecto válido y declarado como no IA), el LLM local
declarado no disponible, el paquete para asistente externo y el preprocesador de shaders
(idéntico al de `validate-shaders.sh`).

Limitación: el arnés WebGL2 usa los mismos shaders y datos, pero no es el código
`ProjectRenderer` de Android (Kotlin + GLES). Su ejecución real sólo se puede comprobar en el
dispositivo.

## Cómo probar la fase 2 en el teléfono
1. Instalar la APK de `apk-dev` (o del artefacto de Actions) sobre la anterior.
2. Pestaña **Proyectos** → abrir cada demo: la vista previa debe animarse; mover el
   deslizador de frame y saltar entre escenas.
3. **Exportar** cada demo en calidad *Medio*; anotar la línea de tiempos (eval/GPU/swap/
   codificador y espera térmica) que aparece en el resultado. Repetir una en *Bajo* y *Alto*.
4. Crear un borrador desde una idea, editar textos, guardar, exportar y compartir el JSON.
5. Pestaña **Recursos**: importar un `.glb` y una imagen; usar "Ver".
6. Lote de 3 videos con la pantalla apagada; comprobar temperatura y que no se cierre.
7. Si algo falla: copiar el mensaje de error de la app y, si es posible,
   `adb logcat -s ExportService`.

---

# Fase 1 y revisión de la PR #1 (histórico)

Última actualización: 2026-12-08 (revisión de la PR #1).
Entorno local: Claude Code Cloud (Linux x86_64, 4 CPU, sin GPU, **sin KVM → sin emulador**),
JDK 21 (bytecode 17), AGP 8.13.2, Gradle 8.14.3, compileSdk 36, targetSdk 35.

## Resumen

| Verificación | Dónde | Resultado |
|---|---|---|
| Pruebas JVM + Robolectric (Android 15, API 35) | local y CI | ✅ 43/43 |
| `lintDebug` | local y CI | ✅ 0 errores · 18 avisos no bloqueantes (ver abajo) |
| `assembleDebug` / `assembleRelease` (R8) | local y CI | ✅ |
| `scripts/verify-apk.sh` (firma v2/v3, zipalign 16 KiB, minSdk 29, targetSdk 35, permisos, tipo FGS `mediaProcessing\|dataSync`, sin `INTERNET`, librería nativa alineada a 16 KiB, clases de serialización conservadas por R8) | local y CI | ✅ debug y release |
| `scripts/validate-shaders.sh` (glslang, GLSL ES 3.00) | local y CI | ✅ 14/14 |
| Render WebGL2 headless de los 360 frames con los shaders reales | local y CI | ✅ sin errores GL (`docs/preview-earth-cinematic.mp4`) |
| Orientación del respaldo horizontal + rotación (`rotation-check.js`) | local y CI | ✅ |
| Ejecución de la app en Android (GLES real, MediaCodec, MediaStore, notificaciones) | — | ⛔ **No ejecutada**: no hay emulador (sin KVM) ni dispositivo |
| Exportación MP4 en el 2303ERA42L | — | ⏳ **Pendiente** de la prueba en el teléfono |

CI de esta revisión (commit `6f51a41`): [push 48133084291](https://github.com/Ruizcan/viral-studio-ai/actions/runs/48133084291)
y [pull_request 48133102012](https://github.com/Ruizcan/viral-studio-ai/actions/runs/48133102012): todos los pasos ✅,
pre-release [`apk-dev`](https://github.com/Ruizcan/viral-studio-ai/releases/tag/apk-dev) publicada con
`ViralStudioAI-release.apk` (2 514 300 bytes) y `ViralStudioAI-debug.apk`. Única anotación: aviso de
GitHub de que `actions/upload-artifact@v5` aún declara Node 20 (se ejecuta en Node 24 sin problemas).

## Detalle de pruebas automáticas

- `TimelineTest` (13): `interpolate`, easings, Bézier (incl. CSS `ease(0.5)=0.8024`), `spring`
  sub/sobreamortiguado, `Sequence`, `SeededRandom`, `VideoConfig`.
- `Mat4Test` (5): matrices de vista/proyección/rotación.
- `GeometryTest` (5): esfera con todas las caras hacia fuera (necesario para el *culling*),
  estrellas, partículas, determinismo.
- `EarthCinematicSkillTest` (9): escenas válidas para 40 semillas × 4 duraciones, JSON, planeta
  siempre en cuadro, cámara fuera de la atmósfera, amanecer orbital, tiempos de título/anillo.
- `SkillContractTest` (2): contrato genérico para toda Skill registrada y una Skill nueva
  escrita sólo con la API declarativa (prueba de extensibilidad).
- `ExportServiceTest` (8, Robolectric API 35):
  - arranca en primer plano con tipo `FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING`;
  - sin codificador H.264 termina en `Failed` con un mensaje real (no simula éxito);
  - una petición inválida también llama a `startForeground()` y se detiene;
  - la acción Cancelar y `onTimeout()` de Android 15 cancelan y detienen el servicio;
  - selección de codificador: prefiere hardware, usa horizontal + rotación si el vertical no
    está soportado y da un error con la lista de codificadores si ninguno sirve.
- `PreviewDataExportTest` (1): datos para el arnés WebGL2.

Robolectric simula el framework Android, pero **no** ejecuta OpenGL ES ni codifica video:
estas pruebas validan el ciclo de vida y la lógica, no el MP4 final.

## Avisos de lint (no bloqueantes)
Dependencias con versiones más nuevas (se mantienen las estables probadas), orientación
vertical fija (intencionado para video 9:16), `targetSdk` 35 (Android 15, requisito),
`allowBackup` sin reglas de extracción, carpeta `mipmap-anydpi-v26`, sugerencias KTX y de plurales.

## Problemas encontrados y corregidos en la revisión
1. `ExportService` no llamaba a `startForeground()` si la petición era inválida o había una
   exportación en curso → posible `ForegroundServiceDidNotStartInTimeException`. Corregido.
2. Faltaba `onTimeout()` para el límite de 6 h de los servicios `mediaProcessing`/`dataSync`
   en Android 15. Añadido.
3. Si el codificador no admitía 1080×1920 vertical, la exportación fallaba. Añadido respaldo
   1920×1080 + rotación 90°, con la orientación verificada en WebGL.
4. La `Surface` de entrada del codificador no se liberaba. Corregido.
5. El EGL sólo probaba configuraciones con alfa: añadidas alternativas sin alfa / depth 16.
6. La verificación del MP4 mostraba el tamaño pedido, no el leído: ahora informa ancho, alto,
   rotación, duración y número de frames leídos del archivo.
7. La vista previa competía con la exportación por la GPU: ahora se congela mientras se exporta.
8. Duración: el deslizador truncaba (p. ej. 11,99 → 11): ahora redondea.
9. Compartir: se añade `ClipData` explícito para conceder lectura a la app de destino.
10. CI: acciones actualizadas a Node 24, verificación de APK, firma de desarrollo estable
    (caché) y pre-release `apk-dev` con el `.apk` descargable directamente.
11. Robolectric: el runtime de Android (~200 MB) recibía 429 de Maven Central; se descarga
    desde el espejo de Google y se usa en modo offline.

## Cómo probar en el teléfono (lo que falta por verificar)
1. Instalar `ViralStudioAI-release.apk` (Releases → `apk-dev`, o artefacto de Actions).
   Android pedirá permitir instalar apps de origen desconocido para el navegador o gestor de archivos.
2. Abrir la app → pestaña **Estudio**:
   - la vista previa debe animarse (planeta girando, estrellas, títulos);
   - la línea de la tarjeta *Exportación MP4* indica el codificador y si es vertical nativo o con rotación.
3. Pulsar **Generar y exportar MP4** con 1 video de 12 s. Aceptar el permiso de notificaciones.
   - Debe avanzar la barra (frame x/360) y aparecer la notificación con progreso.
   - Al terminar: "360/360 frames verificados en el MP4 · 12.0 s · 1080×1920".
4. **Reproducir** el video; comprobar que está vertical, fluido y que se ve la Tierra.
5. Repetir con la pantalla apagada y con un lote de 3 videos; probar **Cancelar**.
6. Pestaña **Biblioteca**: ver, compartir con TikTok y eliminar.
7. Si algo falla, anotar el mensaje de error que muestra la app (son errores reales del
   dispositivo, p. ej. el nombre del codificador) y, si es posible, `adb logcat -s ExportService`.
