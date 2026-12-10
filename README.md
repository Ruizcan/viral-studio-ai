# Viral Studio AI

Estudio autónomo de producción de videos 3D para Android. Genera **en el propio teléfono**
animaciones 3D originales mediante código (OpenGL ES 3) y las exporta como **MP4 vertical
1080 × 1920 a 30 FPS** listo para TikTok. Sin conexión, sin cuentas, sin suscripciones y sin
servicios de pago.

![Hoja de contactos del render](docs/preview-contact-sheet.png)

> La imagen y `docs/preview-earth-cinematic.mp4` proceden del arnés de verificación WebGL2,
> que ejecuta los **mismos shaders y datos de escena** que la app (ver `tools/render-preview`).

## Interfaz (rediseño 2026-12-10 — pendiente de prueba en el teléfono)

Cuatro secciones: **Inicio**, **Crear** (la antigua Fábrica), **Voz** y **Biblioteca**; los
diagnósticos están en **Configuración avanzada** (engranaje en Inicio). Diseño monocromático
con Inter, miniaturas reales y formas de onda reales: [docs/DISENO.md](docs/DISENO.md).
Donde este documento diga «pestaña Fábrica / Proyectos / Recursos / Estudio», hoy es Crear,
Biblioteca › Proyectos, Biblioteca › Recursos e Inicio › Estudio de escenas.

## Qué hace hoy (fase 3, etapa 5 — pendiente de prueba en el teléfono)

- **Fábrica** (pestaña principal): eliges tipo (*animación narrativa 2D/2.5D* o *anatomía
  médica 3D*), escribes una idea o dejas que la **IA local** proponga ideas, duración
  15/30/60/90 s, voz en español latino (velocidad y tono), subtítulos, calidad y de 1 a 10
  videos. **Generar video** hace todo sin pasos manuales: guion (IA local LiteRT-LM en el
  teléfono) → escenas y recursos (compilador determinista, sin recursos inventados) →
  dirección → narración TTS → subtítulos sincronizados → render OpenGL → audio AAC → MP4
  1080×1920 a 30 FPS en *Películas/ViralStudio*. Lotes reanudables, panel de progreso y
  **Copiar diagnóstico completo**.
- El modelo de IA (~1,6 GB, gratuito, Apache-2.0) **no va en la APK**: se descarga con el
  navegador del teléfono y se importa. Pasos exactos, también para las voces sin Internet:
  [docs/INSTALACION_MODELO_Y_VOCES.md](docs/INSTALACION_MODELO_Y_VOCES.md).
- Contenido médico sólo a partir de temas con fuentes (`assets/knowledge/medico.json`);
  las cifras no verificadas se eliminan.
- Sin modelo instalado, el botón **Renderizar demostraciones incluidas (sin IA)** produce las
  demos incluidas del tipo elegido (3 narrativas o 3 médicas, según la cantidad) por el
  mismo proceso de voz, render y audio.

La IA local, las voces, el audio y el render de la fase 3 **aún no se han ejecutado en un
teléfono**; ver [TEST_RESULTS.md](TEST_RESULTS.md).

## Qué hacía la fase 2

- **Proyectos de video en JSON** (motor v2): varias escenas con duraciones propias, objetos
  procedurales y modelos glTF/GLB (con esqueletos y clips de animación), materiales y
  texturas, luces con sombras suaves, cámaras animadas, partículas, jerarquías, textos
  animados y transiciones. Sin código Kotlin por video: el JSON se valida, se previsualiza y
  se exporta en el teléfono. Esquema: `skills/viral-studio-3d/schema/video-project.schema.json`.
- **4 demos multiescena**: *La Tierra deja de girar*, *Tu cuerpo sin dormir*, *Viaje por el
  sistema solar* y una historia corta con personajes 3D (*Robot al amanecer*).
- **Biblioteca 3D** de 10 categorías (anatomía, esqueletos, planetas, espacio, animales,
  personajes, frutas, objetos, tecnología, naturaleza): todo original/procedural. Importación
  de `.glb/.gltf/.png/.jpg/.webp` desde el almacenamiento del teléfono (pestaña **Recursos**).
- **Pestaña Proyectos**: escribir una idea, elegir estilo y duración (natural/15/30/60/90 s),
  importar o pegar JSON, ver escenas, editar textos, vista previa, render (con lotes y nivel
  de calidad bajo/medio/alto), guardar y compartir el JSON.
- **Generación a partir de una idea — sin IA integrada.** El botón "Crear borrador con
  plantilla (sin IA)" monta un proyecto válido con plantillas y palabras clave; los textos
  quedan marcados con ✏️ para que los escribas tú. "Paquete para asistente externo" copia
  instrucciones + catálogo para pegarlos en cualquier asistente (Claude, etc.) y luego
  importar el JSON resultante. El generador con modelo local aparece como **no disponible**
  (ver [docs/LOCAL_LLM.md](docs/LOCAL_LLM.md)).
- **Fase 1 intacta**: pestaña **Estudio** con la Skill "Tierra cinematográfica".
- **Exportación MP4** 1080×1920 H.264 (MediaCodec), verificación del archivo, servicio en
  primer plano, control térmico (pausa si el teléfono llega a estado SEVERE) y tiempos por
  fase (evaluación, GPU, swap, codificador) en cada resultado.

