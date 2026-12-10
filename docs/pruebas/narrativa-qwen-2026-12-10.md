# Prueba real del sistema narrativo con Qwen2.5-1.5B (PC)

Fecha: 2026-12-10. Modelo: Qwen2.5-1.5B-Instruct q8 `.litertlm` (LiteRT-LM 0.20.1, el mismo archivo que usa la app), CPU x86 4 hilos.
Herramienta: `tools/llm-probe` (`narrativo @ideas.txt`), duración pedida 40 s. Cada bloque es la salida literal:
texto de cada escena, su papel, la intención de voz (intensidad, ritmo, pausas, énfasis), la decisión visual y el control de calidad.

## A. La misma idea en cinco categorías (ronda 2)

```
«Un hombre que no puede dejar de estornudar» · categoría pedida: humor · humor · situacion_comica · gancho consecuencia
TITULO: El estornudo diario de Emilio
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [estornudar]] Emilio era un hombre de negocios, de piel blanca, que llevaba meses sin estornudar.
   visual: casa_exterior · primer_plano/subir · quieto/dormido · trans corte · rótulo «El estornudo diario de Emilio»
2. [contraste · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [acostumbrado]] Para demostrar su lealtad, no se había acostumbrado a la humedad.
   visual: casa_exterior · general/acercar · quieto/dormido →0.59 sorpresa · trans barrido
3. [contraste · sorpresa 0.55 normal antes 0.0 después 0.15 énfasis [mantenerse]] La rutina de trabajo lo obligaba a mantenerse activo.
   visual: casa_exterior · medio/acercar · sorpresa/dormido →0.65 sorpresa · trans barrido
4. [desarrollo · humor 0.57 normal antes 0.0 después 0.15 énfasis [estornudo, recordar]] Para distraerse, usaba una mascarilla de colores, pero cada estornudo le hacía recordar su rutina diaria.
   visual: casa_exterior · detalle/paneo_izq · quieto/dormido · trans corte
5. [escalada · humor 0.75 rapido antes 0.0 después 0.15 énfasis [estornudo]] El estornudo era un hábito, como el de tomar el café.
   visual: casa_exterior · medio/paneo_izq · quieto/dormido · trans corte
6. [ironia · ironia 0.62 normal antes 0.0 después 0.15 énfasis [estornudo]] En una reunión con los socios, se presentó con un estornudo.
   visual: casa_exterior · general/paneo_der · senalar/dormido · trans corte
7. [remate · humor 0.8 normal antes 0.45 después 0.55 énfasis [empujón]] En la imagen, un empujón, un gesto que hizo reír a todos.
   visual: casa_exterior · primer_plano/fijo · quieto/dormido →0.31 feliz · trans corte

Control de calidad:
Revisión inicial: 1 avisos
  · Línea 4: demasiado corta (7 palabras): falta lo que pasa
Línea 4 reescrita (1 → 0 problemas): Para distraerse, usaba una mascarilla de colores, pero cada estornudo le hacía recordar su rutina diaria.
Revisión final: sin problemas
```

```
«Un hombre que no puede dejar de estornudar» · categoría pedida: terror · terror · misterio_revelacion · gancho in_medias_res
TITULO: El estornudo que no se para
1. [gancho · suspenso 0.6 lento antes 0.0 después 0.5 énfasis [temprano]] Leo, un hombre de 35 años, se levanta cada mañana temprano.
   visual: dormitorio · primer_plano/acercar · despertar/enojo · trans corte · rótulo «El estornudo que no se para» · telefono@0.82
2. [normalidad · calma 0.42 lento antes 0.0 después 0.15 énfasis [teléfono, pantalla]] No puede evitar que las gotas de su estornudo se acumulen en la pantalla de su teléfono.
   visual: casa_exterior · general/alejar · llorar/sorpresa · trans negro
3. [normalidad · calma 0.45 lento antes 0.0 después 0.15 énfasis [9:00]] El estornudo siempre se detiene exactamente a las 9:00 de la noche.
   visual: casa_exterior · medio/paneo_izq · senalar/curioso · trans negro
4. [pista · suspenso 0.65 lento antes 0.0 después 0.35 énfasis [ronroneante]] Cada noche, Leo llama a un número desconocido y escucha un sonido ronroneante.
   visual: estudio · detalle/acercar · mirar/pensativo · trans negro · laptop@0.82
5. [tension · miedo 0.85 lento antes 0.0 después 0.15 énfasis [estornudar, interrumpe]] Las llamadas se interrumpe en el momento exacto cuando Leo está a punto de estornudar.
   visual: estudio · primer_plano/acercar · hablar/curioso →0.84 miedo · trans negro · laptop@0.84
6. [giro · miedo 0.92 lento antes 0.3 después 0.15 énfasis [terminar]] El estornudo siempre es más fuerte al terminar la llamada.
   visual: estudio · primer_plano/paneo_der · hablar/curioso →0.64 miedo · trans negro · laptop@0.64
7. [revelacion · revelacion 0.95 lento antes 0.5 después 0.55 énfasis [pantalla, mensaje]] Cuando Leo abre el teléfono, el estornudo sigue, pero en lugar de la pantalla negra, aparece un mensaje: "Hasta mañana, Leo".
   visual: casa_exterior · primer_plano/acercar · escribir/curioso →0.55 sorpresa · trans negro

Control de calidad:
Revisión inicial: sin problemas
```

