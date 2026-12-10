package com.viralstudio.ai.narrative.script

import com.viralstudio.ai.narrative.ActorSpec
import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.Beat
import com.viralstudio.ai.narrative.CameraSpec
import com.viralstudio.ai.narrative.CaptionSpec
import com.viralstudio.ai.narrative.CharacterPresets
import com.viralstudio.ai.narrative.CharacterSpec
import com.viralstudio.ai.narrative.Face
import com.viralstudio.ai.narrative.Fx
import com.viralstudio.ai.narrative.NScene
import com.viralstudio.ai.narrative.Narration
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeProject
import com.viralstudio.ai.narrative.ProjectMeta
import com.viralstudio.ai.narrative.PropSpec
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.Sets
import com.viralstudio.ai.narrative.VoiceSpec

/**
 * Compilador determinista «guion compacto» → [NarrativeProject]. Sólo emite ids que existen
 * en el catálogo: cada palabra se resuelve por coincidencia exacta, sinónimo o errata de una
 * letra; si no hay un recurso coherente usa una alternativa neutra y lo deja escrito en
 * `meta.warnings` (o descarta el elemento). El resultado pasa siempre por
 * [NarrativeCatalog.validate]; si quedara algún error, no se devuelve proyecto.
 */
object NarrativeCompiler {

    data class Options(
        val id: String,
        val idea: String = "",
        /** Duración objetivo aproximada (s) para avisar si el guion queda corto o largo. */
        val targetSeconds: Int = 45,
        val voice: VoiceSpec = VoiceSpec(),
        val seed: Int = 1,
        val generator: String = "ia-local",
    )

    data class Result(val project: NarrativeProject?, val warnings: List<String>, val errors: List<String>) {
        val ok get() = project != null
    }

    const val MAX_SCENES = 16
    const val MAX_CAST = 4

