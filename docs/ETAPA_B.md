# Etapa A consolidada + integración Android + Etapa B (motion graphics) — 2026-12-10

Este documento separa lo **hecho y comprobado en el PC**, lo **hecho pero sin probar en el
teléfono** y lo **pendiente**. Nada de lo que sigue está verificado en un Android físico todavía.

## 1. Consolidación de la etapa A

- **Dependencia de Gradle**: las pruebas declaran como entradas `skills/viral-studio-3d/compositions`
  y `examples`. Si cambia una composición, las pruebas vuelven a ejecutarse (antes podían quedar
  en caché).
- **Hueco de 4,5 s**: era la cola `tail: 4.5` de la composición, no un fallo del alineador.
  - Se redujo a 1,5 s y se regeneró la narración: 18,66 s = 17,162 s de la última frase + 1,5 s.
  - El compilador avisa ahora si la cola supera 2,5 s o si hay huecos de más de 1,5 s entre frases.
- **Tiempos**: una prueba comprueba que la duración del WAV incluido en la APK coincide (±0,05 s)
  con el final de la última frase más la cola. Comprueba también que planos y frases son contiguos.
- **Transiciones**: un fundido cruzado superponía los planos y acortaba el video 0,4 s, con lo
  que la voz quedaba desincronizada desde ese corte.
  - Ahora el plano anterior se alarga lo que dura la transición, y cada plano empieza con su frase.
  - Una prueba lo comprueba en todas las composiciones.
- **Alineación**: el alineador ya no descarta todas las palabras cuando Whisper escribe números con
  cifras.
  - Empareja las palabras con `difflib` e interpola las que no coinciden.
  - Deja constancia en el campo `alignment` de la composición.

## 2. Integración Android temprana

Todo se encuentra en **Biblioteca › Proyectos**.

| Función | Dónde |
|---|---|
| Composiciones de demostración (incluida «Cómo detecta tu mapa un atasco») con su narración | Lista «Demostraciones», van dentro de la APK (`assets/compositions`) |
| Importar una composición JSON o un plan de director | Botón de importar; el tipo se detecta automáticamente |
| Compilar | Al abrirla (en segundo plano). El tiempo de compilación aparece en Diagnóstico. |
| Vista previa con narración | Pestaña de vista previa. El reloj es el del audio, y se muestran los FPS y los ms por fotograma **medidos**. |
| Asignar o cambiar la narración (WAV) | Diagnóstico › «Asignar narración». Avisa si su duración no coincide con la del video. |
| Diagnóstico | 4.ª pestaña: validación, gráficos, tiempos medidos o estimados, sincronía de subtítulos, alineación, anclajes estimados, planos y avisos |
| Exportar MP4 | Botón de exportar. Usa el WAV de la composición como pista de audio. |
| Métricas de exportación | Notas del video exportado (ver la tabla de abajo) |
| QC del MP4 exportado | Notas del video exportado (ver §6) |
| Guardar en la biblioteca | Las composiciones importadas se guardan en `files/compositions` |

Métricas que se guardan por separado, porque exportar a 30 FPS no significa renderizar 30
fotogramas por segundo:

| Métrica | Qué es |
|---|---|
| Vista previa | FPS medidos en ventanas de 1 s |
| Render | Fotogramas por segundo del renderizado y su relación con el tiempo real |
| Exportación | Tiempo total: render + audio + QC + guardado |
| Memoria pico | Java, nativa, PSS y gráfica, muestreada cada segundo |
| Temperatura | Batería al inicio y al final, más el estado térmico máximo |

El diseño sigue siendo monocromo; la pestaña Diagnóstico usa los mismos tonos (Ok/Aviso/Error).

## 3. Optimización del motor (medida en la JVM)

| Composición | Llamadas de dibujo antes → después | Evaluación por fotograma |
|---|---|---|
| trafico-mapa | 1005 → 433 (ventanas instanciadas) → **323** (marcas viales instanciadas), −68 % | 7,86 → **3,28 ms** |
| trafico-mapa-b | — | 2,94 → 2,51 ms |
| que-pasaria-ciudad | 374 → **133** | — |
| tamanos-sol | 3 | — |

- **Cómo se hizo**: nueva distribución determinista `pila` de `InstanceSpec` (posición = i·paso,
  sin rotación ni escala aleatoria).
  - Una fila de ventanas o una línea de marcas viales es ahora un único nodo instanciado.
  - Se siguen dibujando los mismos 1005 objetos, y el storyboard confirma que se ven idénticos.