```
«Un hombre que no puede dejar de estornudar» · categoría pedida: curiosidad · curiosidad · explicacion_cientifica · gancho afirmacion
TITULO: Por qué el hombre siempre estornuda
1. [gancho · sorpresa 0.6 normal antes 0.0 después 0.3 énfasis [estornude]] El hombre siempre estornuda, pero no porque se estornude.
   visual: dormitorio · primer_plano/acercar · quieto/dormido →0.8 sorpresa · trans corte · rótulo «Por qué el hombre siempre estornuda»
2. [mecanismo · curiosidad 0.4 normal antes 0.0 después 0.15 énfasis [involuntariamente]] El hombre, cada vez que se siente nervioso, se estornuda involuntariamente.
   visual: aula · detalle/subir · caminar/curioso · trans fundido · telefono@0.74
3. [mecanismo · curiosidad 0.4 normal antes 0.0 después 0.15 énfasis [contraen]] Los vasos sanguíneos de la garganta se contraen.
   visual: casa_exterior · detalle/subir · quieto/dormido · trans fundido
4. [dato · sorpresa 0.57 normal antes 0.0 después 0.15 énfasis [congestion]] Esta acción ayuda a liberar la congestion en la garganta.
   visual: casa_exterior · detalle/acercar · quieto/dormido →0.54 sorpresa · trans fundido
5. [dato · sorpresa 0.6 normal antes 0.0 después 0.15 énfasis [beneficioso]] Una hipótesis sugiere que estornudar puede ser beneficioso.
   visual: casa_exterior · general/paneo_der · sorpresa/dormido →0.77 sorpresa · trans fundido
6. [discusion · curiosidad 0.62 normal antes 0.0 después 0.15 énfasis [nervioso]] La próxima vez que te pase, piensa en el sistema nervioso.
   visual: casa_exterior · general/subir · quieto/dormido · trans fundido
7. [cierre · curiosidad 0.45 normal antes 0.0 después 0.4 énfasis [estornudas]] ¿Qué te parece si te estornudas cuando te sientas nervioso?
   visual: casa_exterior · medio/acercar · quieto/dormido · trans fundido

Control de calidad:
Revisión inicial: 11 avisos
  · Línea 3: copia el ejemplo de otro tema
  · Línea 6: copia el ejemplo de otro tema
  · Línea 2: demasiado corta (6 palabras): falta lo que pasa
  · Línea 4: demasiado corta (6 palabras): falta lo que pasa
  · Línea 7: demasiado corta (5 palabras): falta lo que pasa
  · Línea 7: termina con una pregunta en lugar de un cierre
  · Guion: divulgación generada por un modelo local pequeño: comprueba los datos antes de publicar
  · Guion: dura unos 21 s; el objetivo es 40 s
  · Línea 7: amplíala con un detalle concreto: el video queda corto
  · Línea 2: amplíala con un detalle concreto: el video queda corto
  · Línea 4: amplíala con un detalle concreto: el video queda corto
Línea 2 reescrita (9 → 5 problemas): El hombre, cada vez que se siente nervioso, se estornuda involuntariamente.
Línea 3: la versión nueva no mejoraba (5 → 6); se conserva la original.
Línea 4 reescrita (5 → 4 problemas): Esta acción ayuda a liberar la congestion en la garganta.
Línea 6: la versión nueva no mejoraba (4 → 9); se conserva la original.
Línea 7 reescrita (4 → 3 problemas): ¿Qué te parece si te estornudas cuando te sientas nervioso?
Revisión final: 4 avisos (se muestran en la prueba del guion)
  · Línea 3: copia el ejemplo de otro tema
  · Línea 6: copia el ejemplo de otro tema
  · Línea 7: termina con una pregunta en lugar de un cierre
  · Guion: divulgación generada por un modelo local pequeño: comprueba los datos antes de publicar
```

