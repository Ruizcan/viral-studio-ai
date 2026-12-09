# Voces profesionales — guía y estado

La pestaña **Voz** es un estudio independiente: eliges motor, escuchas voces, comparas tomas y
asignas una voz a cada estilo de video **sin generar ningún video**. La Fábrica usa lo que elijas.

| Motor | Dónde corre | Emoción / estilo | Coste | Estado |
|---|---|---|---|---|
| **Gemini TTS** (`gemini-3.8-flash-tts`, alternativa `gemini-3.8-flash-lite-tts`) | En línea (Google) | Sí: estilo por frase (`speech_metadata.style`), pausas, énfasis | Gratis con un proyecto **sin facturación** (cuota limitada) | Integrado; **pendiente de prueba en tu teléfono** |
| **Chatterbox LATAM** (`ResembleAI/Chatterbox-Multilingual-es-mx-latam`) | Local | Expresividad (`exaggeration`) | Gratis | Conversión ONNX int8 propia, probada en PC; **pendiente de la prueba en el teléfono** |
| **Voz de Android** | Local | Sólo ritmo y tono | Gratis | Funciona (la de siempre) |
| **Narración importada** (WAV, MP3, M4A) | Local | La de tu grabación | Gratis | Integrada; pendiente de prueba en tu teléfono |

Nada de esto se declara «natural» por generar un archivo: la calidad se juzga **escuchando**.
Las tomas de la pestaña Voz son audio real para comparar.

## Privacidad y seguridad

- El modo en línea es **opcional** y exige activar «Autorizo enviar a Google sólo el texto de la
  narración». Sólo viaja el texto de cada frase y un estilo corto (p. ej. «clear, warm and
  confident»). Nunca imágenes, proyectos, el guion completo ni archivos.
- En el **nivel gratuito**, Google indica que puede usar los datos enviados para mejorar sus
  productos (tabla de precios oficial: «Used to improve our products: Yes»). No envíes textos
  privados.
- La clave **nunca** está en el código, la APK, GitHub Actions, los registros ni el diagnóstico
  (el diagnóstico oculta cualquier cosa con forma de clave).
- **Recomendado: servidor propio** (gratis): la clave vive en tu servidor y el teléfono sólo
  guarda un token que puedes cambiar. Es lo que aconseja la documentación oficial: «Do not
  hardcode API keys directly in web or mobile apps… run a backend proxy server».
- Alternativa: **clave en el teléfono**, guardada cifrada con Android Keystore. Esto la protege
  en reposo, pero **no la vuelve completamente segura**: la app tiene que descifrarla para usarla
  y en un teléfono rooteado o comprometido se puede extraer.
- Gratis de verdad: usa un proyecto **sin facturación**. Al agotarse la cuota, Google responde
  `429 RESOURCE_EXHAUSTED` y **no cobra**. La app entonces se detiene, avisa y conserva todo; nunca
  activa facturación ni cambia sola a otro motor o modelo.

## Configurar Gemini desde el teléfono

### 1. Clave gratuita (sin facturación)
1. En el navegador del teléfono abre **aistudio.google.com** e inicia sesión con tu cuenta de Google.
2. Menú › **Get API key** (Obtener clave de API) › **Create API key**. AI Studio crea un proyecto
   gratuito. **No pulses «Set up billing»** (no configures facturación).
3. Copia la clave (empieza por `AIza…`). Trátala como una contraseña.
4. Opcional: en «Rate limit» de AI Studio ves la cuota gratuita disponible para cada modelo TTS.

### 2a. Opción recomendada: tu servidor gratuito (Cloudflare Workers, plan Free)
1. Abre **dash.cloudflare.com** y crea una cuenta gratuita (no requiere tarjeta para Workers Free).
2. **Workers & Pages › Create › Create Worker** › ponle un nombre (p. ej. `voz-viral`) › **Deploy**.
3. **Edit code**: borra el contenido y pega el archivo `tools/gemini-proxy/worker.js` de este
   repositorio (ábrelo en GitHub › «Raw» › copiar). **Deploy**.
4. En el Worker: **Settings › Variables and Secrets › Add**:
   - `GEMINI_API_KEY` (tipo *Secret*): tu clave de AI Studio.
   - `APP_TOKEN` (tipo *Secret*): una contraseña larga que inventes (≥ 24 caracteres).
