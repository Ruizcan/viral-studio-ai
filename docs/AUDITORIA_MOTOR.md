# Auditoría del motor audiovisual (2026-12-10)

Inspección del repositorio (≈ 28 000 líneas de Kotlin, 2,2 MB de assets) antes de la etapa de
calidad audiovisual. **Existe** = funciona y tiene pruebas. **Parcial** = existe pero limita la
calidad. **Falta** = no existe.

> Los tres videos de referencia (1000528974/5/6.mp4) **no llegaron a esta sesión**: las carpetas
> de adjuntos y subidas están vacías y no están en el repositorio. El análisis de las referencias
> queda pendiente hasta recibirlos. Esta auditoría compara el motor con lo pedido, no con los
> videos.

## 1. Dos motores que ya existen

| Motor | Dónde | Qué es | Usado por |
|---|---|---|---|
| **2D/2.5D vectorial** | `narrative/**`, `narrative/comp/**`, `render2d/` | Personajes modulares de perfil, 15 decorados, 49 objetos, 21 acciones, capas con paralaje, producciones por planos ancladas a frases (`Production`, `ShotComposer`, `ProductionRenderer`). Canvas en Android, AWT en la JVM. | Animación narrativa, «Producción creativa», «El humano sin teléfono» |
| **3D declarativo v2** | `engine/project/**`, `render/**`, `assets/shaders/v2` | JSON `VideoProject` → `ProjectEvaluator` (puro, determinista) → GLES 3.0. Tiene jerarquía de nodos, componentes con parámetros, materiales PBR simplificados, 4 tipos de luz, sombra direccional, niebla, cielo, keyframes con 12 curvas, órbitas, instancias, partículas, DOF, bloom, viñeta, transiciones, textos animados, etiquetas 3D que siguen nodos, glTF con esqueleto (persona, robot, esqueleto) y una biblioteca de 103 componentes. | Sólo anatomía médica (`MedicalCompiler`) y demos |

El motor 3D **ya es un sistema de composición declarativo y validado** (`Validator`, errores con
ruta JSON). No hay que rehacerlo: falta lo que está **por encima** (mundo, acciones, simulación,
grafismo, dirección) y **la conexión con la IA** para formatos que no sean anatomía.

Verificación: los mismos shaders se ejecutan en Chromium headless (WebGL2), así que cada etapa se
puede comprobar con imágenes reales desde este entorno (`tools/render-preview/render-v2.js`).

## 2. Estado por punto del pedido