    // ---- Sinónimos: palabras frecuentes → id real del catálogo ----
    val GENRE_SYN = mapOf("curiosidades" to "curiosidad", "dato" to "curiosidad", "datos" to "curiosidad", "historias" to "historia",
        "cuento" to "historia", "relato" to "historia", "hipotesis" to "hipotetico", "que_pasaria" to "hipotetico", "misterio" to "terror",
        "horror" to "terror", "miedo" to "terror", "comedia" to "humor", "gracioso" to "humor", "ciencia" to "educativo", "educacion" to "educativo")
    val PRESET_SYN = mapOf("mujer" to "mujer_adulta", "hombre" to "hombre_adulto", "chico" to "chico_joven", "joven" to "chico_joven",
        "adolescente" to "chico_joven", "chica" to "chica_joven", "nino" to "nino", "nina" to "nina", "anciano" to "abuelo", "viejo" to "abuelo",
        "anciana" to "abuela", "vieja" to "abuela", "medico" to "doctor", "medica" to "doctora", "cientifico" to "doctor", "cientifica" to "doctora",
        "enfermo" to "paciente", "barbudo" to "hombre_barba")
    val SET_SYN = mapOf("habitacion" to "dormitorio", "cuarto" to "dormitorio", "recamara" to "dormitorio", "salon" to "sala", "living" to "sala",
        "clinica" to "hospital", "consultorio" to "hospital", "escuela" to "aula", "colegio" to "aula", "clase" to "aula", "universidad" to "aula",
        "oficina" to "aula", "despacho" to "aula", "laboratorio" to "estudio", "selva" to "bosque", "jungla" to "bosque", "campo" to "parque",
        "jardin" to "parque", "plaza" to "parque", "casa" to "casa_exterior", "fachada" to "casa_exterior", "corredor" to "pasillo",
        "avenida" to "calle", "barrio" to "calle", "pueblo" to "calle", "edificios" to "ciudad", "universo" to "espacio", "cosmos" to "espacio")
    val ACTION_SYN = mapOf("andar" to "caminar", "camina" to "caminar", "corre" to "correr", "duerme" to "dormir", "dormido" to "dormir",
        "despierta" to "despertar", "habla" to "hablar", "explicar" to "hablar", "contar" to "hablar", "mira" to "mirar", "observar" to "mirar",
        "apuntar" to "senalar", "senala" to "senalar", "sentado" to "sentarse", "acostado" to "acostarse", "tumbarse" to "acostarse",
        "llora" to "llorar", "sorprenderse" to "sorpresa", "asustarse" to "miedo", "temblar" to "miedo", "celebrar" to "feliz",
        "alegria" to "feliz", "saltar" to "feliz", "reflexionar" to "pensar", "piensa" to "pensar", "telefono" to "usar_telefono",
        "movil" to "usar_telefono", "celular" to "usar_telefono", "agarrar" to "sostener", "tomar" to "beber", "cansado" to "agotado",
        "estar" to "quieto", "parado" to "quieto", "de_pie" to "quieto", "esperar" to "quieto")
    val FACE_SYN = mapOf("alegre" to "feliz", "contento" to "feliz", "sonriente" to "feliz", "llorando" to "triste", "asustado" to "miedo",
        "terror" to "miedo", "sorprendido" to "sorpresa", "enojado" to "enojo", "enfadado" to "enojo", "furioso" to "enojo",
        "agotado" to "cansado", "dormida" to "dormido", "pensando" to "pensativo", "intrigado" to "curioso", "curiosa" to "curioso",
        "serio" to "neutral", "normal" to "neutral")
    val PROP_SYN = mapOf("celular" to "telefono", "movil" to "telefono", "smartphone" to "telefono", "ordenador" to "laptop",
        "computadora" to "laptop", "portatil" to "laptop", "tele" to "television", "tv" to "television", "refrigerador" to "nevera",
        "cerebro" to "icono_cerebro", "corazon" to "icono_corazon", "idea" to "bombilla", "pregunta" to "interrogacion",
        "carro" to "auto", "coche" to "auto", "autobus" to "bus", "bici" to "bicicleta", "medicinas" to "pastillas",
        "pastilla" to "pastillas", "reloj" to "reloj_pared", "alarma" to "despertador", "energia" to "bateria", "sueno" to "zzz",
        "peligro" to "advertencia", "correcto" to "check", "error" to "equis", "buscar" to "lupa", "tiempo" to "reloj_arena")
    val FX_SYN = mapOf("particulas" to "polvo", "bruma" to "niebla", "tormenta" to "relampago", "rayo" to "relampago",
        "luces" to "luciernagas", "oscuridad" to "vineta", "estrellas" to "chispas", "brillos" to "chispas", "amor" to "corazones",
        "fiesta" to "confeti", "sombras" to "sombra", "vibracion" to "temblor", "luz" to "rayos", "pelicula" to "grano")
    val SHOT_SYN = mapOf("plano_general" to "general", "abierto" to "general", "plano_medio" to "medio", "primerplano" to "primer_plano",
        "cerca" to "primer_plano", "cara" to "primer_plano", "rostro" to "primer_plano", "macro" to "detalle", "zoom" to "detalle")
    val MOVE_SYN = mapOf("zoom_in" to "acercar", "zoom" to "acercar", "acercamiento" to "acercar", "zoom_out" to "alejar",
        "estatico" to "fijo", "quieta" to "fijo", "izquierda" to "paneo_izq", "derecha" to "paneo_der", "paneo" to "paneo_der",
        "temblar" to "temblor", "sacudida" to "temblor", "arriba" to "subir", "abajo" to "bajar")
    val TRANS_SYN = mapOf("fundir" to "fundido", "disolver" to "fundido", "fade" to "fundido", "negro_total" to "negro", "corte_seco" to "corte",
        "flash" to "destello", "blanco" to "destello", "deslizar" to "barrido", "swipe" to "barrido")
    val MOOD_SYN = mapOf("feliz" to "calido", "alegre" to "calido", "tierno" to "calido", "misterioso" to "misterio", "suspenso" to "misterio",
        "miedo" to "terror", "horror" to "terror", "gracioso" to "humor", "comico" to "humor", "melancolico" to "triste", "tristeza" to "triste",
        "normal" to "neutral")
    val TIME_SYN = mapOf("manana" to "dia", "mediodia" to "dia", "atardecer" to "tarde", "anochecer" to "tarde", "madrugada" to "noche")
    val CAPTION_SYN = mapOf("titular" to "titulo", "cifra" to "contador", "numero" to "contador", "hora" to "contador", "pregunta" to "gancho")

    private val ICON_CATEGORY = "iconos"

