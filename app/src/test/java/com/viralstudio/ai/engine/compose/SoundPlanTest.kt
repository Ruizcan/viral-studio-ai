package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.compose.CompositionMixer
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SoundDesign
import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.narrative.comp.SoundCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/** Diseño sonoro V2: plan derivado de la acción, efectos reales y mezcla determinista. */
class SoundPlanTest {

    private fun mini(sound: SoundSpec?, vararg events: EventSpec) = Composition(
        id = "mini", title = "mini",
        lines = listOf("Primera frase de prueba con un coche.", "El coche se detiene de golpe aquí."),
        entities = listOf(EntitySpec("a", "proc:auto", follow = FollowSpec("p", speed = 10f))),
        paths = mapOf("p" to PathSpec(listOf(listOf(0f, 0f, 0f), listOf(0f, 0f, 500f)))),
        events = events.toList(), shots = listOf(ShotSpec(Anchor(t = 0f), "general", subject = "a")),
        sound = sound,
    )

    private fun rms(p: Pcm, from: Float = 0f, to: Float = p.seconds): Float {
        val a = (from * p.rate).toInt().coerceIn(0, p.data.size); val b = (to * p.rate).toInt().coerceIn(a, p.data.size)
        if (b <= a) return 0f
        var s = 0.0; for (i in a until b) s += p.data[i] * p.data[i]
        return sqrt(s / (b - a)).toFloat()
    }

    @Test fun everyCatalogEffectAndAmbienceIsAudible() {
        SoundCatalog.SFX.forEach { id ->
            val p = SoundDesign.sfx(id, 7)
            assertTrue("$id dura ${p.seconds}", p.seconds in 0.05f..4f)
            assertTrue("$id es silencio", rms(p) > 0.01f)
        }
        SoundCatalog.AMBIENCES.forEach { id -> assertTrue("ambiente $id es silencio", rms(SoundDesign.ambience(id, 4f, 7)) > 0.005f) }
    }

    @Test fun brakingEventProducesABrakeSoundAtThatMomentAndAClosingAccent() {
        val c = mini(SoundSpec(music = "curiosidad", ambience = "trafico"), EventSpec(Anchor(t = 3f), "a", "detener", duration = 0.8f))
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val plan = out.sound!!
        val stop = plan.cues.first { it.id == "frenada" }
        assertEquals("la frenada suena cuando el coche frena", 3f, stop.t, 0.25f)
        assertEquals(c.let { CompositionCompiler.compile(it, TestAssets.library).sound }, plan)
        val close = plan.cues.firstOrNull { it.id == "cierre" }
        assertTrue("sin cierre sonoro: ${plan.cues}", close != null && close.t <= plan.total)
        assertEquals("trafico", plan.ambience)
    }

    @Test fun slowingDownSoundsLikeBrakingAndSpeedingUpLikeAnEngine() {
        val c = mini(SoundSpec(), EventSpec(Anchor(t = 1f), "a", "acelerar", value = 2f, duration = 1f), EventSpec(Anchor(t = 4f), "a", "acelerar", value = 12f, duration = 1f))
        val cues = CompositionCompiler.compile(c, TestAssets.library).sound!!.cues
        assertEquals(1f, cues.first { it.id == "frenada" }.t, 0.05f)
        assertEquals(4f, cues.first { it.id == "motor" }.t, 0.05f)
        assertTrue(cues.none { it.id == "motor" && it.t < 2f })
    }

    @Test fun noSoundSpecMeansNoPlan() {
        assertEquals(null, CompositionCompiler.compile(mini(null), TestAssets.library).sound)
    }

    @Test fun unknownSoundIdsAreRejected() {
        val r = runCatching { CompositionCompiler.compile(mini(SoundSpec(music = "pop-famoso", cues = listOf(SoundCue(Anchor(t = 1f), "explosion-x")))), TestAssets.library) }
        val msg = r.exceptionOrNull()?.message ?: ""
        assertTrue(msg, msg.contains("sound.music") && msg.contains("sound.cues[0].id"))
    }

    @Test fun mixIsDeterministicFillsTheTailAndKeepsTheVoiceOnTop() {
        val plan = SoundPlan(total = 6f, music = "curiosidad", musicGain = .42f, ambience = "trafico", ambienceGain = .3f,
            cues = listOf(PlannedSound(2f, "frenada", .5f, "t"), PlannedSound(5f, "cierre", .5f, "t")), seed = 3)
        val voice = Pcm(24000, FloatArray(24000 * 4) { i -> 0.4f * kotlin.math.sin(i * 0.05f) })
        val a = CompositionMixer.mix(plan, voice); val b = CompositionMixer.mix(plan, voice)
        assertTrue(a.data.contentEquals(b.data))
        assertTrue("la mezcla no cubre el video: ${a.seconds}", abs(a.seconds - 6f) < 0.1f)
        // Tras la voz (4 s) no queda silencio: música, ambiente y cierre.
        assertTrue("cola silenciosa", rms(a, 4.2f, 5.9f) > 0.01f)
        assertTrue(a.data.all { it in -1f..1f })
    }

    /** -Dcomposition.export=1: mezcla final de cada composición con sonido, para el MP4 del arnés. */
    @Test fun exportMixes() {
        if (System.getProperty("composition.export") == null) return
        val dir = listOf(File("../skills/viral-studio-3d/compositions"), File("skills/viral-studio-3d/compositions")).first { it.exists() }
        val assets = listOf(File("src/main/assets/compositions"), File("app/src/main/assets/compositions")).first { it.exists() }
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = false; explicitNulls = false }
        File("build/preview-data").mkdirs()
        dir.listFiles()!!.filter { it.extension == "json" }.forEach { f ->
            val c = json.decodeFromString(Composition.serializer(), f.readText())
            val out = CompositionCompiler.compile(c, TestAssets.library)
            val plan = out.sound ?: return@forEach
            val wav = File(assets, c.narration ?: "${c.id}.wav").takeIf { it.exists() }?.let { Pcm.readWav(it) }
            val mix = CompositionMixer.mix(plan, wav)
            Pcm.writeWav(mix, File("build/preview-data/${c.id}.mix.wav"))
            println("MIX ${c.id} ${"%.2f".format(mix.seconds)} s · ${plan.cues.groupBy { it.id }.mapValues { it.value.size }}")
        }
    }
}
