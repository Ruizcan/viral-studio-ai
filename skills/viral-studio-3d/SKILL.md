---
name: viral-studio-3d
description: Convierte una idea en un proyecto de video 3D (JSON v2) para Viral Studio AI —app Android offline con OpenGL ES 3 que exporta MP4 1080×1920 a 30 FPS— y enseña a modificar el motor (Skills de escena, shaders, biblioteca). Úsala al escribir un proyecto JSON, una escena, un componente, un shader o un asset de la biblioteca.
---

# Viral Studio 3D — Skill para agentes

Esta Skill son **instrucciones para un agente** (Claude Code, Codex, el asistente que sea). No
es un modelo de IA dentro de la app: la app reproduce y exporta el JSON sin conexión y sin
depender de ningún agente.

Principio heredado de Remotion: **el video es una función pura del número de frame.**

## A. Crear un video a partir de una idea (sin tocar código)

1. Lee [rules/projects-v2.md](rules/projects-v2.md): estructura, composición vertical, luces y
   cámaras que funcionan en el motor.
2. Elige objetos de la biblioteca (`app/src/main/assets/library/*.json`, ids `categoria.objeto`).
   Para modelos propios: `.glb` importado en la app ⇒ `"model": {"asset": "user:archivo.glb"}`.
3. Escribe el proyecto siguiendo `schema/video-project.schema.json` (JSON Schema 2020-12,
   generado desde el modelo Kotlin: campos desconocidos = error).
4. Valida: `python3 scripts/validate-projects.py tu-proyecto.json` y, en el repo,
   `./gradlew testDebugUnitTest` (ProjectLoader comprueba además referencias y rangos).
5. Revisa el render sin teléfono: ver «Arnés v2» en README (`tools/render-preview/render-v2.js`).
6. En el teléfono: Proyectos → Importar JSON (archivo o pegar) → vista previa → Renderizar.

Ejemplos completos: `examples/projects/` (Tierra sin rotación, cuerpo sin dormir, sistema solar,
historia con personajes riggeados).

## B. Modificar el motor

- **Todo depende del frame.** Nada de reloj del sistema ni `Math.random()` en evaluación o
  render: usa `SeededRandom`. → [rules/timing.md](rules/timing.md)
- `engine.project`, `engine.mesh`, `engine.gltf`, `engine.scene`, `generator` y `skills` son
  Kotlin puro (pruebas JVM). OpenGL sólo en `render/` (v2) y `engine/gl/` (fase 1).
- Shaders GLSL ES 3.00 en `assets/shaders/v2`, con `#include "common.glsl"`; valida con
  `scripts/validate-shaders.sh` y revisa el arnés WebGL2. → [rules/shaders.md](rules/shaders.md)
- Nuevo asset de biblioteca: añádelo al JSON de su categoría con licencia, etiquetas y
  `previewDistance`; la prueba `libraryHasAllCategoriesAndEveryItemRenders` lo comprueba.
- Si cambias el modelo (`Model.kt`), regenera el esquema: `REGENERATE_SCHEMA=1 ./gradlew testDebugUnitTest --tests '*SchemaExportTest*'`.
- Fase 1 (Skills Kotlin `SceneSkill`, escena de la Tierra): → [rules/scenes.md](rules/scenes.md);
  ejemplo `examples/earth-cinematic.json`.
