package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AnimationSpec
import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.BobSpec
import com.viralstudio.ai.engine.project.CameraKey
import com.viralstudio.ai.engine.project.CameraSpec
import com.viralstudio.ai.engine.project.EnvironmentSpec
import com.viralstudio.ai.engine.project.KeyframeSpec
import com.viralstudio.ai.engine.project.LibraryItem
import com.viralstudio.ai.engine.project.LightSpec
import com.viralstudio.ai.engine.project.NodeSpec
import com.viralstudio.ai.engine.project.ParticleSpec
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.SceneSpec
import com.viralstudio.ai.engine.project.TextSpec
import com.viralstudio.ai.engine.project.TransitionSpec
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.narrative.script.Guion
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.cos
import kotlin.math.sin

/** Tema médico verificado a mano (assets/knowledge/medico.json). */
@Serializable
data class MedicalTopic(
    val id: String,
    val titulo: String,
    val claves: List<String>,
    val fuentes: List<String>,
    val hechos: List<String>,
    val recursos: List<String>,
    val hipotesis: String = "",
    val aviso: String,
)

@Serializable
data class MedicalKnowledge(val version: Int = 1, val nota: String = "", val temas: List<MedicalTopic>) {
    /** Tema por id o por palabras clave de la idea; null si no hay datos verificados. */
    fun find(text: String): MedicalTopic? {
        val n = Guion.norm(text).replace('_', ' ')
        temas.firstOrNull { it.id == Guion.norm(text) }?.let { return it }
        val words = n.split(' ').filter { it.length >= 3 }.toSet()
        return temas.map { t -> t to t.claves.count { k -> val kn = Guion.norm(k).replace('_', ' '); if (' ' in kn) kn in n else kn in words } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    companion object {
        fun parse(text: String): MedicalKnowledge = ProjectJson.decodeFromString(serializer(), text)
    }
}

/**
 * Comprobación de cifras: una afirmación numérica sólo se admite si la cifra aparece en los
 * hechos verificados del tema. Detecta dígitos y números escritos con palabras.
 */
object NumericClaims {
    private val WORDS = mapOf("dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9,
        "diez" to 10, "once" to 11, "doce" to 12, "quince" to 15, "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50,
        "sesenta" to 60, "setenta" to 70, "ochenta" to 80, "noventa" to 90, "cien" to 100, "ciento" to 100, "mil" to 1000,
        "millon" to 1_000_000, "millones" to 1_000_000, "billones" to 1_000_000_000_000)

    fun numbers(text: String): Set<String> {
        val out = HashSet<String>()
        Regex("\\d+(?:[.,]\\d+)?").findAll(text).forEach { out += java.math.BigDecimal(it.value.replace(',', '.')).stripTrailingZeros().toPlainString() }
        Guion.norm(text).split('_', ' ').forEach { w -> WORDS[w.trim(',', '.', ';', ':', '¿', '?', '¡', '!')]?.let { out += it.toString() } }
        return out
    }

    /** Devuelve (texto sin las frases con cifras no verificadas, cifras eliminadas). */
    fun filter(narration: String, allowed: Set<String>): Pair<String, List<String>> {
        val sentences = Regex("[^.!?…]+[.!?…]*").findAll(narration).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        val removed = ArrayList<String>()
        val kept = sentences.filter { s ->
            val bad = numbers(s) - allowed
            if (bad.isNotEmpty()) removed += bad
            bad.isEmpty()
        }
        return kept.joinToString(" ") to removed
    }
}

/**
 * Compilador determinista «guion compacto médico» → [VideoProject] de estilo "medico".
 * - Sólo temas con datos verificados (si no hay, se rechaza explicando por qué).
 * - Sólo recursos de la biblioteca anatómica/histológica/instrumental real.
 * - Frases con cifras que no estén en los hechos verificados se eliminan y se avisa.
 * - Fondo turquesa de estudio, luz suave, cámara macro siempre en movimiento.
 */
object MedicalCompiler {
    val MEDICAL_CATEGORIES = listOf("histologia", "anatomia", "instrumental")
    val CAMERA_MOVES = listOf("acercar", "alejar", "orbita", "lateral", "cenital")
    const val MAX_SCENES = 10
    const val MAX_EXTRAS = 2

    data class Options(val id: String, val idea: String = "", val targetSeconds: Int = 45, val seed: Long = 1, val generator: String = "ia-local")
    data class Result(val project: VideoProject?, val topic: MedicalTopic?, val warnings: List<String>, val errors: List<String>) {
        val ok get() = project != null
    }

    private val CAMERA_SYN = mapOf("zoom" to "acercar", "zoom_in" to "acercar", "acercamiento" to "acercar", "macro" to "acercar",
        "zoom_out" to "alejar", "girar" to "orbita", "rotar" to "orbita", "giro" to "orbita", "360" to "orbita", "corte" to "lateral",
        "seccion" to "lateral", "perfil" to "lateral", "lado" to "lateral", "arriba" to "cenital", "desde_arriba" to "cenital", "superior" to "cenital")

    /** Nombres alternativos → id de la biblioteca (para lo que suelen escribir los modelos). */
    private val RESOURCE_SYN = mapOf("piel" to "histologia.piel_corte", "herida" to "histologia.piel_mitad", "sangre" to "histologia.globulos_rojos",
        "globulos" to "histologia.globulos_rojos", "eritrocitos" to "histologia.globulos_rojos", "leucocito" to "histologia.globulo_blanco",
        "pus" to "histologia.neutrofilos", "colagenos" to "histologia.colageno", "vaso" to "histologia.capilar", "vasos" to "histologia.capilar",
        "vena" to "histologia.capilar", "arteria" to "histologia.arteria_capas", "neuronas" to "anatomia.neurona", "axones" to "histologia.axon_mielina",
        "axon" to "histologia.axon_mielina", "mielina" to "histologia.axon_mielina", "schwann" to "histologia.bandas_bungner",
        "pelo" to "histologia.foliculo", "vello" to "histologia.foliculo", "microbios" to "histologia.bacterias", "germenes" to "histologia.bacterias",
        "bacteria" to "histologia.bacterias", "hueso" to "histologia.hueso_corte", "huesos" to "histologia.hueso_corte", "venda" to "instrumental.aposito",
        "curita" to "instrumental.aposito", "gasa" to "instrumental.aposito", "lupa" to "instrumental.microscopio", "cerebro_humano" to "anatomia.cerebro",
        "muela" to "anatomia.diente", "dientes" to "anatomia.diente", "oido" to "anatomia.oreja", "pulmon" to "anatomia.pulmones",
        "rinones" to "anatomia.rinon", "cara" to "anatomia.cabeza", "rostro" to "anatomia.cabeza", "articulacion" to "anatomia.rodilla",
        "cuerpo_humano" to "anatomia.cuerpo")

    fun compile(script: String, knowledge: MedicalKnowledge, library: AssetLibrary, opt: Options): Result {
        val w = ArrayList<String>()
        val parsed = Guion.parse(script)
        if (parsed.ignored.isNotEmpty()) w += "Se ignoraron ${parsed.ignored.size} líneas que no son instrucciones del guion."
        val lines = parsed.lines
        val temaWord = lines.firstOrNull { it.key == "TEMA" }?.value.orEmpty()
        val topic = knowledge.find(temaWord) ?: knowledge.find(opt.idea)
            ?: return Result(null, null, w, listOf("No hay datos médicos verificados para «${temaWord.ifBlank { opt.idea }}». " +
                "Temas disponibles: ${knowledge.temas.joinToString { it.titulo }}. No se genera contenido médico sin fuentes."))
        val allowedNumbers = topic.hechos.flatMap { NumericClaims.numbers(it) }.toSet()

        val items = library.items.filter { it.id.substringBefore('.') in MEDICAL_CATEGORIES }.sortedBy { it.id }
        val byShort = items.groupBy { it.id.substringAfter('.') }.filterValues { it.size == 1 }.mapValues { it.value.single().id }
        val ids = items.map { it.id }
        fun resource(word: String): String? {
            val n = Guion.norm(word)
            if (n in ids) return n
            Guion.resolve(n.substringAfter('.'), byShort.keys, emptyMap())?.let { return byShort.getValue(it) }
            RESOURCE_SYN[n.substringAfter('.')]?.let { if (it in ids) return it }
            items.firstOrNull { it.tags.any { t -> Guion.norm(t) == n } }?.let { return it.id }
            return null
        }

        // Escenas
        class Draft(val line: Guion.Line) { val extras = ArrayList<String>(); val narr = StringBuilder(); val texts = ArrayList<String>() }
        val drafts = ArrayList<Draft>()
        for (l in lines) when (l.key) {
            "ESCENA" -> drafts += Draft(l)
            "EXTRA" -> drafts.lastOrNull()?.extras?.addAll(l.value.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() })
            "NARRA" -> drafts.lastOrNull()?.narr?.append(' ')?.append(l.value.trim())
            "TEXTO" -> drafts.lastOrNull()?.texts?.add(l.value.substringAfter('|').trim())
        }
        if (drafts.size > MAX_SCENES) { w += "Máximo $MAX_SCENES escenas; se recortó el resto."; while (drafts.size > MAX_SCENES) drafts.removeAt(drafts.lastIndex) }
        if (drafts.isEmpty()) return Result(null, topic, w, listOf("El guion no contiene escenas (líneas ESCENA:)."))

        val scenes = ArrayList<SceneSpec>()
        val script = ArrayList<String>()
        drafts.forEachIndexed { i, d ->
            val p = d.line.params()
            val word = p["recurso"] ?: d.line.head ?: ""
            // Alternativa coherente: el tejido principal del tema (no un recurso cualquiera).
            val main = resource(word) ?: topic.recursos[if (scenes.lastOrNull()?.nodes?.firstOrNull()?.component == topic.recursos[0]) 1 else 0].also {
                w += if (word.isBlank()) "Escena ${i + 1}: sin recurso; se usó «$it»." else "Escena ${i + 1}: el recurso «$word» no existe en la biblioteca; se usó «$it»."
            }
            val extras = (d.extras + listOfNotNull(p["extra"])).mapNotNull { e ->
                resource(e).also { if (it == null) w += "Escena ${i + 1}: recurso extra «$e» no existe; se omitió." }
            }.filter { it != main }.distinct().take(MAX_EXTRAS)
            val cam = p["camara"]?.let { c -> Guion.resolve(c, CAMERA_MOVES, CAMERA_SYN) ?: null.also { w += "Escena ${i + 1}: cámara «$c» no existe; se eligió una." } }
                ?: CAMERA_MOVES[(i + opt.seed.toInt()).mod(3)]
            val (narration, removed) = NumericClaims.filter(d.narr.toString().trim(), allowedNumbers)
            if (removed.isNotEmpty()) w += "Escena ${i + 1}: se eliminó una frase con cifras no verificadas (${removed.joinToString()})."
            val label = (p["rotulo"] ?: d.texts.lastOrNull())?.take(40)?.takeIf { it.isNotBlank() }
            val labelNums = label?.let { NumericClaims.numbers(it) - allowedNumbers }.orEmpty()
            if (labelNums.isNotEmpty()) w += "Escena ${i + 1}: rótulo con cifra no verificada eliminado."
            scenes += scene(i, drafts.size, library.item(main)!!, extras.map { library.item(it)!! }, cam, narration,
                label.takeIf { labelNums.isEmpty() }, topic, lines.firstOrNull { it.key == "TITULO" }?.value ?: topic.titulo)
            script += narration
        }
        if (scenes.all { it.narration.isBlank() }) return Result(null, topic, w, listOf("Ninguna escena conserva narración tras comprobar las cifras."))

        val title = lines.firstOrNull { it.key == "TITULO" }?.value?.takeIf { it.isNotBlank() } ?: topic.titulo
        val usedOutside = scenes.flatMap { s -> s.nodes.mapNotNull { it.component } }.filter { it !in topic.recursos }.distinct()
        if (usedOutside.isNotEmpty()) w += "Recursos fuera de los sugeridos para el tema (revisa que encajen): ${usedOutside.joinToString()}."
        w += "Narración redactada por la IA a partir de hechos verificados del tema; revísala antes de publicar."
        val project = VideoProject(
            id = opt.id, title = title, description = topic.titulo, script = script, style = "medico", seed = opt.seed, scenes = scenes,
            meta = mapOf(
                "autor" to "Viral Studio AI", "generador" to opt.generator, "tipo" to "educativo", "tema" to topic.id,
                "fuentes" to topic.fuentes.joinToString("; "), "datos" to topic.hechos.joinToString(" "),
                "hipotesis" to topic.hipotesis, "aviso" to topic.aviso, "avisos" to w.distinct().joinToString(" | "),
            ),
        )
        val total = scenes.sumOf { it.durationSeconds.toDouble() }
        if (total < opt.targetSeconds * 0.5) w += "Pocas escenas para ${opt.targetSeconds} s; la narración alargará las escenas."
        return Result(project.copy(meta = project.meta + ("avisos" to w.distinct().joinToString(" | "))), topic, w.distinct(), emptyList())
    }

    // ---- Estilo médico de estudio (mismo que las demos verificadas) ----
    private val ENV = EnvironmentSpec(type = "gradient", top = "#8fd6de", bottom = "#1d7584", horizon = "#bdeef2")
    private val LIGHTS = listOf(
        LightSpec("directional", color = "#fffaf2", intensity = 1.5f, direction = listOf(-0.45f, -0.8f, -0.55f), castShadow = true),
        LightSpec("point", color = "#bdf3ff", intensity = 1.0f, position = listOf(2.5f, 1.5f, 3.5f), range = 12f),
        LightSpec("hemisphere", skyColor = "#eafcff", groundColor = "#2d7f8a", intensity = 0.5f),
    )
    private val DUST = NodeSpec(id = "motas", particles = ParticleSpec(count = 70, emitter = "box", radius = 3.2f, size = 0.018f, color = "#ffffff",
        opacity = 0.45f, speed = 0.06f, lifetime = 7f, seed = 3))
    const val SCENE_SECONDS = 5.5f

    private fun r3(v: Float) = Math.round(v * 1000f) / 1000f

    private fun camera(item: LibraryItem, move: String, i: Int, dur: Float): CameraSpec {
        val d = item.previewDistance; val h = item.previewHeight
        val side = if (i % 2 == 0) 1f else -1f
        // (distancia, altura, ángulo) inicial y final
        val (a, b) = when (move) {
            "acercar" -> Triple(d * 1.25f, d * 0.38f, -22f * side) to Triple(d * 0.85f, d * 0.22f, 8f * side)
            "alejar" -> Triple(d * 0.8f, d * 0.2f, 10f * side) to Triple(d * 1.25f, d * 0.42f, -18f * side)
            "orbita" -> Triple(d, d * 0.3f, -38f * side) to Triple(d * 0.95f, d * 0.24f, 38f * side)
            "lateral" -> Triple(d * 1.0f, d * 0.12f, 0f) to Triple(d * 0.88f, d * 0.08f, 12f * side)
            else -> Triple(d * 0.7f, d * 0.85f, -10f * side) to Triple(d * 0.6f, d * 0.65f, 15f * side) // cenital
        }
        val target = listOf(0f, h, 0f)
        fun pos(t: Triple<Float, Float, Float>): List<Float> {
            val r = Math.toRadians(t.third.toDouble())
            return listOf(r3(t.first * sin(r).toFloat()), r3(h + t.second), r3(t.first * cos(r).toFloat()))
        }
        return CameraSpec(fov = 34f, keyframes = listOf(CameraKey(0f, pos(a), target, easing = "inOutSine"), CameraKey(dur, pos(b), target)))
    }

    private fun scene(
        i: Int, n: Int, main: LibraryItem, extras: List<LibraryItem>, move: String, narration: String, label: String?, topic: MedicalTopic, title: String,
    ): SceneSpec {
        val dur = SCENE_SECONDS
        val r = main.previewDistance / 2.6f
        val nodes = ArrayList<NodeSpec>()
        nodes += NodeSpec(id = "principal", component = main.id, position = listOf(0f, 0f, 0f))
        extras.forEachIndexed { k, e ->
            val s = r3((r * 0.38f) / (e.previewDistance / 2.6f)).coerceIn(0.05f, 1.5f)
            val side = if (k == 0) 1f else -1f
            val y = main.previewHeight + r * 0.45f
            nodes += NodeSpec(id = "extra${k + 1}", component = e.id, scale = listOf(s, s, s), position = listOf(r3(side * r * 0.75f), r3(y), r3(r * 0.45f)),
                bob = BobSpec(amplitude = r3(r * 0.05f), period = 3f + k, phase = k * 0.7f),
                animations = listOf(AnimationSpec("scale", listOf(KeyframeSpec(0f, vec(s * 0.05f), "outBack"), KeyframeSpec(0.9f, vec(s))))))
        }
        nodes += DUST
        val texts = ArrayList<TextSpec>()
        if (i == 0) {
            texts += TextSpec("Anatomía en 3D", style = "kicker", y = 0.055f, from = 0.2f, enter = "fade", accent = "#0b5f6b")
            texts += TextSpec(title.take(48), style = "title", y = 0.17f, from = 0.5f, enter = "pop", color = "#ffffff", box = "#0b4f5ccc")
        } else if (label != null) texts += TextSpec(label, style = "label", y = 0.13f, from = 0.6f, enter = "rise")
        if (i == n - 1) texts += TextSpec("Contenido educativo · no sustituye una consulta", style = "caption", y = if (i == 0) 0.27f else 0.2f, from = 0.6f, enter = "fade")
        val transition = if (i == 0) TransitionSpec("fade", 0.5f) else if (i % 3 == 2) TransitionSpec("flash", 0.4f) else TransitionSpec("crossfade", 0.6f)
        return SceneSpec(id = "e${i + 1}", name = label ?: main.name, durationSeconds = dur, environment = ENV, camera = camera(main, move, i, dur),
            lights = LIGHTS, nodes = nodes, texts = texts, transition = transition, narration = narration)
    }

    private fun vec(s: Float) = kotlinx.serialization.json.JsonArray(List(3) { JsonPrimitive(r3(s)) })
}
