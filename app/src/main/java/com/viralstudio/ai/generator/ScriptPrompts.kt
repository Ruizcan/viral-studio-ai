package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterPresets
import com.viralstudio.ai.narrative.Face
import com.viralstudio.ai.narrative.Fx
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.Sets

/**
 * Instrucciones para el modelo local. Le piden el «guion compacto» (ver
 * [com.viralstudio.ai.narrative.script.Guion]) y le dan la lista cerrada de recursos reales,
 * para que no invente ninguno; aun así, el compilador vuelve a comprobarlo todo.
 */
object ScriptPrompts {

    data class Prompt(val system: String, val user: String)

    private val NARRATIVE_EXAMPLE = """
        TITULO: La llamada perdida
        GENERO: terror
        REPARTO: sofia=chica_joven
        ESCENA: lugar=dormitorio; hora=noche; animo=terror; plano=primer_plano; mov=acercar; fx=grano,vineta
        ACCION: sofia; en=cama; hace=dormir; luego=0.5 despertar sorpresa
        OBJETO: telefono; capa=pantalla; anim=latir
        TEXTO: gancho | 1 llamada perdida
        NARRA: Sofía despertó por la vibración de su teléfono. Tenía *una* llamada perdida.
        ESCENA: lugar=pasillo; hora=noche; animo=terror; plano=general; mov=acercar; fx=parpadeo; trans=negro
        ACCION: sofia; en=izquierda; hace=caminar; luego=0.6 quieto miedo
        NARRA: Entonces escuchó su propio tono de llamada… al final del pasillo.
    """.trimIndent()

    /** Enfoques para que varios videos del mismo lote no se parezcan. */
    val ANGLES = listOf(
        "Empieza con una pregunta sorprendente.",
        "Cuéntalo como una historia con un personaje que lo vive.",
        "Usa una cuenta regresiva o una secuencia de pasos.",
        "Empieza por el final y luego explica cómo se llegó ahí.",
        "Usa un contraste: lo que la gente cree frente a lo que ocurre.",
        "Plantea un reto al espectador al principio y resuélvelo al final.",
    )

    private fun avoidText(avoid: List<String>) =
        if (avoid.isEmpty()) "" else "\nYa se hicieron en este lote (no repitas títulos, frases ni la misma estructura): ${avoid.joinToString(" | ").take(600)}"

    /** Lista de ideas para un lote automático. Respuesta: una línea «IDEA: …» por idea. */
    fun ideas(genre: String, n: Int, avoid: List<String> = emptyList()): Prompt {
        val g = if (genre == "auto") NarrativeCatalog.GENRES.joinToString(", ") else genre
        val system = "Eres creador de contenido viral para TikTok en español latinoamericano. Respondes SOLO con líneas «IDEA: texto», sin numerar ni explicar."
        val user = "Propón $n ideas distintas y originales para videos animados cortos de estos géneros: $g. " +
            "Cada idea en una frase de menos de 20 palabras, con gancho. Nada de estadísticas ni datos médicos inventados; " +
            "si es una curiosidad, que sea conocida y verificable." + avoidText(avoid)
        return Prompt(system, user)
    }

    fun ideasRegex(n: Int) = "(IDEA: [^\\n]{6,160}\\n){1,$n}"