```
«Un hombre que no puede dejar de estornudar» · categoría pedida: educativo · educativo · explicacion_cientifica · gancho pregunta
TITULO: ¿Por qué el hombre no puede dejar de estornudar?
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [estornudas]] ¿Qué ocurre en tu cuerpo cuando estornudas?
   visual: dormitorio · primer_plano/subir · caminar/sorpresa · trans corte · rótulo «¿Por qué el hombre no puede dejar de…» · telefono@0.72
2. [mecanismo · calma 0.4 lento antes 0.0 después 0.15 énfasis [estornudar]] Tu garganta, al estornudar, se infla y se contrai.
   visual: casa_exterior · detalle/alejar · correr/enojo · trans fundido
3. [mecanismo · calma 0.4 lento antes 0.0 después 0.15 énfasis [nariz]] Esto provoca que se expulse aire a través de tu nariz.
   visual: hospital · detalle/alejar · hablar/curioso · trans fundido · reloj_arena@0.86
4. [dato · curiosidad 0.57 normal antes 0.0 después 0.15 énfasis [mecanismo]] ¿Sabías que hay un mecanismo para evitar que se escape aire?
   visual: espacio · detalle/subir · mirar/neutral · trans fundido · laptop@0.33
5. [dato · sorpresa 0.6 normal antes 0.0 después 0.15 énfasis [contracción]] El estornudo provoca una contracción muscular que sella el nariz.
   visual: ciudad · detalle/acercar · llorar/enojo →0.39 sorpresa · trans fundido
6. [discusion · curiosidad 0.62 normal antes 0.0 después 0.15 énfasis [contracción]] Esta contracción, llamada "fistula nasal", bloquea la salida del aire.
   visual: parque · general/subir · senalar/sorpresa · trans fundido · icono_cerebro@0.11
7. [cierre · calma 0.45 lento antes 0.0 después 0.4 énfasis [estornudar]] Finalmente, el hombre no puede evitar estornudar, ya que no puede abrir el nariz.
   visual: estudio · general/alejar · usar_telefono/curioso · trans fundido · reloj_arena@0.47

Control de calidad:
Revisión inicial: 3 avisos
  · Línea 4: pregunta de más (máximo 1 en todo el guion): conviértela en una afirmación o un hecho
  · Línea 4: «¿Sabías que…?» es un gancho gastado
  · Guion: divulgación generada por un modelo local pequeño: comprueba los datos antes de publicar
Línea 4: la versión nueva no mejoraba (2 → 1); se conserva la original.
Revisión final: 3 avisos (se muestran en la prueba del guion)
  · Línea 4: pregunta de más (máximo 1 en todo el guion): conviértela en una afirmación o un hecho
  · Línea 4: «¿Sabías que…?» es un gancho gastado
  · Guion: divulgación generada por un modelo local pequeño: comprueba los datos antes de publicar
```

```
«Un hombre que no puede dejar de estornudar» · categoría pedida: historia · historia · giro_inesperado · gancho situacion
TITULO: El estornudo insaciable
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [estornudo]] Tomás entró en el restaurante con el estómago llena, pero el estornudo no.
   visual: cocina · primer_plano/subir · bostezar/enojo · trans corte · rótulo «El estornudo insaciable»
2. [planteamiento · calma 0.4 lento antes 0.0 después 0.15 énfasis [funcionó]] Al principio, pensó que era una broma, pero no funcionó.
   visual: estudio · general/alejar · hablar/neutral · trans fundido · laptop@0.81
3. [planteamiento · calma 0.4 lento antes 0.0 después 0.15 énfasis [ayudó]] Se sentó frente a la ventana y cerró los ojos, pero no lo ayudó.
   visual: casa_exterior · general/alejar · mirar/sorpresa · trans fundido
4. [desarrollo · curiosidad 0.57 normal antes 0.0 después 0.15 énfasis [estornudo]] La humedad de la manta le llegó al estómago, pero no al estornudo.
   visual: estudio · detalle/subir · hablar/neutral · trans fundido · laptop@0.82
5. [tension · suspenso 0.75 lento antes 0.0 después 0.35 énfasis [solución]] Se levantó para buscar una solución, pero ya era tarde.
   visual: ciudad · primer_plano/acercar · senalar/enojo · trans fundido
6. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [minutos]] Tomás quedó sentado, viendo cómo se le pasaban los minutos.
   visual: parque · primer_plano/acercar · hablar/curioso →0.84 sorpresa · trans destello
7. [cierre · calma 0.45 lento antes 0.0 después 0.4 énfasis [cansada]] En la mesa de enfrente, una mirada cansada se fijó en él.
   visual: estudio · general/alejar · hablar/neutral · trans fundido · laptop@0.6

Control de calidad:
Revisión inicial: sin problemas
```

## B. Ideas hipotéticas, humor y terror tras las correcciones (ronda 3)

