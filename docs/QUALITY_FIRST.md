# QUALITY FIRST — auditoría del estado real (2026-12-11)

Objetivo de la fase: que el **video final** sea publicable en TikTok sin retoques. Esta auditoría
separa lo que existe de lo que de verdad llega al video que fabrica la app, y de lo que se ha
comprobado en el Xiaomi 2303ERA42L (Android 15, 8 GB).

## Leyenda

| Estado | Significa |
|---|---|
| **Implementado** | El código existe y compila. |
| **Integrado** | Lo usa el flujo automático **Crear › Generar** (Fábrica: idea → guion → voz → render → MP4). |
| **Servidor** | Probado en PC/CI (pruebas JVM, Robolectric, render WebGL2 sin pantalla, Python). |
| **Android** | Probado físicamente en el teléfono del usuario, con el resultado anotado. |
| **Experimental** | Existe, pero sólo se llega a mano (pegando JSON, pantallas de herramientas) o está marcado como experimental. |

## 1. El hallazgo principal: hay tres motores de video y la Fábrica sólo usa dos

| Motor | Qué dibuja | ¿Lo usa la Fábrica? | Cómo se llega hoy |
|---|---|---|---|
| **Narrativo 2D/2.5D** (`narrative/*`, `NarrativeRenderer`, `ProductionRenderer`) | Personajes vectoriales, decorados, utilería, subtítulos | ✅ tipo «narrativo» | Crear › Generar · Producción creativa (CreativeDirector) |
| **Médico 3D v2** (`engine/project/*`, `ProjectRenderer`, GLES 3) | Anatomía 3D, cámaras, partículas | ✅ tipo «medico» | Crear › Generar (tipo médico) |
| **Composición 3D** (`engine/compose/*`: ciudad, vehículos, motion graphics, `SoundPlan`) | Lo mejor que tiene la app: la demo **V2 tráfico** | ❌ **No** | Biblioteca › Proyectos › abrir una composición, o pegar el JSON / plan del director (experimental) |

Consecuencia: **el motor con mejor calidad visual (V2: ciudad, coches con ruedas que giran,
cámaras, gráficos `ruta`/`ondas`/`distancia`, diseño sonoro sincronizado) no lo alcanza ninguna
idea escrita por el usuario**. Las composiciones tampoco pasan por Chatterbox ni Gemini TTS:
usan una narración WAV ya grabada (`trafico-mapa.wav`) o importada. Unificar esto es el primer
trabajo de calidad real.

## 2. Matriz por componente

| Componente | Impl. | Integrado | Servidor | Android | Notas |
|---|---|---|---|---|---|
| Guionista Qwen local (LiteRT-LM) | ✅ | ✅ | ✅ PC 16–19 tok/s | ✅ funciona · ❌ **lento**: 13,4 min por guion (0,8–2,1 tok/s), pico 2,07 GB | Calidad de 1,5 B limitada; el storyboard lo arma el código. |
| Guionista Gemini (texto) | ✅ | ✅ | ✅ con respuestas simuladas en pruebas | ❌ sin probar: 429 desde la primera solicitud | Diagnóstico de cuota completo ya en la app. |
| Director narrativo, calidad del guion, afirmaciones, humor | ✅ | ✅ | ✅ | — | Gancho «¿Qué pasaría si…?» **no** se exige hoy (pedido en el punto 3). |
| Producción creativa (guion actuado + storyboard por planos) | ✅ | ⚠️ parcial | ✅ | ⏳ | Desde «Producción creativa»; genera un proyecto narrativo. |
| Voz Chatterbox LATAM (ONNX, 812 MB) | ✅ | ✅ | ✅ | ✅ genera audio · ❌ **≈ 28 × tiempo real** (7,3 s de audio en 208 s) · «suena un poco robótica» | Un video de 30 s ≈ 14 min sólo de voz. |
| Voz Gemini TTS | ✅ | ✅ | ✅ con respuestas simuladas en pruebas | ⏳ | Sin clave en el servidor (correcto). |
| Android TTS / audio importado | ✅ | ✅ | ✅ | ⏳ | Nunca sustituye en silencio. |
| Motor narrativo 2D/2.5D | ✅ | ✅ | ✅ hojas de contactos, video de referencia | ⏳ | Estética plana; es el que ve el usuario en «narrativo». |
| Motor médico 3D (GLES 3) | ✅ | ✅ | ✅ WebGL2 sin pantalla | ✅ Fase 1 (Tierra, 12 s, 360/360 frames en 52,6 s) · ⏳ anatomía | |
| Motor de composición (ciudad, vehículos, cámaras) | ✅ | ❌ | ✅ | ⏳ | Ver §1. |
| Motion graphics (ruta, ondas, distancia, contadores, etiquetas) | ✅ | ❌ (sólo composición) | ✅ | ⏳ | |
| Subtítulos dinámicos | ✅ | ✅ | ✅ | ⏳ | |
| Diseño sonoro de composiciones (`SoundPlan`) | ✅ | ❌ | ✅ −18,3 LUFS, 0 s de silencio final | ⏳ | |
| Música/efectos del motor narrativo (`SoundDesign`) | ✅ | ✅ | ✅ | ⏳ | |
| Exportación MP4 1080×1920@30 + AAC | ✅ | ✅ | ✅ | ✅ Fase 1 · ⏳ V2 y producciones | |
| QC de fotogramas (`VideoQc`, `PixelQc`, `MotionQc`) | ✅ | ✅ (sólo informa) | ✅ | ⏳ | No bloquea ni corrige; no detecta oclusiones, textos ilegibles ni objetos cortados. |
| Fábrica por lotes (10 videos, pausa por cuota, reanudar) | ✅ | ✅ | ✅ Robolectric | ⏳ | |
| Importación de guion completo (narración + storyboard + sonido) | ⚠️ | ❌ | — | — | Hoy: pegar un guion simple (la app arma el storyboard) o un JSON de composición/proyecto. Falta el formato profesional del punto 10. |
| Director creativo → composición (`DirectorPlan`) | ✅ | ❌ | ✅ | — | **Experimental**: sólo pegando el plan. |
| Estudio de escenas (Skills v1, Tierra) | ✅ | ❌ (pantalla propia) | ✅ | ✅ Fase 1 | |
| Asistente de pruebas físicas | ✅ nuevo | — | ✅ Robolectric (composición, mezcla, omisiones) | ⏳ | §3. |

