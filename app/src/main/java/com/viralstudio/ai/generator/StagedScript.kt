package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterPresets
import com.viralstudio.ai.narrative.Face
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.Sets
import com.viralstudio.ai.narrative.script.Guion
import com.viralstudio.ai.narrative.script.NarrativeCompiler

/**
 * Generación por etapas pequeñas, pensada para un modelo de ~1,5 B parámetros:
 *
 *  A+B. **Guion**: el modelo escribe título y una frase narrada por escena (texto libre numerado).
 *  C+D. **Dirección**: el modelo elige, de listas CORTAS y relevantes, lugar, personaje, acción,
 *       expresión y objeto (o recurso 3D y cámara en médico) para cada escena.
 *  E.   **Compilación**: código determinista escribe el «guion compacto» (planos, movimientos,
 *       luz, transiciones, efectos, posiciones) y lo compila con [NarrativeCompiler] /
 *       [MedicalCompiler], que validan todo contra el catálogo real.
 *
 * Recuperación: se conservan las escenas válidas; si la respuesta se cortó se pide continuar
 * sólo lo que falta; si una escena de la dirección es incorrecta se pide corregir sólo esa
 * escena. Reintentos limitados. Si al final no hay narración del modelo, se informa del error:
 * nunca se rellena con plantillas.
 *
 * Nota: no se usa decodificación restringida por regex. Con el Qwen2.5 `.litertlm` probado, la
 * restricción de LiteRT-LM no admite espacios ni saltos de línea literales (los tokens llevan
 * el espacio pegado) y la generación se detiene tras «TITULO:». Ver docs/LOCAL_LLM.md.
 */
object StagedScript {
    const val STORY_TEMPERATURE = 0.7
    const val DIRECTION_TEMPERATURE = 0.2
    const val MAX_STORY_CALLS = 3
    const val MAX_DIRECTION_CALLS = 2

    fun sceneCount(kind: String, seconds: Int) =
        if (kind == "medico") (seconds / 6).coerceIn(3, 12) else (seconds / 5).coerceIn(3, 14)

    // ------------------------------------------------------------------ llamadas

    private fun call(model: TextModel, audit: ScriptAudit, stage: String, system: String, user: String, seed: Int, maxTokens: Int, temperature: Double): LlmCall {
        val c = try {
            val text = model.generate(system, user, null, seed, maxTokens, temperature)
            LlmCall(stage, system, user, text, maxTokens, temperature, model.lastStats)
        } catch (e: Throwable) {
            LlmCall(stage, system, user, "", maxTokens, temperature, model.lastStats, e.message ?: e.javaClass.simpleName)
        }
        audit.calls += c
        return c
    }

    /** Resultado de las etapas A+B. */
    data class StoryResult(val title: String?, val genre: String?, val scenes: List<String>)

    /**
     * Etapas A+B con recuperación: hasta [MAX_STORY_CALLS] llamadas. Conserva siempre las
     * escenas válidas ya obtenidas.
     */
    fun story(model: TextModel, audit: ScriptAudit, system: String, user: String, wanted: Int, seed: Int): StoryResult {
        val minOk = maxOf(2, (wanted * 0.6).toInt())
        val maxTokens = (wanted * 60 + 80).coerceAtMost(1000)
        var title: String? = null; var genre: String? = null
        val scenes = ArrayList<String>()
        var msg = user
        for (attempt in 0 until MAX_STORY_CALLS) {
            val c = call(model, audit, if (attempt == 0) "A+B. Guion y escenas" else "A+B. Recuperación del guion (${attempt})", system, msg, seed + attempt, maxTokens, STORY_TEMPERATURE)
            if (c.error != null) { audit.parser += "Llamada ${audit.calls.size}: ${c.finish}"; break }
            val truncated = c.truncated || (c.stats?.decodeTokens == null && ScriptParser.looksCut(c.response))
            val s = ScriptParser.story(c.response, wanted - scenes.size, truncated)
            audit.parser += s.notes.map { "Llamada ${audit.calls.size}: $it" }
            audit.rejected += s.rejected.map { "Llamada ${audit.calls.size}: $it" }
            if (title == null) title = s.title
            if (genre == null) genre = s.genre
            val before = scenes.size
            s.scenes.forEach { t -> if (scenes.none { Guion.norm(it) == Guion.norm(t) }) scenes += t }
            if (scenes.size >= minOk) break
            // Recuperación dirigida: sólo lo que falta.
            msg = if (scenes.isNotEmpty()) {
                user + "\n\nYa están escritas estas escenas (no las repitas):\n" + scenes.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n") +
                    "\nEscribe SOLO las escenas ${scenes.size + 1} a $wanted, con el mismo formato (número, punto y la frase)."
            } else {
                val why = when {
                    c.response.isBlank() -> "estaba vacía"
                    s.notes.any { "JSON" in it } -> "estaba en JSON"
                    else -> "no tenía escenas numeradas"
                }
                user + "\n\nTu respuesta anterior $why. Responde exactamente así, sin nada más:\nTITULO: ...\n1. ...\n2. ...\n3. ..."
            }
            if (scenes.size == before && attempt > 0 && scenes.isNotEmpty()) break
        }
        audit.found += scenes.mapIndexed { i, t -> "escena ${i + 1}: $t" }
        return StoryResult(title, genre, scenes)
    }

