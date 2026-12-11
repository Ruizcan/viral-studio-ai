# Calidad V2 — tráfico (comparación honesta con V1)

**V1 (referencia, se conserva):** `docs/calidad/v1-trafico.mp4` = `docs/etapa-a/trafico-mapa-540p.mp4`.
Valoración física del usuario: ~5,5/10.
**V2:** `docs/calidad/v2-trafico.mp4`, generado por el mismo motor declarativo a partir de
`skills/viral-studio-3d/compositions/trafico-v2.json`. No hay escenas fijas: todo sale de la
composición y de componentes reutilizables.

> Estos MP4 son renders del arnés WebGL2 de PC a 540×960 con los MISMOS shaders y el mismo
> `VideoProject` que usa Android. No son una prueba física en el teléfono. La exportación a
> 1080×1920 en Android usa la misma ruta (`ExportService.projectJob`), pero **no está verificada
> físicamente** con esta versión. No se declara calidad profesional: eso lo decide la revisión
> visual del usuario y la prueba en el teléfono.

## Qué cambió y dónde vive (reutilizable por director e IA)

| Área | Componente | Cómo se usa |
|---|---|---|
| Ciudad | `CityBuilder` (`city` en la composición) | aceras con bordillo, árboles, farolas, bancos y papeleras, pasos de cebra, semáforos y señales de stop en cada cruce, manzanas con 4 tipologías (bloque, torre, escalonado, casa), aparcamientos con coches; todo instanciado y con semilla |
| Edificios | `Archetypes.cityBuilding` | planta baja con escaparate y toldo, ventanas por fachada (instancias), cornisa, equipos en cubierta, sombra de contacto |
| Vehículos | `Archetypes.car/bus/truck` | auto, compacto, camioneta, autobús, camión con proporciones reales, cristal, faros, pilotos, llantas, sombra de contacto |
| Animación de vehículos | `CompositionCompiler.vehicleAnimations` | las ruedas giran según la distancia recorrida, las delanteras giran en las curvas, los pilotos se encienden al frenar |
| Sombras de contacto | textura procedural `sombra` (`bake.frag`) | disco suave bajo coches y edificios; sin coste de sombras reales |
| Cámaras | encuadre de `pin` sobre su coche, hilo pin→coche | el GPS queda unido visualmente a su vehículo; el pin nunca sale cortado |
| Motion graphics | `ruta` (trazado 3D progresivo), `ondas` (señal emitida), `distancia` (medida real en metros) | se añaden a cualquier composición y al plan del director |
| Subtítulos | grupo que sube, palabra que se pronuncia con «pop», palabra clave en caja de acento sin contorno | sin cajas negras; tamaño 72 px en V2 |
| Sonido | `sound` en la composición → `SoundPlan` → `CompositionMixer` | música instrumental, ambiente de tráfico, motor, frenada (también al reducir la velocidad), señales digitales, ráfaga de datos, transiciones y cierre; todo sintetizado en el código (original, uso comercial sin licencias de terceros) |
| Silencio final | cierre sonoro automático + duración visual = narración + cola corta | ver tabla |
| Director | `PlanExpander` | mundos urbanos reciben ciudad y ambiente; nuevos vehículos, `music`, gráficos `ondas`, `distancia`, `ruta` |
| Vista previa Android | `ProjectsViewModel` | la vista previa reproduce la mezcla completa, no sólo la voz |

## Medidas objetivas (mismas marcas de tiempo)

Comparación de fotogramas equivalentes: `docs/calidad/v1-vs-v2.png`
(`python3 tools/render-preview/compare.py`).

| Medida | V1 | V2 |
|---|---|---|
| Duración | 21,66 s | 18,66 s (narración 17,16 s + 1,5 s de cierre) |
| Silencio final (< −40 dB) | **4,56 s** desde 17,11 s | **0 s** (no hay ningún tramo ≥ 0,5 s en todo el video) |
| Capas de audio | voz | voz + música «curiosidad» + ambiente de tráfico + 19 efectos sincronizados (11 pop, 2 datos, 1 señal, 2 frenadas, 1 motor, 1 whoosh, 1 cierre) |
| Sonoridad integrada | — | −18,3 LUFS, LRA 3,0 LU |
| Acción real (MotionQc) | — | 100 % · tramo sin acción máx. 0,0 s · 0 avisos |
| Coste de render | 616 draw calls | 781 draw calls máx., 1542 objetos, 228 mallas, evaluación 9,1 ms/fotograma (presupuesto 1500 draws) |
| Elementos de ciudad | edificios sueltos | aceras, árboles, farolas, bancos, pasos de cebra, semáforos, stops, 4 tipologías de edificio, aparcamiento |
| Gráficos | velocímetro, minimapa, comparación | + ondas de señal, distancia medida (8 m), ruta 3D trazada |
| Subtítulos | bloque de 2–3 líneas en caja negra | 3–5 palabras, palabra hablada resaltada, clave en caja de acento, 72 px |

Lectura de los fotogramas (1, 4, 7, 10, 13 y 16 s): en V2 el pin GPS está unido a su coche por un
hilo y se ve a qué vehículo pertenece (en V1 a los 7 s ocupaba medio cuadro sin contexto); hay
calles con mobiliario en lugar de pasillos de bloques; los subtítulos ya no tapan el tercio
inferior con una caja negra. A los 10 s V2 tiene un coche cortado en primer término inferior y
el plano de 1 s es muy cercano: quedan para la siguiente iteración.

## Lo que sigue sin resolver (visto en los fotogramas)

- Los coches siguen siendo de bloques (sin chaflanes ni pasos de rueda curvos): mejor proporción,
  pero no el acabado de una referencia estilizada profesional.
- El cielo es una bruma clara sin nubes; la luz es correcta pero plana en los planos cenitales.
- Las ondas de señal y la etiqueta de distancia son legibles pero pequeñas en 540×960.
- La IA no se ha probado generando planes con este vocabulario (no hay clave ni modelo en este
  entorno); el plan de prueba está escrito a mano.