Lo que **aún no hace**: audio, generación de texto con IA en el teléfono, edición gráfica de
la escena (se edita el JSON y los textos).

## Qué hacía la fase 1

- **Skill "Tierra cinematográfica"**: aproximación desde el espacio profundo, primer plano del
  lado nocturno con luces de ciudades, nubes animadas, atmósfera, anillo de partículas
  orbitales y un **amanecer orbital** en el que el sol asoma tras el limbo. Títulos animados.
- **Parámetros editables**: título, subtítulo, duración (5–60 s), densidad de partículas,
  nubes y semilla (cada semilla cambia órbita, luz y paleta de forma determinista).
- **Vista previa en tiempo real** (540×960) con reproducir/pausar y búsqueda por frame,
  usando el mismo renderer que la exportación.
- **Exportación real a MP4** H.264 (MediaCodec + MediaMuxer, render directo a la Surface del
  codificador, sin copias a CPU). Si el codificador del teléfono no admite video vertical
  nativo, se codifica 1920×1080 con marca de rotación de 90° (se reproduce vertical). El archivo se **verifica** releyéndolo con MediaExtractor
  (número de frames reales) y se guarda en `Películas/ViralStudio`.
- **Automatización por lotes**: genera de 1 a 5 videos seguidos, uno por semilla, en un
  servicio en primer plano (tipo `mediaProcessing` en Android 15) que sigue funcionando con
  la pantalla apagada.
- **Biblioteca**: ver, compartir (TikTok u otras apps) y eliminar los videos generados.

## Instalar la APK

El repositorio es privado: inicia sesión en GitHub (también desde el navegador del móvil).

**Opción A — archivo .apk directo (recomendada en el teléfono):** página
[Releases → `apk-dev`](https://github.com/Ruizcan/viral-studio-ai/releases/tag/apk-dev),
descarga `ViralStudioAI-release.apk`. Cada `push` actualiza esta pre-release.

**Opción B — artefacto de Actions:** [Actions → Android build](https://github.com/Ruizcan/viral-studio-ai/actions/workflows/android-build.yml),
ejecución más reciente → artefacto `viral-studio-ai-apk` (ZIP con las dos APK y `SHA256SUMS.txt`).

- `ViralStudioAI-release.apk` (≈32 MB con el motor de IA, R8): la recomendada. Id `com.viralstudio.ai`.
- `ViralStudioAI-debug.apk` (≈60 MB, depurable). Id `com.viralstudio.ai.debug`; convive con la anterior.

Firma: clave de desarrollo generada en CI y conservada en la caché de GitHub Actions (no en el
repositorio), para poder actualizar sin desinstalar. Hasta el 2026-12-09 la caché se compartía
con la ejecución de la PR y casi nunca se conservaba: cada APK salía con una clave distinta
(«No se instaló la app debido a un conflicto con un paquete»). Ahora sólo la usan las
ejecuciones que publican. Si aun así cambia (p. ej. la caché expira tras 7 días sin uso), las
notas de `apk-dev` lo dicen y hay que desinstalar una vez. Para una clave permanente: guarda un
keystore en base64 en el secreto cifrado de Actions `ANDROID_DEV_KEYSTORE_B64` (nunca en el
repositorio). No es una firma válida para Google Play.

Requisitos: Android 10+ (API 29) con OpenGL ES 3.0; `targetSdk` 35 (Android 15).

## Compilar

```bash
bash scripts/setup-environment.sh     # SDK de Android, licencias, herramientas
./gradlew testDebugUnitTest            # pruebas JVM + Robolectric (Android 15)
# Si el proxy devuelve 429 al descargar el runtime de Robolectric (~200 MB):
#   bash scripts/fetch-robolectric-runtime.sh ~/.robolectric-jars
#   ./gradlew testDebugUnitTest -ProbolectricJarsDir=$HOME/.robolectric-jars
./gradlew assembleDebug assembleRelease
bash scripts/validate-shaders.sh       # validación GLSL ES 3.00 con glslang
bash scripts/verify-apk.sh app/build/outputs/apk/release/app-release.apk release
```

Verificación visual sin dispositivo:

```bash
./gradlew testDebugUnitTest            # genera app/build/preview-data/scene.json
npm i --no-save --prefix tools/render-preview playwright@1   # si no está instalado
NODE_PATH=tools/render-preview/node_modules node tools/render-preview/render.js \
  app/build/preview-data/scene.json tools/render-preview/out 540 960 1
# Proyectos v2 (las 4 demos): datos en app/build/preview-data/v2/
for f in app/build/preview-data/v2/*.json; do
  NODE_PATH=tools/render-preview/node_modules node tools/render-preview/render-v2.js "$f" out-v2 540 960
done
python3 scripts/validate-projects.py   # valida los JSON contra el esquema
```

## Documentación

- [ARCHITECTURE.md](ARCHITECTURE.md) — diseño del motor, evaluación de motores gráficos, Skills.
- [PROGRESS.md](PROGRESS.md) — estado y próximos pasos.
- [TEST_RESULTS.md](TEST_RESULTS.md) — qué se probó y cómo.
- [skills/viral-studio-3d/SKILL.md](skills/viral-studio-3d/SKILL.md) — Skill para agentes.
- [docs/LOCAL_LLM.md](docs/LOCAL_LLM.md) — investigación de LLM locales gratuitos.
- [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)