    /**
     * Etapas C+D: pide una línea `N: clave=valor` por escena; si faltan escenas o tienen
     * valores inexistentes, pide corregir SÓLO esas (una vez). Devuelve lo recibido por escena.
     */
    private fun direction(model: TextModel, audit: ScriptAudit, system: String, user: String, n: Int, seed: Int,
                          problems: (Map<Int, Map<String, String>>) -> Map<Int, String>, fixPrompt: (Map<Int, String>) -> String): Map<Int, Map<String, String>> {
        val maxTokens = (n * 40 + 60).coerceAtMost(800)
        val got = LinkedHashMap<Int, Map<String, String>>()
        var msg = user
        for (attempt in 0 until MAX_DIRECTION_CALLS) {
            val c = call(model, audit, if (attempt == 0) "C+D. Recursos y acciones" else "C+D. Corrección de escenas concretas", system, msg, seed + 17 + attempt, maxTokens, DIRECTION_TEMPERATURE)
            if (c.error != null) break
            val (d, notes) = ScriptParser.directions(c.response)
            audit.parser += notes.map { "Llamada ${audit.calls.size}: $it" }
            d.filterKeys { it in 1..n }.forEach { (k, v) -> if (attempt == 0 || k !in got || k in problems(got)) got[k] = v }
            val bad = problems(got)
            if (bad.isEmpty()) break
            if (attempt == 0) audit.parser += "Dirección con problemas en ${bad.size} escenas: " + bad.entries.joinToString("; ") { "${it.key}: ${it.value}" }
            msg = fixPrompt(bad)
        }
        return got
    }

    private const val NARRATIVE_DIR_EXAMPLE =
        "1: lugar=dormitorio; personaje=chica_joven; accion=despertar; cara=sorpresa; objeto=telefono\n" +
        "2: lugar=pasillo; personaje=chica_joven; accion=caminar; cara=miedo; objeto=ninguno"

    /** Prompt de dirección: escenas como «Escena N — texto» y respuesta «N: clave=valor» (no se parecen). */
    private fun directionPrompt(scenes: List<String>, lists: String, example: String, rule: String) = buildString {
        appendLine("Escenas del video:")
        scenes.forEachIndexed { i, t -> appendLine("Escena ${i + 1} — $t") }
        appendLine()
        appendLine("Listas de recursos (escribe el nombre exacto):")
        append(lists)
        appendLine()
        appendLine(rule)
        appendLine("Responde con ${scenes.size} líneas, una por escena, sin repetir el texto de la escena ni añadir nada más.")
        appendLine("Ejemplo de respuesta para 2 escenas:")
        append(example)
    }

    private fun fixPrompt(scenes: List<String>, bad: Map<Int, String>, lists: String, example: String) = buildString {
        appendLine("Escenas del video:")
        bad.keys.forEach { appendLine("Escena $it — ${scenes[it - 1]}") }
        appendLine()
        appendLine("Listas de recursos (escribe el nombre exacto):")
        append(lists)
        appendLine()
        appendLine("Problemas a corregir: " + bad.entries.joinToString("; ") { "escena ${it.key}: ${it.value}" } + ".")
        appendLine("Responde SOLO las líneas de esas escenas, sin repetir su texto. Ejemplo de formato:")
        append(example)
    }

