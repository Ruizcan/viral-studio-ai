package com.viralstudio.ai.narrative

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Biblioteca de acciones reutilizables. Cada acción es una función pura del tiempo local
 * (segundos desde que empezó) que devuelve pose y expresión; el evaluador las mezcla
 * (fundido de 0,3 s) y añade movimientos secundarios (respiración, parpadeo, sincronía labial).
 */
object Actions {
    class Out(val pose: Pose, val face: Face, val locomotion: Float = 0f, val zzz: Boolean = false)

    /** Nombre → descripción (para la UI, el validador y el catálogo de la IA). */
    val ALL: Map<String, String> = linkedMapOf(
        "quieto" to "de pie, respirando",
        "caminar" to "camina hacia su destino",
        "correr" to "corre hacia su destino",
        "dormir" to "duerme acostado",
        "despertar" to "se despierta y se incorpora",
        "hablar" to "habla gesticulando (boca sincronizada con la voz)",
        "mirar" to "gira la cabeza y mira algo",
        "senalar" to "señala hacia delante",
        "sentarse" to "sentado",
        "acostarse" to "acostado despierto",
        "llorar" to "llora con lágrimas",
        "sorpresa" to "salta sorprendido",
        "miedo" to "tiembla con miedo",
        "feliz" to "salta de alegría",
        "pensar" to "mano en la barbilla",
        "saludar" to "saluda con la mano",
        "usar_telefono" to "mira el teléfono",
        "sostener" to "sostiene un objeto",
        "bostezar" to "bosteza de cansancio",
        "agotado" to "encorvado, sin energía",
        "escribir" to "escribe sentado en una mesa",
        "beber" to "bebe de una taza",
    )

    /** Acciones que llevan al personaje a [x1] (velocidad en unidades/s). */
    val SPEED = mapOf("caminar" to 230f, "correr" to 520f)

    /** Acciones de la parte superior del cuerpo que pueden hacerse sentado. */
    val UPPER_BODY = setOf("quieto", "hablar", "mirar", "senalar", "llorar", "pensar", "saludar", "usar_telefono", "sostener", "beber", "bostezar", "agotado", "feliz", "miedo", "sorpresa")

    /** Fuerza piernas de sentado (cuando el actor está en una silla, sofá o banco). */
    fun seat(p: Pose, surface: Float) {
        p.hipF = 88f; p.hipB = 84f; p.kneeF = -88f; p.kneeB = -82f
        p.rootY = 330f - surface; p.rootX = p.rootX * 0.3f
        if (p.lean < -2f) p.lean = -2f
    }

    /** Acciones que se dibujan acostadas (para el decorado: cama). */
    val LYING = setOf("dormir", "acostarse")

