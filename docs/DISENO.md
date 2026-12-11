# Diseño de la interfaz (rediseño monocromático, 2026-12-10)

Identidad tipográfica **viralstudio.**; nombre oficial **Viral Studio AI**. Estética de
herramienta de edición audiovisual: negro, gris y blanco. El color lo ponen las miniaturas
reales de los videos y los estados funcionales.

![Capturas JVM: Inicio, Crear, Voz, Biblioteca, Configuración avanzada, Estudio de escenas](ui-rediseno.png)

*Capturas generadas en JVM (Robolectric, 393×852 dp) por `UiShotsTest`; la vista previa 3D sale
negra porque ahí no hay OpenGL. No son capturas del teléfono.*

## Paleta (`ui/Theme.kt`, objeto `Vs`)

| Uso | Color |
|---|---|
| Fondo | `#0C0C0C` |
| Superficies / paneles | `#191919` |
| Bordes y separadores | `#292929` |
| Texto secundario | `#B3B3B3` |
| Texto principal y botón principal | `#FFFFFF` |
| Texto sobre botón blanco | `#0C0C0C` |
| Error / aviso / correcto (sólo estados) | `#E5484D` / `#F2B43C` / `#46B06A` |

Contraste: `#B3B3B3` sobre `#0C0C0C` ≈ 9,3:1 y sobre `#191919` ≈ 8,4:1 (AA y AAA para texto
normal); blanco sobre `#0C0C0C` ≈ 19,6:1. Sin degradados, neón, brillos ni iconos de estrellas.

## Tipografía

Inter 4.1 (OFL), subconjunto latino de 4 pesos (≈ 78 KB cada uno) en `res/font`. Títulos con
tracking negativo, etiquetas de sección en mayúsculas pequeñas, cifras tabulares en tiempos y
contadores.

## Componentes (`ui/design/`)

`Wordmark`, `VsTopBar`, `VsButton` (principal blanco/negro, secundario con borde, fantasma,
peligro), `TransportButton`, `VsChip`/`ChipRow`, `Segmented`, `Stepper`, `Panel`,
`SectionLabel`, `ListRow`, `SwitchRow`, `ParamSlider`, `VsField`, `StatusLine`, `Notice`,
`ThinProgress`, `KeyValue`, `Expandable`, `EmptyState`, `VideoThumb` (miniatura real de
MediaStore, 9:16, caché LRU) y `Waveform` (picos leídos del WAV PCM16 de cada toma; si el
archivo no es WAV PCM16 se dibuja una línea plana, nunca una forma inventada).
Esquinas moderadas (4–12 dp), objetivos táctiles ≥ 48 dp, iconos de contorno.

## Navegación

| Sección | Contenido |
|---|---|
| **Inicio** | Producción en curso, último video con miniatura real, «Nuevo video», recientes, estado del guionista y la voz, herramientas (Proyectos 3D, Estudio de escenas, Recursos 3D) |
| **Crear** | La antigua Fábrica, compacta: idea, formato, género, duración, cantidad, guion (modo y proveedor), voz y «Generar». Voz/interpretación, subtítulos/calidad/sonido y demostraciones en secciones plegables. «Probar sólo el guion» y la revisión escena a escena se conservan |
| **Voz** | Estudio de narración: motor (Gemini TTS, Chatterbox LATAM, voz Android, importada), configuración plegable, selector de voces con favoritas, consola de interpretación, texto, transporte, tomas con forma de onda real |
| **Biblioteca** | Videos (cuadrícula de miniaturas verticales reales con duración; reproducir, compartir, eliminar), Proyectos, Recursos |
| Configuración avanzada (engranaje en Inicio) | Modelo de IA local, diagnósticos de producción y voz, prueba por etapas de Chatterbox, último informe, vaciar caché, codificador, versión y licencias |

El editor de proyectos da prioridad a la vista previa (≈ 52 % de la altura) con una línea
temporal de escenas (toque o arrastre para buscar) y pestañas Escenas / Ajustes / Exportar.

## Qué NO cambió

Motores de render, shaders, exportación MP4, calidad gráfica, IA local, Gemini, Chatterbox,
voces y datos guardados (modelos, proyectos, tomas, ajustes): las pantallas llaman a los
mismos ViewModels y servicios.