    // ------------------------------------------------------------------ narrativo

    private val GENRE_LOOK = mapOf(
        "terror" to Triple("noche", "terror", listOf("grano", "vineta")),
        "hipotetico" to Triple("noche", "misterio", listOf("polvo")),
        "humor" to Triple("dia", "humor", emptyList()),
        "historia" to Triple("tarde", "calido", listOf("polvo")),
        "educativo" to Triple("dia", "neutral", emptyList()),
        "curiosidad" to Triple("dia", "neutral", emptyList()),
    )
    private val BASE_PROPS = listOf("telefono", "taza", "libro", "laptop", "reloj_pared", "despertador", "lampara", "puerta", "caja",
        "bombilla", "interrogacion", "exclamacion", "zzz", "icono_cerebro", "icono_corazon", "reloj_arena", "advertencia", "lupa")

    /** Objetos relevantes: los que menciona la narración + una base corta (no el catálogo entero). */
    fun relevantProps(scenes: List<String>): List<String> {
        val mentioned = scenes.flatMap { words(it) }.mapNotNull { Guion.resolve(it, Props.ALL.keys, NarrativeCompiler.PROP_SYN) }
        return (mentioned + BASE_PROPS).distinct().filter { it in Props.ALL }.take(22)
    }

    private fun words(s: String) = s.split(Regex("[^\\p{L}_]+")).filter { it.length >= 3 }

    private fun keyword(text: String, ids: Collection<String>, syn: Map<String, String>): String? =
        words(text).firstNotNullOfOrNull { Guion.resolve(it, ids, syn) }

    fun narrativePrompts(idea: String, genre: String, seconds: Int, avoid: List<String>, angle: String?): Pair<String, String> {
        val n = sceneCount("narrativo", seconds)
        // Etapa A: prosa (lo que mejor escribe un modelo pequeño). Sin guion de ejemplo con
        // contenido: un modelo de 1,5 B lo copia en lugar de escribir sobre la idea.
        // Etapa B (dividir en escenas) la hace el código, frase a frase.
        val system = "Eres guionista de videos cortos de TikTok en español latinoamericano. Escribes historias con gancho, " +
            "frases cortas y naturales para ser narradas en voz alta. Nunca inventas estadísticas, cifras ni datos científicos."
        val g = if (genre == "auto") "elige uno de: ${NarrativeCatalog.GENRES.joinToString(", ")}" else genre
        val user = buildString {
            appendLine("Escribe la narración de un video de unos $seconds segundos sobre esta idea: ${idea.trim()}")
            appendLine("Género: $g")
            angle?.let { appendLine("Enfoque: $it") }
            if (avoid.isNotEmpty()) appendLine("No repitas estos títulos: ${avoid.joinToString(" | ").take(300)}")
            appendLine("Cuenta una mini historia con un protagonista, con inicio, giro y final. Cada frase aporta algo nuevo; no repitas frases ni preguntas.")
            appendLine("Escribe exactamente $n frases cortas (máximo 20 palabras cada una) en un solo párrafo. La primera es un gancho que atrapa; la última, una conclusión.")
            appendLine("Narra en tercera persona lo que hace, ve y siente el protagonista, con frases afirmativas. Como máximo una pregunta en todo el texto.")
            appendLine("Responde SOLO con estas tres líneas:")
            appendLine("TITULO: título corto")
            appendLine("GENERO: género")
            append("HISTORIA: el párrafo con las $n frases")
        }
        return system to user
    }

