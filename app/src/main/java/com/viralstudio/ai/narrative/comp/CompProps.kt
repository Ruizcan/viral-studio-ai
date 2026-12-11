package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.Light
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Objetos nuevos del motor de composición (vectoriales, originales). Mismas convenciones que
 * [Props]: origen en la base, unidades del mundo (un adulto mide ~720).
 */
object CompProps {
    val ALL: Map<String, String> = linkedMapOf(
        "reloj_pulsera" to "reloj de pulsera (se dibuja en la muñeca)",
        "reloj_analogico" to "reloj analógico grande (esfera con agujas; v = hora decimal)",
        "pajaro" to "pájaro en vuelo (aleteo)",
        "paloma" to "paloma caminando",
        "lupa_mano" to "lupa de mano de investigador",
        "portapapeles" to "portapapeles con notas",
        "telefono_mesa" to "teléfono boca arriba sobre una mesa (pantalla apagada)",
        "poste_fila" to "poste de fila con cinta",
        "asiento_bus" to "asiento de autobús",
        "barra_bus" to "barra vertical de autobús",
        "binoculares" to "binoculares",
        "arbusto_grande" to "arbusto grande y frondoso",
        "cartel_caja" to "cartel de ventanilla",
        "pantalla_turno" to "pantalla de turnos",
        "maceta_alta" to "planta alta de interior",
        "huella" to "huellas en el suelo",
    )

    fun has(id: String) = id in ALL

