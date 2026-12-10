package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.narrative.Light
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.SetCtx
import com.viralstudio.ai.narrative.Sets
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.floor
import kotlin.math.sin

/** Contexto de dibujo de un escenario de composición. */
class StageCtx(val t: Float, val time: String, val light: Light, val seed: Int, val scroll: Float) {
    fun c(h: String) = light.lit(Col.hex(h))
    fun p(h: String) = Paint.of(c(h))
    val night get() = time == "noche"
    fun set() = SetCtx(t, time, light, seed, night || time == "tarde")
}

class StageLayer(val depth: Float, val draw: (Gfx, StageCtx) -> Unit)

/**
 * Escenario combinable: capas con profundidad (paralaje) + lugares con nombre.
 * Los decorados del motor narrativo ([Sets]) también son escenarios; aquí se añaden los que
 * pide la dirección audiovisual (interior de bus, fila de banco, vista cenital…).
 */
class StageDef(
    val id: String,
    val label: String,
    val interior: Boolean,
    /** Lugares: x y altura de la superficie (asiento) en unidades del mundo. */
    val spots: Map<String, Pair<Float, Float>>,
    val layers: List<StageLayer>,
    /** Escenario dibujado desde arriba (los actores se dibujan acostados de frente). */
    val topDown: Boolean = false,
)

object Stages {
    private const val W = 1900f

    private val custom: Map<String, StageDef> by lazy { listOf(busInterior(), bancoFila(), dormitorioCenital(), parqueArbustos(), estudio()).associateBy { it.id } }

    fun of(id: String): StageDef? = custom[id] ?: Sets.ALL[id]?.let { s ->
        StageDef(s.id, s.label, s.interior, s.spots,
            s.layers.map { l -> StageLayer(l.depth) { g, x -> l.draw(g, x.set()) } } +
                StageLayer(1f) { g, x -> for (pl in s.furniture(x.set())) { g.save(); g.translate(pl.x, pl.y); g.scale(pl.scale, pl.scale); Props.draw(g, pl.prop, x.t, x.light, pl.on ?: (x.night || x.time == "tarde"), pl.v); g.restore() } })
    }

    val IDS: List<String> get() = custom.keys.toList() + Sets.ALL.keys

    fun label(id: String) = of(id)?.label ?: id

    // ------------------------------------------------------------------------------------------
    private fun sky(g: Gfx, x: StageCtx, top: Float, bottom: Float, x0: Float = -W * 1.6f, w: Float = W * 3.2f) {
        val (a, b) = when (x.time) { "tarde" -> "#5b4a8c" to "#ffb07a"; "noche" -> "#060a1e" to "#26305e"; else -> "#6db9ef" to "#e3f4ff" }
        g.fillRect(x0, top, w, bottom - top, Paint.vertical(top, bottom, Col.hex(a), Col.hex(b)))
    }