| # | Capacidad | Estado | Detalle |
|---|---|---|---|
| 2 | Formato 2D narrativo | Existe | Producciones por planos, 15 skills audiovisuales |
| 2 | Anatomía médica 3D | Existe | Compilador médico + base verificada (`knowledge/medico.json`) |
| 2 | Documental cinematográfico 3D | **Falta** | El motor lo permite; no hay compilador, decorados ni skill |
| 2 | Simulación científica y tecnológica | **Falta** | Sólo instancias y partículas genéricas |
| 2 | Elección automática del formato | Parcial | `CreativeDirector` elige entre 15 skills 2D; no entre motores |
| 3 | Escenarios, entidades, jerarquías, grupos | Existe (3D) | `NodeSpec.children`, componentes |
| 3 | Transformaciones, materiales, luces, cámaras | Existe (3D) | Sin animación de color (sólo opacidad y emisivo) |
| 3 | Keyframes y curvas | Existe | 12 curvas (`EasingNames`) |
| 3 | Máscaras | Parcial | 2D: `clipPath`. 3D: corte transversal y transiciones de revelado |
| 3 | Restricciones (mirar a, seguir trayectoria, anclar) | **Falta** | No hay `lookAt` de nodos ni trayectorias |
| 3 | Eventos temporales anclados al audio | Parcial | 2D: anclas por frase. 3D: la escena dura lo que su voz, nada interno |
| 3 | Textos | Existe | 7 animaciones de entrada, cajas, etiquetas que siguen nodos |
| 3 | Audio | Parcial | Mezcla por escena; efectos por palabra sólo en producciones 2D |
| 4 | Mundos procedurales | **Falta** | 2D: 15 decorados FIJOS (una función por lugar). 3D: suelo + cielo |
| 5 | Biblioteca modular | Parcial | 103 componentes 3D (anatomía, histología, espacio, frutas…), 49 objetos 2D. Faltan vehículos 3D, edificios, calles, mobiliario de oficina, servidores. Sin metadatos de interacción (anclajes, dimensiones semánticas) |
| 5 | Niveles de detalle, instanciación | Parcial | Instanciado GPU (`GpuCache`, VAO instanciado); sin LOD |
| 6 | Tráfico, multitudes, trayectorias | **Falta** | 2D tiene «multitud» decorativa; nada con trayectorias |
| 6 | Partículas, crecimiento | Existe / Parcial | Partículas 3D; crecimiento por escala |
| 7 | Acciones semánticas | Parcial | 2D: 21 acciones por poses (casi todas de brazos). 3D: 5 clips (idle, walk, wave, talk, celebrate). Sin conducir, abrir puertas ni manipular objetos con estado |
| 8 | Tipos de plano | Parcial | 2D: 11 tipos con intención. 3D: keyframes de cámara a mano; sin «plano medio de X» resuelto por sujeto |
| 8 | Iluminación por preajustes | Parcial | Estilos de postproceso (`Styles`), no de luz por ambiente |
| 9 | Motion graphics | Parcial | Textos animados. Faltan contadores, cronologías, gráficos, flechas, mapas, pines GPS, líneas animadas, tarjetas |
| 10 | Director creativo | Existe (2D) | Skills narrativas + 15 audiovisuales. Falta documental, simulación, grafismo |
| 11 | Línea temporal multicapa | Parcial | 2D: claves por frase en cada plano. 3D: escenas en serie |
| 12 | Diseño sonoro | Existe | Síntesis original (sin muestras de terceros): ambientes, efectos, música |
| 13 | Voces | Existe | Chatterbox, Gemini TTS; narración completa en una solicitud |
| 13 | Tiempos por palabra | **Falta en el teléfono** | Ningún motor de voz los da; se reparten por sílabas. Whisper sólo en el PC |
| 14 | Ritmo y retención | Parcial | `CreativeCritic` y `ScriptQuality` evalúan guion y planos; no miden cambios visuales reales por segundo |
| 15 | Plan compacto → compilador | Existe (2D) | Gemini escribe storyboard; Qwen, sólo guion. No hay equivalente 3D |
| 15 | Verificación de afirmaciones | Existe | `ClaimGuard` + base verificada + búsqueda de Google opcional |
| 16 | Control de calidad visual | Parcial | Crítico de storyboard 2D. Sin comprobación sobre fotogramas renderizados |
| 17 | Optimización Android | Parcial | Render por video, liberación de la IA, control térmico, caché de voz. Sin LOD, ni culling por cámara, ni render por segmentos |

## 3. Por qué los videos salen estáticos, repetitivos o sin relación con la narración

1. **Decorados fijos.** Cada lugar 2D es una función dibujada a mano. Dos videos en «cocina» se
   ven iguales; un lugar nuevo exige programar otro decorado.
2. **Acciones = poses del brazo.** 18 de las 21 acciones 2D mueven brazos o cara. No hay
   desplazamiento con propósito (ir de A a B), ni objetos con estado (puerta abierta, coche en
   marcha), ni interacción entre entidades.
3. **El 3D sólo sabe hacer anatomía.** Documental y simulación, los formatos de las referencias,
   no tienen compilador: la IA no puede pedir «calle con tráfico que se atasca».
4. **Una escena = una frase = un plano.** En 3D cada escena dura lo que su narración y dentro no
   pasa nada anclado a palabras. Un cambio de cámara lento no es información nueva.
5. **Sin grafismo informativo.** Las referencias de divulgación se apoyan en contadores, mapas,
   flechas y etiquetas; el motor sólo tiene textos.
