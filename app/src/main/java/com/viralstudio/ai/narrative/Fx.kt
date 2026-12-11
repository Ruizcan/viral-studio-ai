package com.viralstudio.ai.narrative

import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.sin

/**
 * Efectos visuales deterministas (dependen sólo del tiempo y la semilla).
 * Los de "pantalla" se dibujan en coordenadas de la imagen final (1080 × 1920 · escala).
 */
object Fx {
    val ALL: Map<String, String> = linkedMapOf(
        "lluvia" to "lluvia", "nieve" to "nieve", "polvo" to "partículas de polvo en el aire", "niebla" to "niebla baja",
        "luciernagas" to "luces flotantes", "relampago" to "relámpagos", "parpadeo" to "la luz parpadea",
        "linterna" to "oscuridad con un haz de luz", "vineta" to "viñeta oscura", "grano" to "grano de película",
        "rayos" to "rayos de luz", "corazones" to "corazones flotando", "chispas" to "destellos de idea",
        "sombra" to "una sombra cruza al fondo", "ojos" to "ojos brillando en la oscuridad", "temblor" to "la imagen tiembla",
        "confeti" to "confeti",
    )

    /** Efectos que van en el mundo, detrás de la viñeta (afectados por la cámara). */
    fun world(g: Gfx, fx: List<String>, t: Float, seed: Int, light: Light) {
        for (f in fx) when (f) {
            "polvo", "luciernagas", "chispas" -> {
                val r = SeededRandom(seed.toLong() * 7 + f.hashCode())
                val n = if (f == "polvo") 60 else 28
                for (i in 0 until n) {
                    val bx = r.range(-1100f, 1100f); val by = r.range(-1700f, 100f)
                    val sp = r.range(0.2f, 1f)
                    val x = bx + 40f * sin(t * 0.4f * sp + i)
                    val y = by - ((t * 30f * sp) % 400f) + 20f * sin(t * 0.7f + i * 2)
                    val tw = 0.5f + 0.5f * sin(t * 3f * sp + i)
                    when (f) {
                        "polvo" -> g.fillCircle(x, y, r.range(2f, 5f), Paint.of(Col.withA(light.lit(Col.hex("#fff3d6")), 0.35f * tw)))
                        "luciernagas" -> g.fill(VPath().ellipse(x, y, 26f, 26f), Paint.glow(x, y, 26f, Col.withA(Col.hex("#d8ff8a"), 0.8f * tw)))
                        else -> g.fill(VPath().star(x, y, 16f * tw + 4f, 5f, 4), Paint.of(Col.withA(Col.hex("#fff3a0"), tw)))
                    }
                }
            }
            "corazones" -> {
                val r = SeededRandom(seed.toLong() + 404)
                for (i in 0 until 9) {
                    val x = r.range(-650f, 650f) + 30f * sin(t + i); val y = 100f - ((t * 110f + r.range(0f, 1600f)) % 1900f)
                    val s = r.range(0.12f, 0.24f)
                    g.save(); g.translate(x, y); g.scale(s, s); Props.draw(g, "icono_corazon", t, Light()); g.restore()
                }
            }
            "sombra" -> {
                // Silueta que cruza el fondo una vez (entre el 30 % y 60 % del ciclo de 6 s)
                val k = ((t % 6f) / 6f - 0.3f) / 0.3f
                if (k in 0f..1f) {
                    val x = -900f + 1800f * k
                    g.fill(VPath().ellipse(x, -820f, 70f, 80f), Paint.of(Col.withA(Col.BLACK, 0.55f)))
                    g.fill(VPath().roundRect(x - 80f, -760f, 160f, 600f, 70f), Paint.of(Col.withA(Col.BLACK, 0.55f)))
                }
            }
            "ojos" -> {
                val r = SeededRandom(seed.toLong() + 66)
                for (i in 0 until 3) {
                    val x = r.range(-700f, 700f); val y = r.range(-1300f, -500f)
                    val blink = if (((t + i * 1.7f) % 3.3f) < 0.15f) 0.1f else 1f
                    for (s in intArrayOf(-1, 1)) g.fill(VPath().ellipse(x + s * 26f, y, 14f, 9f * blink), Paint.of(Col.hex("#ffe14d")))
                    g.fill(VPath().ellipse(x, y, 120f, 80f), Paint.glow(x, y, 120f, Col.withA(Col.hex("#ffe14d"), 0.15f)))
                }
            }
            "confeti" -> {
                val r = SeededRandom(seed.toLong() + 9)
                val cols = intArrayOf(Col.hex("#ff6b6b"), Col.hex("#f2c14e"), Col.hex("#3ddc84"), Col.hex("#4d9dff"), Col.hex("#c77dff"))
                for (i in 0 until 80) {
                    val x = r.range(-700f, 700f) + 60f * sin(t * 2f + i); val y = -2000f + ((t * r.range(250f, 450f) + r.range(0f, 2200f)) % 2300f)
                    g.save(); g.translate(x, y); g.rotate(t * 200f + i * 40f)
                    g.fillRect(-10f, -5f, 20f, 10f, Paint.of(cols[i % cols.size])); g.restore()
                }
            }
        }
    }

