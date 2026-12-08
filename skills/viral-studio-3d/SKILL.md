---
name: viral-studio-3d
description: Reglas para crear escenas y Skills de animación 3D para Viral Studio AI (Android, OpenGL ES 3, exportación MP4 1080×1920 a 30 FPS). Úsala al escribir o modificar una Skill de escena, un shader o una escena JSON.
---

# Viral Studio 3D — Skill para agentes

Viral Studio AI adapta a Android los principios de las Agent Skills de Remotion
(`remotion-dev/skills`): **el video es una función pura del número de frame**. Esta Skill
enseña a un agente (Claude Code, Codex, etc.) a producir escenas correctas para el motor.

## Cuándo usarla
- Crear una nueva `SceneSkill` en `app/src/main/java/com/viralstudio/ai/skills/`.
- Escribir o editar una escena declarativa (`Scene3D`, JSON).
- Modificar shaders en `app/src/main/assets/shaders/`.

## Reglas esenciales
1. **Todo depende del frame.** Nunca uses el reloj del sistema, `Math.random()` ni estado
   mutable dentro de la evaluación o el render. Usa `SceneEvaluator.evaluate(scene, frame)`
   y `SeededRandom(seed)`. → [rules/timing.md](rules/timing.md)
2. **Configuración de video explícita.** `VideoConfig.tiktok(segundos)` = 1080×1920, 30 FPS.
   Convierte segundos a frames con `config.fps`; no escribas "30" a mano.
3. **Animación con `interpolate`, `spring` y `Easing`** (ports de Remotion en
   `core/timeline/Timeline.kt`). Nada de animadores de Android (`ValueAnimator`, etc.).
4. **Ventanas temporales con `Sequence(from, durationInFrames)`**, como `<Sequence>`.
5. **Escenas declarativas.** Una Skill sólo construye datos (`Scene3D`); no llama a OpenGL.
   → [rules/scenes.md](rules/scenes.md)
6. **Valida siempre**: `scene.validate()` debe devolver una lista vacía. Respeta los límites
   (`MAX_STARS`, `MAX_PARTICLES`, 1 planeta) pensados para gama media.
7. **Shaders GLSL ES 3.00** y validados con `scripts/validate-shaders.sh`.
   → [rules/shaders.md](rules/shaders.md)
8. **Pruebas**: toda Skill nueva necesita pruebas JVM (validez para muchas semillas,
   determinismo, encuadre del sujeto). Ver `EarthCinematicSkillTest`.

## Ejemplo
`examples/earth-cinematic.json` es una escena completa generada por `EarthCinematicSkill`
(semilla 1, 12 s). Se puede cargar con `Scene3D.fromJson(...)`.
