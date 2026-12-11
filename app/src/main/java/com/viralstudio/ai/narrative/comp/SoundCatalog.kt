package com.viralstudio.ai.narrative.comp

/**
 * Catálogo de sonido de las producciones. Todo se genera por síntesis en
 * `audio/SoundDesign.kt` (original, sin muestras de terceros: apto para uso comercial).
 */
object SoundCatalog {
    val AMBIENCES = listOf("parque", "bus", "banco", "dormitorio", "interior", "ciudad", "noche", "bosque", "laboratorio", "trafico")
    val SFX = listOf("pajaros", "brillo", "tic", "camara_lenta", "whoosh", "pop", "impacto", "latido", "campanita", "pasos", "murmullo", "obturador", "golpe_comico", "suspiro_ambiente",
        "motor", "frenada", "senal", "datos", "cierre")
    val MUSIC = listOf("documental", "curiosidad", "humor", "misterio", "terror", "calido", "medico", "ninguno")

    fun ambienceLabel(id: String) = when (id) {
        "parque" -> "parque: brisa y pájaros"; "bus" -> "motor de autobús"; "banco" -> "sala con murmullo"; "dormitorio" -> "habitación en calma"
        "interior" -> "interior silencioso"; "ciudad" -> "tráfico lejano"; "noche" -> "grillos"; "bosque" -> "viento entre árboles"; "laboratorio" -> "zumbido de equipos"
        else -> id
    }
}
