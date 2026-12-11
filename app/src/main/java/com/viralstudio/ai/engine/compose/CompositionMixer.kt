package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.audio.Mixer
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SoundDesign

/**
 * Mezcla final de una composición: narración + música (atenuada bajo la voz) + ambiente +
 * efectos del [SoundPlan]. Determinista; la misma en el teléfono y en el PC.
 */
object CompositionMixer {
    fun mix(plan: SoundPlan, narration: Pcm?): Pcm {
        val total = maxOf(plan.total, narration?.seconds ?: 0f)
        val m = Mixer(total)
        narration?.let { m.addVoice(it, 0f) }
        if (plan.music != "ninguno") m.addMusic(SoundDesign.music(plan.music, total, plan.seed), 0f, plan.musicGain)
        plan.ambience?.let { m.addMusic(SoundDesign.ambience(it, total, plan.seed), 0f, plan.ambienceGain) }
        val cache = HashMap<String, Pcm>()
        plan.cues.forEach { c ->
            val p = cache.getOrPut(c.id) { SoundDesign.sfx(c.id, plan.seed) }
            m.addFx(p, c.t, c.gain)
        }
        return m.mix()
    }
}