## 3. Asistente de pruebas (nuevo)

Inicio › Herramientas › **Asistente de pruebas** (también en Configuración › Diagnóstico).
Diez pruebas independientes, cada una con el **mismo código que la producción**:

| Prueba | Qué hace | Entrada |
|---|---|---|
| Guionista Qwen | Carga el modelo instalado y escribe un guion hipotético de 20 s; comprueba el gancho «¿Qué pasaría si…?» | modelo `.litertlm` ya importado |
| Guionista Gemini | Un guion de 20 s en una sola solicitud | tu clave (1 solicitud, sólo si la pulsas) |
| Chatterbox LATAM | Carga el paquete y narra una frase sin caché; mide el tiempo respecto al tiempo real, el pico y el RMS; se puede escuchar | paquete ya instalado |
| Gemini TTS | Igual, con tu clave | 1 solicitud, sólo si la pulsas |
| Motor narrativo | «El humano sin teléfono» → proyecto → 2 s renderizados a 1080×1920 → QC de fotogramas | incluido |
| Motor de composición | Compila todas las composiciones incluidas | incluido |
| OpenGL ES 3D | 3 s de anatomía 3D con el codificador del teléfono | incluido |
| Motion graphics | 3 s de la V2 con gráficos y subtítulos | incluido |
| Mezcla de audio | Voz + música + ambiente + efectos de la V2: picos, recortes, silencios, duración frente al video; se puede escuchar | incluido |
| Exportación MP4 | La V2 completa por el servicio real de exportación, guardada en la galería | incluido |

Cada resultado guarda: estado (OK / AVISO / FALLO / OMITIDA), tiempo, **pico de memoria del
proceso (PSS)**, RAM libre mínima, estado térmico y **temperatura de la batería** antes y
después, detalles y error técnico. «Copiar informe» junta todo en un texto para pegarlo en el chat.
Si falta un modelo, la prueba queda **OMITIDA** con el motivo: nunca descarga nada.

## 4. Plan de calidad (en el orden pedido)

1. **Consolidar** (esta entrega): auditoría + asistente de pruebas → APK → tus resultados físicos.
2. **Un video excelente de principio a fin**: llevar el motor de composición a la Fábrica (la
   IA escribe un plan declarativo validado → composición → voz real → mezcla → MP4), empezando
   por «Cómo detecta Google Maps un atasco» (prueba B), que ya tiene la base V2. Gancho
   hipotético obligatorio, importación de guion profesional y QC que bloquee lo corregible.
3. **Otros formatos**: A, C, D y E con los mismos componentes; después, dos ideas nuevas.
4. **Lotes**: optimizar tiempos (la voz local y Qwen son hoy el cuello de botella medido).

Lo que no se declara: calidad profesional, rendimiento verificado ni audio aprobado hasta que el
asistente y tu revisión en el teléfono lo confirmen.
