package com.viralstudio.ai.narrative.story

/**
 * Formatos narrativos y ganchos. Es conocimiento de oficio (cómo se cuenta una historia corta),
 * no contenido: los ejemplos son de OTROS temas y sólo enseñan la estructura a un modelo pequeño;
 * el control de calidad rechaza las líneas copiadas de ellos.
 */
enum class StoryFormat(val id: String, val label: String, val structure: String) {
    PROGRESION_TEMPORAL("progresion_temporal", "Progresión temporal",
        "la historia avanza por momentos marcados en el tiempo; cada momento trae un cambio"),
    CAUSA_CONSECUENCIA("causa_consecuencia", "Causa y consecuencia",
        "una consecuencia visible, su causa y la cadena de pasos que lleva de una a otra"),
    GIRO_INESPERADO("giro_inesperado", "Historia con giro inesperado",
        "una situación concreta, una decisión, consecuencias y un giro final que cambia el sentido"),
    MISTERIO_REVELACION("misterio_revelacion", "Misterio con revelación",
        "algo inquietante, pistas que se acercan, tensión creciente y la revelación sólo al final"),
    EXPLICACION_CIENTIFICA("explicacion_cientifica", "Explicación científica",
        "una afirmación sorprendente, el mecanismo paso a paso, lo que aún se discute y un cierre"),
    SITUACION_COMICA("situacion_comica", "Situación cómica",
        "situación normal, contraste absurdo, intentos que lo empeoran, escalada y un remate inesperado"),
    COMPARACION("comparacion", "Comparación",
        "dos cosas frente a frente, punto por punto, hasta una conclusión que sorprende"),
    DESCUBRIMIENTO_PROGRESIVO("descubrimiento_progresivo", "Descubrimiento progresivo",
        "cada línea descubre una capa nueva; la última cambia cómo se ve todo lo anterior"),
    ESCENARIO_HIPOTETICO("escenario_hipotetico", "Escenario hipotético",
        "una pregunta inicial y después las consecuencias narradas, de las inmediatas a las profundas");

    companion object { fun of(id: String?) = values().firstOrNull { it.id == id } }
}

enum class HookType(val id: String, val label: String, val instruction: String) {
    PREGUNTA("pregunta", "Pregunta", "La línea 1 es una pregunta concreta que despierta curiosidad."),
    AFIRMACION("afirmacion", "Afirmación sorprendente", "La línea 1 es una afirmación sorprendente, sin pregunta."),
    SITUACION("situacion", "Situación inesperada", "La línea 1 muestra a alguien en una situación inesperada, sin pregunta."),
    IN_MEDIAS_RES("in_medias_res", "Dentro de la historia", "La línea 1 empieza en mitad de la acción, sin presentar el tema ni hacer preguntas."),
    CONTRADICCION("contradiccion", "Contradicción", "La línea 1 contradice algo que casi todos creen, sin pregunta."),
    REVELACION_PARCIAL("revelacion_parcial", "Revelación parcial", "La línea 1 adelanta una parte del final sin explicarla, sin pregunta."),
    CONSECUENCIA("consecuencia", "Consecuencia llamativa", "La línea 1 cuenta primero una consecuencia llamativa; el resto explica cómo se llegó ahí.");

    companion object { fun of(id: String?) = values().firstOrNull { it.id == id } }
}

/** Ejemplo de estructura (otro tema). */
class StoryExample(val title: String, val lines: List<String>)