```
«¿Qué pasaría si nunca pudieras dormir?» · categoría pedida: auto · hipotetico · escenario_hipotetico · gancho pregunta
TITULO: Si nunca pudieras dormir
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [pudieras]] ¿Qué pasaría si nunca pudieras dormir?
   visual: dormitorio · primer_plano/subir · dormir/dormido · trans corte · rótulo «Si nunca pudieras dormir» · zzz@0.57
2. [momento · sorpresa 0.5 normal antes 0.0 después 0.15 énfasis [prevista]] Segundo uno. Te despiertas antes de la hora prevista.
   visual: casa_exterior · general/acercar · caminar/enojo →0.8 sorpresa · trans fundido · rótulo «Segundo uno»
3. [momento · entusiasmo 0.55 rapido antes 0.0 después 0.15 énfasis [prevista]] Primera hora. Te despertas antes de la hora prevista.
   visual: estudio · medio/paneo_izq · hablar/curioso · trans fundido · rótulo «Primera hora» · laptop@0.8
4. [momento · curiosidad 0.6 normal antes 0.0 después 0.15 énfasis [extras]] Día siete. Tu sueño está lleno de sueños extras.
   visual: ciudad · general/subir · pensar/pensativo · trans fundido · rótulo «Día siete»
5. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [extras]] Un año después. Tu sueño está lleno de sueños extras.
   visual: parque · primer_plano/acercar · mirar/sorpresa →0.84 sorpresa · trans destello · rótulo «Un año después · ficción»

Control de calidad:
Línea 2: momento corregido sin modelo → «Segundo uno. Te despiertas antes de la hora prevista.»
Línea 3: momento corregido sin modelo → «Primera hora. Te despertas antes de la hora prevista.»
Línea 4: momento corregido sin modelo → «Día siete. Tu sueño está lleno de sueños extras.»
Línea 5: momento corregido sin modelo → «Un año después. Tu sueño está lleno de sueños extras.»
Revisión inicial: 10 avisos
  · Línea 3: repite lo dicho en la línea 2
  · Línea 5: repite lo dicho en la línea 4
  · Línea 2: demasiado corta (7 palabras): falta lo que pasa
  · Línea 3: demasiado corta (7 palabras): falta lo que pasa
  · Línea 4: demasiado corta (7 palabras): falta lo que pasa
  · Línea 5: demasiado corta (7 palabras): falta lo que pasa
  · Guion: dura unos 17 s; el objetivo es 40 s
  · Línea 2: amplíala con un detalle concreto: el video queda corto
  · Línea 3: amplíala con un detalle concreto: el video queda corto
  · Línea 4: amplíala con un detalle concreto: el video queda corto
Línea 2: la versión nueva no mejoraba (9 → 9); se conserva la original.
Línea 3: la versión nueva no mejoraba (9 → 9); se conserva la original.
Línea 4: la versión nueva no mejoraba (9 → 9); se conserva la original.
Línea 5: la versión nueva no mejoraba (9 → 9); se conserva la original.
Revisión final: 10 avisos (se muestran en la prueba del guion)
  · Línea 3: repite lo dicho en la línea 2
  · Línea 5: repite lo dicho en la línea 4
  · Línea 2: demasiado corta (7 palabras): falta lo que pasa
  · Línea 3: demasiado corta (7 palabras): falta lo que pasa
  · Línea 4: demasiado corta (7 palabras): falta lo que pasa
  · Línea 5: demasiado corta (7 palabras): falta lo que pasa
  · Guion: dura unos 17 s; el objetivo es 40 s
  · Línea 2: amplíala con un detalle concreto: el video queda corto
  · Línea 3: amplíala con un detalle concreto: el video queda corto
  · Línea 4: amplíala con un detalle concreto: el video queda corto
```

```
«¿Qué pasaría si la Luna desapareciera?» · categoría pedida: auto · hipotetico · escenario_hipotetico · gancho pregunta
TITULO: ¿Qué pasaría si la Luna desapareciera?
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [noche]] ¿Qué cambios habría en la noche?
   visual: casa_exterior · primer_plano/subir · quieto/neutral · trans corte · rótulo «¿Qué pasaría si la Luna desapareciera?»
2. [momento · sorpresa 0.5 normal antes 0.0 después 0.15 énfasis [brillando]] Primera semana. La Luna desaparecería, pero el cielo seguiría brillando con la luna llena.
   visual: casa_exterior · general/acercar · caminar/sorpresa →0.67 sorpresa · trans fundido · telefono@0.67
3. [momento · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [turbias, cambiaría]] Dos semanas. El océano cambiaría, con las olas más altas y las aguas más turbias.
   visual: ciudad · medio/acercar · caminar/curioso →0.87 sorpresa · trans fundido · lupa@0.87
4. [momento · entusiasmo 0.56 rapido antes 0.0 después 0.15 énfasis [neblinas]] Dos meses. El clima cambiaría, con más neblinas y días más largos.
   visual: casa_exterior · general/paneo_izq · despertar/enojo · trans fundido
5. [momento · curiosidad 0.59 normal antes 0.0 después 0.15 énfasis [agricultura, diferente]] Un año. El mundo se vería diferente, con cambios en la agricultura y la vida marina.
   visual: ciudad · medio/subir · quieto/curioso · trans fundido
6. [momento · seriedad 0.62 normal antes 0.0 después 0.15 énfasis [volcánicas]] Cinco años. Los desastres naturales podrían aumentar, como las erupciones volcánicas.
   visual: ciudad · general/fijo · mirar/triste · trans fundido
7. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [realidad, adaptarse]] Cien años. La Luna desaparecería definitivamente, y los humanos tendrían que adaptarse a esta nueva realidad.
   visual: casa_exterior · primer_plano/acercar · quieto/neutral →0.88 sorpresa · trans destello · rótulo «Escenario ficticio» · laptop@0.88

Control de calidad:
Revisión inicial: sin problemas
```

