# Sistema narrativo: director, calidad del guion, voz y dirección visual

Objetivo: que cada categoría tenga una estructura propia (no una sucesión de preguntas), que la
voz tenga una intención por fragmento usando sólo lo que cada motor admite de verdad, y que la
imagen acompañe lo que se narra. Los motores gráficos no se modificaron: la dirección visual sólo
elige valores que ya existían (plano, movimiento, transición, efecto, expresión, objeto).

Código (puro, sin Android, probado en JVM): `app/src/main/java/com/viralstudio/ai/narrative/story/`.

## Flujo

```
idea + categoría + duración
  └─ NarrativeDirector.plan      formato, gancho, nº de líneas, papel de cada línea,
                                 momentos de tiempo (sólo si encajan), ficción/divulgación
  └─ Qwen (1 llamada)            TITULO + N líneas numeradas, con UN ejemplo de otro tema
  └─ ScriptQuality               corrige sin modelo las marcas de tiempo; si el borrador copia
                                 el ejemplo o falla en ≥ la mitad de las líneas → 1 borrador más
                                 sin ejemplo (se queda el que tenga menos problemas);
                                 después reescribe SÓLO las líneas marcadas (1 llamada)
  └─ VoiceDirector.cues          intención, intensidad, ritmo, pausas y énfasis por línea
  └─ Qwen (1 llamada)            lugar, personaje, acción, cara y objeto por escena (listas cortas)
  └─ VisualDirector + código     plano, movimiento, transición, efecto y el instante del cambio
                                 visual, sincronizado con la palabra con énfasis
  └─ guion compacto              PLAN / ESCENA … rol= / NARRA / VOZ  →  NarrativeCompiler
```

El modelo toma las decisiones creativas (qué pasa en cada línea, qué se ve); el código decide
la estructura, los tiempos, el énfasis, la voz y la cámara.

## Formatos (`StoryFormat`) y cuándo se eligen

| Formato | Papeles | Se elige sobre todo para |
|---|---|---|
| Progresión temporal | gancho → momentos → giro | historias con días/noches/años («sin dormir», «cada noche») |
| Causa y consecuencia | gancho → causa → mecanismo → consecuencia → cierre | educativo, médico, «por qué» |
| Giro inesperado | gancho → planteamiento → desarrollo → tensión → giro → remate/cierre | historia, humor |
| Misterio con revelación | gancho → normalidad → pista → tensión → giro → revelación | terror |
| Explicación científica | gancho → mecanismo → dato → discusión → cierre | curiosidad, educativo |
| Situación cómica | gancho → contraste → desarrollo → escalada → ironía → remate | humor |
| Comparación | gancho → lado A / lado B → cierre | «vs», «antes y después», expectativa/realidad |
| Descubrimiento progresivo | gancho → descubrimientos → giro → revelación | curiosidad, terror |
| Escenario hipotético | pregunta → momentos o consecuencias → giro | «¿Qué pasaría si…?» |

Dentro de un lote de la Fábrica se penalizan los formatos y ganchos ya usados, para que diez
videos no tengan la misma estructura.

**Hipotéticos.** La pregunta es SOLO el gancho; el resto son consecuencias narradas. Si la idea es
personal («si nunca pudieras dormir») se usan los momentos del usuario: Segundo uno, Primer
minuto, Primera hora, Día uno, Día siete, Un mes después, Un año después (repartidos según la
duración). Si es global («si la Luna desapareciera») se narra una cadena de consecuencias sin
forzar «Día uno». Se marcan como ficción (rótulo «Escenario ficticio» o «· ficción») y el prompt
prohíbe presentar datos científicos como hechos.

**Ganchos (`HookType`).** Pregunta, afirmación sorprendente, situación inesperada, in medias res,
contradicción, revelación parcial y consecuencia llamativa. «¿Sabías que…?» se marca como gastado.

## Control de calidad antes de la voz (`ScriptQuality`)

Detecta: preguntas de más (máx. 1), líneas repetidas (similitud ≥ 0,6), líneas que no aportan nada
nuevo, arranques iguales en 3+ líneas, copia del ejemplo, relleno y cierres genéricos, rótulos
copiados del prompt, líneas cortas o largas, gancho que no coincide con el plan, cierre con
pregunta, marcas de tiempo ausentes o duplicadas (se corrigen sin modelo), revelación prematura en
terror, falta de tensión en terror, humor «explicado» («gracioso», «jaja»), cifras sin verificar
en divulgación, ficción presentada como ciencia, duración frente al objetivo, intención de voz
idéntica en todo el guion, énfasis que no está en el texto y tres escenas seguidas con el mismo
lugar y acción (en este caso se cambia la acción por una que exprese la intención).

Reparación: una llamada que ve el guion entero y reescribe sólo las líneas marcadas; cada
reescritura se acepta únicamente si el guion ENTERO queda con menos problemas y no duplica otra
línea. Lo demás se conserva palabra por palabra. Los avisos que quedan se muestran en la prueba
del guion. En divulgación (curiosidad, educativo) siempre se avisa de comprobar los datos: un
modelo de 1,5 B se equivoca (ver pruebas).

## Voz por fragmento (`VoiceDirector` → `NarrationDirector.fromCues`)

