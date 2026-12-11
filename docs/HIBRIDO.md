# Arquitectura híbrida: proveedores de guion, skills narrativas y control de datos

Estado: código y pruebas JVM completos. **Nada de esto se ha probado todavía en el teléfono.**
La calidad real de Gemini como guionista no se ha medido: hace falta una clave tuya (ver
«Comparación Qwen vs Gemini»). Este documento no dice que un modelo sea mejor que otro.

## 1. Proveedores de guion (independientes de la voz)

| Proveedor | Dónde corre | Red | Clase |
|---|---|---|---|
| Qwen 2.5 1.5B (el modelo que ya tienes instalado) | teléfono | no | `QwenLocalScriptProvider` |
| Gemini, nivel gratuito (`gemini-3.5-flash-lite` por defecto) | Google | sí, con autorización | `GeminiScriptProvider` |

- Los dos cumplen `ScriptProvider`. Cualquiera se combina con cualquier voz: Gemini TTS,
  Chatterbox LATAM, Android TTS o narración importada.
- La animación, la dirección visual, el render y la exportación MP4 **siguen siendo locales**.
  A Gemini sólo se envía el encargo de texto: idea, duración, la skill elegida y los hechos
  relacionados. Nunca se envían audio, imágenes ni proyectos.

### Modos (Fábrica › «Guionista»)

- **Profesional**: Gemini escribe; la voz es Gemini TTS o Chatterbox. Lleva control de cuota.
- **Autónomo**: Qwen + Chatterbox. Funciona sin conexión.
- **Personalizado**: eliges libremente el guionista y la voz.

**Nunca se cambia de proveedor sin autorización.** Si Gemini falla o se agota la cuota, los
videos que faltan quedan marcados con error y el motivo. El trabajo hecho se conserva. Tú
decides si continuar mañana, subir el límite o pasar a Qwen.

### Cuota gratuita (sin facturación)

- Tienes un límite diario propio de peticiones de guion, con un deslizador de 20 por defecto.
  Se comprueba **antes** de cada llamada.
- El contador se reinicia a medianoche, hora del Pacífico, igual que la cuota gratuita de Google.
- Un guion de Gemini usa 1 petición y, sólo si hay líneas con problemas, 2.
- La app nunca activa pagos. En un proyecto sin facturación, Google responde 429 al agotarse
  la cuota y no cobra nada.

### Configurar Gemini para guiones (gratis)

1. **Clave gratuita**: haz los pasos de `docs/VOZ.md` › «Clave gratuita (sin facturación)».
   No pulses «Set up billing».
2. **Servidor propio (recomendado)**: si ya desplegaste `tools/gemini-proxy/worker.js` para la
   voz, vuelve a pegar la versión nueva del archivo (Edit code › Deploy). Ahora también acepta:
   - `POST /v1beta/models/<modelo>:generateContent`: sólo modelos de texto permitidos, sólo
     texto (≤ 60 000 caracteres) y, como única herramienta, la búsqueda de Google.
   - `GET /v1beta/models`.

   Para permitir otros modelos, añade la variable opcional `TEXT_MODELS` (no secreta), con los
   nombres separados por comas. Los secretos son los mismos `GEMINI_API_KEY` y `APP_TOKEN`.
3. **En la app**: Fábrica › Guionista › Gemini:
   - activa la autorización («Autorizo enviar a Google la idea, el contexto de la skill… y el guion»);
   - elige el modelo («Ver modelos disponibles» lo consulta con tu clave);
   - fija el límite diario;
   - si quieres, activa la «búsqueda de Google», que permite respaldar datos con fuentes web
     citadas.

La clave usa la misma configuración que la voz (servidor propio o clave en el teléfono). Nunca
está en el código, en la APK, en el CI ni en las auditorías.

## 2. Skills narrativas (`app/src/main/assets/narrative-skills/`)

Hay seis skills: `hipotetico`, `curiosidad`, `terror`, `humor`, `medico` y `educativo`. Cada una
es un JSON actualizable sin tocar código y contiene:

- instrucciones;
- estructuras, cada una con su formato, ganchos, progresión de beats y cuándo usarla;
- tipos de gancho;
- progresiones;
- errores que evitar;
- dirección emocional y visual;
- criterios de calidad;
- política de datos;
- reglas de humor.