```
«¿Qué pasaría si pudieras leer la mente de tu perro?» · categoría pedida: auto · hipotetico · escenario_hipotetico · gancho pregunta
TITULO: ¿Qué pasaría si pudieras leer la mente de tu perro?
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [pudieras]] ¿Qué pasaría si mañana pudieras leer la mente de tu perro?
   visual: dormitorio · primer_plano/subir · mirar/sorpresa · trans corte · rótulo «¿Qué pasaría si pudieras leer la mente…»
2. [momento · sorpresa 0.5 normal antes 0.0 después 0.15 énfasis [respuesta]] Segundo uno. Tu perro te observa con sus ojos brillantes, esperando tu respuesta.
   visual: sala · general/acercar · hablar/neutral →0.85 sorpresa · trans fundido · rótulo «Segundo uno» · telefono@0.85
3. [momento · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [importante]] Primer minuto. El perro se pone nervioso, como si supiera que algo importante está por venir.
   visual: espacio · medio/acercar · caminar/curioso →0.7 sorpresa · trans fundido · rótulo «Primer minuto»
4. [momento · entusiasmo 0.56 rapido antes 0.0 después 0.15 énfasis [experimenta]] Primera hora. El perro se esfuerza por comunicarse, luchando contra el miedo que experimenta.
   visual: casa_exterior · general/paneo_izq · hablar/curioso · trans fundido · rótulo «Primera hora»
5. [momento · curiosidad 0.59 normal antes 0.0 después 0.15 énfasis [ausencia, soportar]] Día siete. Tu perro ha pasado tanto tiempo en tus brazos que ya no puede soportar la ausencia.
   visual: ciudad · medio/subir · hablar/neutral · trans fundido · rótulo «Día siete»
6. [momento · seriedad 0.62 normal antes 0.0 después 0.15 énfasis [evolucionado]] Un mes después. Tu perro ha crecido y madurado, y tu relación ha evolucionado con el tiempo.
   visual: parque · general/fijo · pensar/neutral · trans fundido · rótulo «Un mes después»
7. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [podrías, profunda]] Un año después. La relación entre tú y tu perro es más profunda que nunca, y tú sabes que no podrías vivir sin él.
   visual: estudio · primer_plano/acercar · hablar/neutral →0.79 sorpresa · trans destello · rótulo «Un año después · ficción»

Control de calidad:
Revisión inicial: 3 avisos
  · Línea 5: empieza igual que otras 2 líneas («tu perro»)
  · Línea 6: empieza igual que otras 2 líneas («tu perro»)
  · Línea 1: copia el ejemplo de otro tema
Línea 1: la versión nueva no mejoraba (3 → 3); se conserva la original.
Línea 5: la versión nueva no mejoraba (3 → 3); se conserva la original.
Línea 6: la versión nueva no mejoraba (3 → 2); se conserva la original.
Revisión final: 3 avisos (se muestran en la prueba del guion)
  · Línea 5: empieza igual que otras 2 líneas («tu perro»)
  · Línea 6: empieza igual que otras 2 líneas («tu perro»)
  · Línea 1: copia el ejemplo de otro tema
```

```
«¿Qué pasaría si dejaras de comer azúcar un mes?» · categoría pedida: auto · hipotetico · escenario_hipotetico · gancho pregunta
TITULO: ¿Qué pasaría si dejaras de comer azúcar un mes?
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [azúcar]] ¿Qué pasaría si dejabas de comer azúcar un mes?
   visual: cocina · primer_plano/subir · sorpresa/neutral · trans corte · rótulo «¿Qué pasaría si dejaras de comer azúcar…»
2. [momento · sorpresa 0.5 normal antes 0.0 después 0.15 énfasis [cuerpo]] Segundo uno. Puedes sentir la falta de azúcar en tu cuerpo.
   visual: estudio · general/acercar · mirar/curioso →0.85 sorpresa · trans fundido · rótulo «Segundo uno» · laptop@0.85
3. [momento · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [deshidrata]] Primer minuto. Los labios se secan y el cuerpo se deshidrata.
   visual: estudio · medio/acercar · senalar/neutral →0.79 sorpresa · trans fundido · rótulo «Primer minuto» · reloj_arena@0.79
4. [momento · entusiasmo 0.56 rapido antes 0.0 después 0.15 énfasis [superficie]] Primera hora. Tu piel puede dejar rastro de azúcar en la superficie.
   visual: parque · general/paneo_izq · acostarse/dormido · trans fundido · rótulo «Primera hora» · zzz@0.81
5. [momento · curiosidad 0.59 normal antes 0.0 después 0.15 énfasis [reaccionar]] Día siete. Los músculos pueden reaccionar a la falta de azúcar.
   visual: casa_exterior · medio/subir · hablar/neutral · trans fundido · rótulo «Día siete» · telefono@0.49
6. [momento · seriedad 0.62 normal antes 0.0 después 0.15 énfasis [corporal]] Un mes después. Puedes experimentar una reducción en la grasa corporal.
   visual: espacio · general/fijo · hablar/neutral · trans fundido · rótulo «Un mes después» · telefono@0.84
7. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [general]] Un año después. Podrías notar una mejora en tu salud general.
   visual: ciudad · primer_plano/acercar · sorpresa/neutral →0.84 sorpresa · trans destello · rótulo «Un año después · ficción» · telefono@0.84

Control de calidad:
Línea 3: momento corregido sin modelo → «Primer minuto. Los labios se secan y el cuerpo se deshidrata.»
Revisión inicial: sin problemas
```

