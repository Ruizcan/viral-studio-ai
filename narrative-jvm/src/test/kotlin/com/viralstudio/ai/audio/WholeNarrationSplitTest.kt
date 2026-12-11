package com.viralstudio.ai.audio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Prueba física (opcional): narraciones REALES sintetizadas en UNA sola generación, divididas en
 * frases con [NarrationSplitter]. La verdad son las ventanas entre frases medidas con Whisper
 * (fin de la última palabra de una frase → inicio de la primera de la siguiente).
 * `-PdivisionVerdad=truth.json` (lista de {wav, sentences, windows}).
 */
class WholeNarrationSplitTest {
    @Test fun splitsRealOnePassNarrations() {
        val path = System.getProperty("division.verdad")
        assumeTrue("sin -PdivisionVerdad", path != null)
        val cases = Json.parseToJsonElement(File(path!!).readText()) as JsonArray
        var inside = 0; var total = 0
        val errs = ArrayList<Float>()
        val report = StringBuilder()
        for (c in cases) {
            c as JsonObject
            val wav = File((c["wav"] as JsonPrimitive).contentOrNull!!)
            val sents = c["sentences"]!!.jsonArray.map { it.jsonPrimitive.content }
            val wins = c["windows"]!!.jsonArray.map { w -> w.jsonArray.map { it.jsonPrimitive.float } }
            val s = NarrationSplitter.split(Pcm.readWav(wav), sents)
            report.appendLine("${wav.parentFile.name}/${wav.name}: ${s.notes.joinToString()}")
            s.cutsSeconds.zip(wins).forEachIndexed { k, (cut, w) ->
                total++
                val ok = cut >= w[0] - 0.03f && cut <= w[1] + 0.03f
                if (ok) inside++
                // error = distancia a la ventana (0 si cae dentro)
                errs += if (ok) 0f else minOf(kotlin.math.abs(cut - w[0]), kotlin.math.abs(cut - w[1]))
                report.appendLine("  corte ${k + 1}: %.2f s · ventana real %.2f–%.2f s · %s".format(cut, w[0], w[1], if (ok) "DENTRO" else "FUERA"))
            }
        }
        report.appendLine("Cortes dentro de la pausa real entre frases: $inside de $total · error máximo fuera %.2f s".format(errs.maxOrNull() ?: 0f))
        File("build/division-real.txt").writeText(report.toString())
        println(report)
        assert(inside == total) { report.toString() }
    }
}