**Selección (`SkillLibrary.select`)**: por cada guion se elige **una** estructura. Pesan la
idea, el formato del director y el castigo por repetir las estructuras y ganchos recientes del
lote. Luego se elige un gancho de esa estructura y se toman:

- Qwen: reglas compactas, 1 referencia y hasta 4 hechos.
- Gemini: contexto completo de la estructura, 2 referencias y hasta 8 hechos.

Las referencias son de **otros temas**, para que el modelo no copie la idea. Nunca se envía la
biblioteca entera.

### Biblioteca de referencia: 100 guiones originales

- Fuente editable: `tools/narrative-library/referencias/*.txt`.
- Hechos verificados: `tools/narrative-library/hechos.txt`, con 79 hechos de NIH, NASA, NOAA,
  USGS, OMS y otras fuentes, cada uno con su fuente.
- Se compilan con `python3 tools/narrative-library/build.py` hacia `assets/narrative-skills/referencias/` y
  `assets/knowledge/hechos.json`.
- Cada línea lleva su tipo: `[f]` ficción, `[h:ID]` hecho respaldado por el id, `[p]` hipótesis,
  `[r]` humor, `[o]` opinión, `[n]` sin afirmación.
- El script rechaza cualquier `h:` cuyo id no exista. Una prueba JVM comprueba que el control de
  afirmaciones respalda **cada** línea marcada como hecho.

| Skill | Guiones | Estructuras (ejemplos) |
|---|---|---|
| hipotético | 20 | progresión temporal, transformación progresiva, supervivencia, consecuencias inesperadas, causa-efecto, lo cotidiano que evoluciona. No siempre empiezan con pregunta. |
| curiosidad | 18 | cadena de causas, capas, explicación, mito vs realidad |
| terror | 16 | descubrimiento, giro, misterio, noches |
| humor | 18 | escalada temporal, expectativa vs realidad, giro cómico, situación |
| médico | 12 | causa-mecanismo, fases, viaje por el cuerpo |
| educativo | 16 | comparación, concepto, historia, pasos |

## 3. Control de información inventada (`ClaimGuard`)

Aplica a **todas** las categorías. Cada línea se clasifica como **hecho, hipótesis, ficción,
humor, opinión o sin afirmación**:

- Clasificación propia de la app por reglas, más la del modelo (Gemini declara el tipo y el id
  del hecho por línea).
- El modelo no puede esquivar el control etiquetando como «opinión» una afirmación científica
  fuerte. Cuentan como fuertes:
  - cifras con unidades o «por ciento»;
  - frases como «está demostrado» o «los científicos descubrieron»;
  - efectos seguros sobre la salud, como «cura», «elimina toxinas», «previene… enfermedad».

  La excepción es que la frase lleve una cautela explícita («podría», «no está demostrado»…).
- Un hecho **tiene respaldo** si:
  - coincide con un hecho verificado de la biblioteca: comparte el contenido, a lo sumo el 40 %
    de la afirmación es nuevo y todas sus cifras están en el hecho;
  - o lo cita la búsqueda de Google con fuente web, si la activaste.
- **Corrección antes de exportar**:
  1. Gemini reescribe sólo las líneas sin respaldo.
  2. Si sigue sin respaldo, se sustituye por el hecho verificado del mismo tema, cuando existe.
  3. Si aún queda alguna, el video **no se exporta automáticamente**. Queda en estado
     «revisión»: la Fábrica muestra cada afirmación y pide «Aprobar bajo mi responsabilidad»
     con confirmación, o «Descartar».

  Un simple aviso de «comprueba los datos» no aprueba nada.
- Las pruebas reproducen un caso real que esta tanda encontró y corrigió. «Beber agua con limón
  en ayunas elimina el 90 por ciento de las toxinas del hígado en tres días», etiquetada como
  opinión, se aprobaba; ahora queda bloqueada.

## 4. Humor (`ComedyEngine`)

- Qwen hace una llamada extra con 3 remates alternativos. Gemini devuelve 4 dentro de la misma
  petición, con su propia nota.
