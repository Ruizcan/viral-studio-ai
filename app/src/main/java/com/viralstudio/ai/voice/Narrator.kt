package com.viralstudio.ai.voice

import android.content.Context
import android.os.SystemClock
import com.viralstudio.ai.ai.DeviceState
import com.viralstudio.ai.audio.NarrationSplitter
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.audio.VoicePost
import com.viralstudio.ai.factory.MemoryPeak
import com.viralstudio.ai.narrative.VoiceSpec
import java.io.File

/**
 * Narra las escenas de un video con el motor elegido:
 *  director de narración → caché (no repite frases ya sintetizadas) → motor → tratamiento
 *  (volumen, picos, silencios) → pausa natural tras la frase.
 *
 * Nunca sustituye en silencio un motor por otro: si el elegido no está disponible o falla,
 * lanza [VoiceException] con el motivo (el guion y las escenas se conservan).
 */
class Narrator(private val context: Context) {
    val registry = VoiceRegistry(context)
    val prefs = VoicePrefs(context)
    val cache = VoiceCache(File(context.filesDir, "voice-cache"))

    class Result(val spoken: List<SpokenScene?>, val report: Report)

    /** Informe para el diagnóstico (sin claves ni credenciales). */
    data class Report(
        val engine: String, val model: String, val voice: String, val style: String,
        val loadSeconds: Double, val synthSeconds: Double, val audioSeconds: Float,
        val cached: Int, val synthesized: Int, val memory: String, val thermal: String,
        val format: String, val levels: String, val notes: List<String>,
    ) {
        fun text() = buildString {
            appendLine("Motor: $engine · modelo: $model · voz: $voice · estilo: $style")
            appendLine("Carga %.1f s · síntesis %.1f s · audio narrado %.1f s · frases nuevas %d · desde caché %d".format(loadSeconds, synthSeconds, audioSeconds, synthesized, cached))
            appendLine("Memoria: $memory")
            appendLine("Estado: $thermal")
            appendLine("Formato: $format · $levels")
            notes.forEach { appendLine("· $it") }
        }
    }

    /**
     * [kind] narrativo | medico, [genre] género narrativo (para el estilo automático).
     * [projectId] identifica la narración importada si el motor es «importado».
     */
    suspend fun narrate(narrations: List<String>, kind: String, genre: String?, spec: VoiceSpec, projectId: String,
                        workDir: File, phase: (String) -> Unit, cues: List<com.viralstudio.ai.narrative.VoiceCueSpec?>? = null): Result {
        val style = NarrationDirector.Style.of(spec.style) ?: NarrationDirector.styleFor(kind, genre)
        val directions = if (cues != null && cues.any { it != null }) NarrationDirector.fromCues(narrations, cues, style, spec.expressiveness, spec.rate)
            else NarrationDirector.direct(narrations, style, spec.expressiveness, spec.rate)
        val notes = ArrayList<String>()
        if (spec.engine == "importado") return imported(narrations, directions, projectId, notes)

        val provider = registry.get(spec.engine)
        val av = provider.availability()
        if (!av.ready) throw VoiceException("El motor «${provider.title}» no está disponible: ${av.status} ${av.action ?: ""}".trim(),
            if (spec.engine == "gemini" && !GeminiSettings(context).consent) VoiceException.Kind.CONSENT else VoiceException.Kind.ERROR)
        val chosen = spec.name ?: prefs.defaultFor(style.id)?.takeIf { it.engine == spec.engine }?.voice
            ?: if (spec.engine == "gemini") registry.gemini.settings.voice else null
        if (directions.any { it.intent != null }) {
            notes += "Intenciones por fragmento: " + directions.mapIndexed { i, d -> "${i + 1}=${d.intent ?: "estilo"}" }.joinToString(" ")
            notes += "Controles que ${provider.title} aplica de verdad: ${provider.capabilities.realControls().joinToString()}." +
                provider.capabilities.missingControls().takeIf { it.isNotEmpty() }?.let { " No admite: ${it.joinToString()} (no se simulan)." }.orEmpty()
        }
        val mem = MemoryPeak(context)
        var load = 0.0; var synth = 0.0; var cached = 0; var made = 0
        var model = provider.title
        val out = arrayOfNulls<SpokenScene>(narrations.size)
        try {
            // Primero lo que ya está en caché: si todo está, ni siquiera se abre el motor.
            val keys = narrations.mapIndexed { i, t ->
                val d = directions[i]
                cache.key(spec.engine, when (spec.engine) { "gemini" -> registry.gemini.settings.model; "chatterbox" -> registry.chatterbox.cacheModel(); else -> "" }, chosen, spec.locale, t.trim(),
                    d.shortStyle + d.emphasis.joinToString(",", "|"), d.rate, d.pitch, d.exaggeration, d.cfgWeight)
            }
            narrations.forEachIndexed { i, t -> if (t.isNotBlank()) cache.get(keys[i])?.let { out[i] = it; cached++ } }
            val missing = narrations.indices.filter { narrations[it].isNotBlank() && out[it] == null }
            if (missing.isNotEmpty()) {
                phase("Cargando ${provider.title}")
                provider.open().use { s ->
                    load = s.loadSeconds; model = s.model
                    // Si el motor lo admite (Gemini), todas las frases que faltan en UNA solicitud:
                    // se conserva la actuación de cada frase y después se divide por sus pausas.
                    if (missing.size >= 2) {
                        phase("Narrando ${missing.size} frases en una sola solicitud (${provider.title})")
                        val t0 = SystemClock.elapsedRealtime()
                        val batch = s.speakAll(missing.map { SpeechRequest(narrations[it], chosen, spec.locale, directions[it]) }, workDir)
                        if (batch != null) {
                            synth += (SystemClock.elapsedRealtime() - t0) / 1000.0
                            missing.forEachIndexed { k, i -> cache.put(keys[i], batch.scenes[k]); out[i] = batch.scenes[k]; made++ }
                            notes += batch.notes
                        }
                    }
                    for (i in missing) {
                        if (out[i] != null) continue
                        phase("Narrando escena ${i + 1}/${narrations.size} (${provider.title})")
                        val t0 = SystemClock.elapsedRealtime()
                        val sp = s.speak(SpeechRequest(narrations[i], chosen, spec.locale, directions[i]), workDir)
                        synth += (SystemClock.elapsedRealtime() - t0) / 1000.0
                        cache.put(keys[i], sp)
                        out[i] = sp; made++
                    }
                }
            } else notes += "Todas las frases venían de la caché: no se volvió a sintetizar (ni a gastar cuota)."
        } finally {
            mem.close()
            workDir.listFiles()?.forEach { it.delete() }
        }
        val processed = finish(out.toList(), directions, notes)
        if (provider.capabilities.wordTimings) {
            val exact = processed.count { it?.wordStarts != null }; val total = processed.count { it != null }
            notes += if (exact == total) "Subtítulos: tiempos por palabra informados por el motor." else "Subtítulos: tiempos por palabra del motor en $exact de $total frases; el resto, repartidos por sílabas dentro de la duración real."
        } else notes += "Subtítulos: el motor no informa tiempos por palabra; se reparten por sílabas dentro de la duración REAL de cada frase (no se inventan tiempos exactos)."
        return Result(processed, report(provider.id, model, chosen ?: "predeterminada", style, load, synth, processed, cached, made, mem.summary(), notes))
    }

