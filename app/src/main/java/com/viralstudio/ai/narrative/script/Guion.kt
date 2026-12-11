package com.viralstudio.ai.narrative.script

import java.text.Normalizer

/**
 * «Guion compacto»: el lenguaje intermedio que escribe la IA local (o una plantilla) en lugar de
 * JSON. Una instrucción por línea, `CLAVE: valor`, y los valores con parámetros como
 * `clave=valor; clave=valor`. Es corto (pocos tokens para un modelo de 1–2 B parámetros) y
 * tolerante: el compilador decide qué recurso real del catálogo corresponde a cada palabra.
 *
 * ```
 * TITULO: ¿Qué pasaría si nunca pudieras dormir?
 * GENERO: hipotetico
 * REPARTO: ana=mujer_adulta; leo=nino
 * ESCENA: lugar=dormitorio; hora=noche; animo=misterio; plano=medio; mov=acercar; fx=polvo; trans=fundido
 * ACCION: ana; en=cama; hace=acostarse; cara=cansado; luego=0.5 despertar sorpresa
 * OBJETO: despertador; capa=pantalla; anim=latir
 * TEXTO: gancho | ¿Y si nunca durmieras?
 * NARRA: Imagina que esta noche cierras los ojos… y el sueño *nunca* llega.
 * VOZ: intencion=suspenso; intensidad=0.6; ritmo=lento; antes=0; despues=0.4; enfasis=nunca
 * ```
 * `PLAN: formato=…; gancho=…; ficcion=si` guarda las decisiones del director narrativo y
 * `ESCENA: …; rol=giro` el papel de cada escena.
 */
object Guion {
    /** Claves admitidas (narrativo y médico). */
    val KEYS = listOf("TITULO", "GENERO", "REPARTO", "TEMA", "PLAN", "ESCENA", "ACCION", "OBJETO", "TEXTO", "NARRA", "VOZ", "EXTRA")

    data class Line(val number: Int, val key: String, val value: String) {
        /** Primer elemento sin `=` (p. ej. el actor en ACCION) o null. */
        val head: String? get() = parts().firstOrNull { '=' !in it }
        fun params(): Map<String, String> = parts().filter { '=' in it }.associate {
            val k = it.substringBefore('=').trim(); norm(k) to it.substringAfter('=').trim()
        }
        private fun parts() = value.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    }

    data class Parsed(val lines: List<Line>, val ignored: List<String>)

    /**
     * Lee el texto línea a línea. Las líneas que no son instrucciones (saludos del modelo,
     * markdown, viñetas) se ignoran y se informan; las claves se aceptan con o sin tilde.
     */
    fun parse(text: String): Parsed {
        val lines = ArrayList<Line>(); val ignored = ArrayList<String>()
        text.lines().forEachIndexed { i, raw ->
            val s = raw.trim().trimStart('-', '*', '•', '#', '>', ' ').replace("**", "").trim()
            if (s.isEmpty() || s.startsWith("```")) return@forEachIndexed
            val colon = s.indexOf(':')
            val key = if (colon > 0) norm(s.substring(0, colon)).uppercase() else ""
            val k = ALIASES[key] ?: key
            if (k in KEYS) lines += Line(i + 1, k, s.substring(colon + 1).trim())
            else ignored += "línea ${i + 1}: «${s.take(60)}»"
        }
        return Parsed(lines, ignored)
    }

    private val ALIASES = mapOf("TÍTULO" to "TITULO", "GÉNERO" to "GENERO", "NARRACION" to "NARRA", "NARRADOR" to "NARRA",
        "ACCIÓN" to "ACCION", "PERSONAJES" to "REPARTO", "ESCENARIO" to "ESCENA", "TEXTOS" to "TEXTO", "TITLE" to "TITULO")

    /** minúsculas, sin tildes, espacios y guiones a `_`. */
    fun norm(s: String): String {
        val d = Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return d.replace('ñ', 'n').replace(Regex("[\\s-]+"), "_").trim('_')
    }

    /** Distancia de edición (para corregir erratas de una letra del modelo). */
    fun distance(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = t
            }
        }
        return d[b.length]
    }

    /**
     * Resuelve [word] contra los [ids] reales del catálogo: exacto → sinónimo → errata de una
     * letra (palabras de 5+ letras). Devuelve null si no hay correspondencia coherente; nunca
     * inventa un id.
     */
    fun resolve(word: String, ids: Collection<String>, synonyms: Map<String, String> = emptyMap()): String? {
        val w = norm(word)
        if (w.isEmpty()) return null
        if (w in ids) return w
        synonyms[w]?.let { if (it in ids) return it }
        // plural simple ("arboles" → "arbol") y femenino ("asustada" → "asustado")
        listOf(w.removeSuffix("es"), w.removeSuffix("s"), if (w.endsWith("a")) w.dropLast(1) + "o" else w, if (w.endsWith("as")) w.dropLast(2) + "o" else w).forEach { if (it in ids) return it; synonyms[it]?.let { s -> if (s in ids) return s } }
        if (w.length >= 5) ids.filter { it.length >= 4 && distance(w, it) == 1 }.singleOrNull()?.let { return it }
        return null
    }

    /**
     * Forma de las líneas `CLAVE: texto` (validación). YA NO se usa como restricción de
     * generación: con Qwen2.5 `.litertlm`, ResponseFormat.regex de LiteRT-LM corta la salida en
     * «TITULO:» porque no admite el espacio literal (ver generator/StagedScript.kt).
     */
    val RESPONSE_REGEX: String = "((" + KEYS.joinToString("|") + "): [^\\n]{1,320}\\n){4,90}"
}
