package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.GraphicItem
import com.viralstudio.ai.engine.project.GraphicSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/*
 * Director creativo (EXPERIMENTAL). El modelo de IA (Gemini o Qwen) NO escribe coordenadas ni
 * keyframes: devuelve un plan compacto — reparto, frases y, por frase, plano + acción + gráfico —
 * y [PlanExpander] lo convierte de forma determinista en una Composition (posiciones, carriles,
 * trayectorias, anclas y datos), que después compila CompositionCompiler.
 */

@Serializable
data class DirectorPlan(
    val title: String,
    val world: String = "ciudad_dia",
    val lighting: String = "sol",
    val lines: List<String>,
    val cast: List<CastSpec> = emptyList(),
    val beats: List<BeatSpec> = emptyList(),
    val keywords: List<String> = emptyList(),
    /** Música instrumental (SoundCatalog.MUSIC). Los efectos se derivan de las acciones. */
    val music: String? = null,
    /** Mundos urbanos: false desactiva el barrio procedural (aceras, árboles, semáforos, manzanas). */
    val city: Boolean = true,
)

@Serializable
data class CastSpec(
    val id: String,
    /** Arquetipo (auto, camion, autobus, edificio, pin, semaforo, farola), recurso de biblioteca (arbol, tierra…) o planeta:<nombre>. */
    val kind: String,
    val count: Int = 1,
    val color: String? = null,
    /** Vehículos: circula por la calle (true) o está aparcado. */
    val moving: Boolean = false,
    /** Tamaño relativo (planetas: radio en radios terrestres). */
    val scale: Float? = null,
)

@Serializable
data class BeatSpec(
    val line: Int,
    /** Palabras de la frase en que ocurre (si falta, al empezar la frase). */
    val phrase: String? = null,
    val shot: String? = null,
    val subject: String? = null,
    /** Operación de evento (ver CompositionCompiler.OPS). */
    val action: String? = null,
    val target: String? = null,
    val value: Float? = null,
    /** Tipo de gráfico (ver [PlanExpander.GRAPHICS]). */
    val graphic: String? = null,
    val text: String? = null,
    val from: Float? = null,
    val to: Float? = null,
    val suffix: String? = null,
    val follow: String? = null,
    val speedOf: String? = null,
    val items: List<GraphicItem> = emptyList(),
)