    fun compile(script: String, opt: Options): Result {
        val w = ArrayList<String>()
        val parsed = Guion.parse(script)
        if (parsed.ignored.isNotEmpty()) w += "Se ignoraron ${parsed.ignored.size} líneas que no son instrucciones del guion."
        val lines = parsed.lines

        val title = lines.firstOrNull { it.key == "TITULO" }?.value?.takeIf { it.isNotBlank() }
            ?: opt.idea.takeIf { it.isNotBlank() }?.also { w += "El guion no traía TITULO; se usó la idea." } ?: "Video"
        val genreWord = lines.firstOrNull { it.key == "GENERO" }?.value ?: ""
        val genre = Guion.resolve(genreWord, NarrativeCatalog.GENRES, GENRE_SYN) ?: "curiosidad".also {
            if (genreWord.isNotBlank()) w += "Género «$genreWord» no existe; se usó «curiosidad»."
        }

        // Plan narrativo
        val story = lines.firstOrNull { it.key == "PLAN" }?.params()?.let { pp ->
            val f = pp["formato"]?.let { com.viralstudio.ai.narrative.story.StoryFormat.of(Guion.norm(it)) }
            val h = pp["gancho"]?.let { com.viralstudio.ai.narrative.story.HookType.of(Guion.norm(it)) }
            if (f == null || h == null) { w += "PLAN incompleto o con valores inexistentes; se ignoró."; null }
            else com.viralstudio.ai.narrative.StorySpec(f.id, h.id, fiction = Guion.norm(pp["ficcion"] ?: "si") in setOf("si", "true", "1"), reason = pp["motivo"] ?: "")
        }

        // Reparto
        val cast = LinkedHashMap<String, CharacterSpec>()
        lines.filter { it.key == "REPARTO" }.flatMap { l -> l.value.split(';', ',') }.map { it.trim() }.filter { it.isNotEmpty() }.forEach { item ->
            val name = Guion.norm(item.substringBefore('=')).take(24)
            val who = if ('=' in item) item.substringAfter('=') else item
            if (name.isEmpty() || name in cast) return@forEach
            if (cast.size >= MAX_CAST) { w += "Máximo $MAX_CAST personajes; se omitió «$name»."; return@forEach }
            val preset = Guion.resolve(who, CharacterPresets.ALL.keys, PRESET_SYN)
                ?: Guion.resolve(name, CharacterPresets.ALL.keys, PRESET_SYN)
                ?: "hombre_adulto".also { w += "Personaje «$who» no existe en la biblioteca; «$name» usa «hombre_adulto»." }
            cast[name] = CharacterSpec(preset = preset)
        }

        // Escenas
        val drafts = ArrayList<Draft>()
        for (l in lines) {
            when (l.key) {
                "ESCENA" -> {
                    if (drafts.size >= MAX_SCENES) { if (drafts.size == MAX_SCENES) w += "Máximo $MAX_SCENES escenas; se recortó el resto."; drafts += Draft(l, dropped = true); continue }
                    drafts += Draft(l)
                }
                "ACCION", "OBJETO", "TEXTO", "NARRA", "VOZ" -> {
                    val d = drafts.lastOrNull() ?: Draft(Guion.Line(l.number, "ESCENA", "")).also { drafts += it; w += "Instrucciones antes de la primera ESCENA: se creó una escena por defecto." }
                    if (!d.dropped) d.items += l
                }
            }
        }
        val scenes = drafts.filter { !it.dropped }.mapIndexed { i, d -> buildScene(i, d, cast, w) }
            .filter { it.narration.isNotBlank() || it.actors.isNotEmpty() || it.props.isNotEmpty() }
        if (scenes.isEmpty()) return Result(null, w, listOf("El guion no contiene escenas utilizables."))

        // Personajes declarados pero sin usar: se mantienen (no molestan); usados sin declarar ya se avisaron.
        val varied = varyRepeats(scenes, w)
        val project = NarrativeProject(
            id = opt.id, title = title, genre = genre, seed = opt.seed, cast = cast, scenes = varied, voice = opt.voice, story = story,
            meta = ProjectMeta(generator = opt.generator, notes = listOfNotNull(opt.idea.takeIf { it.isNotBlank() }?.let { "Idea: $it" }), warnings = w.distinct()),
        )
        val total = varied.sumOf { (it.duration ?: Narration.estimate(it.narration, opt.voice.rate).duration).toDouble() }
        if (total < opt.targetSeconds * 0.6) w += "Duración estimada ${total.toInt()} s, más corta que los ${opt.targetSeconds} s pedidos."
        if (total > opt.targetSeconds * 1.5) w += "Duración estimada ${total.toInt()} s, más larga que los ${opt.targetSeconds} s pedidos."
        val finalProject = project.copy(meta = project.meta.copy(warnings = w.distinct()))
        val errors = NarrativeCatalog.validate(finalProject)
        return if (errors.isEmpty()) Result(finalProject, w.distinct(), emptyList()) else Result(null, w.distinct(), errors)
    }

