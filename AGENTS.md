# AGENTS.md

Instrucciones para cualquier agente de programación (Codex, Claude Code, Cursor, etc.).

1. Lee `CLAUDE.md` (comandos y reglas) y `ARCHITECTURE.md` (diseño).
2. Para crear o modificar escenas, Skills o shaders, sigue
   `skills/viral-studio-3d/SKILL.md` y sus `rules/`.
3. Antes de entregar: `./gradlew testDebugUnitTest lintDebug assembleDebug` y
   `bash scripts/validate-shaders.sh` deben pasar.
4. Idioma de la interfaz y de la documentación: español.
5. Prohibido: resultados simulados, secretos en el repositorio, servicios de pago,
   dependencias que requieran red en tiempo de ejecución.