- **Sin medir todavía**: los FPS en el Xiaomi.
  - Las métricas del §2 existen para medirlos.
  - La prueba `renderCostAudit` impide superar 1500 llamadas de dibujo por plano.

## 4. Componentes de motion graphics (declarativos y reutilizables)

- **Definición**: `GraphicSpec` en la escena, o `GraphicCue` en una composición.
- **Evaluación**: `MotionGraphics.evaluate` los evalúa sólo en función del fotograma.
- **Dibujo**: en Android, `OverlayRasterizer` (Canvas → textura); en el arnés, Canvas2D con las
  mismas operaciones.
- **Tipos**:
  - texto: título (con máscara), tarjeta, etiqueta (que puede seguir a una entidad), franja;
  - números: contador (con keyframes o ligado a la velocidad de una entidad: `speedOf`),
    porcentaje, velocímetro, cronómetro, fecha;
  - diagramas: comparación, barras (con `itemsAt` anclados a palabras), gráfico de línea, flecha,
    regla;
  - mapas: minimapa (con límites, calles y rutas), dirección;
  - subtítulos.
- **Legibilidad**: tamaño mínimo de etiqueta 32 px en el lienzo de 1080×1920, y las etiquetas de
  flechas y reglas se mantienen dentro del cuadro y de la zona segura.
- **Continuidad entre planos**: un gráfico que cruza un corte conserva su tiempo local (`t0`, `life`).

## 5. Línea de tiempo, animaciones con intención y subtítulos

- **Grupos** de eventos (`groups`):
  - `secuencia` acumula retardo + duración + separación;
  - `simultaneo` usa solo el retardo.
  - Ambos se expanden de forma determinista a eventos normales.
- **Easing** por evento y nueva operación `apagar`.
- **Intención** (comprobada por pruebas):
  - el velocímetro baja exactamente cuando frena el coche al que sigue;
  - las fechas aparecen cuando la voz las dice;
  - las barras aparecen con la palabra correspondiente;
  - los tamaños de la demo 2 están a la misma escala que los objetos 3D.
- **Subtítulos por palabra**:
  - grupos de 4 palabras o 22 caracteres como máximo, con resaltado de la palabra activa y
    palabras clave y cifras destacadas;
  - en la zona segura, que sube si hay un gráfico fijo en la franja.
  - **Si no hay tiempos de Whisper**, el reparto se marca como estimado en el informe
    (`captionSync = estimada`) y en Diagnóstico.

## 6. QC sobre lo que se ve, no sobre el JSON

- **`MotionQc`** (tanto en el PC como en el teléfono, sobre el proyecto evaluado):
  - clasifica cada 0,25 s si hay **acción real**: objetos que se mueven en pantalla (medidos con la
    misma cámara), apariciones, cambios de escala o de brillo, o gráficos que cambian;
  - distingue «sólo cámara» y «sólo subtítulos», que **no cuentan como acción**;
  - detecta un sujeto fuera de cuadro, texto recortado, texto fuera de la zona segura, texto de
    menos de 30 px y tramos de más de 2,5 s sin acción.
- **`PixelQc`** sobre fotogramas reales:
  - en el teléfono, decodifica el MP4 exportado cada 0,5 s;
  - mide la diferencia entre fotogramas, el tramo casi idéntico más largo, la diferencia en los
    cortes y los fotogramas oscuros o planos.

Resultados con `MotionQc` en las tres demos:

| Demo | Acción real | Sólo cámara | Tramo más largo sin acción | Avisos |
|---|---|---|---|---|
| 1 · Tráfico / GPS | 100 % | 0 % | 0,0 s | 0 |
| 2 · Tamaños | 68 % | 27 % | 1,3 s | 0 |
| 3 · ¿Qué pasaría si…? | 94 % | 6 % | 0,8 s | 0 |

Los avisos que el QC encontró durante el desarrollo, y que se corrigieron, fueron:
- etiquetas de 19–24 px;
- etiquetas de flecha y regla cortadas;
- el pin GPS fuera de cámara;
- el porcentaje de la demo 3 cortado;
- la etiqueta «TIERRA» fuera de cuadro.

## 7. Tres demos con los mismos componentes (sin código exclusivo de ninguna demo)

Todas con narración de Chatterbox LATAM (es_m1) y palabras alineadas con faster-whisper.

