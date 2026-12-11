# Tiempo y animación

| Remotion (React)            | Viral Studio (Kotlin)                                  |
|-----------------------------|--------------------------------------------------------|
| `useCurrentFrame()`         | parámetro `frame` de `SceneEvaluator.evaluate`         |
| `useVideoConfig()`          | `scene.config` (`VideoConfig`)                         |
| `interpolate()`             | `interpolate(input, inputRange, outputRange, easing)`  |
| `spring({frame, fps})`      | `spring(frame, fps, SpringConfig(...))`                |
| `Easing.bezier()`           | `Easing.bezier(x1, y1, x2, y2)`                        |
| `<Sequence from duration>`  | `Sequence(from, durationInFrames)`                     |
| `random(seed)`              | `SeededRandom(seed)`                                   |

- El exportador renderiza más lento (o más rápido) que el tiempo real; por eso cualquier
  dependencia del reloj produciría videos distintos entre vista previa y exportación.
- La marca de tiempo de cada frame es exactamente `frame * 1e6 / fps` µs.
- Las cámaras se animan con keyframes (`CameraKeyframe`) en coordenadas esféricas; el easing
  indicado en un keyframe se aplica al tramo que **termina** en él.