    /** [surface] = altura de la superficie donde se sienta o acuesta (0 = suelo). */
    fun eval(name: String, t: Float, seed: Int, surface: Float = 0f): Out {
        val s = Pose()
        val f = Face()
        val ph = (seed % 97) * 0.13f
        when (name) {
            "caminar" -> {
                val w = 2f * PI.toFloat() * t / 0.95f + ph
                val sw = sin(w)
                s.hipF = 24f * sw; s.hipB = -24f * sw
                s.kneeF = -30f * maxOf(0f, -sin(w + 0.9f)) - 6f; s.kneeB = -30f * maxOf(0f, sin(w + 0.9f)) - 6f
                s.shoulderF = -20f * sw; s.shoulderB = 20f * sw; s.elbowF = 18f; s.elbowB = 18f
                s.rootY = -abs(sin(w)) * 8f
                s.lean = 4f; s.headTurn = 0.6f
                return Out(s, f, locomotion = 1f)
            }
            "correr" -> {
                val w = 2f * PI.toFloat() * t / 0.58f + ph
                val sw = sin(w)
                s.hipF = 42f * sw; s.hipB = -42f * sw
                s.kneeF = -70f * maxOf(0f, -sin(w + 0.7f)) - 14f; s.kneeB = -70f * maxOf(0f, sin(w + 0.7f)) - 14f
                s.shoulderF = -38f * sw; s.shoulderB = 38f * sw; s.elbowF = 75f; s.elbowB = 75f
                s.rootY = -abs(sin(w)) * 22f
                s.lean = 12f; s.headTurn = 0.7f
                f.mouthOpen = 0.3f; f.browAngle = 8f
                return Out(s, f, locomotion = 1f)
            }
            "dormir" -> {
                lying(s, surface)
                s.breath = 1f + 0.025f * sin(t * 2f * PI.toFloat() / 4f)
                f.eyeOpen = 0f; f.smile = 0.15f; f.mouthOpen = 0.05f
                return Out(s, f, zzz = true)
            }
            "acostarse" -> {
                lying(s, surface)
                f.eyeOpen = 1f; f.gazeX = 0f; f.gazeY = -0.8f
                return Out(s, f)
            }
            "despertar" -> {
                // 0–0,8 s ojos que se abren acostado; 0,8–2 s se incorpora.
                lying(s, surface)
                val up = smooth((t - 0.8f) / 1.2f)
                s.bodyRot = 90f * (1f - up) + 18f * up * (1f - smooth((t - 2.2f) / 0.6f))
                s.hipF = 90f * up; s.hipB = 86f * up; s.kneeF = -88f * up; s.kneeB = -84f * up
                s.rootY = (295f - surface) * (1f - up) + (330f - surface) * up
                s.shoulderF = 20f * up; s.elbowF = 30f
                f.eyeOpen = smooth(t / 0.8f) * 0.7f + 0.3f * up
                f.browRaise = 0.3f * up
                return Out(s, f)
            }
            "hablar" -> {
                val g = sin(t * 2.6f + ph)
                s.shoulderF = 28f + 18f * g; s.elbowF = 70f + 20f * sin(t * 3.1f + ph)
                s.shoulderB = 6f; s.headTilt = 4f * sin(t * 1.7f + ph); s.headTurn = 0.5f
                f.browRaise = 0.25f + 0.25f * maxOf(0f, sin(t * 2.2f + ph)); f.smile = 0.3f
                return Out(s, f)
            }
            "mirar" -> {
                val k = smooth(t / 0.5f)
                s.headTurn = 0.35f + 0.6f * k; s.headTilt = -4f * k
                f.gazeX = 0.3f + 0.6f * k; f.eyeOpen = 1.05f; f.browRaise = 0.3f * k
                return Out(s, f)
            }
            "senalar" -> {
                val k = spring01(t, 0.45f)
                s.shoulderF = 95f * k; s.elbowF = 4f; s.headTurn = 0.8f
                f.gazeX = 0.9f; f.browRaise = 0.4f; f.smile = 0.2f
                return Out(s, f)
            }
            "sentarse" -> { sit(s, surface); s.shoulderF = 20f; s.elbowF = 50f; return Out(s, f) }
            "escribir" -> {
                sit(s, surface); s.shoulderF = 60f; s.elbowF = 40f + 6f * sin(t * 9f); s.shoulderB = 50f; s.elbowB = 50f
                s.lean = 10f; s.headTilt = 10f; f.gazeY = 0.8f; f.gazeX = 0.5f; f.eyeOpen = 0.8f
                return Out(s, f)
            }
            "llorar" -> {
                val sob = sin(t * 9f)
                s.shoulderF = 80f; s.elbowF = 165f; s.shoulderB = 70f; s.elbowB = 150f
                s.lean = 8f + 3f * sob; s.rootY = 2f * sob; s.headTilt = 8f
                f.eyeOpen = 0.35f; f.browAngle = 22f; f.smile = -1f; f.mouthOpen = 0.35f + 0.15f * abs(sob)
                f.tears = smooth(t / 1.2f)
                return Out(s, f)
            }
            "sorpresa" -> {
                val jump = sin(PI.toFloat() * (t / 0.45f).coerceIn(0f, 1f))
                s.rootY = -60f * jump
                val k = spring01(t, 0.3f)
                s.shoulderF = 150f * k; s.elbowF = 30f; s.shoulderB = -150f * k; s.elbowB = -30f
                s.kneeF = -20f * jump; s.kneeB = -20f * jump
                f.eyeOpen = 1.35f; f.pupil = 0.7f; f.browRaise = 1f; f.mouthOpen = 0.85f; f.mouthWide = 0.6f; f.smile = 0f
                return Out(s, f)
            }
            "miedo" -> {
                val tr = sin(t * 47f) * 3f + sin(t * 31f) * 2f
                s.rootX = tr; s.lean = -8f
                s.hipF = 18f; s.kneeF = -30f; s.hipB = 10f; s.kneeB = -24f; s.rootY = 16f
                s.shoulderF = 62f; s.elbowF = 118f; s.shoulderB = 55f; s.elbowB = 112f
                s.headTilt = -6f; s.headTurn = 0.2f
                f.eyeOpen = 1.35f; f.pupil = 0.55f; f.browAngle = 24f; f.browRaise = 0.8f; f.smile = -0.7f; f.mouthOpen = 0.5f; f.mouthWide = 0.8f; f.sweat = 1f
                return Out(s, f)
            }
            "feliz" -> {
                val b = abs(sin(t * 2f * PI.toFloat() / 0.7f))
                s.rootY = -34f * b
                s.shoulderF = 160f - 15f * b; s.elbowF = -10f; s.shoulderB = -160f + 15f * b; s.elbowB = 10f
                f.eyeOpen = 0.7f; f.smile = 1f; f.mouthOpen = 0.5f; f.blush = 0.7f; f.browRaise = 0.5f
                return Out(s, f)
            }
            "pensar" -> {
                s.shoulderF = 75f; s.elbowF = 165f; s.shoulderB = 30f; s.elbowB = 70f; s.headTilt = -6f; s.headTurn = 0.5f
                f.gazeX = 0.7f; f.gazeY = -0.7f; f.browRaise = 0.4f; f.browAngle = -6f; f.smile = -0.1f
                return Out(s, f)
            }
            "saludar" -> {
                s.shoulderF = 160f; s.elbowF = 20f + 22f * sin(t * 9f); s.headTurn = 0.4f
                f.smile = 0.9f; f.mouthOpen = 0.3f; f.blush = 0.3f; f.browRaise = 0.4f
                return Out(s, f)
            }
            "usar_telefono" -> {
                s.shoulderF = 60f; s.elbowF = 95f; s.shoulderB = 40f; s.elbowB = 95f; s.headTilt = 12f; s.headTurn = 0.6f
                f.gazeX = 0.6f; f.gazeY = 0.7f; f.eyeOpen = 0.9f; f.smile = 0f
                return Out(s, f)
            }
            "sostener" -> { s.shoulderF = 55f; s.elbowF = 60f; return Out(s, f) }
            "beber" -> {
                val k = smooth(((t % 4f) - 0.4f) / 0.6f) * (1f - smooth(((t % 4f) - 2.4f) / 0.6f))
                s.shoulderF = 50f + 80f * k; s.elbowF = 60f + 70f * k; s.headTilt = -10f * k
                f.eyeOpen = 1f - 0.6f * k
                return Out(s, f)
            }
            "bostezar" -> {
                val k = sin(PI.toFloat() * (t / 2.4f).coerceIn(0f, 1f))
                s.shoulderF = 170f * k; s.elbowF = 40f; s.shoulderB = -170f * k; s.elbowB = -40f; s.headTilt = -10f * k
                f.eyeOpen = 1f - 0.9f * k; f.mouthOpen = 0.9f * k; f.mouthWide = 0.7f; f.smile = -0.1f; f.browAngle = 10f * k
                return Out(s, f)
            }
            "agotado" -> {
                s.lean = 14f; s.headTilt = 16f; s.shoulderF = 2f; s.shoulderB = 2f; s.elbowF = 2f; s.elbowB = 2f
                s.kneeF = -8f; s.kneeB = -8f; s.rootY = 6f + 2f * sin(t * 1.3f)
                f.eyeOpen = 0.4f; f.browAngle = 12f; f.smile = -0.4f; f.gazeY = 0.6f
                return Out(s, f)
            }
            else -> { // quieto
                s.shoulderF = -4f + 2f * sin(t * 0.9f + ph); s.shoulderB = 4f - 2f * sin(t * 0.8f + ph)
                return Out(s, f)
            }
        }
    }

    /** Acostado: el eje del cuerpo queda 35 unidades por encima de la superficie. */
    private fun lying(s: Pose, surface: Float) {
        s.bodyRot = 90f; s.headTurn = 0f; s.rootY = 295f - surface
        s.shoulderF = 6f; s.elbowF = 10f; s.shoulderB = 2f; s.elbowB = 6f
        s.hipF = 2f; s.hipB = -2f
    }

    /** Sentado con la cadera a la altura [surface]; en el suelo, piernas estiradas. */
    private fun sit(s: Pose, surface: Float) {
        s.hipF = 88f; s.hipB = 84f
        if (surface < 60f) { s.kneeF = -4f; s.kneeB = -2f; s.rootY = 300f } else { s.kneeF = -88f; s.kneeB = -82f; s.rootY = 330f - surface }
    }

    fun smooth(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

    /** Muelle críticamente amortiguado 0→1 con un pequeño rebote. */
    fun spring01(t: Float, dur: Float): Float {
        if (t <= 0f) return 0f
        val x = t / dur
        return (1f - exp(-5f * x) * (1f + 5f * x) + 0.08f * exp(-3f * x) * sin(6f * x)).coerceIn(0f, 1.1f)
    }
}
