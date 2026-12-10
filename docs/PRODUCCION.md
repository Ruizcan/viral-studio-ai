# Producción audiovisual por planos

Este sistema produce videos con dirección creativa completa: guion actuado, storyboard plano a plano, composición, cámara, sonido y crítica antes del render. Todo funciona sin conexión, salvo Gemini, que es opcional.

## Flujo

```
idea
 └─ CreativeDirector ── elige el formato (una de 15 skills) y explica por qué
     └─ IA (Qwen local o Gemini) ── concepto + guion con [etiquetas] + storyboard (JSON)
         └─ ShotComposer ── construye cada plano con operaciones validadas del motor
             └─ CreativeCritic ── aprueba o rechaza con una lista de problemas concretos
                 ├─ rechazada → UNA corrección de la IA con esa lista → si sigue mal, no se renderiza
                 └─ aprobada  → voz por línea → duración real → render 1080×1920@30 + mezcla
```

- **La IA no escribe código ni coordenadas.** Escribe lo que sabe describir: el lugar, quién aparece, qué hace, qué objetos se ven, el tipo de plano y el momento clave.
- **El compositor sólo combina piezas que ya existen:**
  - escenarios de `Stages`;
  - acciones de `Actions`;
  - objetos de `CompProps`/`Props`;
  - cámaras de `CameraType`;
  - capas: rótulo, REC, cronómetro, franjas, destello, notificación, lupa, título.

  Si la IA pide algo que el motor no sabe dibujar, no se inventa: se informa y el crítico bloquea.

## Piezas

| Pieza | Archivo | Qué hace |
|---|---|---|
| Actuación | `narrative/comp/Acting.kt` | Separa las etiquetas (`[whispers]`, `[dramatic pause]`, `[deadpan]`…) del texto: nunca se leen. Las pausas se convierten en silencio real. Cada motor recibe sólo lo que sabe interpretar (ver abajo). |
| Producción | `comp/Production.kt` | Modelo serializable: concepto, guion, reparto, planos con todos los campos del storyboard y composición (elementos, claves, cámara, capas, luz, transición). Validación con rutas JSON. |
| Plan | `comp/Plan.kt` | Cada plano se ancla a una **frase** del guion (nunca a una palabra suelta que se repite). Divide las líneas de voz en los cortes y sostiene el último plano 1,4 s. |
| Composición | `comp/ProductionRenderer.kt`, `Stages.kt`, `CompProps.kt` | Capas con paralaje, máscaras (`clipPath`), multitudes, interacción personaje–objeto, fondo independiente (paisaje del bus), cámara lenta, lupa que amplía de verdad, transiciones narrativas. |
| Skills | `comp/ProductionSkills.kt` | 15 formatos. Cada uno con descripción, ejemplos originales, ganchos, estructura, cámara, emoción, técnicas visuales, recursos, criterios de calidad y errores a evitar. |
| Director | `comp/CreativeDirector.kt` | Elige el formato por las pistas de la idea. Si la idea es «¿Qué pasaría si…?», el guion debe empezar exactamente con esa pregunta. Arma las instrucciones (≈ 1 400 tokens: caben en los 4096 de Qwen). |
| Compositor | `comp/ShotComposer.kt` | Del storyboard a la composición: lugar → escenario, acción → animación, objetos → sostenido, puesto o en la muñeca, fondo con teléfonos, tipo de plano → encuadre, momento clave → corte en esa frase. |
| Crítico | `comp/CreativeDirector.kt` (`CreativeCritic`) | Lo que se revisa se detalla en la sección siguiente. |
| Sonido | `audio/SoundDesign.kt`, `ProductionAudio.kt` | Ambientes sintetizados (parque, bus, banco…), efectos anclados a la palabra, cama documental que **calla** en la pausa dramática. Todo original, generado en la app. |
| Generador | `generator/ProductionGenerator.kt` | Orquesta director → IA → compositor → crítico → una corrección. |

### Qué revisa el crítico

- Estructura.
- Personalidad del narrador.
- Que el gancho encaje con el formato, y la pregunta inicial en las ideas hipotéticas.
- Que cada plano tenga narración y acción propias.
- Que no haya planos de «sólo hablando o gesticulando».
- **Que todo lo que la narración nombra se vea en el plano.**
- Que no se repita el mismo escenario con el mismo encuadre.
- Al menos 3 tipos de plano.
- Que el protagonista aparezca en la mayoría de los planos.
- Que el remate no sea genérico.
- Que los anclajes de sincronía se encuentren en el guion.

## Voz y actuación por motor

| Motor | Qué recibe |
|---|---|
| Gemini TTS | Estilo expresivo corto en inglés a partir de las etiquetas, risas incluidas (`chuckles softly`). |
| Chatterbox LATAM | El texto limpio con su puntuación, y exaggeration/cfg fijos en 0,5. Ninguna etiqueta se pronuncia. La interpretación llega por las **pausas reales** y la puntuación. Las pruebas anteriores midieron que este checkpoint no responde de forma fiable a `exaggeration`, así que no se declara control emocional. |
| Android TTS | Sólo velocidad y tono, que son sus controles reales. |