    /** Efectos de pantalla (después de dibujar el mundo). [cx],[cy] = punto de interés en pantalla. */
    fun screen(g: Gfx, fx: List<String>, t: Float, seed: Int, mood: String, cx: Float, cy: Float) {
        val w = g.width.toFloat(); val h = g.height.toFloat(); val u = w / 1080f
        for (f in fx) when (f) {
            "lluvia" -> {
                val r = SeededRandom(seed.toLong() + 21)
                val p = Paint.of(Col.withA(Col.hex("#cfe2ff"), 0.45f))
                for (i in 0 until 150) {
                    val x = (r.range(0f, w * 1.2f) - t * 260f * u) % (w * 1.2f)
                    val y = (r.range(0f, h) + t * 2100f * u * r.range(0.8f, 1.2f)) % (h + 200f) - 100f
                    val xx = if (x < 0) x + w * 1.2f else x
                    g.line(xx, y, xx - 12f * u, y + 52f * u, p, 3f * u)
                }
            }
            "nieve" -> {
                val r = SeededRandom(seed.toLong() + 22)
                for (i in 0 until 120) {
                    val x = (r.range(0f, w) + 40f * u * sin(t + i)) ; val y = (r.range(0f, h) + t * 120f * u * r.range(0.6f, 1.3f)) % h
                    g.fillCircle(x, y, r.range(3f, 8f) * u, Paint.of(Col.withA(Col.WHITE, 0.85f)))
                }
            }
            "niebla" -> {
                for (i in 0..2) {
                    val y = h * (0.62f + i * 0.12f); val x = w * 0.5f + 160f * u * sin(t * 0.2f + i * 2f)
                    g.fill(VPath().ellipse(x, y, w * 0.9f, h * 0.12f), Paint.glow(x, y, w * 0.9f, Col.withA(Col.hex("#d6def0"), 0.28f)))
                }
            }
            "rayos" -> {
                for (i in 0..4) {
                    val a = 0.15f + 0.05f * sin(t * 0.8f + i)
                    val x0 = w * (0.05f + i * 0.12f)
                    g.fill(VPath().moveTo(x0, 0f).lineTo(x0 + 90f * u, 0f).lineTo(x0 + 520f * u, h).lineTo(x0 + 300f * u, h).close(),
                        Paint.Linear(0f, 0f, 0f, h, intArrayOf(Col.withA(Col.hex("#fff4d0"), a), Col.withA(Col.hex("#fff4d0"), 0f)), floatArrayOf(0f, 1f)))
                }
            }
            "relampago" -> {
                val k = t % 4.6f
                val a = when { k < 0.08f -> 0.75f; k < 0.16f -> 0.1f; k < 0.24f -> 0.55f; else -> 0f }
                if (a > 0f) g.fillRect(0f, 0f, w, h, Paint.of(Col.withA(Col.hex("#e9f0ff"), a)))
            }
            "parpadeo" -> {
                val fl = Sets.flicker(t, seed)
                if (fl < 0.85f) g.fillRect(0f, 0f, w, h, Paint.of(Col.withA(Col.BLACK, (0.85f - fl) * 0.9f)))
            }
            "linterna" -> {
                val bx = cx + 120f * u * sin(t * 0.9f); val by = cy + 80f * u * sin(t * 1.3f)
                g.fill(VPath().rect(0f, 0f, w, h), Paint.Radial(bx, by, 640f * u, intArrayOf(Col.withA(Col.BLACK, 0f), Col.withA(Col.BLACK, 0.3f), Col.withA(Col.BLACK, 0.74f)), floatArrayOf(0f, 0.6f, 1f)))
            }
            "grano" -> {
                val r = SeededRandom(seed.toLong() * 31 + (t * 30f).toLong())
                for (i in 0 until 500) g.fillRect(r.range(0f, w), r.range(0f, h), 3f * u, 3f * u, Paint.of(Col.withA(if (i % 2 == 0) Col.WHITE else Col.BLACK, 0.08f)))
            }
        }
        // Viñeta según el tono (siempre algo de viñeta: da profundidad y foco)
        val vig = when { "vineta" in fx -> 0.62f; mood == "terror" -> 0.6f; mood == "misterio" -> 0.5f; else -> 0.3f }
        g.fill(VPath().rect(0f, 0f, w, h), Paint.Radial(w / 2, h * 0.45f, h * 0.72f, intArrayOf(Col.withA(Col.BLACK, 0f), Col.withA(Col.BLACK, 0f), Col.withA(Col.BLACK, vig)), floatArrayOf(0f, 0.55f, 1f)))
        if (mood == "terror") g.fillRect(0f, 0f, w, h, Paint.of(Col.withA(Col.hex("#0a1430"), 0.12f)))
    }
}