- Cada remate se puntúa en:
  - coherencia con la historia;
  - sorpresa;
  - contraste;
  - ironía;
  - originalidad, con castigo a fórmulas gastadas;
  - **no explicar el chiste**, con castigo a «porque…», «lo gracioso es», «jaja».
- La nota es el promedio, mitad reglas de la app y mitad la del modelo cuando existe.
- El remate original sólo se sustituye si otro le saca ≥ 0,5 puntos. La auditoría y la prueba
  del guion muestran todos los candidatos y sus notas.
- Estas notas son heurísticas: ordenan los candidatos, **no demuestran** que el chiste funcione.

## 5. Chatterbox LATAM: origen de la falta de emoción

**Pregunta**: ¿la conversión a ONNX/int8 hecha para Android anula la emoción, o ya pasa en el
modelo original?

**Método**:

- Checkpoint **original** en PyTorch (`t3_es_mx_latam` + `s3gen_v3`), en PC, CPU.
- Misma frase: «Esa noche, cuando apagó la luz, escuchó que alguien abría despacio la puerta
  de la cocina.»
- Misma voz `es_mx_f1` y misma semilla 7, cambiando sólo `exaggeration`.
- Después, la misma configuración (0,5) con otras semillas, para medir el ruido.

| Variante | Duración | F0 mediana | Rango F0 (p90−p10) | Var. energía | Pausas > 150 ms |
|---|---|---|---|---|---|
| exaggeration 0,25 | 5,76 s | 214 Hz | 115 Hz | 5,02 dB | 0 |
| exaggeration 0,5 | 6,08 s | 226 Hz | 125 Hz | 4,85 dB | 0 |
| exaggeration 1,0 | 5,84 s | 226 Hz | 120 Hz | 5,00 dB | 0 |
| exaggeration 1,5 | 6,04 s | 212 Hz | 121 Hz | 5,28 dB | 1 |
| exaggeration 2,0 | 6,00 s | 222 Hz | 126 Hz | 5,32 dB | 1 |
| exaggeration 2,0 · cfg 0,3 | 6,64 s | 226 Hz | 85 Hz | 4,98 dB | 1 |
| 0,5 · semilla 8 | 6,00 s | 218 Hz | 118 Hz | 5,04 dB | 1 |
| 0,5 · semilla 9 | 6,08 s | 224 Hz | 133 Hz | 5,21 dB | 0 |
| 0,5 · semilla 10 | 6,00 s | 215 Hz | 157 Hz | 4,99 dB | 1 |

**Conclusión**:

- Pasar de 0,25 a 2,0 cambia la entonación **menos que cambiar la semilla**.
- La limitación está en el checkpoint LATAM original, no en nuestra conversión ni en la
  cuantización.
- Por eso la app **no declara** control emocional efectivo en Chatterbox. La interpretación se
  apoya en lo que sí se mide:
  - el texto y su puntuación (comas, puntos, puntos suspensivos);
  - las pausas reales entre fragmentos;
  - la división por frases del director de voz.
- Chatterbox **no se sustituye**. Sigue siendo la voz sin conexión.
- Medición acústica automática, no una escucha formal. Falta tu escucha en el teléfono.

## 6. Gemini TTS: comparación y caché

- **Prueba del guion › «Comparar voces con el mismo guion»**: genera la misma escena con dos voces del mismo motor o
  de motores distintos, para escucharlas A/B.
- Las narraciones se guardan en caché por texto, voz, estilo y parámetros. Regenerar sin
  cambios no gasta cuota.
- La comparación de emociones de Gemini TTS sólo vale con audio real. Hazla en el teléfono con
  tu clave y con la misma escena y semilla.

## 7. Comparación Qwen vs Gemini

- **Prueba del guion › «Comparar con el otro guionista (misma idea)»** escribe la misma idea con los dos proveedores.
- Guarda `audit/comparacion-guionistas.txt` con:
  - tiempo;
  - tokens;
  - memoria;
  - avisos de calidad;
  - afirmaciones sin respaldo;
  - estructura y gancho;
  - los dos guiones completos.
- **No emite veredicto**: decides tú al leerlos o escucharlos.
- En esta tanda **no se ejecutó con Gemini real**. Este entorno no tiene tu clave y no debe
  tenerla en archivos. Qwen sí se probó antes en PC con el modelo real (ver `TEST_RESULTS.md`).