    /** Ideas de la respuesta, sin duplicados (también tolera viñetas o numeración). */
    fun parseIdeas(text: String): List<String> = text.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)]\\s*"), "") }
        .filter { it.isNotBlank() }
        .map { if (it.uppercase().startsWith("IDEA:")) it.substring(5).trim() else it }
        .filter { it.length in 6..200 && !it.endsWith(":") }
        .distinctBy { com.viralstudio.ai.narrative.script.Guion.norm(it) }

    fun narrative(idea: String, genre: String, seconds: Int, avoid: List<String> = emptyList(), angle: String? = null): Prompt {
        val scenes = (seconds / 6).coerceIn(4, 12)
        val system = buildString {
            appendLine("Eres guionista de videos verticales para TikTok en español latinoamericano.")
            appendLine("Respondes SOLO con líneas «CLAVE: valor» del guion compacto, sin explicaciones ni markdown.")
            appendLine("Claves: TITULO, GENERO, REPARTO, ESCENA, ACCION, OBJETO, TEXTO, NARRA.")
            appendLine("Usa EXCLUSIVAMENTE estos valores (no inventes otros):")
            appendLine("genero: ${NarrativeCatalog.GENRES.joinToString(",")}")
            appendLine("personajes: ${CharacterPresets.ALL.keys.joinToString(",")}")
            appendLine("lugar: ${Sets.ALL.keys.joinToString(",")}")
            appendLine("sitios dentro del lugar (en=): ${Sets.ALL.values.flatMap { it.spots.keys }.distinct().joinToString(",")}")
            appendLine("hora: ${NarrativeCatalog.TIMES.joinToString(",")} · animo: ${NarrativeCatalog.MOODS.joinToString(",")}")
            appendLine("plano: ${NarrativeCatalog.SHOTS.joinToString(",")} · mov: ${NarrativeCatalog.MOVES.joinToString(",")}")
            appendLine("trans: ${NarrativeCatalog.TRANSITIONS.joinToString(",")} · fx: ${Fx.ALL.keys.joinToString(",")}")
            appendLine("hace: ${Actions.ALL.keys.joinToString(",")}")
            appendLine("cara: ${Face.EXPRESSIONS.keys.joinToString(",")}")
            appendLine("objetos: ${Props.ALL.keys.joinToString(",")}")
            appendLine("TEXTO: estilo | texto corto (estilos: ${NarrativeCatalog.CAPTION_STYLES.joinToString(",")}).")
            appendLine("Reglas: escena 1 = gancho fuerte; cambia de plano o lugar en cada escena; frases cortas;")
            appendLine("marca con *asteriscos* 1 palabra clave por escena; cierre con pregunta o conclusión.")
            appendLine("No inventes estadísticas, cifras ni datos científicos: si no estás seguro, cuenta una historia o una hipótesis y dilo.")
            appendLine("Ejemplo de formato:")
            append(NARRATIVE_EXAMPLE)
        }
        val g = if (genre == "auto") "elige el más adecuado (${NarrativeCatalog.GENRES.joinToString(",")})" else genre
        val user = "Idea: ${idea.trim()}\nGénero: $g\nDuración: unos $seconds segundos (unas $scenes escenas, 1–2 frases de NARRA por escena)." +
            (angle?.let { "\nEnfoque: $it" } ?: "") + avoidText(avoid)
        return Prompt(system, user)
    }

    fun medical(idea: String, topic: MedicalTopic, library: AssetLibrary, seconds: Int, avoid: List<String> = emptyList(), angle: String? = null): Prompt {
        val scenes = (seconds / 7).coerceIn(4, 9)
        val others = library.items.map { it.id }.filter { it.substringBefore('.') in MedicalCompiler.MEDICAL_CATEGORIES && it !in topic.recursos }.sorted()
        val system = buildString {
            appendLine("Eres divulgador médico para videos verticales en español latinoamericano. Tono claro y riguroso.")
            appendLine("Respondes SOLO con líneas «CLAVE: valor», sin explicaciones ni markdown.")
            appendLine("Claves: TEMA, TITULO, ESCENA (recurso=…; camara=…; rotulo=…), EXTRA (recursos secundarios), NARRA.")
            appendLine("camara: ${MedicalCompiler.CAMERA_MOVES.joinToString(",")}")
            appendLine("Recursos 3D del tema: ${topic.recursos.joinToString(",")}")
            appendLine("Otros recursos disponibles: ${others.joinToString(",")}")
            appendLine("HECHOS VERIFICADOS (usa sólo estos; no añadas cifras ni datos que no estén aquí):")
            topic.hechos.forEach { appendLine("- $it") }
            appendLine("Reglas: escena 1 = pregunta-gancho; una idea por escena; frases cortas; *asteriscos* en la palabra clave;")
            appendLine("es contenido educativo: nada de instrucciones de tratamiento ni de procedimientos; última escena recomienda consultar a un profesional si procede.")
            appendLine("Ejemplo:")
            appendLine("TEMA: ${topic.id}")
            appendLine("TITULO: ${topic.titulo}")
            appendLine("ESCENA: recurso=${topic.recursos.first()}; camara=acercar; rotulo=${topic.titulo.take(24)}")
            append("NARRA: …")
        }
        val user = "Idea: ${idea.trim()}\nTEMA: ${topic.id}\nDuración: unos $seconds segundos ($scenes escenas)." +
            (angle?.let { "\nEnfoque: $it" } ?: "") + avoidText(avoid)
        return Prompt(system, user)
    }
}