6. **El crítico no mira la imagen.** Aprueba planos por su descripción, no por fotogramas.

## 4. Plan por etapas (cada una con resultado visual demostrable)

| Etapa | Contenido | Demostración |
|---|---|---|
| **A** | Auditoría + **composición universal**: entidades, restricciones (trayectoria, mirar a), eventos anclados a frases, planos resueltos por sujeto → compila al motor 3D existente | Escena compuesta sólo con operaciones declarativas, renderizada |
| B | Motion graphics 3D/2D sincronizados (contadores, pines, flechas, cronologías, mapas) | Hoja de fotogramas |
| C | Constructor de mundos por módulos (calles, oficinas, centro de datos…) + metadatos de recursos | Mismos módulos, escenarios distintos |
| D | Acciones semánticas con estado (caminar a, sentarse en, conducir, abrir) | Clip con interacción |
| E | Simulaciones deterministas (tráfico, multitud, ondas) | Prueba A |
| F | Preajustes de luz y cámara por intención | Comparativa |
| G | Diseño sonoro ligado a eventos 3D | Video con audio |
| H | Director creativo para los 4 formatos + plan compacto de Gemini/Qwen | Pruebas B, C, D, E |
| I | Control de calidad sobre fotogramas + optimización | Informe por video |

Realidad del alcance: es trabajo de muchas sesiones. Cada etapa se entrega con imágenes o video
y se documenta qué falta; no se declarará calidad profesional sin compararla con las referencias
y sin pruebas en el teléfono.

## 5. Resultado de la Etapa A (2026-12-10)

Hecho: la capa de composición declarativa universal (`engine/compose/`, ver `docs/COMPOSICION.md`).
Ataca las causas 3 y 4:
- la IA ya puede pedir un escenario con tráfico, trayectorias, frenadas y planos de cámara por intención;
- dentro de cada frase ocurren eventos anclados a palabras concretas.

Demo «Cómo detecta tu mapa un atasco»:
- narración real de Chatterbox LATAM: 17,2 s, con tiempos de frase medidos y 61/61 palabras alineadas con Whisper;
- 9 planos de 1,4–4,1 s (revelación, cenital, seguimiento, primer plano, travelling, medio, cenital, seguimiento, general);
- frenada escalonada de 8 coches;
- pines GPS, contador 30→5 km/h, tramo rojo y ruta alternativa.

Revisión de fotogramas y correcciones:
- 1.ª versión: el primer plano empezaba dentro de un coche, el tramo rojo aparecía tarde, el anillo del pin quedaba vertical, el plano final y el travelling chocaban con edificios, había un horizonte morado y el kicker no se leía.
- Correcciones en el compilador: evitar oclusiones contra edificios y vehículos en movimiento, comprobando puntos intermedios, y horizonte por preset.
- Correcciones en la composición: anclajes y fondos de texto.

Sigue pendiente (no conseguido todavía):
- Los coches no se evitan entre sí. Es una aproximación gráfica, no una simulación (Etapa E).
- Sin sonido ambiente ni música (Etapa G).
- Sin conexión con el director creativo ni la fábrica (Etapa H).
- Sin medir en el Xiaomi.
- Sin comparación con los videos de referencia, que no llegaron a esta sesión.

## 6. Optimización medida (Etapa B, 2026-12-10)

| Composición | Llamadas de dibujo | Evaluación (JVM) |
|---|---|---|
| trafico-mapa | 1005 → 433 → 323 | 7,86 → 3,28 ms/fotograma |
| trafico-mapa-b | — | 2,94 → 2,51 ms/fotograma |
| que-pasaria-ciudad | 374 → 133 | — |

- Las filas de ventanas y las líneas de marcas viales pasan a ser un nodo instanciado cada una
  (distribución `pila`). Se dibujan los mismos objetos y el storyboard confirma que se ven igual.
- Falta medir en el teléfono: FPS de la vista previa, fotogramas/s de render, tiempo total, memoria
  pico y temperatura. La app ya registra estas métricas en las notas de cada exportación.
