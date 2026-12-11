# Proyectos JSON v2: cómo escribir uno que se vea bien

## Estructura mínima

```json
{
  "schemaVersion": 2, "id": "mi-video", "title": "¿Y si…?", "style": "cinematico",
  "targetDurationSeconds": 30, "seed": 7,
  "scenes": [
    {
      "id": "gancho", "durationSeconds": 6,
      "environment": {"type": "space", "stars": 0.7, "nebula": 0.3},
      "camera": {"fov": 38, "keyframes": [
        {"t": 0, "position": [0, 1, 16], "target": [0, 0.8, 0], "easing": "cinematic"},
        {"t": 6, "position": [1.4, 0.6, 9.2], "target": [0, 0.7, 0]}]},
      "lights": [{"type": "directional", "direction": [-1, -0.15, -0.55], "intensity": 2.3},
                 {"type": "ambient", "color": "#1a2440", "intensity": 0.35}],
      "nodes": [{"component": "planetas.tierra", "params": {"radius": 1.6, "spin": 14}}],
      "texts": [{"text": "La Tierra deja de girar", "style": "title", "y": 0.16},
                {"text": "lo que pasaría en segundos", "style": "subtitle", "y": 0.84}],
      "transition": {"type": "fade", "duration": 0.6, "color": "#000000"}
    }
  ]
}
```

- `targetDurationSeconds` (15/30/60/90) reescala TODO el tiempo (escenas, keyframes, textos).
- La `transition` de una escena es la de **entrada** y se superpone con el final de la anterior.
- `components` define piezas reutilizables con parámetros `"$nombre"` (como componentes de React).
- Tiempos en segundos de escena. `from`/`to` en nodos o textos = secuencias anidadas: dentro,
  el tiempo local empieza en 0.

## Composición vertical 9:16 (medido con el arnés)

- El ancho visible es ≈ 56 % del alto. Para que un objeto de radio `r` ocupe ~80 % del ancho
  con `fov` 38–40: distancia de cámara ≈ `6·r`. Más cerca sólo en planos detalle breves.
- Sube el `target` ≈ `0.4·r` sobre el centro del objeto: el sujeto baja y deja aire al título.
- Título en `y` 0.14–0.18, subtítulo/caption en 0.82–0.86, CTA (`label`) en 0.90.
- Sobre fondos claros (cielo, nubes, nieve) añade `"box": "#00000088"` o un cielo más oscuro.
- Mueve siempre la cámara (2 keyframes mínimo) y usa `easing` `cinematic`/`inOutSine`.

## Luz y materiales

- Direccional principal 2.0–2.6 de intensidad (más de 3 quema blancos: nubes, nieve, desierto).
- Ambiente/hemisferio 0.3–0.9 con color del entorno. Una sola luz con `castShadow` (la primera).
- `emissive` + bloom para soles, pantallas, chispas; `rim` para órganos y hologramas.
- `dof.aperture` 0.2–0.35 sólo cuando hay un sujeto claro; transiciones `blur`/`zoom` con mesura.

## Personajes y animación

- `personajes.persona` / `personajes.robot` / `esqueletos.humano` son GLB riggeados con clips
  `idle`, `walk`, `wave`, `talk`, `celebrate` (`params.clip`).
- Desplaza a un personaje que camina con `animations` de `position` sincronizadas con el clip.
- `orbit` con `faceForward: true` para pájaros, naves o lunas que miran hacia donde van.

## Textos con datos

- Contadores: `"text": "{n} km/h", "countFrom": 0, "countTo": 1670` (separadores en español).
- Comprueba los datos y redondéalos con honestidad; cita la fuente en `script` o `meta`.

## Lista de comprobación

1. `python3 scripts/validate-projects.py proyecto.json` → OK.
2. Nada de escenas que sean sólo texto: cada escena tiene objetos 3D animados.
3. Los textos no tapan al sujeto en ningún frame clave (revisa la hoja de contactos del arnés).