    private class Draft(val line: Guion.Line, val dropped: Boolean = false) { val items = ArrayList<Guion.Line>() }

    private fun buildScene(index: Int, d: Draft, cast: MutableMap<String, CharacterSpec>, w: MutableList<String>): NScene {
        val p = d.line.params()
        val sid = "e${index + 1}"
        val setWord = p["lugar"] ?: d.line.head ?: ""
        val set = Guion.resolve(setWord, Sets.ALL.keys, SET_SYN) ?: "sala".also {
            w += if (setWord.isBlank()) "Escena ${index + 1}: sin lugar; se usó «sala»." else "Escena ${index + 1}: el lugar «$setWord» no existe; se usó «sala»."
        }
        val spots = Sets.ALL.getValue(set).spots
        fun pick(key: String, ids: List<String>, syn: Map<String, String>, def: String, what: String): String {
            val v = p[key] ?: return def
            return Guion.resolve(v, ids, syn) ?: def.also { w += "Escena ${index + 1}: $what «$v» no existe; se usó «$def»." }
        }
        val time = pick("hora", NarrativeCatalog.TIMES, TIME_SYN, "dia", "hora")
        val mood = pick("animo", NarrativeCatalog.MOODS, MOOD_SYN, "neutral", "ánimo")
        val shot = pick(if ("plano" in p) "plano" else "camara", NarrativeCatalog.SHOTS, SHOT_SYN, "medio", "plano")
        val move = pick("mov", NarrativeCatalog.MOVES, MOVE_SYN, "acercar", "movimiento")
        val trans = if (index == 0) "corte" else pick("trans", NarrativeCatalog.TRANSITIONS, TRANS_SYN, "fundido", "transición")
        val fx = (p["fx"] ?: "").split(',', ' ').filter { it.isNotBlank() }.mapNotNull { f ->
            Guion.resolve(f, Fx.ALL.keys, FX_SYN).also { if (it == null) w += "Escena ${index + 1}: efecto «$f» no existe; se omitió." }
        }.distinct().take(3)
        val dur = p["dur"]?.replace(',', '.')?.toFloatOrNull()?.coerceIn(0.8f, 30f)

        val narration = d.items.filter { it.key == "NARRA" }.joinToString(" ") { it.value.trim() }.trim()
        val caption = d.items.lastOrNull { it.key == "TEXTO" }?.let { t ->
            val (style, text) = if ('|' in t.value) t.value.substringBefore('|').trim() to t.value.substringAfter('|').trim() else "" to t.value
            val st = if (style.isBlank()) (if (index == 0) "gancho" else "etiqueta") else Guion.resolve(style, NarrativeCatalog.CAPTION_STYLES, CAPTION_SYN) ?: "etiqueta"
            CaptionSpec(text.take(48), st, if (st == "contador") 0.17f else 0.2f).takeIf { text.isNotBlank() }
        }

        // Actores
        val used = HashSet<String>()
        val free = ArrayDeque(listOf("centro", "izquierda", "derecha").filter { it in spots })
        val actors = d.items.filter { it.key == "ACCION" }.mapNotNull { a -> buildActor(index, a, set, spots, cast, used, free, w) }
        // Objetos
        val props = d.items.filter { it.key == "OBJETO" }.mapNotNull { o ->
            val word = o.head ?: o.params()["id"] ?: return@mapNotNull null
            val id = Guion.resolve(word, Props.ALL.keys, PROP_SYN) ?: run { w += "Escena ${index + 1}: objeto «$word» no existe en la biblioteca; se omitió."; return@mapNotNull null }
            val op = o.params()
            val icon = Props.ALL.getValue(id).category == ICON_CATEGORY
            val layer = op["capa"]?.let { Guion.resolve(it, NarrativeCatalog.PROP_LAYERS) } ?: if (icon) "pantalla" else "suelo"
            val anim = op["anim"]?.let { Guion.resolve(it, NarrativeCatalog.PROP_ANIMS) } ?: if (layer == "pantalla") "aparecer" else null
            val n = index * 7
            val x = op["x"]?.toFloatOrNull() ?: if (layer == "pantalla") 0.72f else (if (n % 2 == 0) 300f else -300f)
            val y = op["y"]?.toFloatOrNull() ?: if (layer == "pantalla") 0.32f else 0f
            PropSpec(id = id, x = x, y = y, layer = layer, anim = anim, scale = (op["escala"]?.toFloatOrNull() ?: 1f).coerceIn(0.3f, 3f),
                appear = (op["aparece"]?.toFloatOrNull() ?: if (layer == "pantalla") 0.15f else 0f).coerceIn(0f, 1f),
                value = op["valor"]?.toFloatOrNull() ?: 1f)
        }.take(4)

        val focusWord = p["foco"]?.let(Guion::norm)
        val focus = when {
            focusWord != null && actors.any { it.id == focusWord } -> focusWord
            focusWord != null && focusWord.startsWith("prop") -> focusWord.filter(Char::isDigit).toIntOrNull()?.takeIf { it in props.indices }?.let { "prop:$it" }
            else -> actors.firstOrNull { it.speaking }?.id ?: actors.firstOrNull()?.id
        }
        val role = p["rol"]?.let { r -> Guion.norm(r).takeIf { it in com.viralstudio.ai.narrative.story.Roles.ALL } ?: null.also { w += "Escena ${index + 1}: papel «$r» no existe; se omitió." } }
        val voice = d.items.lastOrNull { it.key == "VOZ" }?.let { v -> voiceCue(index, v.params(), w) }
        return NScene(
            id = sid, narration = narration, role = role, voice = voice, duration = dur ?: if (narration.isBlank()) 2.5f else null, set = set, time = time, mood = mood,
            actors = actors, props = props, camera = CameraSpec(shot = shot, focus = focus, move = move), fx = fx, caption = caption, transition = trans,
        )
    }

