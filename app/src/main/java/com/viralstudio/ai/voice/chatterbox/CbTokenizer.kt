package com.viralstudio.ai.voice.chatterbox

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Tokenizador de texto de Chatterbox multilingüe (`grapheme_mtl_merged_expanded_v1.json`, formato
 * HuggingFace `tokenizers`): tokens añadidos → pre-tokenizador `Whitespace` → BPE sin prefijos.
 * Reproduce exactamente los ids de la librería original (ver `ChatterboxTokenizerTest`).
 */
class CbTokenizer(json: String) {
    private val vocab: Map<String, Int>
    private val ranks: Map<String, Int>
    private val added: Map<String, Int>
    /** Tokens añadidos por primer carácter, del más largo al más corto (búsqueda del más largo). */
    private val addedByFirst: Map<Char, List<String>>
    private val unk: Int

    init {
        val root = Json.parseToJsonElement(json).jsonObject
        val model = root["model"]!!.jsonObject
        vocab = model["vocab"]!!.jsonObject.mapValues { it.value.jsonPrimitive.int }
        val merges = model["merges"]!!.jsonArray
        ranks = HashMap<String, Int>(merges.size * 2).also { m ->
            merges.forEachIndexed { i, e ->
                val (a, b) = when (e) {
                    is JsonArray -> e[0].jsonPrimitive.content to e[1].jsonPrimitive.content
                    else -> e.jsonPrimitive.content.split(' ', limit = 2).let { it[0] to it[1] }
                }
                m[a + SEP + b] = i
            }
        }
        added = (root["added_tokens"] as JsonArray).associate { (it as JsonObject)["content"]!!.jsonPrimitive.content to it["id"]!!.jsonPrimitive.int }
        addedByFirst = added.keys.filter { it.isNotEmpty() }.groupBy { it[0] }.mapValues { e -> e.value.sortedByDescending { it.length } }
        unk = added["[UNK]"] ?: vocab["[UNK]"] ?: 1
    }

    /** Ids de [text] tal cual (sin normalizar ni añadir inicio/fin). */
    fun encodeRaw(text: String): List<Int> {
        // Igual que `tokenizers`: primero se separan los tokens añadidos (coincidencia más larga, de
        // izquierda a derecha) y el resto pasa por el pre-tokenizador y el BPE.
        val out = ArrayList<Int>()
        var pos = 0; var segStart = 0
        while (pos < text.length) {
            val hit = addedByFirst[text[pos]]?.firstOrNull { text.startsWith(it, pos) }
            if (hit == null) { pos++; continue }
            if (pos > segStart) encodeSegment(text.substring(segStart, pos), out)
            out += added.getValue(hit)
            pos += hit.length; segStart = pos
        }
        if (segStart < text.length) encodeSegment(text.substring(segStart), out)
        return out
    }

    /** Frase completa para el modelo: [START] [idioma] texto normalizado (espacios = [SPACE]) [STOP]. */
    /** null si el tokenizador da en este dispositivo los mismos ids que el original; si no, la diferencia. */
    fun selfTest(): String? {
        val got = encode(SELF_TEST_TEXT, "es")
        return if (got.contentEquals(SELF_TEST_IDS)) null else "ids distintos del original: ${got.take(12)}… (esperado ${SELF_TEST_IDS.take(12)}…)"
    }

    fun encode(text: String, language: String = "es"): IntArray =
        (listOf(START_TEXT) + encodeRaw("[${language.lowercase()}]" + CbText.normalize(text).replace(" ", "[SPACE]")) + listOf(STOP_TEXT)).toIntArray()

    /**
     * Pre-tokenizador `Whitespace` de HF (`\w+|[^\w\s]+` en Rust, Unicode) implementado sin
     * expresiones regulares: Android no admite `Pattern.UNICODE_CHARACTER_CLASS` (lanzaba en la
     * inicialización estática → ExceptionInInitializerError / NoClassDefFoundError en el teléfono).
     */
    private fun encodeSegment(s: String, out: MutableList<Int>) {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (isSpace(cp)) { i += Character.charCount(cp); continue }
            val word = isWord(cp)
            val start = i
            while (i < s.length) {
                val c = s.codePointAt(i)
                if (isSpace(c) || isWord(c) != word) break
                i += Character.charCount(c)
            }
            bpe(s.substring(start, i), out)
        }
    }

    private fun bpe(word: String, out: MutableList<Int>) {
        val sym = ArrayList<String>()
        var i = 0
        while (i < word.length) {
            val n = Character.charCount(word.codePointAt(i)); sym += word.substring(i, i + n); i += n
        }
        while (sym.size > 1) {
            var best = -1; var bestRank = Int.MAX_VALUE
            for (k in 0 until sym.size - 1) {
                val r = ranks[sym[k] + SEP + sym[k + 1]] ?: continue
                if (r < bestRank) { bestRank = r; best = k }
            }
            if (best < 0) break
            sym[best] = sym[best] + sym[best + 1]; sym.removeAt(best + 1)
        }
        for (t in sym) out += vocab[t] ?: unk
    }

    companion object {
        const val START_TEXT = 255
        const val STOP_TEXT = 0
        private const val SEP = "\u0000"

        /** `\w` de Rust (Unicode): letras/alfabéticos, marcas, dígitos decimales, conectores y Join_Control. */
        fun isWord(cp: Int): Boolean {
            if (Character.isAlphabetic(cp) || Character.isDigit(cp)) return true
            return when (Character.getType(cp).toByte()) {
                Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK,
                Character.DECIMAL_DIGIT_NUMBER, Character.CONNECTOR_PUNCTUATION -> true
                else -> cp == 0x200C || cp == 0x200D
            }
        }

        /** `\s` de Rust: propiedad Unicode White_Space. */
        fun isSpace(cp: Int): Boolean = when (cp) {
            0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000 -> true
            else -> cp in 0x2000..0x200A
        }

        /** Frase y ids del tokenizador original (Python) para comprobarlo en el propio teléfono. */
        const val SELF_TEST_TEXT = "el hígado pesa 1,5 kilos… y se regenera"
        val SELF_TEST_IDS = intArrayOf(255, 635, 281, 25, 2, 21, 406, 20, 68, 28, 2, 29, 61, 14, 2, 264, 7, 268, 2, 24, 22, 99, 32, 7, 2, 2, 38, 2, 66, 2, 46, 20, 50, 44, 14, 9, 0)
    }
}

/** Limpieza de puntuación del código original (`punc_norm`). */
object CbText {
    private val REPLACE = listOf(
        "..." to ", ", "…" to ", ", ":" to ",", " - " to ", ", ";" to ", ", "—" to "-", "–" to "-", " ," to ",",
        "“" to "\"", "”" to "\"", "‘" to "'", "’" to "'",
    )

    fun normalize(input: String): String {
        // " ".join(text.split()) de Python, sin expresiones regulares.
        val words = ArrayList<String>(); val cur = StringBuilder()
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            if (CbTokenizer.isSpace(cp)) { if (cur.isNotEmpty()) { words += cur.toString(); cur.setLength(0) } } else cur.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        if (cur.isNotEmpty()) words += cur.toString()
        var t = words.joinToString(" ")
        if (t.isEmpty()) return t
        if (t[0].isLowerCase()) t = t[0].uppercaseChar() + t.substring(1)
        for ((a, b) in REPLACE) t = t.replace(a, b)
        t = t.trimEnd(' ')
        if (t.none() || t.last() !in ".!?-,") t += "."
        return t
    }
}