Lo que un motor no puede hacer, como una risa en Chatterbox o en Android, se anota en `ActingDirection.limitations`.

## Prueba de aceptación: «El humano sin teléfono»

`assets/productions/humano-sin-telefono.json` tiene 7 planos con el mismo protagonista: intro, mañana, bus, fila, hora, remate y cierre.

- **Decorados:**
  - parque con arbustos y cámara escondida (REC);
  - dormitorio cenital con «0 notificaciones»;
  - interior del bus con pasajeros iluminados por el teléfono y paisaje en movimiento;
  - fila del banco con cronómetro y nube de pensamiento vacía;
  - pregunta de la hora con cámara lenta, franjas, plano detalle del reloj analógico y destello;
  - investigadores con lupa que amplía de verdad su cara;
  - cierre a cámara.
- **Video:** `docs/referencia/humano-sin-telefono.mp4`, 37,4 s. Lo renderiza `ReferenceRenderTest`:
  - la voz es real, de Chatterbox LATAM `es_m1` (pesos oficiales en PyTorch, en el PC);
  - una línea WAV por voz;
  - las palabras se alinearon con faster-whisper, que reconoció las 94 palabras del guion;
  - la duración la marca la voz, sin acelerarla.
- **Sincronía** medida transcribiendo la mezcla final: desfase medio de −65 ms y p90 de 170 ms.
- **Storyboard con la duración real de cada plano:** `docs/referencia/humano-storyboard-real.md`.

En la app aparece como primera demostración: Crear → «Generar demostraciones».

## Proveedores de guion: qué escribe cada uno

| Entrada | Quién escribe el guion | Quién arma el storyboard |
|---|---|---|
| Idea + **Gemini** | Gemini, con el storyboard completo en JSON (`ProductionGenerator.generate`) | Gemini; el compositor lo convierte en planos |
| Idea + **Qwen local** | Qwen, **sólo el guion actuado** (≈ 700 tokens) | `StoryboardDrafter`, determinista |
| **Guion pegado** (con o sin `[etiquetas]`) | tú | `StoryboardDrafter`, sin IA y sin red |

El crítico evalúa igual las tres entradas. Una sola corrección automática recibe la lista exacta de problemas. Si sigue rechazada, se muestra el motivo y **no se renderiza**.

### Prueba real con Qwen 2.5-1.5B (q8, LiteRT-LM en el PC, mismo modelo que la app)

**Storyboard completo en JSON** (3 ideas):
- 0/3 legibles.
- Fallos: comas sobrantes, salida truncada, campos obligatorios ausentes, listas del catálogo copiadas dentro del JSON, marcadores de la plantilla repetidos y el ejemplo copiado («oficinista… sala de reuniones»).
- Tiempo por llamada: 44 a 176 s.

**Sólo guion** (4 ideas):
- 0/4 aprobados.
- Fallos:
  - guiones de 150 a 400 palabras;
  - la misma frase repetida hasta 10 veces;
  - nombres al azar («Ana»);
  - acotaciones en inglés en lugar de guion;
  - contenido sin sentido («un baño de lodo», «la empresa de alquiler de coches»).
- El crítico los bloqueó todos, con el motivo exacto.
- Velocidad: 11 a 16 tok/s; memoria máxima 2,4 GB.

**Conclusión:** con el modelo local de 1,5 B la app no produce guiones creativos aprobables. Para eso hacen falta Gemini (opcional, con tu clave y la cuota gratuita) o tu propio guion. Gemini **no se ha probado** en esta fase porque aquí no hay clave.

### Composición automática con temas distintos (guion pegado, sin retoques)

`StoryboardDrafter` + `ShotComposer` sobre guiones escritos a mano (como si los pegaras tú):

- **«Son las tres de la mañana…»** (terror psicológico):
  - 8 planos: pasillo de noche (revelación, seguimiento, general, subjetiva, cámara lenta), la vela en la mano, y la cocina con el café sobre la mesa;
  - pose de miedo según las etiquetas.
- **«La ciencia por fin estudió el lunes»** (progresión temporal):
  - aula con la clase, detalle del café, primer plano y detalle del reloj.

Lo que se corrigió al revisar estas hojas:
- el lugar sólo cambia con «en la X»;
- un objeto sólo se sostiene si la acción lo pide;
- «sin teléfono» nunca muestra un teléfono;
- los roles nombrados («los científicos») aparecen en el mismo cuadro;
- dormir exige una cama.

## Límites conocidos

- El motor aún no dibuja animales (gato, perro…), vehículos por dentro salvo el bus, ni sombras con vida propia. El crítico lo detecta y pide reescribir la idea.
- Qwen 2.5-1.5B tiene 4096 tokens de contexto. Por eso la corrección no reenvía el JSON anterior, sólo la lista de problemas.
- Nada de esto se ha probado aún en el teléfono: velocidad de render, memoria y escucha están pendientes.