5. Copia la dirección del Worker (`https://voz-viral.<tu-usuario>.workers.dev`).
6. En la app: **Voz › Gemini › Mi servidor**: pega la dirección y el `APP_TOKEN` › **Guardar servidor**.
7. Activa la autorización, elige el modelo y pulsa **Ver voces** y luego **Sintetizar y escuchar**.

El Worker sólo acepta los modelos TTS permitidos, salida de audio y textos de hasta 4000
caracteres; rechaza cualquier otra ruta. No guarda el texto.

### 2b. Alternativa: clave en el teléfono
**Voz › Gemini › Clave en este teléfono**: pega la clave › **Guardar clave**. Para limitar el daño
si se filtra, en Google Cloud Console › APIs y servicios › Credenciales › tu clave › restricción
de aplicaciones **Android** con el paquete `com.viralstudio.ai` y la huella SHA-1 del certificado
de la APK (la app envía las cabeceras `X-Android-Package` y `X-Android-Cert`).

### Voces y acento
- Las 30 voces prediseñadas (Kore, Puck, Charon…) detectan el idioma del texto.
- Para acento **latinoamericano**, pulsa **Ver voces**: la app consulta la biblioteca ampliada de
  voces filtrando `es-US`, `es-MX`, `es-419`… (`GET /v1beta/voices`). La guía oficial indica que el
  acento es una característica de la voz: no se cambia con instrucciones de estilo.
- Asigna una voz a cada estilo con «Usar esta voz para … en la Fábrica».

## Director de narración

Analiza el guion y decide cómo narrar cada frase (gancho, desarrollo, giro, cierre):

| Estilo | Gemini (`style`, corto) | Chatterbox | Android |
|---|---|---|---|
| Curiosidades | «energetic and curious, with natural surprise» | exaggeration 0,6 · cfg 0,45 | ritmo 1,04 |
| Anatomía médica | «clear, warm and confident, educational» | 0,45 · 0,5 | 0,98 |
| Terror | «low, tense and restrained, building suspense» + `<short pause>` tras «...» | 0,55 · 0,3 | 0,92 y pausas largas |
| Historias | «conversational and expressive storytelling» | 0,55 · 0,5 | 1,0 |
| Humor | «playful and lively, with comic timing» | 0,65 · 0,4 | 1,05 y pausas cómicas |

El texto enviado a Gemini es SÓLO lo que se dice (con las palabras clave en MAYÚSCULAS para el
énfasis, como indica la guía oficial). Las instrucciones van en `speech_metadata.style`, de modo
que el narrador **no las lee**. Los ajustes son moderados a propósito: exagerar suena menos humano.

## Calidad de audio

Cada frase: recorte de bordes, silencios de más de 0,7 s acortados a 0,7 s (las pausas normales se
conservan), volumen igualado a −18 dBFS, limitador de picos a −1 dBFS y fundidos de 10 ms. En la
mezcla la música baja automáticamente mientras hay voz. **No se acelera** la voz para encajar en una
duración: las escenas se alargan a la duración real de la narración.

## Subtítulos

- Android TTS informa el instante de cada palabra → subtítulos exactos.
- Gemini, Chatterbox y la narración importada no lo informan: cada frase dura lo que dura su audio
  real y las palabras se reparten por sílabas dentro de ese tiempo. **No se inventan marcas
  exactas**. Alineación forzada local: ver «Pendiente».

## Fábrica y lotes

Idea → Qwen → guion → escenas → voz (motor elegido) → subtítulos → render → MP4, hasta 10 videos.
- Cada frase sintetizada se guarda en la caché de narraciones: si el render falla o reanudas el
  lote, no se vuelve a sintetizar (ni a gastar cuota).
- Si la cuota se agota, no hay conexión o falta la autorización, el lote se **pausa** (no falla) y
  puedes «Continuar lote» más tarde o «Seguir con Android/Chatterbox».
- Nunca se cambia en silencio una voz profesional por la del sistema.

## Narración importada

En «Probar solo el guion» › **Importar mi narración para este guion**: un único archivo con todo el
guion leído en orden. La app lo divide en frases buscando las pausas reales cerca del punto
esperado (por sílabas) y adapta cada escena a su duración. Usa sólo tu voz o voces autorizadas.

## Chatterbox LATAM local (etapa C)