```
«¿Y si todos los teléfonos del mundo se apagaran para siempre?» · categoría pedida: hipotetico · hipotetico · escenario_hipotetico · gancho pregunta
TITULO: ¿Y si todos los teléfonos del mundo se apagaran para siempre?
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [apagaran]] ¿Qué pasaría si todos los teléfonos del mundo se apagaran para siempre?
   visual: calle · primer_plano/subir · quieto/dormido · trans corte · rótulo «¿Y si todos los teléfonos del mundo se…» · telefono@0.38
2. [momento · sorpresa 0.5 normal antes 0.0 después 0.15 énfasis [sensación]] Segundo uno. Las personas miran el silencio de sus teléfonos, sintiendo una ligera sensación de abandono.
   visual: casa_exterior · general/acercar · mirar/sorpresa →0.77 sorpresa · trans fundido · rótulo «Segundo uno» · telefono@0.49
3. [momento · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [llamadas, mensajes]] Primer minuto. Se apagaron los teléfonos de todo el mundo, y los usuarios no recibían ni mensajes ni llamadas.
   visual: casa_exterior · medio/acercar · quieto/enojo →0.88 sorpresa · trans fundido · rótulo «Primer minuto» · telefono@0.3
4. [momento · entusiasmo 0.56 rapido antes 0.0 después 0.15 énfasis [importante, inquietud]] Primera hora. Los usuarios de los teléfonos comenzaron a sentir una ligera inquietud, como si algo importante se hubiera perdido.
   visual: casa_exterior · general/paneo_izq · quieto/curioso · trans fundido · rótulo «Primera hora» · telefono@0.28
5. [momento · curiosidad 0.59 normal antes 0.0 después 0.15 énfasis [familiares, mensajes]] Día siete. Se ha pasado un mes desde que los teléfonos se apagaron, y la gente comienza a notar que no recibe llamadas ni mensajes de amigos y familiares.
   visual: casa_exterior · medio/subir · pensar/curioso · trans fundido · rótulo «Día siete» · telefono@0.31
6. [momento · seriedad 0.62 normal antes 0.0 después 0.15 énfasis [electrónicos, ausencia]] Un mes después. Se han pasado tres meses desde que los teléfonos se apagaron, y los usuarios comienzan a notar cambios en su entorno, como el silencio en la calle y la ausencia de sonidos electrónicos.
   visual: casa_exterior · general/fijo · quieto/curioso · trans fundido · rótulo «Un mes después» · telefono@0.29
7. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [desorientación, realidad]] Un año después. Se ha pasado un año desde que los teléfonos se apagaron, y los usuarios comienzan a sentir una ligera desorientación, como si hubieran perdido una parte de su realidad digital.
   visual: casa_exterior · primer_plano/acercar · quieto/curioso →0.61 sorpresa · trans destello · rótulo «Un año después · ficción» · telefono@0.28

Control de calidad:
Línea 3: momento corregido sin modelo → «Primer minuto. Se apagaron los teléfonos de todo el mundo, y los usuarios no recibían ni mensajes ni llamadas.»
Revisión inicial: 2 avisos
  · Línea 6: demasiado larga (33 palabras) para una escena
  · Guion: dura unos 64 s; el objetivo es 40 s
Línea 6: la versión nueva no mejoraba (1 → 1); se conserva la original.
Revisión final: 2 avisos (se muestran en la prueba del guion)
  · Línea 6: demasiado larga (33 palabras) para una escena
  · Guion: dura unos 64 s; el objetivo es 40 s
```

```
«Mi abuela aprende a usar el celular» · categoría pedida: humor · humor · situacion_comica · gancho consecuencia
TITULO: Mi abuela aprende a usar el celular
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [televisión, celular]] Paula, una niña de 10 años, se despertó con un anuncio en la televisión sobre cómo usar el celular.
   visual: dormitorio · primer_plano/subir · despertar/sorpresa · trans corte · rótulo «Mi abuela aprende a usar el celular» · television@0.61
2. [contraste · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [aprender]] Paula, ansiosa, decidió ayudar a su abuela a aprender.
   visual: casa_exterior · general/acercar · mirar/neutral →0.81 sorpresa · trans barrido
3. [contraste · sorpresa 0.55 normal antes 0.0 después 0.15 énfasis [funciona]] Paula explicó a su abuela los beneficios del celular y cómo funciona.
   visual: aula · medio/acercar · hablar/curioso →0.84 sorpresa · trans barrido · icono_cerebro@0.84
4. [desarrollo · humor 0.57 normal antes 0.0 después 0.15 énfasis [mensajes]] Paula intentó enseñarle a su abuela cómo hacer llamadas, enviar mensajes y ver videos.
   visual: espacio · detalle/paneo_izq · usar_telefono/curioso · trans corte · telefono@0.72
5. [escalada · humor 0.75 rapido antes 0.0 después 0.15 énfasis [confundió]] Aunque su abuela intentó aprender, se quedó confundida y se confundió.
   visual: aula · medio/paneo_izq · llorar/enojo · trans corte
6. [ironia · ironia 0.62 normal antes 0.0 después 0.15 énfasis [términos]] Paula intentó ayudar a su abuela a entender los términos del celular.
   visual: parque · general/paneo_der · mirar/neutral · trans corte · icono_corazon@0.68
7. [remate · curiosidad 0.8 normal antes 0.45 después 0.55 énfasis [Paula, parecido]] Cuando Paula finalmente logró que su abuela entendiera, su abuela se quedó mirándola con una sonrisa y dijo: "¿Qué te ha parecido, Paula?
   visual: casa_exterior · primer_plano/subir · senalar/curioso →0.09 curioso · trans corte

Control de calidad:
Revisión inicial: 1 avisos
  · Línea 7: termina con una pregunta en lugar de un cierre
Línea 7: la versión nueva no mejoraba (1 → 1); se conserva la original.
Revisión final: 1 avisos (se muestran en la prueba del guion)
  · Línea 7: termina con una pregunta en lugar de un cierre
```