object StoryExamples {
    val BY_FORMAT: Map<StoryFormat, List<StoryExample>> = mapOf(
        StoryFormat.ESCENARIO_HIPOTETICO to listOf(
            // Temas que NO se usan en las pruebas (dormir, la Luna, el perro…): el modelo pequeño
            // tiende a copiar el contenido del ejemplo cuando el tema se parece.
            StoryExample("Si pudieras respirar bajo el agua", listOf(
                "¿Qué pasaría si mañana pudieras respirar bajo el agua?",
                "Primer minuto. Te hundes en la piscina esperando ahogarte y, en cambio, respiras tranquilo.",
                "Primera hora. Los peces del acuario municipal te siguen como si fueras uno de ellos.",
                "Día uno. Un barco pesquero te encuentra dormido sobre un arrecife, a kilómetros de la costa.",
                "Día siete. Tu piel se arruga tanto que ya no soportas el aire seco de tu casa.",
                "Un año después. Visitas la superficie solo para ver a tu familia… y cada vez te cuesta más.")),
            StoryExample("Si dejaras de sentir el frío", listOf(
                "¿Qué pasaría si una mañana dejaras de sentir el frío?",
                "Primer minuto. Sales en camiseta a la calle nevada y la gente se queda mirándote.",
                "Primera hora. Tomas un helado tras otro y no notas que tus dedos se ponen morados.",
                "Día uno. Un médico te explica que el frío también era una alarma que te protegía.",
                "Día siete. Llevas un termómetro en el bolsillo para saber cuándo abrigarte.",
                "Un año después. Extrañas algo que nunca imaginaste: la sensación de entrar en calor.")),
        ),
        StoryFormat.CAUSA_CONSECUENCIA to listOf(
            StoryExample("Por qué se empaña el espejo", listOf(
                "Después de una ducha caliente, el espejo desaparece detrás de una capa blanca.",
                "El agua caliente llena el aire del baño de vapor.",
                "Cuando ese vapor toca el espejo, que está más frío, se enfría de golpe.",
                "Al enfriarse, vuelve a ser agua en gotas diminutas.",
                "Esas gotas desvían la luz, y por eso ya no ves tu reflejo.",
                "Si calientas el espejo, el vapor ya no se condensa y el reflejo vuelve.")),
            StoryExample("Si los teléfonos se apagaran", listOf(
                "Todos los teléfonos del mundo se apagan a la vez.",
                "En tu casa, nadie sabe cómo avisar que llegará tarde.",
                "En la calle, la gente vuelve a pedir direcciones a desconocidos.",
                "En tu ciudad, las tiendas solo aceptan efectivo.",
                "En el mundo, los aviones esperan en tierra hasta coordinarse de otra forma.",
                "Y poco a poco, la gente vuelve a tocar la puerta del vecino.")),
        ),
        StoryFormat.GIRO_INESPERADO to listOf(
            StoryExample("El regalo equivocado", listOf(
                "Lucía envolvió el regalo para su jefe con papel brillante y una nota muy formal.",
                "Esa tarde envolvió otro para su hermana, con una broma escrita en la tarjeta.",
                "En la oficina, el jefe abrió su caja delante de todos y se quedó callado.",
                "Lucía vio la tarjeta y entendió que había cambiado los paquetes.",
                "El jefe leyó la broma en voz alta, muy serio.",
                "Y al día siguiente la ascendió: hacía años que nadie lo hacía reír.")),
        ),
        StoryFormat.MISTERIO_REVELACION to listOf(
            StoryExample("La llamada de las tres", listOf(
                "Cada noche, a las tres en punto, el teléfono de Marta vibra una sola vez.",
                "Nunca aparece ningún número, solo una pantalla negra.",
                "Una noche contesta y escucha una respiración lenta, muy cerca del micrófono.",
                "Cuelga, pero la respiración sigue sonando… en el pasillo.",
                "Enciende la luz y el pasillo está vacío.",
                "Entonces el teléfono vibra otra vez, y en la pantalla aparece su propio número.")),
        ),
        StoryFormat.DESCUBRIMIENTO_PROGRESIVO to listOf(
            StoryExample("La puerta del sótano", listOf(
                "En el sótano de mis abuelos había una puerta que nadie mencionaba.",
                "Un verano encontré la llave colgada detrás de un viejo calendario.",
                "Detrás solo había una habitación pequeña, limpia, con una silla.",
                "En la pared, alguien había marcado líneas con lápiz, como las de la estatura de un niño.",
                "Las marcas tenían fechas, y la última era de la semana pasada.",
                "Esa noche se lo conté a mi abuela, y solo me dijo: «ya está muy alto».")),
        ),
        StoryFormat.SITUACION_COMICA to listOf(
            StoryExample("El perro que aprendió a usar el control", listOf(
                "Toño enseñó a su perro a traerle el control de la tele.",
                "El problema es que el perro aprendió también a esconderlo.",
                "Ahora cada noche Toño busca debajo del sofá mientras el perro lo mira muy tranquilo.",
                "Ayer compró un control nuevo y lo guardó con llave.",
                "Esta mañana la tele estaba encendida en el canal de caricaturas.",
                "Y el perro, en el sofá, tenía la llave en la boca.")),
            StoryExample("La dieta de Rodrigo", listOf(
                "Rodrigo anunció a toda su familia que desde hoy comería solo ensaladas.",
                "Para no tener tentaciones, escondió los chocolates en el lugar más difícil de la casa.",
                "A medianoche se despertó con hambre y no recordaba dónde los había escondido.",
                "De madrugada seguía buscando, con una linterna y una escalera.",
                "Su madre lo encontró dentro del armario, rodeado de cajas abiertas.",
                "Y en la mano tenía una ensalada: los chocolates estaban debajo de la lechuga.")),
        ),
        StoryFormat.EXPLICACION_CIENTIFICA to listOf(
            StoryExample("Por qué se arrugan los dedos en el agua", listOf(
                "Tus dedos se arrugan en el agua, pero no porque se mojen.",
                "Es tu sistema nervioso el que da la orden.",
                "Los vasos sanguíneos de la yema se contraen y la piel se pliega.",
                "Por eso, si el nervio de un dedo está dañado, ese dedo no se arruga.",
                "Una hipótesis dice que las arrugas ayudan a sujetar objetos mojados.",
                "La próxima vez que te pase, piensa que tu cuerpo se está preparando.")),
            StoryExample("Por qué el cielo es azul", listOf(
                "El cielo no es azul porque refleje el mar.",
                "La luz del sol trae todos los colores mezclados.",
                "Al chocar con el aire, la luz azul se dispersa mucho más que la roja.",
                "Por eso, mires hacia donde mires, te llega luz azul desde todas partes.",
                "Al atardecer, la luz cruza más aire y el azul se pierde por el camino.",
                "Y lo que queda son los naranjas y rojos que ves cuando cae el sol.")),
        ),
        StoryFormat.COMPARACION to listOf(
            StoryExample("El rayo y el trueno", listOf(
                "El rayo y el trueno ocurren al mismo tiempo, pero nunca los percibes juntos.",
                "El rayo es una descarga eléctrica que calienta el aire de golpe.",
                "Ese aire se expande tan rápido que produce una onda: el trueno.",
                "La luz del rayo te llega casi al instante.",
                "El sonido del trueno viaja mucho más despacio y llega después.",
                "Por eso, cuanto más tarda el trueno, más lejos está la tormenta.")),
            StoryExample("Trabajar desde casa: lo que imaginas y lo que pasa", listOf(
                "Trabajar desde casa suena a libertad: pijama, café y nada de tráfico.",
                "En tu imaginación, empiezas temprano con la mente fresca.",
                "En la realidad, la primera reunión te encuentra con el pelo revuelto.",
                "Imaginabas una oficina tranquila junto a la ventana.",
                "Pero tu escritorio es la mesa de la cocina, y el perro quiere tu silla.",
                "Al final descubres la verdad: la oficina ahora vive en tu casa.")),
        ),
        StoryFormat.PROGRESION_TEMPORAL to listOf(
            StoryExample("Sofía en la ciudad nueva", listOf(
                "Sofía llegó a la ciudad con una maleta y la dirección de un cuarto que nunca había visto.",
                "Primera hora. El cuarto era más pequeño que en las fotos y la ventana daba a una pared.",
                "Primer día. Se perdió varias veces buscando el mercado.",
                "Primera semana. El panadero ya sabía su nombre y le guardaba el pan más caliente.",
                "Primer mes. Una vecina le pidió indicaciones, y Sofía supo responderle.",
                "Un año después. Volvió de visita a su pueblo y, por primera vez, extrañó la ciudad.")),
        ),
    )
}
