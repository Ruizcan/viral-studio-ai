package com.viralstudio.ai.narrative.story

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.Normalizer

/**
 * Skills narrativas: conocimiento de oficio por categoría (estructuras, ganchos, progresiones,
 * errores, dirección emocional y visual, criterios), guardado en recursos JSON independientes
 * (`assets/narrative-skills/<id>.json`) que se pueden actualizar sin tocar el código.
 *
 * En cada generación se elige SOLO lo relevante: una estructura, un gancho, 1–2 guiones de
 * referencia y los hechos verificados relacionados con la idea. Nunca se envía la biblioteca
 * entera al modelo.
 */
@Serializable
data class SkillStructure(
    val id: String,
    val name: String,
    /** Id de [StoryFormat] con el que se dirige (papeles de línea y control de calidad). */
    val format: String,
    /** true = avanza por momentos marcados («Primer día», «Tercera noche»…). */
    val temporal: Boolean = false,
    val hooks: List<String> = emptyList(),
    val beats: String,
    @SerialName("when") val whenToUse: String = "",
)

@Serializable
data class SkillHook(val type: String, val guide: String)

@Serializable
data class NarrativeSkill(
    val id: String,
    val name: String,
    val version: Int = 1,
    val genres: List<String>,
    val description: String,
    val instructions: List<String>,
    val structures: List<SkillStructure>,
    val hooks: List<SkillHook>,
    val progressions: List<String> = emptyList(),
    val avoid: List<String> = emptyList(),
    val emotion: List<String> = emptyList(),
    val visual: List<String> = emptyList(),
    val criteria: List<String> = emptyList(),
    /** ficcion · ficcion_con_datos_respaldados · solo_verificado */
    val factPolicy: String = "ficcion",
    val humor: Boolean = false,
)

/** Una línea de un guion de referencia con su tipo de afirmación ([ClaimKind.id]) y su hecho. */
@Serializable
data class RefLine(val t: String, val c: String, val f: String? = null)

@Serializable
data class ReferenceScript(
    val id: String,
    val skill: String,
    val structure: String,
    val hook: String,
    val title: String,
    val tags: List<String> = emptyList(),
    val lines: List<RefLine>,
    val why: String = "",
)

/** Hecho verificado con su fuente (base `knowledge/hechos.json` + hechos médicos). */
@Serializable
data class VerifiedFact(val id: String, val tema: String, val claves: List<String>, val texto: String, val fuente: String)

/** Lo elegido para UNA generación. */
data class SkillSelection(
    val skill: NarrativeSkill,
    val structure: SkillStructure,
    val hook: HookType,
    val references: List<ReferenceScript>,
    val facts: List<VerifiedFact>,
    /** Plan del director ajustado a la estructura de la skill. */
    val plan: StoryPlan,
)

/** Comparación de textos sin depender de acentos ni de flexiones (raíces de 5 letras). */
object TextMatch {
    private val STOP = setOf(
        "para", "pero", "como", "cuando", "porque", "tiene", "tienen", "este", "esta", "estos", "estas", "esos", "esas", "todo", "todos",
        "toda", "todas", "cada", "desde", "hasta", "entre", "sobre", "tambien", "donde", "mientras", "aunque", "solo", "hace", "hacen",
        "puede", "pueden", "esta", "estan", "eso", "esto", "otra", "otro", "otras", "otros", "mismo", "misma", "algo", "nada", "mucho",
        "muchos", "muchas", "veces", "forma", "parte", "cosa", "manera", "ahora", "despues", "antes", "luego", "bien", "tanto", "nuestro",
        "nuestra", "cual", "quien", "estas", "eres", "somos", "sino", "segun", "tras", "muy", "mas", "menos", "algun", "alguna", "algunos",
        "algunas", "ellos", "ellas", "nosotros", "usted", "ustedes", "aqui", "alli", "entonces", "siempre", "nunca", "casi", "ademas",
        "incluso", "tienes", "puedes", "haces", "sabes", "realmente", "simplemente", "durante", "hacia", "contra", "sean", "fuera",
        "dentro", "llamada", "llamado", "llama", "llaman", "decir", "dice", "dicen", "vez",
    )
    private val NUMBER_WORDS = mapOf(
        "dos" to "2", "tres" to "3", "cuatro" to "4", "cinco" to "5", "seis" to "6", "siete" to "7", "ocho" to "8", "nueve" to "9",
        "diez" to "10", "once" to "11", "doce" to "12", "veinte" to "20", "treinta" to "30", "cuarenta" to "40", "cincuenta" to "50",
        "cien" to "100", "ciento" to "100", "mil" to "1000", "millon" to "1000000", "millones" to "1000000", "dieciseis" to "16",
        "doble" to "2x", "triple" to "3x", "mitad" to "50%",
    )

