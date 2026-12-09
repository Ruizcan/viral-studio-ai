# Generación local de proyectos con un modelo de lenguaje (investigación)

Estado en la app: **no hay ningún modelo de lenguaje integrado.** La pestaña «Proyectos» ofrece:

| Opción | ¿Es IA? | Qué hace realmente |
|---|---|---|
| Borrador por plantilla | **No** | Estructura fija de 4 escenas; sólo elige objetos 3D por palabras clave de la idea. Textos de relleno marcados con ✏️. |
| Paquete para asistente externo | La IA es la del asistente que elija el usuario | Copia instrucciones + reglas del esquema + catálogo de la biblioteca. El usuario pega la respuesta JSON y la app la valida. Sin conexión desde la app. |
| Modelo de lenguaje local | — | Declarado **no disponible** (`LocalLlmGenerator.available = false`). |

La arquitectura está preparada: `generator/ProjectGenerator.kt` define la interfaz
(`usesLanguageModel`, `available`, `generate(request, library)`) y todo lo que produzca un
generador pasa por `ProjectLoader.validate` antes de llegar al renderer.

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

## Requisitos para activarlo (pendiente)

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
- Modelo del teléfono (2303ERA42L = Redmi Note 12S): https://deviceatlas.com/device-data/devices/redmi/2303era42l/72462767
