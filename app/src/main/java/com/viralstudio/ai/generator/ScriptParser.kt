package com.viralstudio.ai.generator

import com.viralstudio.ai.narrative.script.Guion

/**
 * Lectura tolerante de lo que escribe un modelo pequeño. Acepta markdown, bloques ```,
 * mayúsculas/minúsculas, tildes, numeraciones variadas («1.», «1)», «Escena 1:», «**1.**»),
 * explicaciones antes o después y, como último recurso, JSON. Nunca inventa texto: sólo
 * recupera lo que el modelo escribió, e informa de todo lo que descarta y por qué.
 */
object ScriptParser {

    data class Story(
        val title: String?,
        val genre: String?,
        val scenes: List<String>,
        val rejected: List<String>,
        val notes: List<String>,
    )

    private val KEY_LINE = Regex("^(t[ií]tulo|title|g[eé]nero|genre|tema|historia|narraci[oó]n|guion|gui[oó]n|story)\\s*[:：=\\-–]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val NUMBERED = Regex("^(?:escena|scene|parte|paso)?\\s*(\\d{1,2})\\s*(?:[.):：\\-–—]|\\s(?=[A-ZÁÉÍÓÚÑ¿¡\"«]))\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val SPEAKER = Regex("(?:^|(?<=[.!?…]\\s))(narra(?:dor|ci[oó]n)?|voz(?: en off)?|texto|narrator|narration|di[aá]logo|pregunta|respuesta)\\s*[:：]\\s*", RegexOption.IGNORE_CASE)
    private val JSON_TEXT = Regex("\"(?:narra|narracion|narración|narrador|texto|text|dialogo|diálogo|descripcion|descripción|frase)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOption.IGNORE_CASE)
    private val JSON_TITLE = Regex("\"(?:titulo|título|title)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOption.IGNORE_CASE)
    private val END = Regex("[.!?…\"»)]\\s*$")

    /** Quita markdown de una línea (viñetas, negritas, encabezados, comillas invertidas). */
    fun cleanLine(raw: String): String = raw.trim()
        .replace("**", "").replace("__", "").replace("`", "")
        .trimStart('#', '>', '-', '*', '•', '·', ' ', '\t')
        .trim()

    /** Narración utilizable: sin etiqueta de locutor, sin acotaciones entre paréntesis/corchetes. */
    fun cleanNarration(s: String): String {
        val t = s.replace(SPEAKER, "").trim()
        // Acotaciones «(se ve…)» o «[música]» fuera; pero si TODO el texto va entre corchetes, se desenvuelve.
        val stripped = t.replace(Regex("\\[[^\\]]*]"), " ").replace(Regex("\\((?:[^()]*)\\)"), " ")
        val base = if (stripped.split(' ').count { w -> w.any(Char::isLetter) } >= 3) stripped else t.replace(Regex("[\\[\\]()]"), " ")
        return base.replace(Regex("\\s+"), " ").trim().trim('"', '“', '”', '«', '»', '\'').trim()
    }

    /**
     * Guion de la etapa A: `TITULO:`, `GENERO:` y una línea numerada por escena.
     * @param truncated la generación acabó por el límite de tokens: la última escena sin final
     *   de frase se descarta (no se completa inventando).
     */
    fun story(text: String, maxScenes: Int, truncated: Boolean = false): Story {
        val notes = ArrayList<String>(); val rejected = ArrayList<String>()
        var title: String? = null; var genre: String? = null
        val raw = ArrayList<Pair<Int?, StringBuilder>>()
        var ignored = 0
        var inProse = false
        val prose = ArrayList<String>()
        if (text.isBlank()) return Story(null, null, emptyList(), emptyList(), listOf("La respuesta del modelo está vacía."))
        if (text.contains("```")) notes += "La respuesta traía bloques de código markdown; se leyó su contenido."
        for (line in text.lines()) {
            val s = cleanLine(line)
            if (s.isEmpty() || s.startsWith("```")) continue
            val key = KEY_LINE.matchEntire(s)
            if (key != null) {
                val v = cleanNarration(key.groupValues[2])
                when (Guion.norm(key.groupValues[1])) {
                    "titulo", "title" -> if (title == null && v.isNotBlank() && Guion.norm(v) != "titulo_corto") title = v.take(80)
                    "genero", "genre" -> if (genre == null && v.isNotBlank() && Guion.norm(v) != "genero") genre = v
                    "historia", "narracion", "guion", "story" -> { inProse = true; if (v.isNotBlank() && !Guion.norm(v).startsWith("el_parrafo_con")) prose += v }
                }
                continue
            }
            val num = NUMBERED.matchEntire(s)
            val narraKey = Regex("^(narra|narraci[oó]n)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE).matchEntire(s)
            when {
                num != null -> raw += num.groupValues[1].toInt() to StringBuilder(num.groupValues[2])
                narraKey != null -> raw += null to StringBuilder(narraKey.groupValues[2])
                raw.isNotEmpty() && raw.last().second.isBlank() -> raw.last().second.append(s) // «Escena 1:» y el texto debajo
                inProse || raw.isEmpty() -> prose += s
                else -> ignored++
            }
        }
        if (ignored > 0) notes += "Se ignoraron $ignored líneas que no eran escenas (saludos, explicaciones o texto fuera de formato)."

        // Último recurso 1: JSON con campos de texto.
        if (raw.isEmpty() && (text.contains('{') || text.contains('['))) {
            val found = JSON_TEXT.findAll(text).map { it.groupValues[1].replace("\\\"", "\"").replace("\\n", " ") }.toList()
            if (found.isNotEmpty()) {
                found.forEach { raw += null to StringBuilder(it) }
                if (title == null) title = JSON_TITLE.find(text)?.groupValues?.get(1)
                notes += "El modelo respondió en JSON en lugar del formato pedido; se recuperaron ${found.size} textos de narración."
            } else notes += "El modelo respondió con JSON sin campos de narración reconocibles."
        }
        // Prosa (formato pedido en la etapa A, o texto sin numerar): una escena por frase.
        var fromProse = false
        if (raw.isEmpty() && prose.isNotEmpty()) {
            val parts = splitScenes(prose.joinToString(" "), maxScenes)
            if (parts.size >= 2) {
                parts.forEach { raw += null to StringBuilder(it) }
                fromProse = true
                notes += "Narración en prosa dividida en ${parts.size} escenas (por frases)."
            } else notes += "El texto libre no tenía al menos 2 frases completas."
        }
        if (raw.isEmpty() && ignored > 0) notes += "Ninguna línea tenía formato de escena."

        val scenes = ArrayList<String>()
        val seen = HashSet<String>()
        raw.forEachIndexed { i, (n, sb) ->
            val label = "escena ${n ?: (i + 1)}"
            val t = cleanNarration(sb.toString())
            val words = t.split(' ').count { it.any(Char::isLetter) }
            val isLast = i == raw.lastIndex
            when {
                t.isBlank() -> rejected += "$label: sin texto de narración"
                Guion.norm(t).trim('.', '_') in PLACEHOLDER_NORMS -> rejected += "$label: el modelo copió el texto de las instrucciones («$t»)"
                isLast && truncated && !END.containsMatchIn(t) -> rejected += "$label: cortada por el límite de tokens («${t.takeLast(40)}»)"
                words < 3 -> rejected += "$label: demasiado corta («$t»)"
                !seen.add(Guion.norm(t)) -> rejected += "$label: repetida"
                scenes.size >= maxScenes && !fromProse -> rejected += "$label: sobra (máximo $maxScenes escenas)"
                words > 60 -> {
                    val cut = Regex("[^.!?…]+[.!?…]+").findAll(t).map { it.value.trim() }.fold("") { acc, s -> if ((acc + " " + s).split(' ').size <= 45) "$acc $s".trim() else acc }
                    val keep = cut.ifBlank { t.split(' ').take(45).joinToString(" ") }
                    notes += "$label: narración muy larga ($words palabras); se usaron sus primeras frases."
                    scenes += keep
                }
                else -> scenes += t
            }
        }
        return Story(title?.let { cleanNarration(it) }, genre, scenes, rejected, notes)
    }

    /**
     * Dirección de las etapas C y D: una línea por escena `N: clave=valor; clave=valor`. Acepta
     * `clave: valor`, separadores `;`, `,` o `|`, y claves con sinónimos. Devuelve los campos por
     * número de escena (1..n); las escenas sin línea simplemente no aparecen.
     */
    fun directions(text: String): Pair<Map<Int, Map<String, String>>, List<String>> {
        val out = LinkedHashMap<Int, Map<String, String>>(); val notes = ArrayList<String>()
        var ignored = 0
        for (line in text.lines()) {
            val s = cleanLine(line)
            if (s.isEmpty() || s.startsWith("```")) continue
            val m = NUMBERED.matchEntire(s)
            if (m == null) { ignored++; continue }
            val n = m.groupValues[1].toInt()
            val fields = LinkedHashMap<String, String>()
            Regex("([A-Za-zÁÉÍÓÚáéíóúñÑ_ ]{3,20})\\s*[=:：]\\s*([^;,|=]+)").findAll(m.groupValues[2]).forEach { f ->
                val k = KEY_ALIASES[Guion.norm(f.groupValues[1])] ?: Guion.norm(f.groupValues[1])
                val v = f.groupValues[2].trim().trim('"', '\'', '.', '«', '»')
                if (v.isNotEmpty() && k !in fields) fields[k] = v
            }
            if (fields.isEmpty()) { notes += "escena $n: línea sin campos «clave=valor» («${s.take(60)}»)"; continue }
            if (n in out) notes += "escena $n: línea repetida; se usó la primera" else out[n] = fields
        }
        if (ignored > 0) notes += "Se ignoraron $ignored líneas de la dirección que no empezaban con un número de escena."
        return out to notes
    }

    private val PLACEHOLDER_NORMS = setOf("frase_del_narrador", "frase_del_narrador.", "texto", "...", "…")

    private val KEY_ALIASES = mapOf(
        "escenario" to "lugar", "sitio" to "lugar", "lugares" to "lugar", "fondo" to "lugar", "ubicacion" to "lugar",
        "protagonista" to "personaje", "quien" to "personaje", "personajes" to "personaje", "actor" to "personaje",
        "hace" to "accion", "acciones" to "accion", "movimiento" to "accion", "action" to "accion",
        "expresion" to "cara", "emocion" to "cara", "gesto" to "cara", "rostro" to "cara",
        "objetos" to "objeto", "prop" to "objeto", "elemento" to "objeto",
        "recursos" to "recurso", "modelo" to "recurso", "tejido" to "recurso",
        "camera" to "camara", "plano" to "camara", "rotulos" to "rotulo", "titulo" to "rotulo", "etiqueta" to "rotulo",
    )

    private val SENTENCE = Regex("[^.!?…]+(?:[.!?…]+[\"»”]?|$)")

    /**
     * Divide prosa en escenas: una por frase; las frases muy cortas se unen a la siguiente y,
     * si sobran, se unen las parejas consecutivas más cortas hasta [maxScenes]. No se añade texto.
     */
    fun splitScenes(text: String, maxScenes: Int): List<String> {
        val sentences = SENTENCE.findAll(text.replace(Regex("\\s+"), " ")).map { it.value.trim() }.filter { it.any(Char::isLetter) }.toMutableList()
        val out = ArrayList<String>()
        var carry = ""
        for (s in sentences) {
            val joined = if (carry.isEmpty()) s else "$carry $s"
            if (joined.split(' ').size < 6) carry = joined else { out += joined; carry = "" }
        }
        if (carry.isNotEmpty()) { if (out.isEmpty()) out += carry else out[out.lastIndex] = out.last() + " " + carry }
        while (out.size > maxScenes && out.size > 1) {
            val i = (0 until out.size - 1).minBy { out[it].length + out[it + 1].length }
            out[i] = out[i] + " " + out.removeAt(i + 1)
        }
        return out
    }

    /** ¿Parece cortada a mitad de frase? (para detectar truncamiento si el motor no da tokens). */
    fun looksCut(text: String): Boolean = text.isNotBlank() && !END.containsMatchIn(text.trim())
}