    fun plain(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    fun words(s: String): List<String> = plain(s).split(Regex("[^a-z0-9ñ]+")).filter { it.isNotEmpty() }

    /** Raíces de las palabras con contenido (≥ 4 letras, sin palabras vacías). */
    private val STOP3 = setOf("los", "las", "del", "que", "por", "una", "uno", "con", "sus", "mas", "muy", "les", "nos", "era", "fue", "son", "hay",
        "ver", "dar", "asi", "ese", "esa", "ahi", "sin", "tan", "sea", "mis", "tus", "vez", "has", "han", "sus", "eso", "ella", "ese", "sus", "the")

    /** Raíz: sin plural y con 5 letras como máximo («colores» → «color», «gotas» → «gota»). */
    private fun stem(w: String): String = (if (w.length > 4 && w.endsWith("es") && w[w.length - 3] !in "aeiou") w.dropLast(2) else if (w.length > 4 && w.endsWith("s")) w.dropLast(1) else w).take(5)

    /** Raíces de las palabras con contenido (≥ 3 letras, sin palabras vacías ni cifras). */
    fun stems(s: String): Set<String> = words(s).filter { it.length >= 3 && it !in STOP && it !in STOP3 && it !in NUMBER_WORDS && !it.all(Char::isDigit) }.map(::stem).toSet()

    /** Cifras de un texto (dígitos o palabras): «3,8», «27 000», «tres», «la mitad». */
    fun numbers(s: String, all: Boolean = false): Set<String> {
        val p = plain(s)
        val digits = Regex("\\d[\\d .,]*\\d|\\d").findAll(p).map { m ->
            val v = m.value.trim()
            // «27 000» y «27.000» → 27000; «3,8» → 3.8
            if (Regex("^\\d{1,3}([ .]\\d{3})+$").matches(v)) v.replace(" ", "").replace(".", "") else v.replace(',', '.').replace(" ", "")
        }
        // «los dos», «las tres» suelen ser pronombres, no cifras.
        val ws = words(p)
        val wordNums = ws.indices.mapNotNull { i -> NUMBER_WORDS[ws[i]]?.takeIf { all || i == 0 || ws[i - 1] !in setOf("los", "las", "ambos", "entre") || ws[i] in setOf("mil", "millones", "millon") } }
        return (digits + wordNums).toSet()
    }

    fun jaccard(a: Set<String>, b: Set<String>): Double = if (a.isEmpty() && b.isEmpty()) 0.0 else a.intersect(b).size.toDouble() / a.union(b).size
}

/** La biblioteca: skills, guiones de referencia y hechos verificados. */
class SkillLibrary(val skills: List<NarrativeSkill>, val references: List<ReferenceScript>, val facts: List<VerifiedFact>) {

