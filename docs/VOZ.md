# Voces profesionales — guía y estado

La pestaña **Voz** es un estudio independiente: eliges motor, escuchas voces, comparas tomas y
asignas una voz a cada estilo de video **sin generar ningún video**. La Fábrica usa lo que elijas.

| Motor | Dónde corre | Emoción / estilo | Coste | Estado |
|---|---|---|---|---|
| **Gemini TTS** (`gemini-3.8-flash-tts`, alternativa `gemini-3.8-flash-lite-tts`) | En línea (Google) | Sí: estilo por frase (`speech_metadata.style`), pausas, énfasis | Gratis con un proyecto **sin facturación** (cuota limitada) | Integrado; **pendiente de prueba en tu teléfono** |
| **Chatterbox LATAM** (`ResembleAI/Chatterbox-Multilingual-es-mx-latam`) | Local | Expresividad (`exaggeration`) | Gratis | Etapa C: conversión para Android en curso (ver abajo) |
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

## Chatterbox LATAM (etapa C) — investigación

Ver la sección dedicada en este documento cuando la etapa C termine. Hechos verificados hasta ahora:
- Pesos oficiales LATAM (MIT): `t3_es_mx_latam.safetensors` 2,14 GB (float32, ≈ 0,5 B parámetros)
  y `s3gen_v3.safetensors` 1,06 GB, más `grapheme_mtl_merged_expanded_v1.json`. Sin `conds.pt`: la voz
  necesita un audio de referencia. 24 kHz. Marca de agua Perth en la implementación oficial.
- No existe una conversión ONNX/ExecuTorch publicada de la versión LATAM. `onnx-community/chatterbox-multilingual-ONNX`
  es el modelo multilingüe GENERAL (no el LATAM). `acul3/chatterbox-tts-android` usa ExecuTorch con
  el multilingüe general y no publica velocidad ni memoria medidas.
- El proyecto oficial `resemble-ai/chatterbox` figura como investigación retirada (sin mantenimiento).