### Qué es el paquete
`chatterbox-latam-v1.zip` (≈ 810 MB, sin compresión) es una conversión propia de los pesos OFICIALES
`ResembleAI/Chatterbox-Multilingual-es-mx-latam` (MIT). No es la versión en inglés ni el multilingüe
general. Se reproduce con `bash tools/chatterbox-export/build-package.sh <carpeta>`: descarga los pesos,
el código de la demo oficial y los scripts de conversión base en revisiones FIJADAS (commit/sha en el
script), y dos ejecuciones dan archivos idénticos (mismo SHA-256 por archivo):

| Archivo | Origen | Formato |
|---|---|---|
| `t3_lm_int8.onnx` (515 MB) | Transformador Llama de 30 capas + cabeza de voz de `t3_es_mx_latam.safetensors` | ONNX opset 17, int8 dinámico por canal con `reduce_range`, caché KV explícita |
| `s3gen_encoder_int8.onnx` (82 MB) | Codificador de `s3gen_v3.pt` | ONNX int8 |
| `s3gen_estimator_int8.onnx` (97 MB) | Estimador de flujo (CFM) de `s3gen_v3.pt` | ONNX int8; la app hace los pasos de Euler con CFG |
| `hift.onnx` (84 MB) | Vocoder HiFT de `s3gen_v3.pt` | ONNX float32 |
| `tables.f16` (38 MB) | Embeddings de texto, voz, posición y emoción de T3 | float16 |
| `tokenizer.json` | `grapheme_mtl_merged_expanded_v1.json` original | tokenizador BPE (Kotlin, mismos ids que el original: prueba JVM) |
| `voices/*.cbv` | Condicionamiento precalculado de las voces de referencia de la demo oficial (`es_mx_f1`, `es_m1`) | binario propio |
| `manifest.json` | Tamaño y SHA-256 de cada archivo | la app los verifica al importar |

Verificado en PC (x86, 4 hilos, CPU):
- Mi reimplementación del transformador con caché KV coincide con el original (diferencia máxima 3·10⁻⁵).
- La voz convertida a int8 es inteligible: una transcripción automática (Whisper) reproduce la frase
  completa de prueba, igual que con el modelo original en PyTorch. Eso NO demuestra que suene natural:
  hay que escucharla (muestras en `muestras/`, fuera de Git).
- Motor Kotlin (el mismo código que la app, `tools/voice-probe`): carga 2,4 s · 30 tok/s (25 tok/s = tiempo
  real) · decodificador 16 s · 12,5 s de audio · memoria de la JVM < 200 MB (los pesos los gestiona ONNX Runtime).
- PyTorch original float32 en el mismo PC: RTF 3,6 y pico de 7,4 GB. La conversión int8 usa ≈ 2 GB.

Hallazgo en CI: en el runner de GitHub (AMD EPYC) la primera versión del paquete alargó una frase de
≈ 7 s a 14,7 s, mientras que aquí (Intel Xeon) 8 semillas dieron 7,2–8,4 s: los núcleos int8 de cada CPU
daban resultados distintos. Con la cuantización `reduce_range` (pesos de 7 bits, calidad igual aquí) ambas
CPUs dan EXACTAMENTE los mismos tokens (179/177/205 → 7,1/7,0/8,2 s con las semillas 1–3), y el CI lo exige.
La causa exacta no está confirmada. En la app, si una frase sale mucho más larga de lo esperado para su
texto, se reintenta una vez y, si vuelve a pasar, se da un error claro (no se usa ese audio). El teléfono
es ARM (otros núcleos int8): sólo la prueba física dirá cómo se comporta allí.

**No verificado:** velocidad, memoria, temperatura y calidad en el 2303ERA42L. El teléfono es más lento que
este PC; hasta hacer la «Prueba de 15 s» no se sabe si narrar un video tarda segundos o minutos.

### Prueba por etapas (sin Internet, sin PC)
Pestaña **Voz** → motor Chatterbox → **Prueba por etapas**. Ejecuta y anota tiempo y memoria de cada etapa:
A bibliotecas nativas · B runtime ONNX · C manifiesto y SHA-256 · D tokenizador (autoprueba) · E los 4
modelos y sus entradas/salidas · F voces · G síntesis real de una frase · H WAV · I reproducción. Si algo
falla guarda la clase, el mensaje, la traza, las causas (también `getException()` de
`ExceptionInInitializerError`) y la etapa exacta. El informe se guarda antes de cada etapa, así que si la
app se cierra durante una etapa, al volver se ve en cuál («Ver último informe»). «Copiar informe» lo copia.

