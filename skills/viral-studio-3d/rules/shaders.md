# Shaders

- Versión `#version 300 es`; `precision highp float` en fragmentos con ruido.
- Ubicaciones de atributos fijas con `layout(location = N)` (coinciden con `GlMesh`).
- El tiempo llega como uniform `uTime` (segundos = frame / fps). Nada de contadores internos.
- Ruido procedural (hash + value noise + fbm): sin texturas externas ni licencias de terceros.
- El planeta trabaja en lineal y aplica ACES + gamma 2.2; las pasadas aditivas (estrellas,
  partículas, sol, atmósfera) trabajan directamente en espacio de pantalla.
- Añade *dithering* a los degradados amplios para evitar bandas tras la compresión H.264.
- Valida con `bash scripts/validate-shaders.sh` y revisa el render con
  `tools/render-preview` (WebGL2 headless con los mismos archivos).
