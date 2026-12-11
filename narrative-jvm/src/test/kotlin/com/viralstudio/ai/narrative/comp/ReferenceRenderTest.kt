package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.audio.NarrativeAudio
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.ProductionAudio
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.audio.VoicePost
import com.viralstudio.ai.narrative.AwtGfx
import com.viralstudio.ai.narrative.NarrativeRenderer
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.VoiceSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File

/**
 * Render COMPLETO de la producción de referencia con voz REAL (WAV por línea, p. ej. de
 * Chatterbox LATAM) a MP4 1080×1920@30. Sólo se ejecuta con -PreferenciaVoz=<carpeta>
 * (necesita ffmpeg). La carpeta tiene NN.wav por línea y, opcional, words.json con el inicio
 * de cada palabra medido sobre el audio (alineación forzada). La duración la marca la voz.
 */
class ReferenceRenderTest {
    @Test fun fullReferenceVideo() {
        val dir = System.getProperty("referencia.voz")?.let(::File)
        assumeTrue("sin -PreferenciaVoz", dir != null && dir.isDirectory)
        dir!!
        val src = System.getProperty("referencia.json")?.let(::File) ?: File("src/main/assets/productions/humano-sin-telefono.json")
        val name = src.name.substringBefore('.')
        val prod = CompCatalog.parse(src.readText())
        val plan = ProductionPlan(prod)
        val project = plan.toProject(name, VoiceSpec())
        val words = File(dir, "words.json").takeIf { it.exists() }?.let { Json.parseToJsonElement(it.readText()).jsonArray }
        val spoken = plan.lines.mapIndexed { i, l ->
            val pcm = Pcm.readWav(File(dir, "%02d.wav".format(i)))
            val st = words?.getOrNull(i)?.jsonObject?.get("starts")?.takeIf { it !is JsonNull }?.let { (it as JsonArray).map { e -> e.jsonPrimitive.float } }
            VoicePost.process(SpokenScene(pcm, st, pauseAfter = l.pauseAfter, pauseBefore = l.pauseBefore)).scene
        }
        val timings = NarrativeAudio.timings(project, spoken)
        val tl = NarrativeTimeline(project, timings)
        val out = File("build/reference").apply { mkdirs() }
        val wav = File(out, "$name.wav")
        Pcm.writeWav(ProductionAudio.mix(tl, spoken), wav)
        val pr = ProductionRenderer(tl)
        File(out, "$name-storyboard-real.md").writeText(StoryboardDoc.markdown(plan, pr.times.durations))
        File(out, "$name-timing.txt").writeText(buildString {
            appendLine("total %.2f s, %d frames".format(tl.totalSeconds, tl.totalFrames))
            plan.production.shots.forEachIndexed { s, sh -> appendLine("plano %-8s %6.2f → %6.2f s".format(sh.id, pr.times.starts[s], pr.times.starts[s] + pr.times.durations[s])) }
            tl.timings.forEachIndexed { i, t -> appendLine("línea %02d @%.2f exacto=%s %s".format(i, tl.starts[i], t.wordTimesExact, t.words.joinToString(" ") { w -> "%s@%.2f".format(w.text, tl.starts[i] + w.start) })) }
            val rep = ProductionAudio.report(tl, spoken)
            appendLine("silencios música: " + rep.silences.joinToString { "%.2f–%.2f".format(it.first, it.second) })
            rep.sfx.forEach { appendLine("sfx $it") }
        })
        val w = 1080; val h = 1920
        val mp4 = File(out, "$name.mp4")
        val ff = ProcessBuilder("ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${w}x$h", "-r", "${tl.fps}",
            "-i", "-", "-i", wav.path, "-c:v", "libx264", "-preset", "medium", "-crf", "19", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", mp4.path).redirectErrorStream(true).redirectOutput(File(out, "ffmpeg.log")).start()
        val r = NarrativeRenderer(tl)
        val buf = ByteArray(w * h * 4)
        ff.outputStream.buffered(1 shl 20).use { os ->
            for (f in 0 until tl.totalFrames) {
                val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                r.render(AwtGfx(img), f)
                val px = img.getRGB(0, 0, w, h, null, 0, w)
                var j = 0
                for (c in px) { buf[j++] = c.toByte(); buf[j++] = (c shr 8).toByte(); buf[j++] = (c shr 16).toByte(); buf[j++] = 0xFF.toByte() }
                os.write(buf)
            }
        }
        check(ff.waitFor() == 0) { "ffmpeg falló: " + File(out, "ffmpeg.log").readText() }
    }
}