    /** `VOZ: intencion=…; intensidad=…; ritmo=…; antes=…; despues=…; enfasis=a,b` */
    private fun voiceCue(index: Int, p: Map<String, String>, w: MutableList<String>): com.viralstudio.ai.narrative.VoiceCueSpec? {
        val intent = p["intencion"]?.let { com.viralstudio.ai.narrative.story.VoiceIntent.of(Guion.norm(it)) }
            ?: run { w += "Escena ${index + 1}: VOZ sin intención válida (${com.viralstudio.ai.narrative.story.VoiceIntent.IDS.joinToString()}); se deducirá."; return null }
        fun f(k: String, d: Float, r: ClosedFloatingPointRange<Float>) = p[k]?.replace(',', '.')?.toFloatOrNull()?.coerceIn(r) ?: d
        val pace = p["ritmo"]?.let { Guion.norm(it) }?.takeIf { it in NarrativeCatalog.PACES } ?: "normal"
        val emph = (p["enfasis"] ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        return com.viralstudio.ai.narrative.VoiceCueSpec(intent.id, f("intensidad", 0.5f, 0f..1f), pace, f("antes", 0f, 0f..3f), f("despues", 0.15f, 0f..3f), emph)
    }

    /** Acciones que sólo se entienden con un objeto en la mano. */
    private val AUTO_HOLD = mapOf("usar_telefono" to "telefono", "beber" to "taza")

    private val SIT_SPOTS = listOf("sofa", "silla", "banco", "escritorio")
    private val LIE_SPOTS = listOf("cama")

    private fun buildActor(
        index: Int, a: Guion.Line, set: String, spots: Map<String, Pair<Float, Float>>, cast: MutableMap<String, CharacterSpec>,
        used: MutableSet<String>, free: ArrayDeque<String>, w: MutableList<String>,
    ): ActorSpec? {
        val ap = a.params()
        val word = a.head ?: ap["quien"] ?: return null
        var id = Guion.norm(word)
        if (id !in cast) {
            // ¿Es un tipo de personaje en vez de un nombre? (p. ej. "ACCION: doctora; …")
            val preset = Guion.resolve(word, CharacterPresets.ALL.keys, PRESET_SYN)
            val byPreset = cast.entries.firstOrNull { it.value.preset == preset }?.key
            id = when {
                byPreset != null -> byPreset
                preset != null && cast.size < MAX_CAST -> id.take(24).also { cast[it] = CharacterSpec(preset = preset); w += "«$word» no estaba en REPARTO; se añadió como «$preset»." }
                else -> { w += "Escena ${index + 1}: «$word» no está en REPARTO; se omitió su acción."; return null }
            }
        }
        if (!used.add(id)) { w += "Escena ${index + 1}: «$id» tenía dos ACCION; se usó la primera."; return null }
        fun action(v: String?): String? = v?.let { Guion.resolve(it, Actions.ALL.keys, ACTION_SYN) ?: "quieto".also { _ -> w += "Escena ${index + 1}: acción «$v» no existe; «$id» queda «quieto»." } }
        fun face(v: String?): String? = v?.let { Guion.resolve(it, Face.EXPRESSIONS.keys, FACE_SYN) ?: null.also { w += "Escena ${index + 1}: expresión «$v» no existe; se omitió." } }
        fun prop(v: String?): String? = v?.let { Guion.resolve(it, Props.ALL.keys, PROP_SYN) ?: null.also { w += "Escena ${index + 1}: objeto «$v» no existe; «$id» no lo sostiene." } }

        val act = action(ap["hace"]) ?: "quieto"
        val spotWord = ap["en"]
        var at: String? = spotWord?.let { s -> Guion.resolve(s, spots.keys) ?: null.also { w += "Escena ${index + 1}: el lugar «$s» no existe en «$set»; se colocó a «$id» en otro sitio." } }
        if (at == null && act in listOf("dormir", "acostarse", "despertar")) at = LIE_SPOTS.firstOrNull { it in spots }
        if (at == null && act in listOf("sentarse", "escribir")) at = SIT_SPOTS.firstOrNull { it in spots }
        if (at == null) at = free.removeFirstOrNull() ?: "centro"
        else free.remove(at)
        val facing = ap["hacia"]?.let { Guion.resolve(it, NarrativeCatalog.FACING) } ?: if ((spots[at]?.first ?: 0f) > 50f) "izquierda" else "derecha"
        val to = ap["destino"]?.let { Guion.resolve(it, spots.keys) }?.let { spots.getValue(it).first }
            ?: if (act in listOf("caminar", "correr")) (spots[at]?.first ?: 0f) + if (facing == "derecha") 420f else -420f else null
        val beats = (ap["luego"] ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { b ->
            val parts = b.split(' ').filter { it.isNotBlank() }
            val frac = parts.firstOrNull()?.replace(',', '.')?.toFloatOrNull()?.coerceIn(0.05f, 0.95f) ?: return@mapNotNull null
            val rest = parts.drop(1)
            val ba = rest.firstNotNullOfOrNull { Guion.resolve(it, Actions.ALL.keys, ACTION_SYN) }
            val be = rest.firstNotNullOfOrNull { Guion.resolve(it, Face.EXPRESSIONS.keys, FACE_SYN) }
            if (ba == null && be == null) { w += "Escena ${index + 1}: cambio «$b» sin acción ni expresión válida; se omitió."; null }
            else Beat(at = frac, action = ba, expression = be)
        }.sortedBy { it.at }.take(3)
        val speaking = ap["habla"]?.let { Guion.norm(it) in setOf("si", "true", "1") } ?: (act == "hablar")
        return ActorSpec(id = id, at = at, facing = facing, action = act, expression = face(ap["cara"]), to = to, hold = prop(ap["sostiene"]) ?: AUTO_HOLD[act],
            speaking = speaking, beats = beats)
    }

    /**
     * Retención: dos escenas seguidas con el mismo lugar, plano y movimiento parecen una
     * diapositiva repetida. Se varía el plano/movimiento de la segunda de forma determinista.
     */
    private fun varyRepeats(scenes: List<NScene>, w: MutableList<String>): List<NScene> {
        val shots = NarrativeCatalog.SHOTS.take(3)
        val moves = listOf("acercar", "paneo_der", "alejar", "paneo_izq")
        val out = ArrayList<NScene>()
        for ((i, s) in scenes.withIndex()) {
            val prev = out.lastOrNull()
            out += if (prev != null && prev.set == s.set && prev.camera.shot == s.camera.shot && prev.camera.move == s.camera.move) {
                w += "Escena ${i + 1}: mismo lugar y cámara que la anterior; se cambió el encuadre para dar ritmo."
                s.copy(camera = s.camera.copy(shot = shots[(shots.indexOf(s.camera.shot) + 1).mod(shots.size)], move = moves[(moves.indexOf(s.camera.move) + 1).mod(moves.size)]))
            } else s
        }
        return out
    }
}
