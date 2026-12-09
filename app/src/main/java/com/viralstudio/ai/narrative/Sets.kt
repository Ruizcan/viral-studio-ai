package com.viralstudio.ai.narrative

import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.sin

/** Contexto de dibujo de un decorado. */
class SetCtx(val t: Float, val time: String, val light: Light, val seed: Int, val lampsOn: Boolean) {
    fun c(h: String) = light.lit(Col.hex(h))
    fun p(h: String) = Paint.of(c(h))
    val night get() = time == "noche"
}

/** Capa de un decorado: [depth] < 1 se mueve menos con la cámara (fondo), > 1 más (primer término). */
class SetLayer(val depth: Float, val draw: (Gfx, SetCtx) -> Unit)

/** Objeto colocado por el propio decorado. */
class Placed(val prop: String, val x: Float, val y: Float = 0f, val scale: Float = 1f, val on: Boolean? = null, val v: Float = 1f)

class SetDef(
    val id: String,
    val label: String,
    val interior: Boolean,
    /** Lugares con nombre donde colocar actores: x y altura de superficie (0 = suelo). */
    val spots: Map<String, Pair<Float, Float>>,
    val layers: List<SetLayer>,
    val furniture: (SetCtx) -> List<Placed> = { emptyList() },
)

/**
 * Decorados por capas. Coordenadas del mundo: suelo en y = 0, arriba negativo, x centrado.
 * Con zoom 1 la cámara ve 1080 × 1920 unidades.
 */
object Sets {
    private const val W = 1900f

    fun lightFor(time: String, interior: Boolean, mood: String): Light {
        var tint = when (time) {
            "tarde" -> Col.hex("#ffe1c6")
            "noche" -> if (interior) Col.hex("#8e98c9") else Col.hex("#7584bd")
            else -> Col.WHITE
        }
        var exp = 1f
        when (mood) {
            "terror" -> { tint = Col.mix(tint, Col.hex("#7f8db0"), 0.5f); exp = 0.94f }
            "misterio" -> { tint = Col.mix(tint, Col.hex("#8a86c2"), 0.35f) }
            "triste" -> { tint = Col.mix(tint, Col.hex("#a9b4c6"), 0.4f) }
            "calido" -> { tint = Col.mix(tint, Col.hex("#ffe0b8"), 0.35f) }
        }
        return Light(tint, exp)
    }

    private fun sky(g: Gfx, x: SetCtx, top: Float = -2300f, bottom: Float = 0f) {
        val (a, b) = when (x.time) {
            "tarde" -> "#5b4a8c" to "#ffb07a"
            "noche" -> "#060a1e" to "#26305e"
            else -> "#5fb2f0" to "#d8f0ff"
        }
        g.fillRect(-W * 1.6f, top, W * 3.2f, bottom - top + 400f, Paint.vertical(top, bottom, Col.hex(a), Col.hex(b)))
        if (x.night) {
            val r = SeededRandom(x.seed.toLong() + 11)
            for (i in 0 until 90) {
                val sx = r.range(-W * 1.5f, W * 1.5f); val sy = r.range(top, bottom - 500f)
                val tw = 0.55f + 0.45f * sin(x.t * r.range(1f, 3f) + i)
                g.fillCircle(sx, sy, r.range(1.5f, 4f), Paint.of(Col.withA(Col.WHITE, tw)))
            }
        }
    }