    fun narrative(model: TextModel, idea: String, genre: String, seconds: Int, opt: NarrativeCompiler.Options,
                  avoid: List<String> = emptyList(), angle: String? = null, seed: Int = 1): Pair<NarrativeCompiler.Result?, ScriptAudit> {
        val audit = ScriptAudit("narrativo 2D/2.5D", idea)
        val n = sceneCount("narrativo", seconds)
        val (sys, user) = narrativePrompts(idea, genre, seconds, avoid, angle)
        val st = story(model, audit, sys, user, n, seed)
        if (st.scenes.isEmpty()) {
            audit.result = "ERROR: el modelo no produjo ninguna escena utilizable"
            return null to audit
        }
        val g = if (genre != "auto") genre else Guion.resolve(st.genre ?: "", NarrativeCatalog.GENRES, NarrativeCompiler.GENRE_SYN) ?: "curiosidad".also {
            audit.fallbacks += "Género «${st.genre ?: "(no indicado)"}» no reconocido; se usó «curiosidad»."
        }

        // C+D
        val props = relevantProps(st.scenes)
        val dSys = "Eres director de animación. Para cada escena eliges recursos SOLO de las listas dadas, escribiendo el nombre exacto."
        val lists = buildString {
            appendLine("lugar: ${Sets.ALL.keys.joinToString(", ")}")
            appendLine("personaje: ${CharacterPresets.ALL.keys.joinToString(", ")}")
            appendLine("accion: ${Actions.ALL.keys.joinToString(", ")}")
            appendLine("cara: ${Face.EXPRESSIONS.keys.joinToString(", ")}")
            appendLine("objeto: ninguno, ${props.joinToString(", ")}")
        }
        val dUser = directionPrompt(st.scenes, lists, NARRATIVE_DIR_EXAMPLE, "Usa el mismo personaje en todas las escenas salvo que el texto hable de otra persona.")
        val ok: (Map<String, String>) -> String? = { f ->
            val probs = listOfNotNull(
                f["lugar"].let { if (it == null) "falta lugar" else if (Guion.resolve(it, Sets.ALL.keys, NarrativeCompiler.SET_SYN) == null) "lugar «$it» no existe" else null },
                f["accion"]?.let { if (Guion.resolve(it, Actions.ALL.keys, NarrativeCompiler.ACTION_SYN) == null) "accion «$it» no existe" else null },
                f["personaje"]?.let { if (Guion.resolve(it, CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN) == null) "personaje «$it» no existe" else null },
            )
            probs.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }
        val dir = direction(model, audit, dSys, dUser, st.scenes.size, seed,
            problems = { got -> (1..st.scenes.size).mapNotNull { k -> (got[k]?.let(ok) ?: if (k !in got) "falta la línea" else null)?.let { k to it } }.toMap() },
            fixPrompt = { bad -> fixPrompt(st.scenes, bad, lists, NARRATIVE_DIR_EXAMPLE) })

        // E: dirección final determinista (con alternativas coherentes y registradas)
        val (hora, animo, fx) = GENRE_LOOK[g] ?: GENRE_LOOK.getValue("curiosidad")
        val shots = listOf("primer_plano", "general", "medio", "detalle", "medio", "general")
        val moves = if (g == "terror") listOf("acercar", "paneo_izq", "temblor", "alejar", "acercar", "paneo_der") else listOf("acercar", "paneo_izq", "alejar", "paneo_der", "subir", "acercar")
        var lastSet: String? = null; var lastPreset: String? = null
        val mainPreset = dir.values.mapNotNull { f -> f["personaje"]?.let { Guion.resolve(it, CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN) } }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val cast = LinkedHashMap<String, String>() // preset → nombre en el guion
        val sceneLines = ArrayList<String>()
        st.scenes.forEachIndexed { i, narr ->
            val k = i + 1
            val f = dir[k].orEmpty()
            if (f.isEmpty()) audit.fallbacks += "Escena $k: el modelo no dio dirección; se dedujo del texto y de la escena anterior."
            fun res(field: String, ids: Collection<String>, syn: Map<String, String>, what: String, deflt: () -> String?): String? {
                val v = f[field]
                if (v != null && Guion.norm(v) in setOf("ninguno", "ninguna", "nada", "none", "no")) return null
                v?.let { Guion.resolve(it, ids, syn) }?.let { return it }
                if (v != null) audit.unknownResources += "Escena $k: $what «$v» no existe en la biblioteca"
                return (keyword(narr, ids, syn) ?: deflt())?.also { if (v != null || field != "objeto") audit.fallbacks += "Escena $k: $what → «$it» (${if (v == null) "no indicado" else "alternativa"})" }
            }
            val set = res("lugar", Sets.ALL.keys, NarrativeCompiler.SET_SYN, "lugar") { lastSet ?: if (hora == "noche") "dormitorio" else "sala" }!!
            // Coherencia: un protagonista para toda la historia; otro personaje sólo si el texto nombra a otra persona.
            val asked = res("personaje", CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN, "personaje") { lastPreset ?: mainPreset ?: "chica_joven" }!!
            val named = keyword(narr, CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN)
            val preset = when {
                mainPreset == null || asked == mainPreset -> asked
                named != null -> named
                else -> mainPreset.also { audit.fallbacks += "Escena $k: personaje «$asked» → protagonista «$it» (el texto no menciona a otra persona)" }
            }
            val action = res("accion", Actions.ALL.keys, NarrativeCompiler.ACTION_SYN, "acción") { if (i == 0) "sorpresa" else "hablar" }!!
            val face = res("cara", Face.EXPRESSIONS.keys, NarrativeCompiler.FACE_SYN, "expresión") { null }
            val prop = f["objeto"]?.let { _ -> res("objeto", Props.ALL.keys, NarrativeCompiler.PROP_SYN, "objeto") { null } }
            lastSet = set; lastPreset = preset
            val name = cast.getOrPut(preset) { "p${cast.size + 1}" }
            val fxNow = (fx + if (g == "terror" && i % 2 == 1) listOf("parpadeo") else emptyList()).take(3)
            sceneLines += buildString {
                appendLine("ESCENA: lugar=$set; hora=$hora; animo=$animo; plano=${shots[i % shots.size]}; mov=${moves[i % moves.size]}" +
                    (if (fxNow.isNotEmpty()) "; fx=${fxNow.joinToString(",")}" else "") + (if (i > 0) "; trans=${if (g == "terror") "negro" else "fundido"}" else ""))
                appendLine("ACCION: $name; hace=$action" + (face?.let { "; cara=$it" } ?: ""))
                prop?.let { appendLine("OBJETO: $it; anim=aparecer") }
                if (i == 0) appendLine("TEXTO: gancho | ${(st.title ?: idea).take(40)}")
                append("NARRA: $narr")
            }
        }
        val script = buildString {
            appendLine("TITULO: ${st.title ?: idea.take(60)}")
            appendLine("GENERO: $g")
            appendLine("REPARTO: " + cast.entries.joinToString("; ") { "${it.value}=${it.key}" })
            append(sceneLines.joinToString("\n"))
        }
        if (st.title == null) audit.fallbacks += "El modelo no escribió TITULO; se usó la idea."
        val r = NarrativeCompiler.compile(script, opt)
        audit.validation += r.errors
        audit.result = if (r.ok) "OK: ${r.project!!.scenes.size} escenas compiladas" else "ERROR de validación: ${r.errors.take(3).joinToString("; ")}"
        return r.copy(warnings = (audit.fallbacks + r.warnings).distinct()) to audit.also { it.parser += "Guion compacto compilado:\n$script" }
    }