```
«La casa de al lado lleva años vacía» · categoría pedida: terror · terror · misterio_revelacion · gancho in_medias_res
TITULO: La casa de al lado lleva años vacía
1. [gancho · suspenso 0.6 lento antes 0.0 después 0.5 énfasis [extraño, viento]] Tomás mira la foto de la casa de al lado y suena extraño el viento.
   visual: casa_exterior · primer_plano/acercar · quieto/neutral · trans corte · rótulo «La casa de al lado lleva años vacía» · linterna@0.71
2. [normalidad · calma 0.42 lento antes 0.0 después 0.15 énfasis [escalera]] Una noche, escucha un rumor extraño en la escalera.
   visual: casa_exterior · general/alejar · quieto/neutral · trans negro
3. [normalidad · calma 0.45 lento antes 0.0 después 0.15 énfasis [femenina]] El sonido cambia a una voz femenina que habla en un tono ronco.
   visual: estudio · general/alejar · mirar/curioso · trans negro · laptop@0.43
4. [pista · suspenso 0.65 lento antes 0.0 después 0.35 énfasis [pasillo, vestida]] Tomás ve a una mujer vestida con una manta en el pasillo de la casa.
   visual: pasillo · detalle/acercar · mirar/sorpresa · trans negro
5. [tension · miedo 0.85 lento antes 0.0 después 0.15 énfasis [cerrados]] La mujer avanza con lentitud, sus ojos están cerrados.
   visual: estudio · primer_plano/acercar · miedo/curioso →0.81 miedo · trans negro
6. [giro · miedo 0.92 lento antes 0.3 después 0.15 énfasis [linterna]] Tomás coge la linterna y decide entrar en la casa.
   visual: casa_exterior · primer_plano/paneo_der · hablar/enojo →0.3 miedo · trans negro · linterna@0.3
7. [revelacion · revelacion 0.95 lento antes 0.5 después 0.55 énfasis [desaparecida, estado]] En el sótano, encuentra una carta de la mujer en la que dice que ha estado desaparecida años atrás.
   visual: estudio · primer_plano/acercar · mirar/sorpresa →0.74 sorpresa · trans negro

Control de calidad:
Revisión inicial: sin problemas
```

## C. Ronda 4 (reintento sin ejemplo para borradores flojos)

```
«¿Qué pasaría si nunca pudieras dormir?» · categoría pedida: auto · hipotetico · escenario_hipotetico · gancho pregunta
TITULO: ¿Qué pasaría si nunca pudieras dormir?
1. [gancho · curiosidad 0.6 normal antes 0.0 después 0.3 énfasis [pudieras]] ¿Qué pasaría si nunca pudieras dormir?
   visual: dormitorio · primer_plano/subir · dormir/dormido · trans corte · rótulo «¿Qué pasaría si nunca pudieras dormir?» · zzz@0.57
2. [momento · sorpresa 0.5 normal antes 0.0 después 0.15 énfasis [despierto]] Segundo uno. Te quedas despierto por horas, mirando las horas.
   visual: sala · general/acercar · caminar/enojo →0.38 sorpresa · trans fundido · rótulo «Segundo uno»
3. [momento · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [despertar]] Primer minuto. Te sientes agotado al despertar, con la mente en blanco.
   visual: espacio · medio/acercar · dormir/dormido →0.52 sorpresa · trans fundido · rótulo «Primer minuto» · zzz@0.52
4. [momento · entusiasmo 0.56 rapido antes 0.0 después 0.15 énfasis [sonido]] Primera hora. Notas que tus ojos se vuelven pesados y las orejas se llenan de sonido.
   visual: espacio · general/paneo_izq · despertar/feliz · trans fundido · rótulo «Primera hora»
5. [momento · curiosidad 0.59 normal antes 0.0 después 0.15 énfasis [relaciones]] Día siete. La falta de sueño te afecta en tu trabajo y relaciones.
   visual: casa_exterior · medio/subir · correr/curioso · trans fundido · rótulo «Día siete»
6. [momento · seriedad 0.62 normal antes 0.0 después 0.15 énfasis [soportar]] Un mes después. Te das cuenta de que no puedes soportar la rutina.
   visual: casa_exterior · general/fijo · caminar/enojo · trans fundido · rótulo «Un mes después»
7. [giro · sorpresa 0.8 normal antes 0.3 después 0.15 énfasis [encuentras]] Un año después. Te encuentras con que no puedes vivir sin dormir.
   visual: casa_exterior · primer_plano/acercar · despertar/enojo →0.31 sorpresa · trans destello · rótulo «Un año después · ficción»

Control de calidad:
Línea 2: momento corregido sin modelo → «Segundo uno. Te quedas despierto por horas, mirando las horas.»
Línea 3: momento corregido sin modelo → «Primer minuto. Te sientes agotado al despertar, con la mente en blanco.»
Línea 4: momento corregido sin modelo → «Primera hora. Notas que tus ojos se vuelven pesados y las orejas se llenan de sonido.»
Línea 5: momento corregido sin modelo → «Día siete. La falta de sueño te afecta en tu trabajo y relaciones.»
Línea 6: momento corregido sin modelo → «Un mes después. Te das cuenta de que no puedes soportar la rutina.»
Línea 7: momento corregido sin modelo → «Un año después. Te encuentras con que no puedes vivir sin dormir.»
Revisión inicial: sin problemas
```