Dentro de G se anota cada paso (carga de cada modelo, prellenado, cada 25 tokens, codificador, cada paso del
decodificador, vocoder) con la memoria. Si el proceso muere, al volver a abrir la app el informe muestra el
último paso y lo que Android registró del cierre (`ApplicationExitInfo`): motivo (memoria baja, fallo
nativo, señal…), PSS/RSS en ese momento y, en un fallo nativo, la señal y la pila del hilo que falló.

Si el motor falla al inicializar una clase o una biblioteca nativa, Android no deja reintentarlo en el
mismo proceso: la app lo detecta y muestra **Reiniciar la app**.

**Fallo del 2303ERA42L (corregido en código):** `k6.f` en la APK ofuscada era `CbTokenizer`. Su expresión
regular usaba `Pattern.UNICODE_CHARACTER_CLASS`, que Android no admite (lanza una excepción). El tokenizador
ya no usa expresiones regulares. El paquete de 812 MB no estaba dañado y no hay que volver a descargarlo
(la etapa C vuelve a comprobar su SHA-256).

**APK de diagnóstico:** la release de desarrollo incluye `ViralStudioAI-diagnostico-sin-ofuscar.apk`, con el
mismo nombre de paquete y la misma firma: se instala encima de la normal sin perder modelos ni proyectos.
El `mapping.txt` de cada release se guarda como artefacto privado de la ejecución de Actions.

### Cómo instalarlo en el teléfono
1. El paquete lo genera GitHub Actions (flujo «Paquete de voz Chatterbox LATAM»,
   `.github/workflows/voice-package.yml`) desde los pesos oficiales con revisiones fijadas, lo prueba con
   el motor Kotlin de la app y lo publica. En el teléfono, con tu sesión de GitHub iniciada en el navegador
   (el repositorio es privado), abre el repositorio → **Releases** → «Paquete de voz Chatterbox LATAM v1» →
   descarga `chatterbox-latam-v1.zip` (≈ 810 MB, mejor con Wi-Fi). También sirve el artefacto
   `chatterbox-latam-v1` de la ejecución en **Actions**: la app acepta ese .zip tal cual (trae el paquete
   dentro). Necesitas ≈ 1,9 GB libres (la descarga + la copia instalada; después puedes borrar la descarga).
2. App → pestaña **Voz** → motor **Chatterbox LATAM** → **Importar paquete .zip** → elige el archivo
   (Descargas). La app copia y verifica el SHA-256 de cada archivo (unos minutos).
3. Elige la voz con **Ver voces**, pulsa **Prueba de 15 s** y escucha la toma. Copia el diagnóstico
   (carga, síntesis, duración, memoria máxima, temperatura).
4. Si el resultado es bueno, «Usar esta voz para el estilo…» y en la **Fábrica** elige Chatterbox.

Calidad del decodificador: «Máxima» (10 pasos, como el original) o «Rápida» (6 pasos, ≈ 30 % menos
tiempo de decodificación; en PC la transcripción salió igual de completa). Compara las dos escuchando.

Funcionamiento durante la producción: Qwen se carga y se libera antes de narrar; Chatterbox se carga
sólo para las frases que no están en caché y se libera antes del render 3D. Nunca se cargan los tres a la vez.
Si Chatterbox falla (memoria, frase que no termina), la Fábrica marca el error: NO cambia a otra voz sin avisar.

### Hechos de la investigación
- Pesos oficiales LATAM (MIT): `t3_es_mx_latam.safetensors` 2,14 GB (float32, ≈ 0,5 B parámetros)
  y `s3gen_v3.pt` 1,06 GB, más `grapheme_mtl_merged_expanded_v1.json`; `ve.pt` y el tokenizador de voz
  vienen del repositorio base `ResembleAI/chatterbox`. 24 kHz.
- `onnx-community/chatterbox-multilingual-ONNX` es el multilingüe GENERAL (no el LATAM). Su script de
  conversión (`VladOS95-cyber/onnx_conversion_scripts`) sirvió de base para el decodificador.
  `acul3/chatterbox-tts-android` usa ExecuTorch con el multilingüe general y no publica velocidad ni memoria medidas.
- La marca de agua Perth (red neuronal aparte) no se incluye en la conversión: el audio NO la lleva.
- Clonar otras voces necesitaría convertir además el codificador de voz y el tokenizador de audio; no está
  incluido. Sólo deben usarse voces propias o con autorización.
- El proyecto oficial `resemble-ai/chatterbox` figura como investigación retirada (sin mantenimiento).