    // ------------------------------------------------------------------ médico

    fun medicalPrompts(idea: String, topic: MedicalTopic, seconds: Int, avoid: List<String>, angle: String?): Pair<String, String> {
        val n = sceneCount("medico", seconds)
        val system = "Eres divulgador médico para videos cortos en español latinoamericano. Tono claro y riguroso. " +
            "Usas SOLO los hechos verificados que te dan; no añades cifras ni datos nuevos ni das instrucciones de tratamiento."
        val user = buildString {
            appendLine("Tema: ${topic.titulo}")
            appendLine("Idea: ${idea.trim()}")
            angle?.let { appendLine("Enfoque: $it") }
            if (avoid.isNotEmpty()) appendLine("No repitas estos títulos: ${avoid.joinToString(" | ").take(300)}")
            appendLine("Hechos verificados:")
            topic.hechos.forEach { appendLine("- $it") }
            appendLine("Escribe la narración de un video de unos $seconds segundos, basada sólo en esos hechos y en orden lógico.")
            appendLine("Escribe exactamente $n frases cortas (máximo 22 palabras cada una) en un solo párrafo. Cada frase explica algo nuevo.")
            appendLine("La primera es una pregunta gancho. La última recomienda consultar a un profesional de la salud si hay dudas.")
            appendLine("Responde SOLO con estas dos líneas:")
            appendLine("TITULO: título corto")
            append("HISTORIA: el párrafo con las $n frases")
        }
        return system to user
    }