| Demo | Composición | MP4 (540×960, render sin pantalla con los mismos shaders) |
|---|---|---|
| Cómo detecta tu mapa un atasco | `compositions/trafico-mapa-b.json` | `docs/etapa-b/demo1-trafico-540p.mp4` |
| ¿Cuántas Tierras caben en el Sol? | `compositions/tamanos-sol.json` | `docs/etapa-b/demo2-tamanos-540p.mp4` |
| ¿Qué pasaría si la ciudad quedara vacía? | `compositions/que-pasaria-ciudad.json` | `docs/etapa-b/demo3-que-pasaria-540p.mp4` |

- **Storyboards**: `docs/etapa-b/*-storyboard.png`.
- **Demo 3**: la cobertura vegetal se marca como **ilustrativa**; no es una simulación.
- **Defectos visibles que siguen ahí**:
  - demo 2: la tarjeta de barras aparece vacía durante unos instantes antes de crecer, y el Sol
    domina los primeros planos;
  - demo 3: las escenas nocturnas son oscuras y los árboles se ven pequeños;
  - demo 3: la flecha «derrumbe» está fijada a la pantalla y sigue visible un instante en el
    plano siguiente, señalando a un edificio que ya no está;
  - demo 3: el primer plano empieza con un encuadre bajo, con una farola cortada.

## 8. Director creativo mínimo (experimental)

- **Flujo**: idea → **plan compacto** (`DirectorPlan`: reparto, momentos anclados a frases) →
  `PlanExpander` → composición → compilador.
  - El plan contiene reparto (`cast`), momentos (`beats`) anclados a frases y palabras clave.
  - `PlanExpander` resuelve el escenario, las calles, las posiciones, los planos, los eventos y los
    gráficos.
  - El modelo no genera coordenadas ni keyframes.
- **Diagnóstico**:
  - un tipo de recurso que no existe se sustituye por un marcador **y se avisa**;
  - las referencias inválidas se rechazan con su error.
- **En la app**: Proyectos › «Plan de director (experimental)» copia la instrucción con el
  vocabulario cerrado. La respuesta del modelo se pega o se importa como JSON.
- **No probado aquí** con Gemini ni con Qwen (no hay clave ni modelo en este entorno). La prueba
  usa un plan escrito a mano y lo declara así.

## 9. Videos de referencia

No se recibió ningún video de referencia en esta sesión, ni adjunto ni en el repositorio, así que
no se analizó ninguno.

## 10. Cómo probarlo en el teléfono

1. **Instalar la APK**: descarga el artefacto `app-debug` (o `app-release`) del último run de
   GitHub Actions de la rama `ccr-344b4b76-fxi9fy`. Instálala encima de la versión actual; los
   modelos y proyectos se conservan.
2. **Abrir la demo**: Biblioteca › Proyectos › Demostraciones › «Cómo detecta tu mapa un atasco
   (etapa B)».
3. **Revisar Diagnóstico**:
   - Debe mostrar en verde «Validación del motor: sin errores», «Tiempos de frase: medidos»,
     «Subtítulos: … medida» y «Narración … · video …: coinciden».
   - Anota el tiempo de compilación.
4. **Vista previa**: pulsa reproducir.
   - Debe sonar la narración y los subtítulos deben resaltar cada palabra a la vez que la voz.
   - Anota los «fps · ms/fotograma» que muestra; los FPS de la vista previa no son los de la
     exportación.
5. **Exportar** y, al terminar, abrir las notas del video. Anota:
   - fotogramas por segundo del render y su relación con el tiempo real;
   - tiempo total;
   - memoria pico;
   - temperatura inicial → final;
   - resultado del QC: acción real, tramo casi idéntico más largo, fotogramas oscuros.
6. **Repetir con las otras dos demos.**
7. **Comprobar el MP4 en la galería**: la voz debe estar sincronizada al final del video, el texto
   no debe estar cortado y se debe poder leer en la pantalla del teléfono.
8. **Director (opcional)**:
   - Copia la instrucción de «Plan de director», pégala en Gemini (o Qwen local) con una idea, e
     importa el JSON que devuelva.
   - Revisa los avisos de recursos que faltan.
9. **Devolver los resultados**: envía las cifras de los pasos 3–5 y capturas de lo que se vea mal.
   Con ellas se decide si hace falta más optimización antes de las etapas C–I.

## 11. Pendiente

- Medición física en el Xiaomi (FPS, tiempo de exportación, memoria, temperatura).
- Comparación con videos de referencia, que no se han recibido.
- Director con Gemini o Qwen reales.
- Eventos de la capa de iluminación.
- Música y efectos de sonido en las composiciones: el `SoundDesign` procedural existe pero aún no
  está conectado.
- Etapas C–I, que se dejaron en espera a petición del usuario.