    /** Paisaje que pasa por una ventana: cielo, colinas, árboles y postes a velocidades distintas. */
    private fun movingLandscape(g: Gfx, x: StageCtx, wx: Float, wy: Float, ww: Float, wh: Float) {
        g.save(); g.clipPath(VPath().roundRect(wx, wy, ww, wh, 26f))
        sky(g, x, wy, wy + wh, wx, ww)
        val d = x.scroll * x.t
        // nubes lentas
        for (k in -1..3) { val cx = wx + ((k * 520f - d * 0.04f) % 1560f + 1560f) % 1560f - 300f; g.fillEllipse(cx, wy + wh * 0.22f, 120f, 34f, Paint.of(Col.withA(Col.WHITE, 0.8f))) }
        // colinas lejanas
        val hy = wy + wh * 0.62f
        val hills = VPath().moveTo(wx - 10f, wy + wh)
        var px = wx - 10f
        while (px <= wx + ww + 20f) { hills.lineTo(px, hy - 60f * (0.5f + 0.5f * sin((px + d * 0.12f) * 0.006f)) - 30f * sin((px + d * 0.12f) * 0.017f)); px += 24f }
        hills.lineTo(wx + ww + 20f, wy + wh).close()
        g.fill(hills, x.p("#86b27a"))
        // árboles medios
        val period = 230f
        val off = (d * 0.45f) % period
        var tx = wx - period - off
        var k = floor((d * 0.45f) / period).toInt()
        while (tx < wx + ww + period) {
            val r = 50f + ((k * 37) and 31)
            g.fill(VPath().rect(tx + 120f - 8f, hy + 20f, 16f, 70f), x.p("#6b4a32"))
            g.fillCircle(tx + 120f, hy + 10f, r, x.p(if (k % 2 == 0) "#4f8f4a" else "#3f7f41"))
            tx += period; k++
        }
        // suelo y postes rápidos (efecto de velocidad)
        g.fillRect(wx, hy + 80f, ww, wh, x.p("#9aa06a"))
        val pp = 640f; val po = (d * 1.6f) % pp
        var qx = wx - po
        while (qx < wx + ww + pp) { g.fill(VPath().rect(qx, wy + 40f, 22f, wh), Paint.of(Col.withA(x.c("#4a4e57"), 0.85f))); qx += pp }
        g.restore()
    }