    fun medical(model: TextModel, idea: String, knowledge: MedicalKnowledge, library: AssetLibrary, seconds: Int, opt: MedicalCompiler.Options,
                avoid: List<String> = emptyList(), angle: String? = null, seed: Int = 1): Pair<MedicalCompiler.Result?, ScriptAudit> {
        val audit = ScriptAudit("médico 3D", idea)
        val topic = knowledge.find(idea) ?: run {
            audit.result = "ERROR: no hay datos médicos verificados para esta idea (no se llamó al modelo)"
            return MedicalCompiler.Result(null, null, emptyList(), listOf("No hay datos médicos verificados para esta idea. Temas disponibles: ${knowledge.temas.joinToString { it.titulo }}.")) to audit
        }
        val n = sceneCount("medico", seconds)
        val (sys, user) = medicalPrompts(idea, topic, seconds, avoid, angle)
        val st = story(model, audit, sys, user, n, seed)
        if (st.scenes.isEmpty()) { audit.result = "ERROR: el modelo no produjo ninguna escena utilizable"; return null to audit }

        val resources = topic.recursos
        val short = resources.associateBy { it.substringAfter('.') }
        fun resolveRes(v: String): String? = Guion.norm(v).let { w -> resources.firstOrNull { it == w } ?: Guion.resolve(w.substringAfter('.'), short.keys)?.let { short.getValue(it) } }
        val lists = "recurso: ${short.keys.joinToString(", ")}\ncamara: ${MedicalCompiler.CAMERA_MOVES.joinToString(", ")}\n"
        val medEx = "1: recurso=${short.keys.first()}; camara=acercar; rotulo=${topic.titulo.split(' ').take(2).joinToString(" ")}\n" +
            "2: recurso=${short.keys.elementAt(1 % short.size)}; camara=orbita; rotulo=${short.keys.elementAt(1 % short.size).replace('_', ' ')}"
        val dUser = directionPrompt(st.scenes, lists, medEx, "Elige el recurso 3D que mejor ilustra cada escena y un rótulo de 1 a 3 palabras.")
        val dir = direction(model, audit, "Eres director de animación médica 3D. Eliges recursos SOLO de las listas, con el nombre exacto.", dUser, st.scenes.size, seed,
            problems = { got -> (1..st.scenes.size).mapNotNull { k ->
                val f = got[k]
                when { f == null -> k to "falta la línea"; f["recurso"]?.let(::resolveRes) == null -> k to "recurso «${f["recurso"] ?: ""}» no existe"; else -> null }
            }.toMap() },
            fixPrompt = { bad -> fixPrompt(st.scenes, bad, lists, medEx) })

        val script = buildString {
            appendLine("TEMA: ${topic.id}")
            appendLine("TITULO: ${st.title ?: topic.titulo}")
            st.scenes.forEachIndexed { i, narr ->
                val k = i + 1; val f = dir[k].orEmpty()
                val r = f["recurso"]?.let { v -> resolveRes(v).also { if (it == null) audit.unknownResources += "Escena $k: recurso «$v» no existe en el tema" } }
                    ?: (words(narr).firstNotNullOfOrNull { w -> Guion.resolve(w, short.keys)?.let { short.getValue(it) } } ?: resources[i % resources.size])
                        .also { audit.fallbacks += "Escena $k: recurso → «$it» (${if (f["recurso"] == null) "no indicado" else "alternativa"}, deducido del texto o del tema)" }
                val cam = f["camara"]?.let { Guion.resolve(it, MedicalCompiler.CAMERA_MOVES) } ?: MedicalCompiler.CAMERA_MOVES[i % MedicalCompiler.CAMERA_MOVES.size]
                val label = f["rotulo"]?.take(30)?.replace(';', ' ')
                appendLine("ESCENA: recurso=$r; camara=$cam" + (label?.let { "; rotulo=$it" } ?: ""))
                appendLine("NARRA: $narr")
            }
        }
        if (st.title == null) audit.fallbacks += "El modelo no escribió TITULO; se usó el del tema."
        val r = MedicalCompiler.compile(script, knowledge, library, opt)
        audit.validation += r.errors
        audit.result = if (r.ok) "OK: ${r.project!!.scenes.size} escenas 3D compiladas" else "ERROR de validación: ${r.errors.take(3).joinToString("; ")}"
        audit.parser += "Guion compacto compilado:\n$script"
        return r.copy(warnings = (audit.fallbacks + r.warnings).distinct()) to audit
    }
}