    companion object {
        val SKILL_IDS = listOf("hipotetico", "curiosidad", "terror", "humor", "medico", "educativo")
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Carga desde los recursos (rutas relativas a `assets/`). Una skill que falta o no se puede
         * leer se omite (se informa en [problems]); la app sigue con el director narrativo.
         */
        fun load(read: (String) -> String?): SkillLibrary {
            val problems = ArrayList<String>()
            val skills = SKILL_IDS.mapNotNull { id ->
                runCatching { read("narrative-skills/$id.json")?.let { json.decodeFromString(NarrativeSkill.serializer(), it) } }
                    .onFailure { problems += "skill $id: ${it.message}" }.getOrNull()
            }
            val refs = SKILL_IDS.flatMap { id ->
                runCatching { read("narrative-skills/referencias/$id.json")?.let { json.decodeFromString(ListSerializer(ReferenceScript.serializer()), it) } }
                    .onFailure { problems += "referencias $id: ${it.message}" }.getOrNull().orEmpty()
            }
            val facts = ArrayList<VerifiedFact>()
            runCatching { read("knowledge/hechos.json")?.let { t ->
                json.parseToJsonElement(t).jsonObject["hechos"]!!.jsonArray.forEach { facts += json.decodeFromJsonElement(VerifiedFact.serializer(), it) }
            } }.onFailure { problems += "hechos: ${it.message}" }
            runCatching { read("knowledge/medico.json")?.let { t ->
                json.parseToJsonElement(t).jsonObject["temas"]!!.jsonArray.forEach { e ->
                    val o = e as JsonObject
                    val id = o["id"]!!.jsonPrimitive.content
                    val claves = o["claves"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
                    val fuente = o["fuentes"]?.jsonArray?.joinToString("; ") { it.jsonPrimitive.content }.orEmpty()
                    val tema = o["titulo"]?.jsonPrimitive?.content ?: id
                    o["hechos"]!!.jsonArray.forEachIndexed { i, h -> facts += VerifiedFact("$id-${i + 1}", tema, claves, h.jsonPrimitive.content, fuente) }
                }
            } }.onFailure { problems += "hechos médicos: ${it.message}" }
            return SkillLibrary(skills, refs, facts).also { it.problems += problems }
        }
    }

    val problems = ArrayList<String>()
    private val byFact = facts.associateBy { it.id }
    private val factStems = facts.associate { it.id to (TextMatch.stems(it.texto) + it.claves.flatMap { c -> TextMatch.stems(c) }) }

    fun fact(id: String?): VerifiedFact? = id?.let { byFact[it] }
    fun skillFor(genre: String): NarrativeSkill? = skills.firstOrNull { genre in it.genres }

    /** Hechos relacionados con un texto (por coincidencia con sus claves y su contenido). */
    fun relevantFacts(text: String, max: Int): List<VerifiedFact> {
        val s = TextMatch.stems(text)
        if (s.isEmpty()) return emptyList()
        return facts.map { f ->
            val keys = f.claves.flatMap { TextMatch.stems(it) }.toSet()
            f to (s.intersect(keys).size * 3 + s.intersect(factStems.getValue(f.id)).size)
        }.filter { it.second >= 3 }.sortedByDescending { it.second }.take(max).map { it.first }
    }

    /**
     * Elige estructura (variando dentro del lote), gancho (no siempre una pregunta), guiones de
     * referencia (misma estructura, tema DISTINTO de la idea para que no se copien) y hechos.
     * [remote] = modelo grande en línea: recibe 2 referencias y más contexto; el local, 1.
     */
    fun select(plan: StoryPlan, idea: String, seed: Int, remote: Boolean,
               recentStructures: List<String> = emptyList(), recentHooks: List<HookType> = emptyList()): SkillSelection? {
        val skill = skillFor(plan.genre) ?: return null
        val scored = skill.structures.mapIndexed { i, st ->
            val fmt = StoryFormat.of(st.format)
            st to ((if (fmt == plan.format) 12 else 0) - recentStructures.count { it == st.id } * 25 + Math.floorMod(seed * 31 + i * 17, 13))
        }
        val structure = scored.maxByOrNull { it.second }!!.first
        val format = StoryFormat.of(structure.format) ?: plan.format
        val hooks = structure.hooks.mapNotNull { HookType.of(it) }.ifEmpty { listOf(plan.hook) }
        val hook = hooks.filter { it !in recentHooks.takeLast(2) }.ifEmpty { hooks }.let { it[Math.floorMod(seed / 2 + 1, it.size)] }
        val reshaped = NarrativeDirector.reshape(plan, format, hook, structure.temporal,
            "skill «${skill.name}»: estructura «${structure.name}» (${structure.whenToUse})")
        val ideaStems = TextMatch.stems(idea)
        val refs = references.filter { it.skill == skill.id }.mapIndexed { i, r ->
            val overlap = TextMatch.stems(r.title + " " + r.tags.joinToString(" ") + " " + r.lines.joinToString(" ") { it.t }).intersect(ideaStems).size
            r to ((if (r.structure == structure.id) 10 else 0) + (if (r.hook == hook.id) 2 else 0) - overlap * 4 + Math.floorMod(seed * 13 + i * 7, 5))
        }.sortedByDescending { it.second }.take(if (remote) 2 else 1).map { it.first }
        val facts = relevantFacts(idea, if (remote) 8 else 4)
        var p = reshaped
        refs.firstOrNull()?.let { r -> p = p.copy(example = StoryExample(r.title, r.lines.map { it.t })) }
        return SkillSelection(skill, structure, hook, refs, facts, p)
    }

    /** Reglas para el modelo local (≈ 120 tokens): lo mínimo que más cambia el resultado. */
    fun compactRules(sel: SkillSelection): List<String> = buildList {
        add("Estructura «${sel.structure.name}»: ${sel.structure.beats}.")
        sel.skill.hooks.firstOrNull { it.type == sel.hook.id }?.let { add("Gancho: ${it.guide}") }
        sel.skill.instructions.take(2).forEach { add(it) }
        if (sel.skill.avoid.isNotEmpty()) add("Evita: " + sel.skill.avoid.take(2).joinToString(" "))
        if (sel.facts.isNotEmpty()) {
            add("Datos verificados que puedes usar (no añadas otros datos ni cifras):")
            sel.facts.take(3).forEach { add("- ${it.texto}") }
        }
    }

    /** Contexto completo para el modelo en línea (sigue siendo SOLO lo relevante de una skill). */
    fun fullContext(sel: SkillSelection, seed: Int): String = buildString {
        val s = sel.skill
        appendLine("## Skill: ${s.name}")
        appendLine(s.description)
        appendLine("### Instrucciones"); s.instructions.forEach { appendLine("- $it") }
        appendLine("### Estructura elegida: ${sel.structure.name}"); appendLine(sel.structure.beats)
        s.hooks.firstOrNull { it.type == sel.hook.id }?.let { appendLine("### Gancho (${sel.hook.label})"); appendLine(it.guide) }
        if (s.progressions.isNotEmpty()) { appendLine("### Progresión sugerida"); appendLine(s.progressions[Math.floorMod(seed, s.progressions.size)]) }
        if (s.avoid.isNotEmpty()) { appendLine("### Errores a evitar"); s.avoid.forEach { appendLine("- $it") } }
        if (s.emotion.isNotEmpty()) { appendLine("### Dirección emocional"); s.emotion.forEach { appendLine("- $it") } }
        if (s.visual.isNotEmpty()) { appendLine("### Dirección visual"); s.visual.forEach { appendLine("- $it") } }
        if (s.criteria.isNotEmpty()) { appendLine("### Criterios de evaluación"); s.criteria.forEach { appendLine("- $it") } }
        sel.references.forEach { r ->
            appendLine("### Guion de referencia (otro tema; guía de oficio, NO plantilla): ${r.title}")
            r.lines.forEach { l -> appendLine("- [${l.c}] ${l.t}") }
            if (r.why.isNotBlank()) appendLine("Por qué funciona: ${r.why}")
        }
        if (sel.facts.isNotEmpty()) {
            appendLine("### Hechos verificados disponibles (id · texto · fuente)")
            sel.facts.forEach { appendLine("- ${it.id} · ${it.texto} · ${it.fuente}") }
        }
    }.trimEnd()
}
