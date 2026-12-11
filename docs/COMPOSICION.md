# Composición declarativa universal (Etapa A)

`engine/compose/` añade una capa **por encima** del motor 3D v2: describe *qué ocurre y cuándo*
y un compilador determinista la convierte en un `VideoProject`. La IA (Gemini o Qwen) sólo
tiene que elegir operaciones de una lista cerrada. No escribe código ni miles de keyframes.

```
Composition (JSON) ──validate──► errores legibles
        │
        └─compile──► VideoProject (un plano = una escena del motor) + CompileReport
```

## Qué describe

| Bloque | Contenido |
|---|---|
| `lines`, `lineTimes`, `wordTimes` | Frases de la narración. Tiempos reales medidos en el audio o, si faltan, **estimados** (el informe y `meta.tiempos` lo dicen) |
| `world`, `lighting` | Presets: `ciudad_dia`, `ciudad_noche`, `mapa`, `estudio`, `espacio`, `tejido` · `sol`, `nublado`, `noche`, `estudio`, `dramatica` |
| `entities` | `lib:<id de biblioteca>`, `proc:<arquetipo>` (auto, camion, autobus, edificio, pin, semaforo, farola, marcador), `glb:<modelo>` (persona, robot, esqueleto), `forma:<geometría>`. Jerarquía con `parent`, `at`/`rot`/`scale`, `layer` |
| `follow` | Restricción «seguir trayectoria» con velocidad, carril y punto de partida |
| `paths`, `roads` | Polilíneas. Las carreteras se generan sobre ellas (asfalto, bordes, líneas discontinuas) |
| `events` | `aparecer`, `desaparecer`, `mover_a`, `escalar`, `brillar`, `detener`, `acelerar`, `girar`, anclados a una frase (`line` + `phrase` + `offset`) o a un tiempo `t` |
| `shots` | `general`, `medio`, `primer_plano`, `detalle`, `cenital`, `seguimiento`, `orbital`, `travelling`, `dolly`, `revelacion`, `subjetiva`, con sujeto, ángulo y transición (corte por defecto) |
| `overlays` | Etiquetas que siguen a una entidad, kickers y contadores (`{n}` con `countFrom`/`countTo`) |

## Qué hace el compilador

- **Integra el movimiento** de las entidades que siguen una trayectoria. Las frenadas y aceleraciones se suavizan y se emiten como keyframes muestreados cada 0,2 s. Luego se eliminan los keyframes que la interpolación ya reproduce (error < 1 cm y < 0,2°).
- **Tiempo continuo entre planos.** Cada entidad se define una sola vez como componente del proyecto. Cada plano la referencia con `timeOffset` igual a su inicio: el coche que frena en el plano 4 sigue frenando en el 5.
- **Cámara por intención.** Cada tipo de plano calcula la posición y el objetivo a partir de la pose del sujeto en ese instante (jerarquía incluida). Por ejemplo, el plano de seguimiento se coloca detrás del coche según su orientación.
- **Evita oclusiones.** Comprueba los keyframes y tres puntos intermedios contra edificios y objetos estáticos (cajas) y contra los vehículos en movimiento en ese instante. Si algo tapa al sujeto, prueba otros ángulos y luego eleva la cámara. El informe indica cuántos planos cambió.
- **Subtítulos por frase** con los tiempos disponibles, y avisos de ritmo (planos de más de 6 s).
- **Determinista**: sin reloj ni aleatoriedad. La misma composición produce el mismo proyecto byte a byte (hay una prueba de ello).

## Validación

`CompositionCompiler.validate` rechaza, con mensajes en español:
- entidades, trayectorias o recursos inexistentes;
- arquetipos, operaciones o planos desconocidos;
- ciclos en la jerarquía;
- frases de anclaje que no aparecen en la narración;
- `detener`/`acelerar` aplicados a algo que no sigue una trayectoria;
- `mover_a` sin destino;
- `lineTimes` incoherentes.

El proyecto resultante pasa además por `ProjectResolver` + `ProjectValidator`.

## Demo: `skills/viral-studio-3d/compositions/trafico-mapa.json`

«Cómo detecta tu mapa un atasco», 5 frases:
- 8 coches en dos carriles frenan de forma escalonada (de 30 a 5 km/h, de delante hacia atrás);
- aparecen pines de ubicación;
- un contador baja de 30 a 5 km/h;
- se pinta el tramo congestionado;
- «tu coche» toma la calle lateral.

La escena tiene 9 planos, 50 entidades y 18 eventos, con un cambio de plano cada 2–4,6 s. Es una **aproximación gráfica**, no una simulación de tráfico real: los coches no reaccionan entre sí. La Etapa E añadirá el modelo de seguimiento.

Reproducir:

```
./gradlew :app:testDebugUnitTest --tests '*CompositionCompilerTest*' -Pcomposition.export=1
./gradlew :app:testDebugUnitTest --tests '*ProjectHarnessExportTest*' \
  -Ppreview.file=$PWD/app/build/preview-data/trafico-mapa.project.json -Ppreview.every=20
node tools/render-preview/render-v2.js app/build/preview-data/v2/trafico-mapa.json <salida> 540 960
```

## Limitaciones conocidas (Etapa A)

- El primer plano del pin no deja claro a qué coche pertenece. Hace falta un encuadre que incluya al «portador», previsto en la Etapa F.
- La exportación al arnés de render ocupa mucha memoria: se exporta por tramos con `-Ppreview.range=desde:hasta`, de 45 en 45 fotogramas.

- La comprobación de oclusiones usa cajas alineadas a los ejes y sólo para entidades con `size` o en movimiento; los recursos de biblioteca sin tamaño no se consideran obstáculos.
- Los coches que siguen una trayectoria no se evitan entre sí (no hay simulación de tráfico).
- No está conectada todavía al director creativo ni a la fábrica: las composiciones se escriben a mano o las generará la IA en la Etapa H.
- Sin probar en el teléfono: el número de nodos de la demo (≈ 1300 por plano, sobre todo ventanas de edificios) debe medirse en el Xiaomi antes de darlo por válido.

## Ampliaciones de la Etapa B

- **`graphics`**: lista de `GraphicCue` con estos campos:
  - `at` y `until`: anclajes de frase o palabra;
  - `graphic`: cualquier `GraphicSpec` salvo subtítulos;
  - `itemsAt`: anclajes de los elementos;
  - `speedOf`: para el contador o el velocímetro, ligado a la velocidad de una entidad;
  - `routes`: rutas del minimapa.
- **`groups`**: `EventGroup` con `at`, `mode` (`secuencia`|`simultaneo`), `gap` y `steps` (objetivo,
  operación, valor, duración, retardo, easing). Se expande a eventos normales antes de validar.
- **Eventos**: `easing` por evento y nueva operación `apagar`, que baja el brillo emisivo y lo mantiene bajo.
- **Subtítulos**: `captionStyle` (`palabras` por defecto, o `frase`), `keywords`, `captionY` y `captionSize`.
  - Sin tiempos por palabra, el informe marca la sincronía como `estimada`.
- **`narration`**: nombre del WAV. **`alignment`**: nota del alineador.
- **Plan de director** (`DirectorPlan`, experimental): reparto y momentos anclados a frases.
  `PlanExpander` lo convierte en una composición. Ver `docs/ETAPA_B.md` §8.
- **Instanciado**: las ventanas y las marcas viales de los arquetipos usan `InstanceSpec`
  con la distribución `pila`.