    private fun busInterior() = StageDef(
        "bus_interior", "interior de autobús", true,
        linkedMapOf("asiento1" to (-720f to 190f), "asiento2" to (-360f to 190f), "asiento3" to (0f to 190f), "asiento4" to (360f to 190f), "asiento5" to (720f to 190f),
            "pasillo" to (0f to 0f), "centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
        listOf(
            StageLayer(1f) { g, x ->
                // pared del bus
                g.fillRect(-W, -2300f, 2 * W, 2300f, Paint.vertical(-2300f, 0f, x.c("#d6dbe2"), x.c("#b7bec8")))
                g.fillRect(-W, -1650f, 2 * W, 60f, x.p("#9aa3ae"))
                for (i in -3..2) movingLandscape(g, x, i * 360f + 30f, -1520f, 300f, 520f)
                for (i in -3..2) g.stroke(VPath().roundRect(i * 360f + 30f, -1520f, 300f, 520f, 26f), x.p("#6d7682"), 16f)
                // franja y zócalo
                g.fillRect(-W, -980f, 2 * W, 40f, x.p("#2d5d8a"))
                g.fillRect(-W, -600f, 2 * W, 600f, x.p("#a9b1bc"))
                // pasamanos superior
                g.fillRect(-W, -1760f, 2 * W, 22f, Paint.Linear(0f, -1760f, 0f, -1738f, intArrayOf(x.c("#f6d33c"), x.c("#c79e19")), floatArrayOf(0f, 1f)))
                for (i in -5..5) { g.line(i * 300f, -1740f, i * 300f, -1660f, x.p("#9aa3ae"), 6f); g.stroke(VPath().ellipse(i * 300f, -1630f, 22f, 30f), x.p("#2b2f36"), 8f) }
                // suelo
                g.fillRect(-W, 0f, 2 * W, 900f, Paint.vertical(0f, 700f, x.c("#4b4f57"), x.c("#2e3137")))
                for (i in -14..14) g.line(i * 140f, 0f, i * 260f, 700f, Paint.of(Col.withA(Col.BLACK, 0.18f)), 3f)
                // asientos
                for (sx in floatArrayOf(-720f, -360f, 0f, 360f, 720f)) { g.save(); g.translate(sx + 30f, 0f); CompProps.draw(g, "asiento_bus", x.t, x.light); g.restore() }
                for (bx in floatArrayOf(-540f, 180f, 900f)) { g.save(); g.translate(bx, 0f); CompProps.draw(g, "barra_bus", x.t, x.light); g.restore() }
            },
        ),
    )

    private fun bancoFila() = StageDef(
        "banco_fila", "fila de banco", true,
        linkedMapOf("fila1" to (520f to 0f), "fila2" to (260f to 0f), "fila3" to (0f to 0f), "fila4" to (-260f to 0f), "fila5" to (-520f to 0f), "fila6" to (-780f to 0f),
            "ventanilla" to (980f to 0f), "centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
        listOf(
            StageLayer(0.7f) { g, x ->
                g.fillRect(-W * 1.4f, -2600f, W * 2.8f, 2700f, Paint.vertical(-2600f, 0f, x.c("#e9e4da"), x.c("#d8d1c4")))
                for (i in -8..8) g.fillRect(i * 420f, -2600f, 8f, 2600f, Paint.of(Col.withA(x.c("#bfb6a6"), 0.7f)))
                g.fillRect(-W * 1.4f, -1500f, W * 2.8f, 18f, x.p("#bfb6a6"))
                g.text("BANCO", -300f, -1720f, TextStyle(150f, x.c("#7a6f60"), bold = true, align = 0.5f))
                g.save(); g.translate(450f, -1650f); g.scale(1.4f, 1.4f); CompProps.draw(g, "pantalla_turno", x.t, x.light, v = 2f); g.restore()
                g.save(); g.translate(-1000f, 0f); g.scale(1.4f, 1.4f); CompProps.draw(g, "maceta_alta", x.t, x.light); g.restore()
            },
            StageLayer(1f) { g, x ->
                // ventanillas al fondo a la derecha
                g.fill(VPath().rect(820f, -980f, 900f, 980f), x.p("#8a7356"))
                g.fill(VPath().rect(800f, -1000f, 940f, 40f), x.p("#6b583f"))
                g.fill(VPath().rect(840f, -1500f, 860f, 500f), Paint.of(Col.withA(x.c("#cfe6f2"), 0.55f)))
                for (k in 0..2) g.line(840f + k * 430f, -1500f, 840f + k * 430f, -1000f, x.p("#6b583f"), 14f)
                g.save(); g.translate(1060f, -1560f); CompProps.draw(g, "cartel_caja", x.t, x.light, v = 1f); g.restore()
                // suelo de baldosas
                g.fillRect(-W, 0f, 2 * W, 900f, Paint.vertical(0f, 700f, x.c("#cfc8bb"), x.c("#a89f90")))
                for (i in -12..12) g.line(i * 220f, 0f, i * 420f, 700f, Paint.of(Col.withA(Col.BLACK, 0.12f)), 3f)
                for (j in 1..4) g.line(-W, j * 160f, W, j * 160f, Paint.of(Col.withA(Col.BLACK, 0.1f)), 3f)
                // postes y cinta de la fila (por detrás de las personas)
                val posts = floatArrayOf(-1000f, -650f, -390f, -130f, 130f, 390f, 650f)
                for (k in 0 until posts.size - 1) {
                    val a = posts[k]; val b = posts[k + 1]
                    g.stroke(VPath().moveTo(a, -330f).quadTo((a + b) / 2, -290f, b, -330f), x.p("#b3262d"), 14f)
                }
                for (px in posts) { g.save(); g.translate(px, 40f); CompProps.draw(g, "poste_fila", x.t, x.light); g.restore() }
            },
        ),
    )

    private fun dormitorioCenital() = StageDef(
        "dormitorio_cenital", "dormitorio visto desde arriba", true,
        linkedMapOf("cama" to (0f to 0f), "centro" to (0f to 0f), "mesita" to (-430f to 0f)),
        listOf(
            StageLayer(1f) { g, x ->
                // suelo de madera visto desde arriba (centro del encuadre en y = -760)
                g.fillRect(-W, -2400f, 2 * W, 3400f, x.p("#a8774f"))
                for (i in -20..20) g.fillRect(i * 120f, -2400f, 4f, 3400f, Paint.of(Col.withA(Col.BLACK, 0.12f)))
                for (i in -20..20) for (j in -12..6) if ((i + j * 3) % 5 == 0) g.fillRect(i * 120f, j * 220f, 120f, 4f, Paint.of(Col.withA(Col.BLACK, 0.1f)))
                // alfombra
                g.fill(VPath().roundRect(-520f, -360f, 1040f, 440f, 30f), x.p("#6f7fa8"))
                g.stroke(VPath().roundRect(-490f, -330f, 980f, 380f, 24f), x.p("#e9e2d0"), 8f)
                // luz de la ventana (franja cálida en diagonal)
                g.fill(VPath().moveTo(-W, -2000f).lineTo(-200f, -2000f).lineTo(900f, 200f).lineTo(-W, 200f).close(), Paint.of(Col.withA(Col.hex("#fff1c9"), 0.16f)))
                // cama: marco, colchón, almohada (la cabecera arriba)
                g.fill(VPath().roundRect(-330f, -1560f, 660f, 1180f, 24f), x.p("#6b4a32"))
                g.fill(VPath().roundRect(-300f, -1530f, 600f, 1120f, 30f), x.p("#f4f1ea"))
                g.fill(VPath().roundRect(-230f, -1500f, 460f, 200f, 70f), Paint.Radial(0f, -1420f, 300f, intArrayOf(x.c("#ffffff"), x.c("#e6e2d8")), floatArrayOf(0f, 1f)))
                // mesita de noche con el teléfono
                g.fill(VPath().roundRect(-560f, -1560f, 200f, 220f, 14f), x.p("#8a5f3e"))
                g.save(); g.translate(-460f, -1440f); g.rotate(-12f); g.scale(0.7f, 0.7f); CompProps.draw(g, "telefono_mesa", x.t, x.light, on = false); g.restore()
                // zapatillas
                for (k in 0..1) g.fill(VPath().roundRect(380f + k * 70f, -500f, 54f, 120f, 26f), x.p("#c4524a"))
            },
        ),
        topDown = true,
    )

    /** Parque con arbustos densos: para observar sin ser visto. */
    private fun parqueArbustos(): StageDef {
        val base = Sets.ALL.getValue("parque")
        return StageDef("parque_arbustos", "parque con arbustos", false, base.spots + mapOf("arbustos" to (-700f to 0f)),
            base.layers.map { l -> StageLayer(l.depth) { g, x -> l.draw(g, x.set()) } } + listOf(
                StageLayer(1f) { g, x ->
                    for (pl in base.furniture(x.set())) { g.save(); g.translate(pl.x, pl.y); g.scale(pl.scale, pl.scale); Props.draw(g, pl.prop, x.t, x.light, pl.on ?: false, pl.v); g.restore() }
                    for ((k, bx) in floatArrayOf(-900f, 760f, 1250f).withIndex()) { g.save(); g.translate(bx, 30f); g.scale(1.3f, 1.3f); CompProps.draw(g, "arbusto_grande", x.t, x.light, v = k.toFloat()); g.restore() }
                },
            ))
    }

    /** Fondo de estudio neutro (explicaciones, comparaciones, objetos personificados). */
    private fun estudio() = StageDef("estudio", "estudio neutro", true, linkedMapOf("centro" to (0f to 0f), "izquierda" to (-380f to 0f), "derecha" to (380f to 0f)),
        listOf(StageLayer(1f) { g, x ->
            g.fillRect(-W, -2600f, 2 * W, 3600f, Paint.Radial(0f, -900f, 2000f, intArrayOf(x.c("#3a4150"), x.c("#1a1d24")), floatArrayOf(0f, 1f)))
            g.fillEllipse(0f, 40f, 900f, 90f, Paint.of(Col.withA(Col.BLACK, 0.35f)))
        }))

    /** Semilla para variaciones deterministas. */
    internal fun rnd(seed: Int) = SeededRandom(seed.toLong())
}
