# Narración: evaluación de TTS local en español latino

Objetivo: voz en español latinoamericano, gratuita, sin conexión, sin permiso `INTERNET`,
con selección de voz, tono y velocidad, y con tiempos por palabra para sincronizar
subtítulos y boca.

## Opciones evaluadas

| Opción | Licencia / coste | Español latino | Tamaño en la APK | Tiempos por palabra | Estado |
|---|---|---|---|---|---|
| **TextToSpeech de Android** (motor del sistema: Google TTS, Samsung TTS…) | Gratis, ya instalado en el teléfono | Sí: voces `es-US` / `es-MX` descargables sin conexión | 0 MB | `UtteranceProgressListener.onRangeStart` (API 26+) cuando el motor lo informa | **Implementado** (`voice/SystemTts.kt`) |
| sherpa-onnx + voces Piper (`es_MX-claude`, `es_MX-ald`) | Apache-2.0 (motor); voces con licencias por modelo que hay que revisar una a una | Sí (México) | ~15–25 MB de librerías + 60 MB por voz | No directamente (habría que estimarlos) | Pendiente: el código y los modelos no se pudieron descargar desde este entorno (host bloqueado); requiere revisar la licencia de cada voz |
| eSpeak NG | GPL-3.0 | Sí, pero voz robótica | ~2 MB | Sí | Descartado: calidad insuficiente para TikTok y licencia GPL |
| Servicios en la nube (ElevenLabs, Azure, Google Cloud) | De pago / requieren `INTERNET` | Sí | — | Sí | Descartado por las reglas del proyecto |

## Decisión

Se usa el **motor TTS del sistema**: es gratuito, ya está en el teléfono, ofrece voces
latinas de buena calidad y no aumenta la APK. La app:

1. Lista las voces en español (primero las que funcionan sin conexión y de `es-US`, `es-MX`,
   `es-419`…). Si no hay ninguna, muestra un error claro con la indicación de instalar los
   datos de voz en *Ajustes › Sistema › Idiomas › Salida de texto a voz*.
2. Sintetiza cada escena a WAV con `synthesizeToFile`, aplicando tono y velocidad elegidos.
3. Recorta el silencio y **la duración de la escena pasa a ser la de la voz real**
   (+0,25 s antes y +0,45 s después).
4. Si el motor informa `onRangeStart`, los subtítulos usan los **tiempos exactos** de cada
   palabra; si no, se reparten por sílabas y el resultado lo indica como *aproximado*.
5. La envolvente de energía de la voz mueve la boca de los personajes (sincronía labial por
   amplitud, no por fonemas).
6. Libera el motor de voz antes de renderizar (no conviven voz y render en memoria).
7. Mezcla voz + música generada + efectos con atenuación automática, codifica AAC con
   MediaCodec, la une al MP4 y relee el archivo para comprobar ambas pistas.

## Lo que falta comprobar en un teléfono real

Nada de lo anterior se ha podido ejecutar aquí (no hay emulador): la calidad de las voces,
si el motor del teléfono informa tiempos por palabra, la duración real de síntesis y la
pista AAC del MP4 deben verificarse en el dispositivo. La parte pura (tiempos, envolvente,
mezcla, WAV) tiene pruebas JVM en `narrative-jvm`.
