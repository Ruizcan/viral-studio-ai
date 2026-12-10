package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.CharacterSpec

/**
 * Storyboard DETERMINISTA a partir de un guion actuado (escrito por el usuario o por la IA
 * local). Agrupa las frases en planos, ancla cada plano a una frase única, deduce lugar,
 * acción y objetos de lo que dice cada fragmento y aplica una gramática de cámara con
 * intención (apertura del formato, detalle sólo si hay objeto, cámara lenta en el gesto
 * dramático, primer plano para el remate). Funciona sin IA; el [CreativeCritic] lo evalúa
 * igual que cualquier otro storyboard.
 */
object StoryboardDrafter {
    private val CROWD = listOf("todos", "todo el mundo", "la gente", "los demas", "nadie", "pasajeros", "companeros", "alguien", "otros")
    private val PHONE = listOf("telefono", "celular", "movil", "pantalla", "redes", "instagram", "tiktok", "notificacion")

    /** Quita las etiquetas entre corchetes que no son de actuación (p. ej. «[remate]»): nunca se leen. */
    fun sanitize(script: String): String = Regex("\\[([^\\]]*)]").replace(script) { m ->
        val known = m.groupValues[1].split(',').map { it.trim() }.filter { ActingTag.of(it) != null }
        if (known.isEmpty()) " " else "[" + known.joinToString(", ") + "]"
    }.replace(Regex("[ \\t]+"), " ").trim()

    fun draft(script0: String, brief: CreativeDirector.Brief, title: String? = null): Production {
        val script = sanitize(script0)
        val acting = ActingScript.parse(script)
        val lines = acting.lines
        require(lines.isNotEmpty()) { "El guion no tiene texto" }
        val groups = group(acting)
        val n = groups.size
        val skill = brief.skill
        val defaultStage = skill.resources.firstOrNull { Stages.of(it) != null } ?: "parque"
        val all = ShotComposer.norm(acting.spoken)
        val hero = heroSpec(all)
        val cast = linkedMapOf("prota" to hero)
        var stage = ShotComposer.stageFor(groups.first().joinToString(" ") { it.text }) ?: defaultStage
        var night = false
        var prevCam: String? = null
        val shots = groups.mapIndexed { i, g ->
            val text = g.joinToString(" ") { it.text }
            val t = ShotComposer.norm(text)
            // el lugar cambia sólo si la frase dice DÓNDE ocurre («En la cocina…», «Ya en el bus…»)
            if (i > 0) placeCue(text)?.let { stage = it }
            night = when {
                listOf("noche", "madrugada", "oscur", "tres de la manana", "medianoche").any { it in t } -> true
                listOf("amanec", "por la manana", "mediodia", "de dia", "al sol").any { it in t } -> false
                else -> night
            }
            val tags = g.flatMap { it.tags }.toSet()
            // la actuación del narrador también se ve en el cuerpo cuando la frase no pide otra acción
            val action = ShotComposer.actionFor(text).let { if (it == "hablar" && i != n - 1) "mirar" else it }.let { a ->
                if (a !in setOf("quieto", "mirar")) a else when {
                    ActingTag.SCARED in tags -> "miedo"
                    ActingTag.SHOCKED in tags -> "sorpresa"
                    ActingTag.SAD in tags -> "llorar".takeIf { "llor" in t } ?: a
                    i == n - 1 && (ActingTag.WARM in tags || ActingTag.RELAXED in tags || ActingTag.CHUCKLES in tags) -> "feliz"
                    else -> a
                }
            }
            val objects = ShotComposer.mentions(text).mapNotNull { it.second }.distinct()
            val dramatic = g.any { it.pauseBefore >= ProductionAudio_DRAMATIC || ActingTag.VERY_DRAMATIC in it.tags || ActingTag.EPIC in it.tags }
            val crowd = CROWD.any { " $it " in " $t " }
            val phones = PHONE.any { it in t }
            val roles = ShotComposer.roles(text).filter { (_, preset) -> preset != hero.preset }
            val chars = buildList {
                add("prota")
                roles.forEach { (w, preset) -> val id = "rol_$w"; cast.putIfAbsent(id, CharacterSpec(preset, name = w)); add(id) }
                if (crowd && roles.isEmpty()) { add("p1"); add("p2") }
            }
            if (crowd && roles.isEmpty()) { cast.putIfAbsent("p1", CharacterSpec("mujer_adulta")); cast.putIfAbsent("p2", CharacterSpec("hombre_barba")) }
            // si la frase nombra a otras personas, el encuadre tiene que juntarlas con el protagonista
            val cam = if (roles.isNotEmpty() && i != n - 1 && prevCam != "comparacion") "comparacion"
                else camera(i, n, skill.id, action, objects, dramatic, prevCam, g.any { ActingTag.SHOCKED in it.tags })
            prevCam = cam
            val (anchor, occ) = anchorAt(acting.spoken, g.first())
            Shot(id = "p${i + 1}", anchor = anchor, occurrence = occ, intent = intentOf(i, n, g), setting = stage, characters = chars, objects = objects,
                action = action + ": " + text.take(80), startState = if (night) "de noche" else "", secondary = if (roles.isNotEmpty()) listOf("observan al protagonista") else if (crowd && phones) listOf("todos miran el teléfono") else if (crowd) listOf("los demás siguen a lo suyo") else emptyList(),
                camera = cam, cameraMove = if (i == 0) "acercar" else if (cam == "general") "paneo_der" else "fijo",
                beat = if (dramatic && g.size > 1) Beat(word = anchor(acting.spoken, g[1].text, false), camera = if (cam == "lenta") "detalle".takeIf { objects.isNotEmpty() } ?: "primer_plano" else "lenta") else null)
        }
        val first = brief.idea.trim().split(Regex("(?<=[.!?])\\s")).first().trimEnd('.', '…').replace("...", "")
        val shortTitle = if (first.length <= 60) first else first.take(60).substringBeforeLast(' ') + "…"
        val concept = CreativeConcept(title = title ?: shortTitle.replaceFirstChar { it.uppercase() }, format = skill.id,
            genre = if (skill.id in HUMOR) "humor" else if (skill.id in TERROR) "terror" else "curiosidad",
            logline = brief.idea, humor = if (skill.id in HUMOR) skill.description.substringBefore('.') else null, narrator = skill.narrator)
        return Production(concept = concept, script = script.trim(), cast = cast, protagonist = "prota", shots = shots, music = skill.music)
    }