    private fun window(g: Gfx, x: SetCtx, cx: Float, cy: Float, w: Float, h: Float) {
        g.fill(VPath().roundRect(cx - w / 2 - 18f, cy - h / 2 - 18f, w + 36f, h + 36f, 10f), x.p("#f6f2ea"))
        g.save(); g.clipRect(cx - w / 2, cy - h / 2, w, h)
        sky(g, x, cy - h / 2, cy + h / 2)
        g.restore()
        if (x.night) { g.save(); g.clipRect(cx - w / 2, cy - h / 2, w, h); g.translate(cx + w * 0.22f, cy - h * 0.1f); g.scale(0.6f, 0.6f); Props.draw(g, "luna", x.t, Light()); g.restore() }
        else { g.save(); g.clipRect(cx - w / 2, cy - h / 2, w, h); g.translate(cx - w * 0.2f, cy + h * 0.05f); g.scale(0.7f, 0.7f); Props.draw(g, "nube", x.t, Light()); g.restore() }
        g.line(cx, cy - h / 2, cx, cy + h / 2, x.p("#f6f2ea"), 14f)
        g.line(cx - w / 2, cy, cx + w / 2, cy, x.p("#f6f2ea"), 14f)
        // cortinas
        val cur = x.c("#c4524a")
        g.fill(VPath().moveTo(cx - w / 2 - 50f, cy - h / 2 - 50f).lineTo(cx - w / 2 + 40f, cy - h / 2 - 50f).quadTo(cx - w / 2 + 10f, cy, cx - w / 2 + 30f, cy + h / 2 + 60f).lineTo(cx - w / 2 - 50f, cy + h / 2 + 60f).close(), Paint.of(cur))
        g.fill(VPath().moveTo(cx + w / 2 + 50f, cy - h / 2 - 50f).lineTo(cx + w / 2 - 40f, cy - h / 2 - 50f).quadTo(cx + w / 2 - 10f, cy, cx + w / 2 - 30f, cy + h / 2 + 60f).lineTo(cx + w / 2 + 50f, cy + h / 2 + 60f).close(), Paint.of(Col.darker(cur, 0.08f)))
        g.fill(VPath().roundRect(cx - w / 2 - 70f, cy - h / 2 - 66f, w + 140f, 18f, 9f), x.p("#6b4a32"))
        if (x.night) g.fill(VPath().moveTo(cx - w / 2, cy + h / 2).lineTo(cx + w / 2, cy + h / 2).lineTo(cx + w * 0.9f, 400f).lineTo(cx - w * 0.3f, 400f).close(),
            Paint.Linear(0f, cy + h / 2, 0f, 400f, intArrayOf(Col.withA(Col.hex("#bcd0ff"), 0.16f), Col.withA(Col.hex("#bcd0ff"), 0f)), floatArrayOf(0f, 1f)))
    }

    private fun room(g: Gfx, x: SetCtx, wallTop: String, wallBottom: String, floor: String, planks: Boolean = true) {
        g.fillRect(-W, -2400f, 2 * W, 2400f, Paint.vertical(-2400f, 0f, x.c(wallTop), x.c(wallBottom)))
        // zócalo
        g.fillRect(-W, -60f, 2 * W, 60f, x.p("#ffffff"))
        g.fillRect(-W, 0f, 2 * W, 900f, Paint.vertical(0f, 700f, x.c(floor), Col.darker(x.c(floor), 0.25f)))
        if (planks) for (i in -12..12) g.line(i * 160f, 0f, i * 260f, 700f, Paint.of(Col.darker(x.c(floor), 0.1f)), 3f)
    }

    private fun lampGlow(g: Gfx, x: SetCtx, cx: Float, cy: Float, r: Float, col: String = "#ffd48a", a: Float = 0.35f) {
        if (x.lampsOn) g.fill(VPath().ellipse(cx, cy, r, r), Paint.glow(cx, cy, r, Col.withA(Col.hex(col), a)))
    }

    private fun building(g: Gfx, x: SetCtx, bx: Float, w: Float, h: Float, col: String, seed: Int, lit: Boolean) {
        val base = x.c(col)
        g.fill(VPath().rect(bx, -h, w, h), Paint.of(base))
        g.fill(VPath().rect(bx, -h, w, 18f), Paint.of(Col.darker(base, 0.2f)))
        val r = SeededRandom(seed.toLong())
        var yy = -h + 50f
        while (yy < -120f) {
            var xx = bx + 30f
            while (xx < bx + w - 60f) {
                val on = lit && r.nextFloat() < 0.45f
                g.fill(VPath().rect(xx, yy, 44f, 60f), Paint.of(if (on) Col.hex("#ffd98a") else Col.darker(base, 0.25f)))
                xx += 80f
            }
            yy += 100f
        }
    }

    private fun clouds(g: Gfx, x: SetCtx, y: Float) {
        if (x.night) return
        for (i in 0..3) {
            g.save(); g.translate(-1200f + i * 700f + (x.t * 12f) % 700f, y - (i % 2) * 220f); g.scale(1.3f, 1.3f)
            Props.draw(g, "nube", x.t, Light()); g.restore()
        }
    }