```
«Mi abuela aprende a usar el celular» · categoría pedida: humor · humor · situacion_comica · gancho situacion
TITULO: Mi abuela aprende a usar el celular
1. [gancho · ironia 0.6 normal antes 0.0 después 0.3 énfasis [celular, usando]] Ana, mi abuela, se pone nerviosa al ver cómo las otras mamás están usando el celular.
   visual: dormitorio · primer_plano/paneo_izq · mirar/sorpresa · trans corte · rótulo «Mi abuela aprende a usar el celular» · telefono@0.87
2. [contraste · sorpresa 0.52 normal antes 0.0 después 0.15 énfasis [teléfono]] Ella, que nunca ha tenido un teléfono, se acerca al teléfono con miedo.
   visual: calle · general/acercar · caminar/enojo →0.42 sorpresa · trans barrido
3. [contraste · sorpresa 0.55 normal antes 0.0 después 0.15 énfasis [simple, juego]] Mientras la abuela toca las teclas, su abuelo se ríe y le dice que es un juego muy simple.
   visual: estudio · medio/acercar · hablar/neutral →0.89 sorpresa · trans barrido · laptop@0.89
4. [desarrollo · humor 0.57 normal antes 0.0 después 0.15 énfasis [divertida, aprendido]] Ana se da cuenta de que la abuela ha aprendido a usar el teléfono de una manera absurda y divertida.
   visual: casa_exterior · detalle/paneo_izq · usar_telefono/curioso · trans corte · telefono@0.56
5. [escalada · humor 0.75 rapido antes 0.0 después 0.15 énfasis [importante]] Su abuela comienza a hacer llamadas, pero no para nada importante.
   visual: ciudad · medio/paneo_izq · llorar/triste · trans corte
6. [ironia · ironia 0.62 normal antes 0.0 después 0.15 énfasis [disfrutando, llamadas]] Ana se sorprende al ver cómo su abuela está muy cómoda con el teléfono y parece estar disfrutando de las llamadas.
   visual: parque · general/paneo_der · usar_telefono/null · trans corte · telefono@0.54
7. [remate · humor 0.8 normal antes 0.45 después 0.55 énfasis [aprender, usarlo]] Finalmente, Ana se acerca y le dice a su abuela que el teléfono es muy útil y que ella también puede aprender a usarlo.
   visual: espacio · primer_plano/fijo · usar_telefono/feliz →0.82 feliz · trans corte · telefono@0.47

Control de calidad:
Revisión inicial: 1 avisos
  · Línea 4: dice que algo es gracioso en vez de mostrarlo
Línea 4: la versión nueva no mejoraba (1 → 1); se conserva la original.
Revisión final: 1 avisos (se muestran en la prueba del guion)
  · Línea 4: dice que algo es gracioso en vez de mostrarlo
```

## D. Chatterbox LATAM: la misma frase con cada intención (PC, es_mx_f1, 10 pasos, semilla 7)

```
carga 26.4 s
1neutro exag=0.5 cfg=0.5 ? voz 175 tokens ? audio 6.96 s
2calma exag=0.31 cfg=0.42 ? voz 162 tokens ? audio 6.44 s
3suspenso exag=0.66 cfg=0.22 ? voz 164 tokens ? audio 6.52 s
4miedo exag=0.84 cfg=0.22 ? voz 174 tokens ? audio 6.92 s
5sorpresa exag=0.92 cfg=0.35 ? voz 167 tokens ? audio 6.64 s
6humor exag=0.82 cfg=0.4 ? voz 156 tokens ? audio 6.20 s
7entusiasmo exag=0.97 cfg=0.43 ? voz 172 tokens ? audio 6.84 s
8urgencia exag=0.83 cfg=0.68 ? voz 159 tokens ? audio 6.32 s
archivo        dur s    voz s   F0 med F0 rango energ.var   pausas
1neutro.wav     6.96     5.14      220      119     5.663        2
2calma.wav      6.44     4.66      224      123     5.249        1
3suspenso.wa    6.52     4.83      235      116     5.294        1
4miedo.wav      6.92     5.04      233      112     5.149        2
5sorpresa.wa    6.64     4.95      222       87     5.263        1
6humor.wav      6.20     4.44      229       96     5.212        1
7entusiasmo.    6.84     4.78      242      125     4.984        1
8urgencia.wa    6.32     4.57      218      111     4.877        1

Ajustes neutros, sólo cambia la semilla (8, 9, 10):
archivo        dur s    voz s   F0 med F0 rango energ.var   pausas
10.wav          5.80     4.35      242      106     5.256        0
8.wav           6.20     4.27      226      127     5.049        2
9.wav           5.80     4.23      214       85     5.142        0

Extremos:
carga 2.8 s
xbajo exag=0.3 cfg=0.5 ? voz 198 tokens ? audio 7.88 s
xalto exag=1.5 cfg=0.3 ? voz 185 tokens ? audio 7.36 s
xalto2 exag=1.5 cfg=0.5 ? voz 163 tokens ? audio 6.48 s
archivo        dur s    voz s   F0 med F0 rango energ.var   pausas
xalto.wav       7.36     5.30      240      121     5.082        2
xalto2.wav      6.48     4.73      216      101     5.037        1
xbajo.wav       7.88     5.62      220      142     4.517        2
```

Conclusión: las diferencias entre intenciones son del mismo orden que entre semillas; no se demuestra interpretación emocional perceptible con Chatterbox. Falta escuchar Gemini en el teléfono.