    private const val ProductionAudio_DRAMATIC = 0.75f
    private val HUMOR = setOf("falso_documental", "humor_absurdo", "parodia_cientifica", "objetos_personificados", "giro_inesperado", "efecto_domino")
    private val TERROR = setOf("terror_psicologico", "misterio_revelacion")

    /** Frases completas (terminadas en . ! ?) agrupadas en 4–8 planos; los «...» no cortan plano. */
    private fun group(a: ActingScript): List<List<VoiceLine>> {
        val sentences = ArrayList<MutableList<VoiceLine>>()
        var cur = ArrayList<VoiceLine>()
        for (l in a.lines) {
            cur += l
            val end = l.text.trimEnd()
            if (!end.endsWith("...") && !end.endsWith("…") && end.lastOrNull() in setOf('.', '!', '?')) { sentences += cur; cur = ArrayList() }
        }
        if (cur.isNotEmpty()) sentences += cur
        // fusiona la frase más corta con su vecina hasta quedar en ≤ 8 planos
        while (sentences.size > 8) {
            val k = sentences.indices.minBy { i -> sentences[i].sumOf { it.text.length } }
            val j = if (k == 0) 1 else if (k == sentences.lastIndex) k - 1 else if (sentences[k - 1].sumOf { it.text.length } < sentences[k + 1].sumOf { it.text.length }) k - 1 else k + 1
            val (a0, b0) = minOf(k, j) to maxOf(k, j)
            sentences[a0].addAll(sentences[b0]); sentences.removeAt(b0)
        }
        return sentences
    }

