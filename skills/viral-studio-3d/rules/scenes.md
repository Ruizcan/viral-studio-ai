# Escenas declarativas

Una `Scene3D` contiene: `config`, `camera` (keyframes + vibración), `sun`, `elements`,
`exposure` y `vignette`. Elementos disponibles (campo `type` en JSON):

- `background`: degradado + nebulosa procedural.
- `starfield`: estrellas puntuales en una esfera lejana (sólo rota con la cámara).
- `planet`: Tierra procedural (continentes, océanos, nubes, ciudades, atmósfera).
- `particleRing`: anillo de partículas orbitales (Kepler simplificado), con `visibility`.
- `title`: título + subtítulo rasterizados con la tipografía del sistema, con `visibility`.

Buenas prácticas de encuadre vertical (9:16):
- El ancho visible es ~56 % del alto: un planeta de radio 1 llena el ancho a distancia ≈ 4.
- Usa `targetY` para dejar aire al título (positivo ⇒ el sujeto baja en pantalla).
- Mantén la cámara fuera de la atmósfera (distancia > 1.5 radios).
- Pon el momento cumbre entre el 60 % y el 90 % del video; títulos en el primer 40 %.