object PlanExpander {
    val GRAPHICS = listOf("titulo", "etiqueta", "contador", "porcentaje", "velocimetro", "flecha", "franja", "tarjeta", "comparacion", "barras", "minimapa", "indicador", "ondas", "distancia", "ruta")
    private val CITY = listOf("ciudad_dia", "ciudad_noche", "mapa")
    private val VEHICLES = listOf("auto", "compacto", "camioneta", "camion", "autobus")

    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }

    fun isPlan(text: String): Boolean = runCatching {
        val o: JsonObject = Json.parseToJsonElement(text).jsonObject
        "beats" in o && "cast" in o && "lines" in o
    }.getOrDefault(false)

    /** Extrae el primer objeto JSON de la respuesta del modelo (quita ``` y texto alrededor). */
    fun extractJson(raw: String): String {
        val s = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        return if (a >= 0 && b > a) s.substring(a, b + 1) else s
    }

    data class Expansion(val composition: Composition, val diagnostics: List<String>)

    /** Resuelve un recurso del reparto: arquetipo procedural, biblioteca o marcador sustituto (con aviso). */
    private fun asset(kind: String, library: AssetLibrary, diag: MutableList<String>): String {
        val k = kind.lowercase().trim()
        if (k in Archetypes.KINDS) return "proc:$k"
        if (k.startsWith("planeta:")) {
            val id = "planetas." + k.removePrefix("planeta:")
            if (library.item(id) != null) return "lib:$id"
        }
        library.item(k)?.let { return "lib:$k" }
        listOf("naturaleza", "animales", "objetos", "tecnologia", "espacio", "planetas", "personajes", "frutas").forEach { cat ->
            if (library.item("$cat.$k") != null) return "lib:$cat.$k"
        }
        diag += "Recurso no disponible: '$kind' → se usa un marcador en su lugar"
        return "proc:marcador"
    }

    fun expand(plan: DirectorPlan, library: AssetLibrary): Expansion {
        val diag = ArrayList<String>()
        val entities = ArrayList<EntitySpec>()
        val groups = HashMap<String, List<String>>() // id del reparto → ids reales
        val city = plan.world in CITY
        val paths = LinkedHashMap<String, PathSpec>()
        val roads = ArrayList<RoadSpec>()
        if (city) { paths["calle"] = PathSpec(listOf(listOf(0f, 0f, -140f), listOf(0f, 0f, 140f))); roads += RoadSpec("calle", 8f, 2) }
        var vehicleSlot = 0; var parkSlot = 0; var buildingSlot = 0; var sideSlot = 0; var rowX = 0f
        val movers = ArrayList<String>()
        plan.cast.forEach { cs ->
            val n = cs.count.coerceIn(1, 12)
            if (cs.count > 12) diag += "Reparto '${cs.id}': ${cs.count} copias reducidas a 12"
            val a = asset(cs.kind, library, diag)
            val ids = (1..n).map { if (n == 1) cs.id else "${cs.id}$it" }
            groups[cs.id] = ids
            ids.forEachIndexed { i, id ->
                val k = cs.kind.lowercase()
                entities += when {
                    city && k in VEHICLES && cs.moving -> {
                        val s = vehicleSlot++
                        movers += id
                        EntitySpec(id, a, color = cs.color, follow = FollowSpec("calle", 8.3f, if (s % 2 == 0) 2f else -2f, 40f + s * 9f))
                    }
                    city && k in VEHICLES -> { val s = parkSlot++; EntitySpec(id, a, at = listOf(if (s % 2 == 0) 3.4f else -3.4f, 0f, -20f + s * 9f), color = cs.color) }
                    city && k == "edificio" -> {
                        val s = buildingSlot++
                        val h = 18f + ((s * 37) % 5) * 5f
                        EntitySpec(id, a, at = listOf(if (s % 2 == 0) -15f else 15f, 0f, -60f + (s / 2) * 28f), size = listOf(11f, h, 11f), color = cs.color)
                    }
                    city && k == "pin" && movers.isNotEmpty() -> EntitySpec(id, a, parent = movers[i % movers.size], at = listOf(0f, 1.2f, 0f), scale = 0.8f, color = cs.color)
                    city -> { val s = sideSlot++; EntitySpec(id, a, at = listOf(if (s % 2 == 0) -7f else 7f, 0f, -40f + s * 11f), color = cs.color, scale = cs.scale ?: 1f) }
                    else -> {
                        // Fila a escala: cada objeto separado según su tamaño.
                        val r = cs.scale ?: 1f
                        val x = rowX + r; rowX += r * 2f + 1.5f
                        EntitySpec(id, a, at = listOf(x, 0f, 0f), params = if (a.startsWith("lib:planetas")) mapOf("radius" to kotlinx.serialization.json.JsonPrimitive(r)) else emptyMap(),
                            radius = r, scale = if (a.startsWith("lib:planetas")) 1f else r, color = cs.color)
                    }
                }
            }
        }
        fun ref(id: String?, what: String, b: Int): String? {
            if (id == null) return null
            val g = groups[id]
            if (g != null) return g.first()
            if (entities.any { it.id == id }) return id
            diag += "Beat ${b + 1}: $what '$id' no está en el reparto (se ignora)"
            return null
        }
        val shots = ArrayList<ShotSpec>(); val events = ArrayList<EventSpec>(); val graphics = ArrayList<GraphicCue>()
        plan.beats.forEachIndexed { b, beat ->
            if (beat.line !in plan.lines.indices) { diag += "Beat ${b + 1}: la frase ${beat.line} no existe"; return@forEachIndexed }
            val phrase = beat.phrase?.takeIf { plan.lines[beat.line].lowercase().contains(it.lowercase()) }
            if (beat.phrase != null && phrase == null) diag += "Beat ${b + 1}: «${beat.phrase}» no aparece en la frase ${beat.line}; se ancla al inicio"
            val at = Anchor(line = beat.line, phrase = phrase)
            beat.shot?.let { s ->
                if (s !in CompositionCompiler.SHOTS) diag += "Beat ${b + 1}: plano '$s' desconocido"
                else shots += ShotSpec(at, s, subject = ref(beat.subject, "sujeto", b), transition = if (shots.isEmpty()) "none" else "crossfade".takeIf { s == "general" } ?: "none")
            }
            beat.action?.let { op ->
                if (op !in CompositionCompiler.OPS) { diag += "Beat ${b + 1}: acción '$op' desconocida"; return@let }
                val targets = beat.target?.let { groups[it] ?: listOfNotNull(ref(it, "objetivo", b)) }.orEmpty()
                if (targets.isEmpty()) diag += "Beat ${b + 1}: la acción '$op' no tiene objetivo válido"
                targets.forEachIndexed { i, t ->
                    val e = entities.first { it.id == t }
                    if (op in listOf("detener", "acelerar") && e.follow == null) { diag += "Beat ${b + 1}: '$t' no circula: no puede $op"; return@forEachIndexed }
                    if (op == "mover_a") { diag += "Beat ${b + 1}: mover_a necesita coordenadas; el plan compacto no las da (se ignora)"; return@forEachIndexed }
                    val v = when (op) { "acelerar" -> (beat.value ?: 30f) / 3.6f; "escalar" -> beat.value ?: 1.5f; "girar" -> beat.value ?: 90f; else -> beat.value }
                    events += EventSpec(at.copy(offset = i * 0.15f), t, op, v, duration = if (op in listOf("detener", "acelerar")) 1.6f else 0.8f)
                }
            }
            beat.graphic?.let { type ->
                if (type !in GRAPHICS) { diag += "Beat ${b + 1}: gráfico '$type' no admitido en el plan ($GRAPHICS)"; return@let }
                val until = if (beat.line + 1 < plan.lines.size) Anchor(line = beat.line + 1) else Anchor(line = beat.line, end = true, offset = 1f)
                val follow = ref(beat.follow, "objeto seguido", b)
                val speed = beat.speedOf?.let { ref(it, "velocidad de", b) }?.takeIf { id -> entities.first { it.id == id }.follow != null }
                if (beat.speedOf != null && speed == null) diag += "Beat ${b + 1}: speedOf necesita un vehículo en movimiento"
                val g = GraphicSpec(
                    type = if (type == "velocimetro" && speed == null) "contador" else type,
                    text = beat.text, valueFrom = beat.from, valueTo = beat.to, suffix = beat.suffix ?: "", items = beat.items,
                    follow = follow, target = if (type == "flecha") follow else null, points = if (type == "flecha") listOf(listOf(0.75f, 0.3f)) else emptyList(),
                    x = if (type == "velocimetro" || type == "minimapa") 0.76f else 0.5f, y = if (type in listOf("titulo", "franja", "tarjeta")) 0.15f else 0.24f,
                    w = if (type == "minimapa") 0.42f else 0.8f, h = if (type == "minimapa") 0.24f else if (type in listOf("barras", "comparacion")) 0.2f else 0.1f,
                    tracks = if (type == "minimapa") movers.take(1) else emptyList(),
                )
                if (type == "flecha" && follow == null) { diag += "Beat ${b + 1}: la flecha necesita 'follow'"; return@let }
                if (type == "ondas" && follow == null) { diag += "Beat ${b + 1}: las ondas necesitan 'follow' (quién emite la señal)"; return@let }
                val other = if (type == "distancia") ref(beat.target, "objetivo de la distancia", b) else null
                if (type == "distancia" && (follow == null || other == null)) { diag += "Beat ${b + 1}: 'distancia' necesita follow y target"; return@let }
                if (type == "ruta" && !city) { diag += "Beat ${b + 1}: 'ruta' sólo en mundos con calles"; return@let }
                if (type in listOf("titulo", "franja", "tarjeta", "etiqueta") && beat.text.isNullOrBlank()) { diag += "Beat ${b + 1}: '$type' sin texto"; return@let }
                if (type in listOf("barras", "comparacion") && beat.items.isEmpty()) { diag += "Beat ${b + 1}: '$type' sin datos"; return@let }
                val g2 = when (type) {
                    "ondas" -> g.copy(followOffset = listOf(0f, 3f, 0f), accent = "#2fd06a")
                    "distancia" -> g.copy(target = other, followOffset = listOf(0f, 1f, 0f), targetOffset = listOf(0f, 1f, 0f))
                    "ruta" -> g.copy(follow = null, accent = "#3a7bff")
                    else -> g
                }
                graphics += GraphicCue(at, until, graphic = g2, speedOf = speed, path = if (type == "ruta") "calle" else null,
                    routes = if (type == "minimapa" && city) listOf(RouteCue("calle", "#3a7bff")) else emptyList())
            }
        }
        if (shots.isEmpty() || shots.first().at.line != 0 || shots.first().at.phrase != null) {
            shots.add(0, ShotSpec(Anchor(t = 0f), if (city) "general" else "medio", subject = entities.firstOrNull()?.id))
            diag += "El plan no abría con un plano: se añade uno general al inicio"
        }
        val c = Composition(
            id = "director-" + java.text.Normalizer.normalize(plan.title.lowercase(), java.text.Normalizer.Form.NFD)
                .filter { it in 'a'..'z' || it in '0'..'9' || it == ' ' }.trim().replace(Regex(" +"), "-").take(40).ifEmpty { "plan" },
            title = plan.title, lines = plan.lines, world = plan.world, lighting = plan.lighting,
            entities = entities, paths = paths, roads = roads, events = events, shots = shots, graphics = graphics,
            keywords = plan.keywords, tail = 1.2f,
            city = if (city && plan.world != "mapa" && plan.city) CitySpec(style = if (plan.world == "ciudad_noche") "noche" else null) else null,
            sound = SoundSpec(
                music = plan.music?.takeIf { it in com.viralstudio.ai.narrative.comp.SoundCatalog.MUSIC } ?: "curiosidad".also { if (plan.music != null) diag += "Música '${plan.music}' desconocida: se usa curiosidad" },
                ambience = if (city) "trafico" else null,
            ),
        )
        val errs = CompositionCompiler.validate(c, library)
        return Expansion(c, diag + errs.map { "Error: $it" })
    }

    /** Instrucciones para el modelo (Gemini o Qwen): vocabulario cerrado y formato del plan. */
    fun prompt(idea: String, seconds: Int, library: AssetLibrary): Pair<String, String> {
        val lines = (seconds / 3.5f).toInt().coerceIn(3, 12)
        val sys = "Eres director de videos verticales educativos en español latinoamericano. Devuelves SOLO un JSON con un plan compacto. " +
            "No escribes coordenadas, keyframes ni código: eliges reparto, planos, acciones y gráficos de listas cerradas."
        val lib = library.items.map { it.id.substringAfter('.') }.distinct().take(80).joinToString(", ")
        val user = """
            Idea: ${idea.trim()}
            Escribe $lines frases narradas (8–16 palabras cada una), concretas y verificables; si algo es hipotético, dilo en condicional.
            Formato:
            {"title": "...", "world": "${Presets.WORLDS.joinToString("|")}", "lighting": "${Presets.LIGHTS.joinToString("|")}",
             "lines": ["..."], "keywords": ["..."], "music": "${com.viralstudio.ai.narrative.comp.SoundCatalog.MUSIC.joinToString("|")}",
             "cast": [{"id": "coches", "kind": "auto", "count": 4, "moving": true}],
             "beats": [{"line": 0, "phrase": "palabras exactas de la frase", "shot": "...", "subject": "id",
                        "action": "...", "target": "id", "value": 5,
                        "graphic": "...", "text": "...", "from": 30, "to": 5, "suffix": " km/h", "follow": "id", "speedOf": "id",
                        "items": [{"label": "...", "value": 1}]}]}
            kind: ${Archetypes.KINDS.keys.joinToString(", ")}, planeta:<nombre>, o de la biblioteca: $lib
            shot: ${CompositionCompiler.SHOTS.joinToString(", ")}
            action: ${CompositionCompiler.OPS.filter { it != "mover_a" }.joinToString(", ")} (acelerar: value en km/h)
            graphic: ${GRAPHICS.joinToString(", ")} (ondas: señal que emite 'follow'; distancia: entre 'follow' y 'target'; ruta: trazado sobre la calle)
            Reglas: un beat con plano en cada frase; cada frase debe tener una acción o un gráfico que muestre lo que dice la voz;
            usa speedOf con un vehículo que circula para mostrar su velocidad real; no repitas en pantalla el texto que ya dicen los subtítulos.
        """.trimIndent()
        return sys to user
    }
}