    private fun imported(narrations: List<String>, directions: List<NarrationDirector.SceneDirection>, projectId: String, notes: MutableList<String>): Result {
        val audio = registry.imported.load(projectId)
        val split = NarrationSplitter.split(audio, narrations)
        notes += split.notes
        val spoken = split.scenes.mapIndexed { i, p -> if (narrations[i].isBlank() || p.data.isEmpty()) null else SpokenScene(p, null) }
        val processed = finish(spoken, directions, notes)
        notes += "Subtítulos: repartidos por sílabas dentro de la duración real de cada frase importada."
        return Result(processed, report("importado", "archivo importado", "—", directions.firstOrNull()?.style ?: NarrationDirector.Style.HISTORIA,
            0.0, 0.0, processed, 0, 0, "—", notes))
    }

    /** Volumen, picos, silencios y pausa natural de cada frase. */
    private fun finish(spoken: List<SpokenScene?>, directions: List<NarrationDirector.SceneDirection>, notes: MutableList<String>): List<SpokenScene?> {
        var removed = 0f
        val res = spoken.mapIndexed { i, sp ->
            if (sp == null) null else {
                val r = VoicePost.process(sp)
                removed += r.removedSilence
                SpokenScene(r.scene.pcm, r.scene.wordStarts, directions.getOrNull(i)?.pauseAfter ?: 0f, directions.getOrNull(i)?.pauseBefore ?: 0f)
            }
        }
        notes += "Audio: volumen igualado entre frases (%.0f dBFS), limitador de picos a -1 dBFS, fundidos de 10 ms.".format(VoicePost.DEFAULT_TARGET_DB) +
            if (removed > 0.05f) " Silencios excesivos recortados: %.1f s.".format(removed) else ""
        return res
    }

    private fun report(engine: String, model: String, voice: String, style: NarrationDirector.Style, load: Double, synth: Double,
                       spoken: List<SpokenScene?>, cached: Int, made: Int, memory: String, notes: List<String>): Report {
        val ok = spoken.filterNotNull()
        val secs = ok.sumOf { it.pcm.seconds.toDouble() }.toFloat()
        val rates = ok.map { it.pcm.rate }.distinct().joinToString("/") { "$it Hz" }
        val levels = ok.map { VoicePost.speechDb(it.pcm) }.let { l -> if (l.isEmpty()) "sin audio" else "nivel de voz %.1f a %.1f dBFS".format(l.min(), l.max()) }
        return Report(engine, model, voice, style.label, load, synth, secs, cached, made, memory, DeviceState.snapshot(context),
            "WAV PCM 16 bits mono $rates", levels, notes)
    }
}
