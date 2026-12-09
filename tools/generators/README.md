# Generadores de datos (fase 3)

Scripts de Python que generan los JSON de la biblioteca anatómica y de las demos médicas.
El JSON resultante es la fuente que usa la app; estos scripts sólo facilitan editarlo.

```bash
python3 tools/generators/histologia.py app/src/main/assets/library/histologia.json
python3 tools/generators/histologia_preview.py      # encuadres de vista previa
python3 tools/generators/instrumental.py app/src/main/assets/library/instrumental.json
python3 tools/generators/medical_demos.py app/src/main/assets/projects
cp app/src/main/assets/projects/*.json skills/viral-studio-3d/examples/projects/
```

Revisión visual: `./gradlew :app:testDebugUnitTest --tests '*ProjectHarnessExportTest*' -Ppreview.library=histologia,instrumental,anatomia`
y luego `tools/render-preview/render-v2.js` sobre `app/build/preview-data/v2/*.json`.