    /** Lugar explícito: «en (el|la|…) X», o la frase EMPIEZA con el lugar. «hacia la cocina» no cambia de lugar. */
    fun placeCue(text: String): String? {
        val n = ShotComposer.norm(text).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()
        val m = Regex("\\b(en|dentro de|desde) (el |la |los |las |un |una |su |mi |tu )?([a-z ]{3,30})").findAll(n).firstNotNullOfOrNull { ShotComposer.stageFor(it.groupValues[3].split(' ').take(3).joinToString(" ")) }
        return m ?: n.split(' ').take(2).joinToString(" ").let { ShotComposer.stageFor(it) }
    }

    /** Ancla del plano que empieza en [line]: frase única, o frase + número de aparición si el guion la repite. */
    fun anchorAt(spoken: String, line: VoiceLine): Pair<String, Int?> {
        val words = line.text.split(Regex("\\s+")).filter { it.isNotBlank() }
        for (k in minOf(3, words.size)..words.size) {
            val phrase = words.take(k).joinToString(" ").trimEnd(',', ':', ';', '.', '…')
            val hits = Anchors.find(spoken, phrase)
            if (hits.size == 1) return phrase to null
            if (k >= minOf(6, words.size) && hits.size > 1) {
                val idx = hits.indexOfFirst { it >= line.start - 2 }
                if (idx >= 0) return phrase to idx + 1
            }
        }
        return words.joinToString(" ").trimEnd('.', '…') to null
    }

    /** Las primeras palabras del fragmento, alargadas hasta que la frase sea única en el guion. */
    fun anchor(spoken: String, text: String, first: Boolean): String {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        for (k in 3..words.size) {
            val phrase = words.take(k).joinToString(" ").trimEnd(',', ':', ';', '.', '…')
            val hits = Anchors.find(spoken, phrase)
            if (hits.size == 1) return phrase
        }
        return words.joinToString(" ").trimEnd('.', '…')
    }

    private fun camera(i: Int, n: Int, skill: String, action: String, objects: List<String>, dramatic: Boolean, prev: String?, shocked: Boolean): String {
        val wanted = when {
            i == 0 -> when (skill) { "falso_documental" -> "escondida"; "terror_psicologico", "misterio_revelacion" -> "revelacion"; "comparacion_tamanos" -> "comparacion"; else -> "general" }
            i == n - 1 -> "primer_plano"
            dramatic && objects.isNotEmpty() -> "detalle"
            dramatic -> "lenta"
            action in setOf("dormir", "acostarse", "despertar") -> "cenital"
            action in setOf("caminar", "correr") -> "seguimiento"
            shocked -> "primer_plano"
            objects.isNotEmpty() && i % 2 == 0 -> "detalle"
            else -> listOf("medio", "comparacion", "general", "subjetiva")[i % 4]
        }
        return if (wanted == prev) (if (wanted == "medio") "comparacion" else "medio") else wanted
    }

    private fun intentOf(i: Int, n: Int, g: List<VoiceLine>) = when {
        i == 0 -> "gancho: presentar al protagonista y la premisa"
        i == n - 1 -> "cierre: el protagonista mira a cámara"
        g.any { it.pauseBefore >= ProductionAudio_DRAMATIC } -> "remate tras la pausa dramática"
        else -> "desarrollo: mostrar la acción que se narra"
    }

    private fun heroSpec(t: String): CharacterSpec = when {
        listOf(" nina ", " ella ", " mujer ", " senora ", " madre ", " abuela ", " chica ").any { it in " $t " } -> CharacterSpec("mujer_adulta", name = "la protagonista", topColor = "#d0613f")
        listOf(" nino ", " hijo ", " chico ").any { it in " $t " } -> CharacterSpec("chico_joven", name = "el protagonista")
        listOf(" abuelo ", " anciano ").any { it in " $t " } -> CharacterSpec("abuelo", name = "el protagonista")
        else -> CharacterSpec("hombre_adulto", name = "el protagonista", hair = "peinado", topColor = "#5b8c5a", accessories = listOf("barba"))
    }
}
