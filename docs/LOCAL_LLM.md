# IA local: guion compacto + compilador determinista (LiteRT-LM)

## Estado (Fase 3, etapa 5)

| Pieza | Estado | Dónde |
|---|---|---|
| Motor de inferencia **LiteRT-LM 0.20.1** (Apache-2.0, CPU, sin red) | Integrado y compilado; **no probado en teléfono** | `ai/LocalLlm.kt` |
| Importación del modelo `.litertlm` desde el teléfono (selector de archivos) | Implementado; **no probado en teléfono** | `ai/ModelStore.kt` |
| Lenguaje intermedio «guion compacto» | Implementado y probado (JVM) | `narrative/script/Guion.kt` |
| Compilador narrativo guion → proyecto 2D/2.5D | Implementado y probado, render revisado | `narrative/script/NarrativeCompiler.kt` |
| Compilador médico guion → proyecto 3D estilo médico | Implementado y probado, render revisado | `generator/MedicalCompiler.kt` |
| Base de conocimiento médica con fuentes | 3 temas verificados a mano | `assets/knowledge/medico.json` |
| Instrucciones (prompts) con catálogo cerrado | Implementado | `generator/ScriptPrompts.kt` |
| Orquestación con reintento por errores | Implementado y probado con un modelo de prueba | `generator/ScriptGenerator.kt` |
| Generación por etapas + auditoría + «Probar solo el guion» | Implementado; probado con el modelo real en PC (`tools/llm-probe`); **pendiente en el teléfono** | `generator/StagedScript.kt` |
| Pantalla «Fábrica» + gestión del modelo + «Probar modelo» (tokens/s reales vía `getBenchmarkInfo`) | Implementado; **no probado en teléfono** | `ui/FactoryScreen.kt`, `factory/` |
| Ideas automáticas (narrativo: IA local; médico: sólo temas verificados) | Implementado y probado con un modelo de prueba | `ScriptGenerator.ideas` |

Instalación paso a paso sin computador: [INSTALACION_MODELO_Y_VOCES.md](INSTALACION_MODELO_Y_VOCES.md).

**No se declara verificado** el rendimiento, el consumo de RAM ni la calidad de los guiones de la
IA local: requiere probar la APK con un modelo real en el teléfono.

## Fallo en el teléfono (etapa 5) y su causa exacta

Error informado en el 2303ERA42L con `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm`:
*«El guion de la IA no se pudo convertir en un proyecto válido: El guion no contiene escenas utilizables».*

Se reprodujo **con el mismo archivo** (1 597 922 856 bytes) y la misma versión del motor
(LiteRT-LM 0.20.1, edición JVM para Linux x86_64) mediante `tools/llm-probe`:

| Generación | Respuesta del modelo |
|---|---|
| Con `ResponseFormat.regex("((TITULO\|…): [^\n]{1,320}\n){4,90}")` (lo que hacía la app) | `TITULO:` — 5 tokens y fin |
| La misma petición sin restricción | Guion de 9 líneas en el formato pedido |

Pruebas con regex mínimas: `TITULO: [^\n]+\n` → `TITULO:` (se corta); `TITULO:[^\n]+\n` (sin
el espacio) → genera texto. **Causa:** el decodificador restringido de LiteRT-LM compara la
regex con los tokens tal como están en el vocabulario del modelo; en Qwen (BPE a nivel de
byte) el espacio va pegado a la palabra siguiente (`ĠLa`), así que ningún token puede cumplir
«espacio literal» tras los dos puntos y la generación termina. La app sólo repetía sin
restricción si el motor lanzaba una excepción, no si la respuesta era inservible, así que los
dos intentos devolvían `TITULO:` y el compilador no encontraba escenas.

Comprobado además:
- **Plantilla de chat**: el `.litertlm` incluye la plantilla oficial de Qwen (ChatML:
  `<|im_start|>system/user/assistant`, fin en `<|im_end|>`); LiteRT-LM la aplica. Correcta.
- **Contexto**: `ekv4096` = 4096 tokens entre entrada y salida. Los prompts nuevos usan
  250–650 tokens de entrada y ≤ 1000 de salida.
- **Memoria** (sonda en PC): pico del proceso ≈ 2,2 GB con el modelo cargado y generando
  (incluye ~0,3 GB de la JVM). En el teléfono se mide con «Probar modelo».

## Cómo funciona ahora: generación por etapas