    /** Dibuja un objeto del catálogo combinado ([CompProps] o [Props]). */
    fun draw(g: Gfx, id: String, t: Float, l: Light, on: Boolean = true, v: Float = 1f) {
        if (id !in ALL) { Props.draw(g, id, t, l, on, v); return }
        fun c(h: String) = l.lit(Col.hex(h))
        fun p(h: String) = Paint.of(c(h))
        when (id) {
            "reloj_pulsera" -> {
                g.fill(VPath().roundRect(-14f, -30f, 28f, 60f, 8f), p("#3b2a1f"))
                g.fillCircle(0f, 0f, 22f, p("#c9a24a"))
                g.fillCircle(0f, 0f, 17f, Paint.of(c("#fbf7ec")))
                g.line(0f, 0f, 0f, -12f, Paint.of(Col.hex("#222222")), 3f)
                g.line(0f, 0f, 9f, 3f, Paint.of(Col.hex("#222222")), 3f)
            }
            "reloj_analogico" -> {
                val r = 160f
                g.fill(VPath().roundRect(-70f, -r - 160f, 140f, 2 * r + 320f, 30f), p("#3b2a1f"))
                g.fillCircle(0f, 0f, r + 22f, Paint.Radial(-40f, -50f, r * 1.6f, intArrayOf(c("#f3d27a"), c("#c9a24a"), c("#8a6a26")), floatArrayOf(0f, 0.6f, 1f)))
                g.fillCircle(0f, 0f, r, Paint.Radial(-30f, -40f, r * 1.4f, intArrayOf(c("#ffffff"), c("#f4efe2")), floatArrayOf(0f, 1f)))
                for (k in 0 until 12) {
                    val a = k * PI.toFloat() / 6f
                    val r0 = if (k % 3 == 0) r * 0.78f else r * 0.84f
                    g.line(sin(a) * r0, -cos(a) * r0, sin(a) * r * 0.93f, -cos(a) * r * 0.93f, Paint.of(Col.hex("#2a2a2a")), if (k % 3 == 0) 9f else 5f)
                }
                val h = v % 12f
                val ha = h / 12f * 2f * PI.toFloat(); val ma = (h % 1f) * 2f * PI.toFloat()
                g.line(0f, 0f, sin(ha) * r * 0.5f, -cos(ha) * r * 0.5f, Paint.of(Col.hex("#1d1d1d")), 13f)
                g.line(0f, 0f, sin(ma) * r * 0.78f, -cos(ma) * r * 0.78f, Paint.of(Col.hex("#1d1d1d")), 8f)
                val sa = t * 2f * PI.toFloat() / 60f * 6f
                g.line(0f, 0f, sin(sa) * r * 0.82f, -cos(sa) * r * 0.82f, Paint.of(Col.hex("#c0392b")), 3f)
                g.fillCircle(0f, 0f, 12f, Paint.of(Col.hex("#1d1d1d")))
                // reflejo del cristal
                g.fill(VPath().moveTo(-r * 0.7f, -r * 0.3f).quadTo(-r * 0.3f, -r * 0.95f, r * 0.35f, -r * 0.75f).quadTo(-r * 0.2f, -r * 0.6f, -r * 0.7f, -r * 0.3f).close(), Paint.of(Col.withA(Col.WHITE, 0.45f)))
            }
            "pajaro" -> {
                val flap = sin(t * 14f + v * 3f)
                val body = c("#2e3440")
                g.fillEllipse(0f, 0f, 26f, 12f, Paint.of(body))
                g.fillCircle(24f, -6f, 9f, Paint.of(body))
                g.fill(VPath().moveTo(32f, -7f).lineTo(44f, -4f).lineTo(32f, -2f).close(), p("#e0a030"))
                val wy = -40f * flap
                g.fill(VPath().moveTo(-6f, -4f).quadTo(-20f, wy - 10f, -46f, wy).quadTo(-18f, wy * 0.3f, 10f, -2f).close(), Paint.of(Col.darker(body, 0.1f)))
                g.fill(VPath().moveTo(-24f, 0f).lineTo(-46f, -8f).lineTo(-44f, 8f).close(), Paint.of(body))
            }
            "paloma" -> {
                val step = sin(t * 9f + v)
                val gray = c("#8d939e")
                g.line(-4f, -18f, -8f + 6f * step, 0f, p("#d0605a"), 4f); g.line(6f, -18f, 8f - 6f * step, 0f, p("#d0605a"), 4f)
                g.fillEllipse(0f, -40f, 40f, 24f, Paint.of(gray))
                g.fillEllipse(-14f, -44f, 26f, 15f, Paint.of(Col.darker(gray, 0.12f)))
                val bob = 4f * step
                g.fillCircle(30f + bob, -66f, 15f, Paint.of(Col.darker(gray, 0.05f)))
                g.fill(VPath().ellipse(24f + bob, -54f, 12f, 8f), Paint.of(c("#6aa88a")))
                g.fillCircle(35f + bob, -69f, 3f, Paint.of(Col.hex("#ff8a3d")))
                g.fill(VPath().moveTo(44f + bob, -66f).lineTo(54f + bob, -62f).lineTo(44f + bob, -60f).close(), p("#4a4a4a"))
            }
            "lupa_mano" -> {
                g.line(0f, 0f, 0f, 90f, p("#5a3a22"), 26f)
                g.stroke(VPath().ellipse(0f, -70f, 70f, 70f), p("#2f343d"), 18f)
                g.fillCircle(0f, -70f, 62f, Paint.of(Col.withA(c("#cfeaff"), 0.28f)))
                g.fill(VPath().ellipse(-22f, -92f, 18f, 10f), Paint.of(Col.withA(Col.WHITE, 0.6f)))
            }
            "portapapeles" -> {
                g.fill(VPath().roundRect(-60f, -90f, 120f, 170f, 10f), p("#a8743e"))
                g.fill(VPath().roundRect(-50f, -78f, 100f, 148f, 4f), p("#ffffff"))
                for (k in 0..4) g.line(-38f, -56f + k * 24f, 30f - (k % 2) * 20f, -56f + k * 24f, Paint.of(Col.hex("#8b95a5")), 5f)
                g.fill(VPath().roundRect(-24f, -100f, 48f, 22f, 6f), p("#9aa4ae"))
            }
            "telefono_mesa" -> {
                g.fill(VPath().roundRect(-60f, -110f, 120f, 220f, 20f), Paint.of(Col.hex("#16181d")))
                g.fill(VPath().roundRect(-52f, -100f, 104f, 200f, 14f), Paint.of(Col.hex(if (on) "#1f2a3a" else "#0d0f13")))
                g.fill(VPath().ellipse(-20f, -60f, 30f, 14f), Paint.of(Col.withA(Col.WHITE, 0.08f)))
            }
            "poste_fila" -> {
                g.fillEllipse(0f, 0f, 46f, 10f, p("#2b2f36"))
                g.fill(VPath().roundRect(-9f, -360f, 18f, 360f, 6f), Paint.Linear(-9f, 0f, 9f, 0f, intArrayOf(c("#d9dde3"), c("#8a9099")), floatArrayOf(0f, 1f)))
                g.fillCircle(0f, -366f, 16f, p("#c9ced6"))
            }
            "asiento_bus" -> {
                g.fill(VPath().roundRect(-110f, -560f, 70f, 420f, 24f), p("#2d5d8a"))
                g.fill(VPath().roundRect(-115f, -210f, 230f, 70f, 22f), p("#2d5d8a"))
                for (k in 0..4) g.line(-100f, -520f + k * 70f, -50f, -520f + k * 70f, Paint.of(Col.withA(Col.hex("#ffd36e"), 0.5f)), 6f)
                g.fill(VPath().rect(-12f, -140f, 24f, 140f), p("#6b7380"))
                g.fill(VPath().roundRect(-80f, -14f, 160f, 14f, 6f), p("#4a5059"))
                g.fill(VPath().roundRect(-118f, -600f, 40f, 60f, 14f), p("#c9ced6"))
            }
            "barra_bus" -> g.fill(VPath().roundRect(-10f, -1600f, 20f, 1600f, 8f), Paint.Linear(-10f, 0f, 10f, 0f, intArrayOf(c("#f6d33c"), c("#c79e19")), floatArrayOf(0f, 1f)))
            "binoculares" -> {
                for (x in floatArrayOf(-28f, 28f)) { g.fill(VPath().roundRect(x - 22f, -90f, 44f, 90f, 14f), p("#2a2e35")); g.fillCircle(x, -90f, 20f, p("#6aa3d9")) }
                g.fill(VPath().rect(-10f, -70f, 20f, 30f), p("#3a3f48"))
            }
            "arbusto_grande" -> {
                val r = com.viralstudio.ai.core.timeline.SeededRandom(91L + v.toLong())
                for (k in 0 until 12) {
                    val bx = r.range(-260f, 260f); val by = r.range(-360f, -60f); val br = r.range(90f, 170f)
                    val sway = 6f * sin(t * 1.3f + k)
                    g.fillCircle(bx + sway, by, br, Paint.Radial(bx + sway - br * 0.3f, by - br * 0.4f, br * 1.3f, intArrayOf(c("#6fae58"), c("#3e7a3a"), c("#2b5a2b")), floatArrayOf(0f, 0.6f, 1f)))
                }
            }
            "cartel_caja" -> {
                g.fill(VPath().roundRect(-170f, -70f, 340f, 120f, 10f), p("#1f4e79"))
                g.text("CAJA " + v.toInt().coerceAtLeast(1), 0f, 18f, TextStyle(64f, c("#ffffff"), bold = true, align = 0.5f))
            }
            "pantalla_turno" -> {
                g.fill(VPath().roundRect(-180f, -110f, 360f, 220f, 14f), p("#15181d"))
                g.text("TURNO", 0f, -40f, TextStyle(44f, Col.hex("#9aa4ae"), bold = true, align = 0.5f))
                g.text("A" + (40 + v.toInt()).toString(), 0f, 60f, TextStyle(96f, Col.hex("#ff5a4a"), bold = true, align = 0.5f))
            }
            "maceta_alta" -> {
                g.fill(VPath().moveTo(-60f, -150f).lineTo(60f, -150f).lineTo(44f, 0f).lineTo(-44f, 0f).close(), p("#d4d0c6"))
                for (k in 0 until 9) {
                    val a = -1.2f + k * 0.3f
                    g.fill(VPath().moveTo(0f, -150f).quadTo(sin(a) * 160f, -320f - abs(cos(a)) * 140f, sin(a) * 240f, -260f - k % 3 * 40f).quadTo(sin(a) * 120f, -220f, 0f, -150f).close(), p(if (k % 2 == 0) "#4f8f4a" else "#3d7a3a"))
                }
            }
            "huella" -> for (k in 0..3) g.fillEllipse(k * 70f, (k % 2) * 30f, 18f, 10f, Paint.of(Col.withA(Col.BLACK, 0.2f)))
        }
    }
}
