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
| Pantalla «Fábrica» + gestión del modelo + «Probar modelo» (tokens/s reales vía `getBenchmarkInfo`) | Implementado; **no probado en teléfono** | `ui/FactoryScreen.kt`, `factory/` |
| Ideas automáticas (narrativo: IA local; médico: sólo temas verificados) | Implementado y probado con un modelo de prueba | `ScriptGenerator.ideas` |

Instalación paso a paso sin computador: [INSTALACION_MODELO_Y_VOCES.md](INSTALACION_MODELO_Y_VOCES.md).

**No se declara verificado** el rendimiento, el consumo de RAM ni la calidad de los guiones de la
IA local: requiere probar la APK con un modelo real en el teléfono.

## Cómo funciona

```
idea ─► LiteRT-LM (modelo importado) ─► guion compacto (texto, ~300–800 tokens)
     ─► compilador determinista ─► proyecto válido (JSON) ─► voz ─► subtítulos ─► render MP4
```

1. **Guion compacto.** Una instrucción por línea (`TITULO:`, `GENERO:`, `REPARTO:`, `ESCENA:`,
   `ACCION:`, `OBJETO:`, `TEXTO:`, `NARRA:`; en médico `TEMA:` y `EXTRA:`). Es 10–20 veces más
   corto que el JSON del proyecto, que es lo que hace viable un modelo de 1–2 B parámetros.
2. **Salida restringida.** Se pide a LiteRT-LM `ResponseFormat.regex(Guion.RESPONSE_REGEX)` para
   que sólo produzca líneas `CLAVE: texto`. Si el modelo no admite la restricción, se reintenta
   sin ella (el compilador valida igualmente).
3. **Compilador determinista.** Cada palabra se resuelve contra el catálogo real: exacta →
   sinónimo → plural/femenino → errata de una letra. Si no hay un recurso coherente se usa una
   alternativa neutra **y se avisa** en `meta.warnings` (o se omite el elemento). Nunca se
   emite un id inexistente: el resultado pasa siempre por el validador.
4. **Retención.** Dos escenas seguidas con el mismo lugar y cámara se re-encuadran.
5. **Reintento.** Si el guion no compila, se devuelven los errores al modelo una vez. Si
   vuelve a fallar se informa al usuario; **no** se sustituye en silencio por una plantilla.

### Contenido médico: sin datos inventados

- Sólo temas de `assets/knowledge/medico.json` (cada uno con fuentes revisadas). Si la idea no
  coincide con ningún tema, **no se llama al modelo** y se explica la limitación.
- El prompt incluye los hechos verificados; el modelo debe redactar a partir de ellos.
- Toda frase con una cifra (en dígitos o en palabras) que no aparezca en esos hechos **se
  elimina** de la narración y se avisa.
- El proyecto lleva en `meta` las fuentes, los hechos, las hipótesis y el aviso educativo, y
  la advertencia «Narración redactada por la IA a partir de hechos verificados; revísala».
- El compilador no puede comprobar el sentido de cada frase: por eso el aviso de revisión.

## Modelo recomendado (lo importa el usuario; no va en la APK)

- **Qwen2.5-1.5B-Instruct** convertido a `.litertlm` (repositorio `litert-community/Qwen2.5-1.5B-Instruct`,
  Apache-2.0). Alternativa más ligera: Qwen2.5-0.5B-Instruct (peor calidad en español).
- Gemma 3 1B int4 también funciona con LiteRT-LM, pero su licencia (Gemma Terms of Use) añade
  restricciones de uso que el usuario debe aceptar.
- Tamaño admitido por la importación: 50 MB – 3 GB. La app no tiene permiso INTERNET: el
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
