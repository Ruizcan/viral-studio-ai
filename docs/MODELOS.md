# Modelos de IA: selección, cuotas y registro (2026-12-10)

## Selección independiente
En **Crear** el modelo de **guion** y el de **voz** se eligen por separado. Cualquier combinación
vale, por ejemplo Gemini 3.5 Flash-Lite para el guion y Chatterbox para la voz.

| Tarea | Modelo | Dónde corre | Comprobación |
|---|---|---|---|
| Guion | `gemini-3.8-flash` | en línea, gratis | estable (2026-09-02), `generateContent`, nivel gratuito |
| Guion | `gemini-3.5-flash-lite` | en línea, gratis | estable (2026-07-21), `generateContent`, nivel gratuito |
| Guion | Qwen local | teléfono | sin cuota ni Internet |
| Voz | `gemini-3.8-flash-tts` | en línea, gratis | 2026-09-22, Interactions API `v1beta`, nivel gratuito |
| Voz | `gemini-3.8-flash-lite-tts` | en línea, gratis | 2026-09-22, Interactions API `v1beta`, nivel gratuito, cuota propia |
| Voz | Chatterbox LATAM | teléfono | sin cuota ni Internet |

La comprobación se hizo en la documentación oficial (aistudio.google.com/docs/models,
/deprecations, /rate-limits y /api-errors), consultada el 2026-12-10.

Modelos que **no** se usan:
- `gemini-2.5-flash-preview-tts`, `gemini-2.5-pro-preview-tts` y `gemini-3.1-flash-tts-preview`:
  se cierran el 2026-12-18.
- `gemini-2.5-flash` y `gemini-2.5-pro`: cerrados el 2026-12-01.
- `gemini-2.5-flash-lite`: sólo queda para proyectos antiguos.

Si un ajuste guardado apunta a uno de ellos, la app pasa a su sustituto
(`AiModels.migrate`). La lista de modelos de la conexión no los ofrece.

Android TTS y la narración importada se conservan como opciones aparte.

## Disponibilidad y cuotas
- **Registro por modelo** (`UsageLedger`): cada solicitud se anota con modelo, tarea, etapa
  (Ideas, Guion, Voz), video, resultado y duración.
- **Diagnóstico:** «Copiar diagnóstico» incluye el resumen por día, modelo, etapa y video y los
  últimos fallos.
- **Interpretación del 429** (`QuotaError`). Se leen los dos formatos:
  - formato estándar de `generateContent`: `QuotaFailure` (`quotaId`, `quotaMetric`,
    `quotaValue`, modelo) y `RetryInfo` (`retryDelay`);
  - formato de la API de voz: `quota_exceeded`, `rate_limit_exceeded` y `too_many_requests`;
  - además, la cabecera `Retry-After`.
- **Qué se hace según la cuota:**

  | Cuota alcanzada | Comportamiento |
  |---|---|
  | Diaria | Se reinicia a medianoche del Pacífico; se muestra la hora local. |
  | Por minuto o de tokens | Se espera **una vez** (≤ 65 s) y se reintenta con el **mismo** modelo. |
  | Sin detalle | Pausa de un minuto. |
  | 402 (pago) | Bloqueo, sin reintento. |
  | 403 (nivel gratuito no disponible) | Bloqueo, sin reintento. |

- **Sin solicitudes inútiles:** mientras un modelo tiene una cuota alcanzada, la app **no envía**
  solicitudes que fallarían. Si en AI Studio vuelve a estar disponible, «Marcar como disponible»
  lo habilita.
- **Límite anotado:** en «Cuotas y registro» puedes anotar el límite diario que ves en AI Studio
  › Rate limit. La API no informa la cuota restante.
- **Nunca se activa un pago.** No se cambia de modelo ni de motor sin tu acción.

## Pausa sin perder el progreso
Si el modelo de guion o el de voz se agota, el lote se **pausa** y no marca los videos como
error. La tarjeta de pausa dice qué tarea y qué modelo se detuvieron, y ofrece dos opciones:
- continuar con los mismos modelos;
- continuar con **otro modelo gratuito y autorizado** de esa tarea, entre los que estén
  disponibles en ese momento.

Al continuar se conservan los guiones y storyboards escritos (proyectos en disco), las
narraciones en caché (por frase, con modelo y actuación en la clave) y los videos terminados.

## Voz: narración completa en una solicitud
Con Gemini, todas las frases que faltan de un video van en **una** solicitud. Cada frase es un
elemento de texto con su propio estilo (`speech_metadata.style`), así que la actuación por frase
se conserva.
- **Si el servicio devuelve un audio por frase:** la división es exacta.
- **Si devuelve un solo audio:** `NarrationSplitter` elige los cortes en las pausas reales, de
  forma conjunta (programación dinámica). Las duraciones esperadas salen de las sílabas y la
  velocidad de cada frase.
- **Después:** las pausas dramáticas de la app se añaden y los planos se sincronizan con la
  duración real de cada frase, igual que antes.
- **Límite de uso:** la narración completa se usa con hasta 3800 caracteres (texto + estilos).
  Ese valor está por debajo de la entrada de 8192 tokens y del tope de 4000 del servidor propio.
  Con más texto, la narración va frase a frase.
- **Si se rechaza:** con dos rechazos 400 seguidos de un modelo, ese modelo vuelve a narrar
  frase a frase.

Ahorro: un video de 8 a 12 frases pasa de 8 a 12 solicitudes de voz a 1.

**Prueba física de la división** (`WholeNarrationSplitTest`, `-PdivisionVerdad`):
- **Material:** 4 narraciones reales de Chatterbox LATAM (voces `es_m1` y `es_mx_f1`), cada una
  generada de una sola vez, con 3 o 4 frases.
- **Referencia:** Whisper midió las palabras.
- **Resultado:** 9 de 9 cortes cayeron dentro de la pausa real entre frases
  (`docs/referencia/division-narracion-completa.txt`).

**No verificado:** cómo responde Gemini a varias frases con estilo en una solicitud, porque no
hay clave en este entorno. Si lo rechaza, la app vuelve a narrar frase a frase sola.

## Error de voz frente a error de guion (revisado)
Se encontraron y corrigieron tres confusiones:
1. Un 429 del **guion** se anotaba como «último aviso de cuota» de la **voz**, porque la conexión
   HTTP es compartida. Ahora cada solicitud lleva su tarea y modelo, y el estado es por modelo.
2. El mensaje de cuota era el mismo para guion y voz y no decía el modelo. Ahora empieza por
   «Voz · gemini-3.8-flash-tts:» o «Guion · gemini-3.8-flash:».
3. Si faltaba la clave o el servidor, el error se clasificaba como «cuota agotada». Ahora se
   clasifica como credencial.

En la Fábrica, el error de voz sigue en la etapa «Generación de narración» y el del guion en
«Generación del guion».