    private fun place(g: Gfx, x: SetCtx, prop: String, px: Float, py: Float = 0f, s: Float = 1f, on: Boolean = true, v: Float = 1f) {
        g.save(); g.translate(px, py); g.scale(s, s); Props.draw(g, prop, x.t, x.light, on, v); g.restore()
    }

    val ALL: Map<String, SetDef> by lazy {
        listOf(
            SetDef("dormitorio", "dormitorio", true,
                mapOf("cama" to (160f to 196f), "centro" to (0f to 0f), "izquierda" to (-330f to 0f), "derecha" to (330f to 0f), "ventana" to (-330f to 0f)),
                listOf(SetLayer(1f) { g, x ->
                    room(g, x, "#cfd8ec", "#f1e2d3", "#b07a52")
                    for (i in -12..12) g.fillRect(i * 160f, -2400f, 70f, 2340f, Paint.of(Col.withA(Col.WHITE, 0.07f)))
                    window(g, x, -330f, -1180f, 340f, 420f)
                    place(g, x, "cuadro", 300f, -980f, 1.2f)
                    place(g, x, "reloj_pared", 420f, -1360f, 1f, v = if (x.night) 3f else 9f)
                    g.fillEllipse(0f, 190f, 520f, 90f, x.p("#8a5ca8"))
                }),
                furniture = { x -> listOf(Placed("cama", 160f), Placed("mesita", -230f), Placed("despertador", -230f, -170f, 0.9f, v = if (x.night) 3f else 7f), Placed("estanteria", -620f)) }),
            SetDef("sala", "sala de estar", true,
                mapOf("sofa" to (-150f to 176f), "centro" to (60f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
                listOf(SetLayer(1f) { g, x ->
                    room(g, x, "#e9d9c0", "#f5ece0", "#9a6b45")
                    window(g, x, 250f, -1200f, 320f, 400f)
                    place(g, x, "cuadro", -200f, -1000f, 1.3f)
                    g.fillEllipse(0f, 200f, 600f, 100f, x.p("#c4524a"))
                }),
                furniture = { _ -> listOf(Placed("sofa", -150f), Placed("lampara", -520f), Placed("planta", 560f), Placed("television", 420f, 260f, 0.9f)) }),
            SetDef("cocina", "cocina", true,
                mapOf("mesa" to (0f to 0f), "silla" to (-170f to 180f), "centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
                listOf(SetLayer(1f) { g, x ->
                    room(g, x, "#dfeee8", "#f4f8f6", "#c9b8a0", planks = false)
                    for (i in -14..14) for (j in 0..6) g.stroke(VPath().rect(i * 110f, -1000f + j * 110f, 110f, 110f), Paint.of(Col.withA(Col.WHITE, 0.4f)), 3f)
                    g.fill(VPath().rect(-W, -380f, 2 * W, 380f), x.p("#8fb8a8"))
                    g.fill(VPath().rect(-W, -400f, 2 * W, 26f), x.p("#e9e4da"))
                    for (i in -6..6) g.stroke(VPath().roundRect(i * 220f - 100f, -360f, 200f, 280f, 8f), Paint.of(Col.darker(x.c("#8fb8a8"), 0.15f)), 4f)
                    for (i in -6..6) g.fill(VPath().roundRect(i * 220f - 100f, -1560f, 200f, 380f, 8f), x.p("#a6cbbd"))
                    window(g, x, -60f, -1150f, 300f, 300f)
                }),
                furniture = { _ -> listOf(Placed("nevera", 560f), Placed("mesa", 0f, 140f, 0.9f), Placed("silla", -170f, 140f, 0.9f), Placed("cafe", 40f, 140f - 300f * 0.9f, 0.9f)) }),
            SetDef("hospital", "habitación de hospital", true,
                mapOf("cama" to (140f to 214f), "centro" to (-120f to 0f), "izquierda" to (-400f to 0f), "derecha" to (420f to 0f)),
                listOf(SetLayer(1f) { g, x ->
                    room(g, x, "#d8eef0", "#eef8f8", "#c8d6dc", planks = false)
                    g.fill(VPath().rect(-W, -700f, 2 * W, 640f), x.p("#b4dcd8"))
                    g.line(-W, -700f, W, -700f, x.p("#8fc9c3"), 10f)
                    for (i in -10..10) g.line(i * 180f, 0f, i * 300f, 700f, Paint.of(Col.withA(Col.WHITE, 0.35f)), 3f)
                    // persiana
                    g.fill(VPath().rect(-560f, -1500f, 360f, 420f), Paint.vertical(-1500f, -1080f, x.c(if (x.night) "#1b2348" else "#bfe6ff"), x.c(if (x.night) "#2c3566" else "#eaf6ff")))
                    for (i in 0..13) g.fill(VPath().rect(-560f, -1500f + i * 30f, 360f, 14f), Paint.of(Col.withA(x.c("#f4f7f8"), 0.9f)))
                    g.line(-W, -1700f, W, -1700f, x.p("#9aa4ae"), 8f)
                    g.fill(VPath().moveTo(600f, -1690f).lineTo(860f, -1690f).lineTo(880f, -60f).lineTo(620f, -60f).close(), x.p("#a7d0e6"))
                    for (i in 0..5) g.line(620f + i * 45f, -1690f, 630f + i * 48f, -60f, Paint.of(Col.darker(x.c("#a7d0e6"), 0.1f)), 4f)
                    lampGlow(g, x, -100f, -1900f, 900f, "#e8f6ff", 0.3f)
                }),
                furniture = { _ -> listOf(Placed("cama_hospital", 140f), Placed("monitor_cardiaco", -300f), Placed("suero", 470f)) }),
            SetDef("aula", "aula / oficina", true,
                mapOf("escritorio" to (-200f to 180f), "centro" to (60f to 0f), "izquierda" to (-380f to 0f), "derecha" to (300f to 0f)),
                listOf(SetLayer(1f) { g, x ->
                    room(g, x, "#f3ead8", "#faf5ea", "#a8734a")
                    place(g, x, "pizarra", 200f, -1050f, 1.15f)
                    place(g, x, "reloj_pared", -380f, -1350f)
                }),
                furniture = { _ -> listOf(Placed("escritorio", -200f), Placed("silla", -260f), Placed("estanteria", 560f), Placed("planta", -580f)) }),
            SetDef("calle", "calle", false,
                mapOf("centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f), "acera" to (-100f to 0f)),
                listOf(
                    SetLayer(0.12f) { g, x -> sky(g, x); clouds(g, x, -1700f) },
                    SetLayer(0.4f) { g, x -> for (i in -6..6) building(g, x, i * 330f, 300f, 1400f + (i * 137 % 500), if (x.night) "#2c3358" else "#9fb1c9", 100 + i, x.night) },
                    SetLayer(0.75f) { g, x -> for (i in -4..4) building(g, x, i * 460f - 200f, 420f, 1100f + (i * 211 % 400), listOf("#d97b5f", "#e9c46a", "#7fb8a8", "#c98bb9")[(i + 8) % 4], 200 + i, x.night) },
                    SetLayer(1f) { g, x ->
                        g.fillRect(-W, -20f, 2 * W, 260f, x.p("#c9c3b8"))
                        for (i in -12..12) g.line(i * 140f, -20f, i * 140f + 30f, 240f, Paint.of(Col.darker(x.c("#c9c3b8"), 0.1f)), 3f)
                        g.fillRect(-W, 240f, 2 * W, 700f, x.p("#4a4e57"))
                        for (i in -6..6) g.fillRect(i * 320f, 520f, 160f, 22f, x.p("#f2f2f2"))
                    }),
                furniture = { x -> listOf(Placed("farola", -520f, on = x.night || x.time == "tarde"), Placed("farola", 620f, on = x.night || x.time == "tarde"), Placed("auto", 260f, 420f, 1.1f), Placed("arbusto", -760f)) }),
            SetDef("ciudad", "ciudad", false,
                mapOf("centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
                listOf(
                    SetLayer(0.08f) { g, x -> sky(g, x); if (x.night) place(g, x, "luna", 300f, -1500f, 1.4f) else clouds(g, x, -1600f) },
                    SetLayer(0.3f) { g, x -> for (i in -8..8) building(g, x, i * 240f, 230f, 1700f + (i * 173 % 700), if (x.night) "#1d2447" else "#7e93b3", 300 + i, x.night) },
                    SetLayer(0.6f) { g, x -> for (i in -6..6) building(g, x, i * 320f - 60f, 290f, 1200f + (i * 97 % 500), if (x.night) "#2b3462" else "#a7b6cc", 400 + i, x.night) },
                    SetLayer(1f) { g, x -> g.fillRect(-W, -20f, 2 * W, 900f, Paint.vertical(-20f, 700f, x.c("#5a5f6b"), x.c("#2a2d34"))) }),
                furniture = { x -> listOf(Placed("farola", -420f, on = x.night), Placed("farola", 520f, on = x.night), Placed("bus", -900f, 380f, 0.9f)) }),
            SetDef("bosque", "bosque", false,
                mapOf("centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f), "claro" to (100f to 0f)),
                listOf(
                    SetLayer(0.08f) { g, x -> sky(g, x); if (x.night) place(g, x, "luna", -260f, -1500f, 1.3f) },
                    SetLayer(0.3f) { g, x -> for (i in -10..10) { g.save(); g.translate(i * 190f, 20f); g.scale(1.6f, 1.9f + (i * 37 % 5) * 0.1f); Props.draw(g, "pino", x.t, Light(Col.mix(x.light.tint, Col.hex(if (x.night) "#202a4a" else "#8fb5a8"), 0.7f))); g.restore() } },
                    SetLayer(0.6f) { g, x -> for (i in -7..7) { g.save(); g.translate(i * 260f + 80f, 10f); g.scale(1.9f, 2.2f); Props.draw(g, if (i % 3 == 0) "arbol" else "pino", x.t, Light(Col.mix(x.light.tint, Col.hex(if (x.night) "#2c3a5e" else "#9cc7a2"), 0.45f))); g.restore() } },
                    SetLayer(1f) { g, x ->
                        g.fillRect(-W, -30f, 2 * W, 900f, Paint.vertical(-30f, 700f, x.c("#5f9a4f"), x.c("#2f5a36")))
                        val r = SeededRandom(77)
                        for (i in 0 until 60) { val gx = r.range(-W, W); val gy = r.range(0f, 600f); g.stroke(VPath().moveTo(gx, gy).quadTo(gx + 6f, gy - 30f, gx + 2f + 6f * sin(x.t + i), gy - 50f), Paint.of(x.c("#3f7a3e")), 5f) }
                    },
                    SetLayer(1.45f) { g, x -> for (i in intArrayOf(-1, 1)) { g.save(); g.translate(i * 760f, 420f); g.scale(2.4f, 2.4f); Props.draw(g, "arbusto", x.t, Light(Col.mix(x.light.tint, Col.BLACK, 0.45f))); g.restore() } }),
                furniture = { _ -> listOf(Placed("roca", 420f, 40f), Placed("arbol", -520f)) }),
            SetDef("parque", "parque", false,
                mapOf("banco" to (-60f to 150f), "centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
                listOf(
                    SetLayer(0.1f) { g, x -> sky(g, x); clouds(g, x, -1500f); if (!x.night) place(g, x, "sol", 380f, -1600f, 1.2f) },
                    SetLayer(0.45f) { g, x -> for (i in -6..6) { g.save(); g.translate(i * 300f, 0f); g.scale(1.5f, 1.5f); Props.draw(g, "arbol", x.t, Light(Col.mix(x.light.tint, Col.hex("#b9d8c0"), 0.4f))); g.restore() } },
                    SetLayer(1f) { g, x ->
                        g.fillRect(-W, -20f, 2 * W, 900f, Paint.vertical(-20f, 700f, x.c("#7cc36a"), x.c("#4f9a4a")))
                        g.fill(VPath().moveTo(-200f, -20f).lineTo(200f, -20f).lineTo(700f, 700f).lineTo(-700f, 700f).close(), x.p("#e6d3a8"))
                    }),
                furniture = { _ -> listOf(Placed("banco", -60f), Placed("flor", -460f, 60f), Placed("flor", -400f, 80f, 0.8f), Placed("farola", 520f, on = false), Placed("arbusto", 700f)) }),
            SetDef("casa_exterior", "casa por fuera", false,
                mapOf("puerta" to (0f to 0f), "centro" to (0f to 0f), "izquierda" to (-420f to 0f), "derecha" to (420f to 0f)),
                listOf(
                    SetLayer(0.1f) { g, x -> sky(g, x); if (x.night) place(g, x, "luna", 360f, -1700f, 1.2f) else clouds(g, x, -1700f) },
                    SetLayer(1f) { g, x ->
                        g.fillRect(-W, -20f, 2 * W, 900f, Paint.vertical(-20f, 700f, x.c("#6fb35e"), x.c("#3f7f41")))
                        g.fill(VPath().rect(-560f, -1050f, 1120f, 1040f), x.p("#e9d2b0"))
                        g.fill(VPath().moveTo(-660f, -1030f).lineTo(0f, -1520f).lineTo(660f, -1030f).close(), x.p("#9b3f36"))
                        for (wx in floatArrayOf(-330f, 330f)) {
                            g.fill(VPath().rect(wx - 110f, -800f, 220f, 220f), Paint.of(if (x.night) Col.hex("#ffd98a") else x.c("#9fd6ff")))
                            g.line(wx, -800f, wx, -580f, x.p("#ffffff"), 10f); g.line(wx - 110f, -690f, wx + 110f, -690f, x.p("#ffffff"), 10f)
                            if (x.night) g.fill(VPath().ellipse(wx, -690f, 260f, 260f), Paint.glow(wx, -690f, 260f, Col.withA(Col.hex("#ffd98a"), 0.3f)))
                        }
                        g.fill(VPath().rect(-W, -150f, 2 * W, 12f), x.p("#ffffff"))
                        for (i in -20..20) g.fill(VPath().moveTo(i * 60f - 14f, -10f).lineTo(i * 60f - 14f, -170f).lineTo(i * 60f, -190f).lineTo(i * 60f + 14f, -170f).lineTo(i * 60f + 14f, -10f).close(), x.p("#ffffff"))
                    }),
                furniture = { _ -> listOf(Placed("puerta", 0f, -10f), Placed("arbol", -800f), Placed("arbusto", 420f)) }),
            SetDef("pasillo", "pasillo oscuro", true,
                mapOf("centro" to (0f to 0f), "izquierda" to (-300f to 0f), "derecha" to (300f to 0f), "fondo" to (0f to -40f)),
                listOf(SetLayer(1f) { g, x ->
                    val wall = x.c("#958d80")
                    g.fillRect(-W, -2400f, 2 * W, 3400f, Paint.of(Col.darker(wall, 0.55f)))
                    // perspectiva de un punto
                    val vx = 0f; val vy = -760f
                    g.fill(VPath().moveTo(-W, -2400f).lineTo(vx - 150f, vy - 260f).lineTo(vx - 150f, vy + 160f).lineTo(-W, 900f).close(), Paint.Linear(-W, 0f, vx - 150f, 0f, intArrayOf(wall, Col.darker(wall, 0.7f)), floatArrayOf(0f, 1f)))
                    g.fill(VPath().moveTo(W, -2400f).lineTo(vx + 150f, vy - 260f).lineTo(vx + 150f, vy + 160f).lineTo(W, 900f).close(), Paint.Linear(W, 0f, vx + 150f, 0f, intArrayOf(Col.darker(wall, 0.1f), Col.darker(wall, 0.75f)), floatArrayOf(0f, 1f)))
                    g.fill(VPath().moveTo(-W, 900f).lineTo(vx - 150f, vy + 160f).lineTo(vx + 150f, vy + 160f).lineTo(W, 900f).close(), Paint.vertical(vy + 160f, 900f, Col.darker(x.c("#5a4636"), 0.7f), x.c("#5a4636")))
                    g.fill(VPath().rect(vx - 150f, vy - 260f, 300f, 420f), Paint.of(Col.darker(wall, 0.85f)))
                    g.fill(VPath().rect(vx - 70f, vy - 150f, 140f, 310f), Paint.of(Col.hex("#120c0a")))
                    // puertas laterales en perspectiva
                    for (s in intArrayOf(-1, 1)) for (k in 0..1) {
                        val x0 = s * (900f - k * 420f); val x1 = s * (650f - k * 300f)
                        val y0t = -1500f + k * 380f; val y1t = -1260f + k * 270f
                        g.fill(VPath().moveTo(x0, y0t).lineTo(x1, y1t).lineTo(x1, 260f - k * 300f).lineTo(x0, 540f - k * 340f).close(), Paint.of(Col.darker(x.c("#5a3e2b"), 0.3f + k * 0.2f)))
                    }
                    // lámpara de techo parpadeante
                    val fl = flicker(x.t, x.seed)
                    g.fill(VPath().roundRect(-90f, -1700f, 180f, 30f, 10f), x.p("#cfcfcf"))
                    g.fill(VPath().moveTo(-90f, -1680f).lineTo(90f, -1680f).lineTo(520f, 700f).lineTo(-520f, 700f).close(),
                        Paint.Linear(0f, -1680f, 0f, 700f, intArrayOf(Col.withA(Col.hex("#e8f0ff"), 0.30f * fl), Col.withA(Col.hex("#e8f0ff"), 0f)), floatArrayOf(0f, 1f)))
                }),
                furniture = { _ -> emptyList() }),
            SetDef("estudio", "fondo neutro para explicaciones", true,
                mapOf("centro" to (0f to 0f), "izquierda" to (-320f to 0f), "derecha" to (320f to 0f)),
                listOf(SetLayer(0.6f) { g, x ->
                    g.fillRect(-W * 1.5f, -2600f, 3 * W, 3800f, Paint.Radial(0f, -900f, 1700f, intArrayOf(x.c("#3c6fd8"), x.c("#20336e"), x.c("#121b3d")), floatArrayOf(0f, 0.6f, 1f)))
                    val r = SeededRandom(x.seed.toLong() + 5)
                    for (i in 0 until 14) {
                        val px = r.range(-1300f, 1300f); val py = r.range(-2200f, 200f) + 30f * sin(x.t * 0.6f + i)
                        g.fillCircle(px, py, r.range(30f, 110f), Paint.of(Col.withA(Col.WHITE, r.range(0.04f, 0.1f))))
                    }
                }, SetLayer(1f) { g, x -> g.fillEllipse(0f, 40f, 700f, 120f, Paint.glow(0f, 40f, 700f, Col.withA(x.c("#9fc4ff"), 0.35f))) })),
            SetDef("espacio", "espacio", false,
                mapOf("centro" to (0f to 0f), "izquierda" to (-320f to 0f), "derecha" to (320f to 0f)),
                listOf(SetLayer(0.15f) { g, x ->
                    g.fillRect(-W * 1.5f, -2800f, 3 * W, 4000f, Paint.Radial(400f, -1200f, 2000f, intArrayOf(Col.hex("#2a1f5c"), Col.hex("#0b0f2a"), Col.hex("#03050f")), floatArrayOf(0f, 0.5f, 1f)))
                    val r = SeededRandom(x.seed.toLong() + 3)
                    for (i in 0 until 160) g.fillCircle(r.range(-W * 1.4f, W * 1.4f), r.range(-2700f, 1100f), r.range(1.5f, 4.5f), Paint.of(Col.withA(Col.WHITE, 0.5f + 0.5f * sin(x.t * 2f + i))))
                }, SetLayer(0.5f) { g, _ ->
                    g.fill(VPath().ellipse(-380f, -500f, 520f, 520f), Paint.Radial(-520f, -680f, 700f, intArrayOf(Col.hex("#7fd3ff"), Col.hex("#2a6fd1"), Col.hex("#0b2252")), floatArrayOf(0f, 0.6f, 1f)))
                }), furniture = { _ -> emptyList() }),
        ).associateBy { it.id }
    }

    /** Intensidad de una lámpara que falla: 1 casi siempre, apagones breves deterministas. */
    fun flicker(t: Float, seed: Int): Float {
        val k = (t * 8f).toInt()
        val r = SeededRandom(seed.toLong() * 131 + k)
        val v = r.nextFloat()
        return when { v < 0.08f -> 0.1f; v < 0.16f -> 0.55f; else -> 0.9f + 0.1f * sin(t * 50f) }
    }
}