```
idea ─A─► IA: título + narración en prosa (lo que mejor escribe un modelo pequeño)
     ─B─► código: división en escenas por frases (sin añadir texto)
     ─C/D► IA: por escena, lugar/personaje/acción/expresión/objeto (o recurso 3D/cámara/rótulo)
           elegidos de listas CORTAS y relevantes  «N: clave=valor; …»
     ─E─► código: planos, movimientos, luz, transiciones, efectos, posiciones → guion compacto
           → NarrativeCompiler / MedicalCompiler → proyecto validado → voz → render → MP4
```

- **Sin decodificación restringida** (ver causa arriba). La estructura la garantizan el
  analizador tolerante y la validación.
- **Analizador tolerante** (`generator/ScriptParser.kt`): markdown, bloques ```, mayúsculas,
  tildes, numeraciones variadas, «Narrador:», acotaciones entre paréntesis, explicaciones
  antes/después, JSON (extrae los campos de narración) y prosa sin numerar. Rechaza y explica:
  escenas vacías, demasiado cortas, repetidas, copiadas de las instrucciones o cortadas por el
  límite de tokens. Nunca inventa texto.
- **Recuperación** (`generator/StagedScript.kt`): si faltan escenas se pide continuar sólo las
  que faltan; si la respuesta no tiene formato se pide de nuevo indicando el error; en la
  dirección se pide corregir sólo las escenas con valores inexistentes. Máximo 3 llamadas para
  el guion y 2 para la dirección. Si no queda ninguna escena del modelo: error específico, sin
  plantillas.
- **Alternativas coherentes**: un valor inexistente se sustituye por uno deducido del propio
  texto de la escena o de la anterior (protagonista único salvo que el texto nombre a otra
  persona) y queda registrado en la auditoría.
- **Auditoría** (`generator/ScriptAudit.kt`): por llamada, prompt, respuesta original, tokens
  de entrada/salida, tiempo, tok/s y motivo de fin (deducido: fin natural, límite de tokens o
  vacía); y el resultado del analizador, escenas encontradas/rechazadas, recursos inexistentes,
  alternativas y errores de validación. Se guarda por video y se copia con «Copiar diagnóstico
  completo» o desde «Probar solo el guion».

Resultados con el modelo real en la sonda (CPU x86 de 4 núcleos, **no** el teléfono): con la
versión final, 2/2 ideas narrativas y 2/2 médicas compiladas en 2–3 llamadas (durante el ajuste
de los prompts, 16/16 ejecuciones compilaron); ≈ 250–650 tokens de entrada y
50–300 de salida por llamada; ≈ 16–19 tok/s de generación; 25–50 s por guion.
Calidad: narrativa sencilla y a veces poco coherente (es un modelo de 1,5 B); la médica se
ciñe a los hechos verificados.

### Contenido médico: sin datos inventados

- Sólo temas de `assets/knowledge/medico.json` (cada uno con fuentes revisadas). Si la idea no
  coincide con ningún tema, **no se llama al modelo** y se explica la limitación.
- El prompt incluye los hechos verificados; el modelo debe redactar a partir de ellos.
- Toda frase con una cifra (en dígitos o en palabras) que no aparezca en esos hechos **se
  elimina** de la narración y se avisa.
- El proyecto lleva en `meta` las fuentes, los hechos, las hipótesis y el aviso educativo, y
  la advertencia «Narración redactada por la IA a partir de hechos verificados; revísala».
- El compilador no puede comprobar el sentido de cada frase: por eso el aviso de revisión.

## Velocidad en el teléfono (etapa 5.2)

Primera prueba real en el 2303ERA42L con «Probar solo el guion»: el guion por etapas fue
**válido** (5 escenas compiladas), con un pico de memoria de 2070 MB (PSS) y 2448 MB libres
como mínimo. Pero fue muy lento: lectura 14–21 tok/s, generación **2,1 tok/s en la llamada 1
y 0,8 tok/s en la 2** (unos 13 min en total). En PC, con el mismo archivo y 4 hilos, la
generación va a unos 15 tok/s.

Causa más probable (pendiente de confirmar en el teléfono): la prueba corría en la pantalla,
sin servicio en primer plano ni *wake lock*. Al apagarse la pantalla, Android duerme o frena
la CPU. La caída de 2,1 a 0,8 tok/s entre la primera y la segunda llamada encaja con eso.

Cambios:
- «Probar solo el guion» y «Probar modelo» mantienen la CPU despierta (*wake lock* parcial).
  Mientras la IA o la fábrica trabajan con la app visible, la pantalla no se apaga.
- Cada llamada guarda en la auditoría las condiciones reales: hilos de CPU, pantalla
  encendida o apagada, primer o segundo plano, estado térmico y ahorro de batería. La
  auditoría también guarda los núcleos de la CPU y su frecuencia máxima.
- Selector de **hilos de CPU** (Auto/2/4/6) en «Modelo de IA». No hay un valor declarado
  como el mejor: se compara con «Probar modelo» en el propio teléfono. Medidas en PC x86 de
  4 núcleos (generación / lectura, tok/s):

  | Hilos | Generación | Lectura |
  |---|---|---|
  | 1 | 5,2 | 31 |
  | 2 | 10,1 | 84 |
  | 4 | 15,1 | 157 |
  | Automático | 14,0 | 146 |

- El prompt de la historia pide frases afirmativas en tercera persona y como máximo una
  pregunta. En la prueba del usuario el guion era casi todo preguntas. Con el modelo real en
  PC, las 3 ideas probadas dieron historias narradas y 6 escenas válidas.

## Modelo recomendado (lo importa el usuario; no va en la APK)

- **Qwen2.5-1.5B-Instruct** convertido a `.litertlm` (repositorio `litert-community/Qwen2.5-1.5B-Instruct`,
  Apache-2.0). Alternativa más ligera: Qwen2.5-0.5B-Instruct (peor calidad en español).
- Gemma 3 1B int4 también funciona con LiteRT-LM, pero su licencia (Gemma Terms of Use) añade
  restricciones de uso que el usuario debe aceptar.
- Tamaño admitido por la importación: 50 MB – 3 GB. La app sólo tiene permiso INTERNET para la voz Gemini opcional; el
  archivo se descarga en el ordenador o el navegador del teléfono y se importa.

### Memoria

`LocalLlm` se crea para escribir los guiones de un pedido y se cierra **antes** de la voz y del
render. Nunca coinciden en memoria IA, TTS y gráficos.

### Dependencias que añade LiteRT

`litert-api` depende de Play AI Delivery / Asset Delivery y WorkManager (para descargar modelos
desde Google Play, que no usamos). Se mantienen para no romper la carga de clases, pero se
retiran sus permisos `ACCESS_NETWORK_STATE` y `RECEIVE_BOOT_COMPLETED` en el manifiesto;
`scripts/verify-apk.sh` lo comprueba. Las bibliotecas x86/x86_64 se excluyen (sólo emuladores).
La APK release pasa de ~3 MB a ~32 MB por las bibliotecas nativas de LiteRT (arm64 y armeabi-v7a).
La IA local sólo funciona en arm64-v8a (LiteRT-LM no publica armeabi-v7a).

## Investigación previa (fase 2)

## Teléfono de referencia

Redmi Note 12S (modelo 2303ERA42L). **Dato sin verificar en esta sesión** (DeviceAtlas confirma
el modelo pero oculta el SoC): normalmente se publica con MediaTek Helio G96
(2× Cortex-A76 + 6× Cortex-A55, GPU Mali-G57 MC2) y 6–8 GB de RAM. No tiene NPU utilizable por
las librerías abiertas, así que la inferencia sería en CPU.

## Opciones evaluadas (gratuitas, en el dispositivo)

Las cifras marcadas como **medidas** proceden de las fuentes citadas, en OTROS teléfonos. Las
marcadas como **estimación** son mías para el Helio G96 y deben medirse en el teléfono.

| Motor | Modelo cuantizado | Archivo | RAM en uso | Velocidad de generación | Licencia |
|---|---|---|---|---|---|
| llama.cpp (C++, NDK) | Qwen2.5-0.5B-Instruct Q4_K_M | ≈ 0,4 GB | ≈ 0,6–0,8 GB (estimación) | ≈ 15–30 tok/s en G96 (estimación) | Apache-2.0 |
| llama.cpp | Qwen2.5-1.5B-Instruct Q4_K_M | ≈ 1,0 GB | ≈ 1,3–1,6 GB (estimación) | **18,5 tok/s medidos** en Pixel 4 (Snapdragon 855, build Release; 0,5 tok/s en Debug). G96: ≈ 6–12 tok/s (estimación) | Apache-2.0 |
| llama.cpp | Qwen2.5-1.5B Q5 | ≈ 0,9–1,1 GB | — | **14,7 tok/s medidos** en Galaxy S20 FE (Snapdragon 865, 4 hilos) | Apache-2.0 |
| LiteRT-LM (Google AI Edge) | Gemma 3 1B int4 (QAT) | **529 MB** | Google recomienda ≥ 4 GB de RAM en el teléfono | Google publica sólo prefill (2585 tok/s en S24 Ultra); generación no publicada | Gemma Terms of Use |
| LiteRT-LM | Gemma 4 E2B | ≈ 2,6 GB | **1733 MB medidos** (CPU, S26 Ultra) | **46,9 tok/s medidos** en S26 Ultra; muy inferior en G96 | Gemma Terms of Use |
| MediaPipe LLM Inference | (los mismos .task) | — | — | — | En **modo mantenimiento**: Google recomienda migrar a LiteRT-LM |
| AICore / Gemini Nano | Gemini Nano | del sistema | del sistema | — | Sólo en teléfonos compatibles (gama alta); no disponible en el G96 |

### Conclusión

- **Modelos de 3 B o más** (≈ 2 GB+ y 3 GB+ de RAM): demasiado grandes y lentos para este teléfono. No se incluyen.
- **Candidato realista:** Qwen2.5-1.5B-Instruct Q4_K_M con llama.cpp (Apache-2.0, ~1 GB,
  descarga opcional, nunca dentro del APK). Alternativa más ligera: Qwen2.5-0.5B (peor calidad).
- **Gemma 3 1B int4 con LiteRT-LM** es la alternativa con API Kotlin oficial; su licencia
  (Gemma Terms) permite uso comercial con restricciones de uso que habría que aceptar.

## Problema de tamaño: el JSON completo es demasiado largo

Un proyecto de 30 s ocupa 15–40 KB (≈ 5 000–12 000 tokens). A 6–12 tok/s serían **7–30 minutos**
por proyecto, con riesgo de JSON inválido. Diseño recomendado para la integración futura:

1. El modelo genera un **guion compacto** (≈ 300–600 tokens): lista de escenas con
   `{titulo, dato, objeto_biblioteca, movimiento_camara, transicion}`.
2. La salida se **restringe con una gramática** (llama.cpp admite gramáticas GBNF y conversión
   desde JSON Schema), de modo que sólo puede producir JSON válido con ids de la biblioteca.
3. Un **compilador determinista** (como `TemplateGenerator`, pero con los textos y objetos del
   modelo) expande ese guion a un `VideoProject` completo con cámaras, luces y animaciones.
4. `ProjectLoader.validate` revisa el resultado; el usuario edita los textos antes de renderizar.

Tiempo estimado (sin medir): 1–2 minutos por idea con el modelo de 1,5 B en el G96.

## Requisitos para activarlo (histórico: resuelto con LiteRT-LM en lugar de llama.cpp)

- Descarga opcional del modelo por el usuario (la app no tiene permiso `INTERNET`: habría que
  importarlo con el selector de archivos, o añadir ese permiso de forma explícita y opcional).
- Integración NDK de llama.cpp (`arm64-v8a`), compilada en **Release** (la diferencia Debug/Release es de 37×).
- Medición en el teléfono: tokens/s, RAM pico, temperatura y calidad de las ideas en español.
- Hasta entonces, la UI muestra el generador local como **no disponible**.

## Fuentes

- Google AI Edge — LLM Inference (en mantenimiento; migrar a LiteRT-LM): https://developers.google.com/edge/mediapipe/solutions/genai/llm_inference/android
- Gemma 3 en móvil (529 MB, prefill 2585 tok/s, ≥ 4 GB RAM): https://developers.googleblog.com/es/gemma-3-on-mobile-and-web-with-google-ai-edge
- LiteRT-LM: https://ai.google.dev/edge/litert-lm/overview · https://developers.googleblog.com/en/blazing-fast-on-device-genai-with-litert-lm/
- Gemma 4 E2B LiteRT-LM (1733 MB, 46,9 tok/s en S26 Ultra): https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm
- Qwen2.5-1.5B en llama.cpp, Debug vs Release (Pixel 4): https://www.techbloat.com/phone-llm-37x-too-slow-check-the-effective-cmake-build-type.html
- Tabla por chip (S20 FE): https://huggingface.co/datasets/dispatchAI/per-chip-benchmark-matrix
- Estudio de LLM en móviles comerciales: https://arxiv.org/html/2410.03613v5
- LiteRT-LM Qwen2.5-1.5B-Instruct (Apache-2.0): https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct
- Modelo del teléfono (2303ERA42L = Redmi Note 12S): https://deviceatlas.com/device-data/devices/redmi/2303era42l/72462767
