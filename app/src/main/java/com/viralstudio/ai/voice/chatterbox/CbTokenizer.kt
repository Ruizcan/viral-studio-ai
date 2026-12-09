package com.viralstudio.ai.voice.chatterbox

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.regex.Pattern

/**
 * Tokenizador de texto de Chatterbox multilingüe (`grapheme_mtl_merged_expanded_v1.json`, formato
 * HuggingFace `tokenizers`): tokens añadidos → pre-tokenizador `Whitespace` → BPE sin prefijos.
 * Reproduce exactamente los ids de la librería original (ver `ChatterboxTokenizerTest`).
 */
class CbTokenizer(json: String) {
    private val vocab: Map<String, Int>
    private val ranks: Map<String, Int>
    private val added: Map<String, Int>
    private val addedPattern: Pattern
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
        addedPattern = Pattern.compile(added.keys.sortedByDescending { it.length }.joinToString("|") { Pattern.quote(it) })
        unk = added["[UNK]"] ?: vocab["[UNK]"] ?: 1
    }

    /** Ids de [text] tal cual (sin normalizar ni añadir inicio/fin). */
    fun encodeRaw(text: String): List<Int> {
        val out = ArrayList<Int>()
        val m = addedPattern.matcher(text)
        var pos = 0
        while (m.find()) {
            if (m.start() > pos) encodeSegment(text.substring(pos, m.start()), out)
            out += added.getValue(m.group())
            pos = m.end()
        }
        if (pos < text.length) encodeSegment(text.substring(pos), out)
        return out
    }

    /** Frase completa para el modelo: [START] [idioma] texto normalizado (espacios = [SPACE]) [STOP]. */
    fun encode(text: String, language: String = "es"): IntArray =
        (listOf(START_TEXT) + encodeRaw("[${language.lowercase()}]" + CbText.normalize(text).replace(" ", "[SPACE]")) + listOf(STOP_TEXT)).toIntArray()

    private fun encodeSegment(s: String, out: MutableList<Int>) {
        val m = WORDS.matcher(s)
        while (m.find()) bpe(m.group(), out)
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
        /** Pre-tokenizador `Whitespace` de HF: `\w+|[^\w\s]+` con clases Unicode. */
        private val WORDS: Pattern = Pattern.compile("\\w+|[^\\w\\s]+", Pattern.UNICODE_CHARACTER_CLASS)
    }
}

/** Limpieza de puntuación del código original (`punc_norm`). */
object CbText {
    private val REPLACE = listOf(
        "..." to ", ", "…" to ", ", ":" to ",", " - " to ", ", ";" to ", ", "—" to "-", "–" to "-", " ," to ",",
        "“" to "\"", "”" to "\"", "‘" to "'", "’" to "'",
    )

    fun normalize(input: String): String {
        var t = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (t.isEmpty()) return t
        if (t[0].isLowerCase()) t = t[0].uppercaseChar() + t.substring(1)
        for ((a, b) in REPLACE) t = t.replace(a, b)
        t = t.trimEnd(' ')
        if (t.none() || t.last() !in ".!?-,") t += "."
        return t
    }
}