Cada línea lleva `VOZ: intencion=…; intensidad=…; ritmo=…; antes=…; despues=…; enfasis=…`.
Intenciones: curiosidad, sorpresa, suspenso, miedo, ironía, humor, seriedad, urgencia, calma,
revelación, tristeza, entusiasmo. Se deciden por el papel de la línea, la categoría y el texto.
Las instrucciones nunca van dentro del texto que se pronuncia.

| Control | Gemini TTS | Chatterbox LATAM (local) | Android TTS |
|---|---|---|---|
| Intención | estilo corto en inglés en `speech_metadata.style` («hushed and suspenseful…») | `exaggeration` 0,25–1 y `cfg` 0,2–0,7 por intención | — |
| Intensidad | adverbio en el estilo («subtly», «intensely») | escala `exaggeration` | — |
| Ritmo | «slow pace» / «brisk pace» | `cfg` ±0,08 | velocidad ±7 % |
| Tono | — | — | tono ±4 % |
| Énfasis | palabra en MAYÚSCULAS dentro del texto | **no admite** (no se simula) | **no admite** |
| Pausa antes/después | silencio REAL en la mezcla (los tres motores) | idem | idem |

La identidad vocal no cambia (misma voz y mismos rangos moderados). El informe de la voz lista
qué controles aplicó el motor y cuáles no admite.

**Medición en PC (Chatterbox, misma frase, 10 pasos):** con la semilla fija, las 8 intenciones
dan 6,2–7,0 s de audio y tono medio 218–242 Hz; cambiar sólo la semilla con ajustes neutros da
5,8–6,2 s y 214–242 Hz. Ni los extremos (`exaggeration` 0,3 frente a 1,5) muestran un patrón
consistente. **Conclusión: en esta exportación, los controles de Chatterbox cambian el audio, pero
no se ha demostrado que produzcan una interpretación emocional perceptible**; lo que sí cambia de
forma segura son las pausas reales y el texto. Gemini no se pudo probar aquí (no hay clave en el
entorno, como debe ser): falta escucharlo en el teléfono. No se declara que la interpretación
emocional funcione hasta escuchar el audio real.

## Dirección visual (`VisualDirector`)

- Plano por papel: gancho, giro, revelación y remate en primer plano; mecanismo, causa y pista
  en detalle; planteamiento, normalidad y cierre en general.
- Movimiento por intención (suspenso/miedo/sorpresa → acercar; calma/tristeza → alejar; humor →
  paneo y plano fijo en el remate; urgencia → temblor en terror); nunca el mismo tres veces seguidas.
- Transición por papel: destello en giros (negro en terror), corte seco en el remate, barrido en
  comparaciones, fundido entre momentos.
- El cambio de expresión (`luego=`) y la aparición del objeto (`aparece=`) se colocan en la
  fracción de la escena donde suena la palabra con énfasis o la que nombra el objeto.
- Rótulos: las marcas de tiempo («Día siete») y la marca de ficción en hipotéticos.
- Médico: el recurso 3D que NOMBRA la frase manda (si dice «plaquetas» se muestran plaquetas),
  gancho variado y estructura causa → mecanismo → consecuencia.

## «Probar solo el guion»

Muestra el plan narrativo, los controles reales del motor de voz elegido, y escena por escena el
texto, el papel, la intención (intensidad, ritmo, pausas, énfasis), lo que se verá y los avisos
del control de calidad. Permite:

- **Editar** el texto o la interpretación de una escena (se recompila sin llamar a la IA).
- **Regenerar esta escena** (una llamada a la IA local con el resto del guion como contexto).
- **Escuchar narración** sin renderizar (voz real con intenciones y pausas; queda en caché y el
  render la reutiliza, sin gastar cuota dos veces).
- **Comparar interpretaciones**: la escena con su intención prevista (A) y con otra elegida (B).
- **Aprobar y renderizar**.

La Fábrica sigue siendo totalmente automática.

## ¿Basta Qwen2.5-1.5B? (evaluación con el modelo real)

Pruebas completas en `docs/pruebas/narrativa-qwen-2026-12-10.md`.

- ✅ Estructura: cada categoría sale con su formato, su gancho y su arco de voz; los hipotéticos ya
  no son una cadena de preguntas (1 pregunta, consecuencias narradas, momentos en orden).
- ✅ Con un ejemplo de otro tema escribe mucho mejor que con instrucciones abstractas.
- ⚠️ Copia el ejemplo si su formato coincide mucho (medido: el ejemplo «nunca dormir» aparecía en
  las ideas del perro, el azúcar y los teléfonos). Mitigado: ejemplos de temas lejanos, detección
  de copia y borrador sin ejemplo. Tras el cambio: 4 de 5 hipotéticos sin copia; en el del perro 2 líneas, detectadas y señaladas.
- ❌ Divulgación: inventa fisiología («fístula nasal», «sella la nariz»). Por eso siempre se avisa
  de verificar; el médico usa sólo hechos verificados del tema.
- ⚠️ Humor flojo: las situaciones son correctas en estructura pero los remates rara vez son
  graciosos. La estructura y la pausa antes del remate ayudan; el contenido depende del modelo.
- Coste: 2–4 llamadas por guion (≈ 360–420 tokens de entrada y 120–230 de salida cada una).

Antes de cambiar de modelo conviene probar en el teléfono si un modelo de 3–4 B entra en memoria
y tiempo; mientras tanto el sistema mantiene la IA local y señala con claridad lo que hay que revisar.
