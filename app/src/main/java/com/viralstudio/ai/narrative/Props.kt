package com.viralstudio.ai.narrative

import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Objetos vectoriales reutilizables: muebles, objetos cotidianos, vehículos, naturaleza e
 * iconos explicativos. Coordenadas locales: origen en la base (centro, sobre el suelo),
 * unidades del mundo (un adulto mide ~720). Catálogo cerrado: [ALL].
 */
object Props {
    class Info(val category: String, val label: String, val surface: Float = 0f)

    val ALL: Map<String, Info> = linkedMapOf(
        // Muebles
        "cama" to Info("muebles", "cama", 196f), "sofa" to Info("muebles", "sofá", 176f), "silla" to Info("muebles", "silla", 180f),
        "mesa" to Info("muebles", "mesa"), "escritorio" to Info("muebles", "escritorio con ordenador"), "mesita" to Info("muebles", "mesita de noche"),
        "lampara" to Info("muebles", "lámpara de pie"), "estanteria" to Info("muebles", "estantería"), "armario" to Info("muebles", "armario"),
        "cama_hospital" to Info("muebles", "cama de hospital", 214f), "monitor_cardiaco" to Info("muebles", "monitor cardíaco"),
        "suero" to Info("muebles", "soporte de suero"), "television" to Info("muebles", "televisor"), "nevera" to Info("muebles", "nevera"),
        "banco" to Info("muebles", "banco de parque", 150f), "puerta" to Info("muebles", "puerta"), "pizarra" to Info("muebles", "pizarra"),
        // Objetos cotidianos
        "telefono" to Info("objetos", "teléfono móvil"), "taza" to Info("objetos", "taza"), "libro" to Info("objetos", "libro"),
        "laptop" to Info("objetos", "portátil"), "reloj_pared" to Info("objetos", "reloj de pared"), "despertador" to Info("objetos", "despertador"),
        "vela" to Info("objetos", "vela"), "linterna" to Info("objetos", "linterna"), "llave" to Info("objetos", "llave"),
        "cafe" to Info("objetos", "café"), "planta" to Info("objetos", "planta en maceta"), "cuadro" to Info("objetos", "cuadro"),
        "caja" to Info("objetos", "caja de cartón"), "mochila" to Info("objetos", "mochila"), "pastillas" to Info("objetos", "frasco de pastillas"),
        // Vehículos
        "auto" to Info("vehiculos", "automóvil"), "bus" to Info("vehiculos", "autobús"), "bicicleta" to Info("vehiculos", "bicicleta"),
        "ambulancia" to Info("vehiculos", "ambulancia"),
        // Naturaleza
        "arbol" to Info("naturaleza", "árbol"), "pino" to Info("naturaleza", "pino"), "arbusto" to Info("naturaleza", "arbusto"),
        "roca" to Info("naturaleza", "roca"), "flor" to Info("naturaleza", "flor"), "nube" to Info("naturaleza", "nube"),
        "luna" to Info("naturaleza", "luna"), "sol" to Info("naturaleza", "sol"), "farola" to Info("naturaleza", "farola"),
        // Iconos explicativos
        "icono_cerebro" to Info("iconos", "cerebro"), "icono_corazon" to Info("iconos", "corazón"), "bombilla" to Info("iconos", "bombilla"),
        "interrogacion" to Info("iconos", "signo de interrogación"), "exclamacion" to Info("iconos", "signo de exclamación"),
        "calendario" to Info("iconos", "calendario"), "reloj_arena" to Info("iconos", "reloj de arena"), "bateria" to Info("iconos", "batería"),
        "flecha" to Info("iconos", "flecha"), "zzz" to Info("iconos", "zzz de sueño"), "advertencia" to Info("iconos", "señal de advertencia"),
        "check" to Info("iconos", "marca de correcto"), "equis" to Info("iconos", "marca de error"), "lupa" to Info("iconos", "lupa"),
    )

    /** Altura de la superficie (cama, sofá, silla) para sentar o acostar a un personaje. */
    fun surface(id: String) = ALL[id]?.surface ?: 0f

    /**
     * Dibuja [id] con iluminación [l]. [t] = tiempo en segundos (animaciones internas),
     * [on] = encendido (lámparas, pantallas), [v] = valor auxiliar (batería, flecha).
     */
    fun draw(g: Gfx, id: String, t: Float, l: Light, on: Boolean = true, v: Float = 1f) {
        fun c(h: String) = l.lit(Col.hex(h))
        fun p(h: String) = Paint.of(c(h))
        fun shadow(w: Float) = g.fillEllipse(0f, 0f, w, w * 0.08f, Paint.of(Col.withA(Col.BLACK, 0.22f)))
        when (id) {
            "cama" -> {
                shadow(300f)
                g.fill(VPath().roundRect(-280f, -330f, 40f, 330f, 12f), p("#7a4f33"))
                g.fill(VPath().roundRect(-280f, -120f, 560f, 70f, 12f), p("#8d5c3c"))
                g.fill(VPath().roundRect(250f, -200f, 30f, 200f, 10f), p("#7a4f33"))
                g.fill(VPath().roundRect(-250f, -200f, 520f, 90f, 30f), p("#eef1f6"))
                g.fill(VPath().roundRect(-240f, -250f, 120f, 60f, 26f), p("#ffffff"))
                g.fill(VPath().moveTo(-110f, -205f).quadTo(80f, -228f, 275f, -200f).lineTo(275f, -110f).lineTo(-110f, -110f).close(), p("#5b7fd6"))
                g.stroke(VPath().moveTo(-110f, -205f).quadTo(80f, -228f, 275f, -200f), Paint.of(Col.lighter(c("#5b7fd6"), 0.25f)), 8f)
            }
            "cama_hospital" -> {
                shadow(300f)
                val metal = p("#b8c2cc")
                for (x in floatArrayOf(-250f, 240f)) g.fill(VPath().roundRect(x, -260f, 14f, 260f, 6f), metal)
                g.fill(VPath().roundRect(-260f, -140f, 530f, 26f, 10f), metal)
                g.fill(VPath().roundRect(-250f, -220f, 510f, 86f, 22f), p("#e9f3f8"))
                g.fill(VPath().roundRect(-240f, -265f, 110f, 54f, 24f), p("#ffffff"))
                g.fill(VPath().roundRect(-100f, -224f, 360f, 92f, 20f), p("#8fc3e3"))
                for (x in floatArrayOf(-230f, 230f)) g.fillCircle(x, -14f, 14f, p("#4a5560"))
            }
            "sofa" -> {
                shadow(260f)
                g.fill(VPath().roundRect(-250f, -330f, 500f, 190f, 50f), p("#4f8a8b"))
                g.fill(VPath().roundRect(-260f, -190f, 520f, 120f, 36f), p("#5a9a9b"))
                g.fill(VPath().roundRect(-290f, -250f, 70f, 190f, 34f), p("#477f80"))
                g.fill(VPath().roundRect(220f, -250f, 70f, 190f, 34f), p("#477f80"))
                g.line(0f, -186f, 0f, -80f, Paint.of(Col.darker(c("#5a9a9b"), 0.15f)), 4f)
                for (x in floatArrayOf(-230f, 230f)) g.fill(VPath().rect(x - 8f, -70f, 16f, 70f), p("#3a2a1e"))
            }
            "silla" -> {
                shadow(90f)
                val w = p("#9a6b45")
                g.fill(VPath().roundRect(-80f, -190f, 160f, 26f, 8f), w)
                g.fill(VPath().roundRect(-80f, -430f, 22f, 260f, 8f), w)
                g.fill(VPath().roundRect(-90f, -440f, 44f, 120f, 12f), p("#8a5d3b"))
                for (x in floatArrayOf(-74f, 62f)) g.fill(VPath().rect(x, -166f, 14f, 166f), w)
            }
            "mesa", "escritorio" -> {
                shadow(240f)
                val w = p(if (id == "mesa") "#a8734a" else "#6f7d8c")
                g.fill(VPath().roundRect(-230f, -300f, 460f, 26f, 8f), w)
                for (x in floatArrayOf(-210f, 192f)) g.fill(VPath().rect(x, -276f, 18f, 276f), Paint.of(Col.darker(c(if (id == "mesa") "#a8734a" else "#6f7d8c"), 0.15f)))
                if (id == "escritorio") {
                    g.fill(VPath().roundRect(-100f, -520f, 200f, 130f, 10f), p("#2a2f38"))
                    val scr = if (on) Paint.vertical(-510f, -400f, c("#7fd3ff"), c("#3d7bd9")) else p("#1a1e24")
                    g.fill(VPath().roundRect(-90f, -510f, 180f, 110f, 6f), scr)
                    g.fill(VPath().rect(-12f, -390f, 24f, 90f), p("#2a2f38"))
                    g.fill(VPath().roundRect(-110f, -312f, 160f, 14f, 4f), p("#d8dde3"))
                    if (on) g.fill(VPath().ellipse(0f, -455f, 230f, 160f), Paint.glow(0f, -455f, 230f, Col.withA(c("#7fd3ff"), 0.25f)))
                }
            }
            "mesita" -> {
                shadow(80f)
                g.fill(VPath().roundRect(-80f, -170f, 160f, 170f, 10f), p("#8d5c3c"))
                g.fill(VPath().roundRect(-66f, -150f, 132f, 60f, 6f), p("#7a4f33"))
                g.fillCircle(0f, -120f, 7f, p("#d9b061"))
            }
            "lampara" -> {
                shadow(70f)
                g.fill(VPath().rect(-6f, -520f, 12f, 510f), p("#3a3a3a"))
                g.fillEllipse(0f, -8f, 60f, 12f, p("#3a3a3a"))
                if (on) g.fill(VPath().ellipse(0f, -540f, 380f, 380f), Paint.glow(0f, -540f, 380f, Col.withA(Col.hex("#ffd48a"), 0.42f)))
                g.fill(VPath().moveTo(-70f, -500f).lineTo(70f, -500f).lineTo(46f, -610f).lineTo(-46f, -610f).close(),
                    if (on) Paint.of(Col.hex("#ffe7b0")) else p("#e8d6b0"))
            }
            "estanteria" -> {
                shadow(160f)
                g.fill(VPath().roundRect(-150f, -560f, 300f, 560f, 8f), p("#7a4f33"))
                val cols = arrayOf("#d9443a", "#3d6fd1", "#f2c14e", "#3fb37f", "#7c5cd6", "#e2566e")
                for (r in 0..3) {
                    val y = -540f + r * 135f
                    g.fill(VPath().rect(-136f, y + 110f, 272f, 12f), p("#5e3b25"))
                    var x = -130f
                    var i = r * 2
                    while (x < 110f) { val w = 22f + (i * 7 % 13); g.fill(VPath().roundRect(x, y + 20f + (i % 3) * 8f, w, 90f - (i % 3) * 8f, 3f), p(cols[i % cols.size])); x += w + 4f; i++ }
                }
            }
            "armario" -> {
                shadow(170f)
                g.fill(VPath().roundRect(-170f, -620f, 340f, 620f, 10f), p("#a87b52"))
                g.line(0f, -610f, 0f, -10f, Paint.of(Col.darker(c("#a87b52"), 0.3f)), 4f)
                g.fill(VPath().roundRect(-24f, -330f, 10f, 60f, 4f), p("#d9b061")); g.fill(VPath().roundRect(14f, -330f, 10f, 60f, 4f), p("#d9b061"))
            }
            "monitor_cardiaco" -> {
                shadow(70f)
                g.fill(VPath().rect(-8f, -560f, 16f, 550f), p("#9aa4ae"))
                g.fill(VPath().roundRect(-110f, -760f, 220f, 160f, 14f), p("#2a3038"))
                g.fill(VPath().roundRect(-96f, -746f, 192f, 132f, 8f), p("#071a14"))
                val ecg = VPath()
                for (i in 0..60) {
                    val x = -92f + i * 3.07f
                    val ph = ((i / 60f) * 2f - t * 1.2f) % 1f
                    val q = if (ph < 0) ph + 1f else ph
                    val y = -680f - when { q in 0.40f..0.44f -> (q - 0.4f) * 1200f; q in 0.44f..0.48f -> (0.48f - q) * 1500f - 12f; q in 0.48f..0.5f -> -10f; else -> 0f }
                    if (i == 0) ecg.moveTo(x, y) else ecg.lineTo(x, y)
                }
                g.stroke(ecg, Paint.of(Col.hex("#3dff8a")), 4f)
                g.text("72", 60f, -720f, TextStyle(26f, Col.hex("#3dff8a"), bold = true, align = 0.5f))
            }
            "suero" -> {
                shadow(60f)
                g.fill(VPath().rect(-5f, -720f, 10f, 710f), p("#b8c2cc"))
                g.line(-50f, -716f, 50f, -716f, p("#b8c2cc"), 8f)
                g.fill(VPath().roundRect(-80f, -710f, 60f, 110f, 18f), Paint.of(Col.withA(c("#dff3ff"), 0.85f)))
                g.fill(VPath().roundRect(-76f, -660f, 52f, 56f, 14f), Paint.of(Col.withA(c("#9fd6ff"), 0.8f)))
                g.stroke(VPath().moveTo(-50f, -600f).quadTo(-60f, -300f, 40f, -260f), p("#cfe6f2"), 4f)
            }
            "television" -> {
                shadow(200f)
                g.fill(VPath().roundRect(-170f, -90f, 340f, 90f, 10f), p("#4a3a2e"))
                g.fill(VPath().roundRect(-200f, -330f, 400f, 230f, 14f), p("#16181c"))
                val ph = (sin(t * 3.1f) * 0.5f + 0.5f)
                g.fill(VPath().roundRect(-186f, -318f, 372f, 206f, 6f), if (on) Paint.vertical(-318f, -112f, Col.mix(c("#5ec8ff"), c("#ff9ad5"), ph), c("#2b3f9a")) else p("#202329"))
                if (on) g.fill(VPath().ellipse(0f, -220f, 420f, 300f), Paint.glow(0f, -220f, 420f, Col.withA(Col.hex("#8fd0ff"), 0.22f)))
            }
            "nevera" -> {
                shadow(130f)
                g.fill(VPath().roundRect(-130f, -680f, 260f, 680f, 22f), p("#e9eef2"))
                g.line(-126f, -440f, 126f, -440f, p("#c2ccd4"), 5f)
                g.fill(VPath().roundRect(84f, -600f, 12f, 100f, 6f), p("#9aa4ae")); g.fill(VPath().roundRect(84f, -400f, 12f, 160f, 6f), p("#9aa4ae"))
            }
            "banco" -> {
                shadow(200f)
                val w = p("#9a6b45")
                for (i in 0..2) g.fill(VPath().roundRect(-200f, -330f + i * 50f, 400f, 30f, 8f), w)
                g.fill(VPath().roundRect(-200f, -164f, 400f, 22f, 8f), w)
                for (x in floatArrayOf(-180f, 168f)) g.fill(VPath().rect(x, -150f, 14f, 150f), p("#3a3a3a"))
            }
            "puerta" -> {
                g.fill(VPath().roundRect(-130f, -640f, 260f, 640f, 6f), p("#6b4a32"))
                g.fill(VPath().roundRect(-112f, -622f, 224f, 622f, 4f), p("#8a6143"))
                g.fill(VPath().roundRect(-90f, -590f, 180f, 230f, 6f), p("#7a5339")); g.fill(VPath().roundRect(-90f, -320f, 180f, 280f, 6f), p("#7a5339"))
                g.fillCircle(80f, -320f, 12f, p("#d9b061"))
                if (v < 1f) { // entreabierta: rendija oscura
                    g.fill(VPath().rect(-112f, -622f, 224f * (1f - v), 622f), Paint.of(Col.hex("#07080c")))
                }
            }
            "pizarra" -> {
                g.fill(VPath().roundRect(-300f, -260f, 600f, 360f, 10f), p("#7a5339"))
                g.fill(VPath().roundRect(-284f, -244f, 568f, 328f, 6f), p("#24463a"))
            }
            // ---- objetos pequeños (se sostienen en la mano o van sobre muebles) -----------
            "telefono" -> {
                g.fill(VPath().roundRect(-22f, -84f, 44f, 84f, 9f), Paint.of(Col.hex("#1b1d22")))
                g.fill(VPath().roundRect(-18f, -78f, 36f, 72f, 5f), if (on) Paint.vertical(-78f, -6f, Col.hex("#bfe9ff"), Col.hex("#5b8bff")) else Paint.of(Col.hex("#23262c")))
                if (on) g.fill(VPath().ellipse(0f, -42f, 160f, 160f), Paint.glow(0f, -42f, 160f, Col.withA(Col.hex("#a8dcff"), 0.32f)))
            }
            "taza", "cafe" -> {
                g.fill(VPath().moveTo(-30f, -70f).lineTo(30f, -70f).lineTo(24f, 0f).lineTo(-24f, 0f).close(), p(if (id == "cafe") "#f4efe6" else "#e2566e"))
                g.stroke(VPath().ellipse(36f, -40f, 14f, 18f), p(if (id == "cafe") "#f4efe6" else "#e2566e"), 7f)
                if (id == "cafe") for (i in 0..1) g.stroke(VPath().moveTo(-10f + i * 18f, -80f).quadTo(-20f + i * 18f + 8f * sin(t * 2f + i), -110f, -6f + i * 18f, -140f), Paint.of(Col.withA(Col.WHITE, 0.5f)), 5f)
            }
            "libro" -> {
                g.fill(VPath().roundRect(-50f, -16f, 100f, 16f, 3f), p("#f2ead7"))
                g.fill(VPath().roundRect(-54f, -22f, 108f, 8f, 3f), p("#c0392b"))
            }
            "laptop" -> {
                g.fill(VPath().moveTo(-90f, 0f).lineTo(90f, 0f).lineTo(78f, -12f).lineTo(-78f, -12f).close(), p("#aab3bd"))
                g.fill(VPath().moveTo(-76f, -12f).lineTo(76f, -12f).lineTo(70f, -120f).lineTo(-70f, -120f).close(), p("#2a2f38"))
                if (on) g.fill(VPath().moveTo(-66f, -18f).lineTo(66f, -18f).lineTo(61f, -112f).lineTo(-61f, -112f).close(), Paint.vertical(-112f, -18f, Col.hex("#bfe9ff"), Col.hex("#3d7bd9")))
            }
            "reloj_pared", "despertador" -> {
                val r = if (id == "reloj_pared") 70f else 44f
                val cy = -r
                if (id == "despertador") { g.fillCircle(-r * 0.7f, cy - r * 0.85f, r * 0.3f, p("#c0392b")); g.fillCircle(r * 0.7f, cy - r * 0.85f, r * 0.3f, p("#c0392b")) }
                g.fillCircle(0f, cy, r, p(if (id == "reloj_pared") "#3a3f4a" else "#d9443a"))
                g.fillCircle(0f, cy, r * 0.84f, p("#fbf8f1"))
                for (i in 0 until 12) { val a = (i * 30.0 * PI / 180).toFloat(); g.line(sin(a) * r * 0.7f, cy - cos(a) * r * 0.7f, sin(a) * r * 0.78f, cy - cos(a) * r * 0.78f, p("#3a3f4a"), 4f) }
                // v = hora (0–12) que marca; avanza con t para que el tiempo "corra"
                val hours = v + t * 0.6f
                val ah = (hours / 12f * 2 * PI).toFloat(); val am = (hours % 1f * 2 * PI).toFloat()
                g.line(0f, cy, sin(ah) * r * 0.42f, cy - cos(ah) * r * 0.42f, p("#22252c"), 8f)
                g.line(0f, cy, sin(am) * r * 0.64f, cy - cos(am) * r * 0.64f, p("#22252c"), 5f)
                g.fillCircle(0f, cy, 6f, p("#d9443a"))
            }
            "vela" -> {
                g.fill(VPath().roundRect(-18f, -110f, 36f, 110f, 6f), p("#f4ead2"))
                val fl = 1f + 0.12f * sin(t * 17f) + 0.08f * sin(t * 29f)
                g.fill(VPath().ellipse(0f, -100f, 220f * fl, 220f * fl), Paint.glow(0f, -100f, 220f * fl, Col.withA(Col.hex("#ffbf5a"), 0.45f)))
                g.fill(VPath().moveTo(0f, -160f * fl).quadTo(16f, -126f, 0f, -112f).quadTo(-16f, -126f, 0f, -160f * fl).close(), Paint.of(Col.hex("#ffd46b")))
            }
            "linterna" -> {
                g.fill(VPath().roundRect(-14f, -80f, 28f, 80f, 6f), p("#3a3f4a"))
                g.fill(VPath().moveTo(-22f, -80f).lineTo(22f, -80f).lineTo(16f, -100f).lineTo(-16f, -100f).close(), p("#5a606c"))
            }
            "llave" -> {
                g.stroke(VPath().ellipse(0f, -30f, 18f, 18f), p("#d9b061"), 7f)
                g.line(0f, -12f, 0f, 40f, p("#d9b061"), 7f); g.line(0f, 26f, 14f, 26f, p("#d9b061"), 6f); g.line(0f, 38f, 12f, 38f, p("#d9b061"), 6f)
            }
            "planta" -> {
                g.fill(VPath().moveTo(-50f, -110f).lineTo(50f, -110f).lineTo(38f, 0f).lineTo(-38f, 0f).close(), p("#c26a3d"))
                val leaf = c("#3f9a54")
                for (i in 0..6) {
                    val a = -150f + i * 20f + 4f * sin(t * 1.3f + i)
                    g.save(); g.translate(0f, -110f); g.rotate(a + 90f)
                    g.fill(VPath().ellipse(0f, -70f, 22f, 70f), Paint.of(if (i % 2 == 0) leaf else Col.darker(leaf, 0.15f)))
                    g.restore()
                }
            }
            "cuadro" -> {
                g.fill(VPath().roundRect(-110f, -160f, 220f, 160f, 6f), p("#b08850"))
                g.fill(VPath().rect(-96f, -146f, 192f, 132f), Paint.vertical(-146f, -14f, c("#8fd0ff"), c("#ffd9a8")))
                g.fill(VPath().moveTo(-96f, -14f).lineTo(-30f, -90f).lineTo(20f, -40f).lineTo(50f, -70f).lineTo(96f, -14f).close(), p("#4f8a5b"))
            }
            "caja" -> {
                shadow(90f)
                g.fill(VPath().roundRect(-90f, -130f, 180f, 130f, 6f), p("#c89a62"))
                g.fill(VPath().rect(-14f, -130f, 28f, 130f), p("#e0c08a"))
            }
            "mochila" -> {
                g.fill(VPath().roundRect(-60f, -170f, 120f, 170f, 40f), p("#d9443a"))
                g.fill(VPath().roundRect(-44f, -90f, 88f, 70f, 18f), p("#b3352d"))
            }
            "pastillas" -> {
                g.fill(VPath().roundRect(-30f, -90f, 60f, 90f, 10f), p("#f2a33a"))
                g.fill(VPath().roundRect(-34f, -112f, 68f, 26f, 6f), p("#f4f4f4"))
                g.fill(VPath().roundRect(-24f, -66f, 48f, 34f, 4f), p("#ffffff"))
            }
            // ---- vehículos -----------------------------------------------------------------
            "auto", "ambulancia" -> {
                shadow(260f)
                val body = if (id == "auto") c("#d9443a") else c("#f4f4f4")
                g.fill(VPath().moveTo(-260f, -60f).lineTo(-260f, -150f).quadTo(-250f, -180f, -200f, -184f).lineTo(-120f, -190f)
                    .lineTo(-60f, -290f).lineTo(120f, -290f).lineTo(190f, -190f).lineTo(240f, -180f).quadTo(270f, -170f, 270f, -130f).lineTo(270f, -60f).close(), Paint.of(body))
                g.fill(VPath().moveTo(-46f, -276f).lineTo(30f, -276f).lineTo(30f, -196f).lineTo(-100f, -196f).close(), Paint.of(l.lit(Col.hex("#9fd6ff"))))
                g.fill(VPath().moveTo(44f, -276f).lineTo(112f, -276f).lineTo(166f, -196f).lineTo(44f, -196f).close(), Paint.of(l.lit(Col.hex("#9fd6ff"))))
                if (id == "ambulancia") {
                    g.fill(VPath().rect(-260f, -130f, 530f, 26f), p("#d9443a"))
                    g.fill(VPath().rect(-200f, -260f, 24f, 70f), p("#d9443a")); g.fill(VPath().rect(-223f, -237f, 70f, 24f), p("#d9443a"))
                    val blink = if (sin(t * 12f) > 0) "#ff3b3b" else "#3b7bff"
                    g.fill(VPath().roundRect(-20f, -316f, 60f, 26f, 8f), Paint.of(Col.hex(blink)))
                    g.fill(VPath().ellipse(10f, -303f, 200f, 120f), Paint.glow(10f, -303f, 200f, Col.withA(Col.hex(blink), 0.35f)))
                }
                g.fillEllipse(262f, -120f, 14f, 22f, Paint.of(Col.hex("#ffe9a8")))
                for (x in floatArrayOf(-160f, 160f)) {
                    g.fillCircle(x, -56f, 56f, p("#1e2026")); g.fillCircle(x, -56f, 26f, p("#9aa4ae"))
                    val a = -t * 8f
                    g.line(x + cos(a) * 20f, -56f + sin(a) * 20f, x - cos(a) * 20f, -56f - sin(a) * 20f, p("#5a606c"), 5f)
                }
            }
            "bus" -> {
                shadow(380f)
                g.fill(VPath().roundRect(-380f, -420f, 760f, 370f, 30f), p("#f2a33a"))
                for (i in 0..4) g.fill(VPath().roundRect(-350f + i * 140f, -390f, 116f, 120f, 10f), Paint.of(l.lit(Col.hex("#9fd6ff"))))
                g.fill(VPath().rect(-380f, -240f, 760f, 22f), p("#d9443a"))
                for (x in floatArrayOf(-250f, 250f)) { g.fillCircle(x, -56f, 58f, p("#1e2026")); g.fillCircle(x, -56f, 26f, p("#9aa4ae")) }
            }
            "bicicleta" -> {
                val k = p("#2a7fd1")
                for (x in floatArrayOf(-110f, 110f)) { g.stroke(VPath().ellipse(x, -80f, 76f, 76f), p("#1e2026"), 10f); g.fillCircle(x, -80f, 8f, p("#9aa4ae")) }
                g.stroke(VPath().moveTo(-110f, -80f).lineTo(-20f, -80f).lineTo(60f, -200f).lineTo(-60f, -200f).lineTo(-20f, -80f), k, 10f)
                g.line(60f, -200f, 110f, -80f, k, 10f); g.line(-60f, -200f, -70f, -230f, k, 8f); g.line(50f, -230f, 70f, -200f, k, 8f)
                g.fill(VPath().roundRect(-100f, -244f, 60f, 16f, 8f), p("#1e2026"))
            }
            // ---- naturaleza ------------------------------------------------------------------
            "arbol" -> {
                shadow(180f)
                g.fill(VPath().moveTo(-30f, 0f).lineTo(-20f, -330f).lineTo(20f, -330f).lineTo(34f, 0f).close(), p("#6b4a32"))
                val sway = 6f * sin(t * 0.8f)
                val leaf = c("#3f9a54")
                g.fillCircle(-80f + sway, -380f, 120f, Paint.of(Col.darker(leaf, 0.12f)))
                g.fillCircle(90f + sway, -400f, 110f, Paint.of(Col.darker(leaf, 0.06f)))
                g.fillCircle(0f + sway, -500f, 150f, Paint.of(leaf))
                g.fillCircle(-30f + sway, -540f, 80f, Paint.of(Col.lighter(leaf, 0.1f)))
            }
            "pino" -> {
                shadow(130f)
                g.fill(VPath().rect(-20f, -90f, 40f, 90f), p("#5a3e2b"))
                val leaf = c("#2f7a4a")
                for (i in 0..3) {
                    val y = -80f - i * 130f
                    val w = 170f - i * 34f
                    g.fill(VPath().moveTo(-w, y).lineTo(0f, y - 220f).lineTo(w, y).close(), Paint.of(if (i % 2 == 0) leaf else Col.darker(leaf, 0.1f)))
                }
            }
            "arbusto" -> { shadow(120f); val k = c("#4aa25e"); g.fillCircle(-60f, -50f, 60f, Paint.of(Col.darker(k, 0.1f))); g.fillCircle(50f, -55f, 66f, Paint.of(k)); g.fillCircle(-5f, -90f, 70f, Paint.of(Col.lighter(k, 0.06f))) }
            "roca" -> { shadow(110f); g.fill(VPath().smoothClosed(floatArrayOf(-110f, -70f, 20f, 100f, 120f, 0f), floatArrayOf(0f, -80f, -120f, -70f, 0f, 6f)), Paint.vertical(-120f, 0f, c("#a3a9b2"), c("#6b717b"))) }
            "flor" -> {
                g.line(0f, 0f, 0f, -120f, p("#3f9a54"), 7f)
                for (i in 0 until 6) { val a = (i * 60.0 * PI / 180).toFloat(); g.fillCircle(cos(a) * 18f, -130f + sin(a) * 18f, 15f, p("#f27fa8")) }
                g.fillCircle(0f, -130f, 12f, p("#f2c14e"))
            }
            "nube" -> {
                val k = Paint.of(Col.withA(c("#ffffff"), 0.92f))
                g.fillCircle(-80f, -40f, 50f, k); g.fillCircle(0f, -70f, 72f, k); g.fillCircle(80f, -44f, 54f, k); g.fill(VPath().roundRect(-130f, -50f, 260f, 50f, 25f), k)
            }
            "luna" -> {
                g.fill(VPath().ellipse(0f, -90f, 260f, 260f), Paint.glow(0f, -90f, 260f, Col.withA(Col.hex("#dfe8ff"), 0.35f)))
                g.fillCircle(0f, -90f, 80f, Paint.of(Col.hex("#f2f2e6")))
                g.fillCircle(-24f, -110f, 14f, Paint.of(Col.hex("#dcdccc"))); g.fillCircle(22f, -70f, 10f, Paint.of(Col.hex("#dcdccc")))
            }
            "sol" -> {
                g.fill(VPath().ellipse(0f, -90f, 300f, 300f), Paint.glow(0f, -90f, 300f, Col.withA(Col.hex("#fff2a8"), 0.5f)))
                g.fillCircle(0f, -90f, 90f, Paint.of(Col.hex("#ffe066")))
            }
            "farola" -> {
                g.fill(VPath().rect(-8f, -620f, 16f, 620f), p("#3a3f4a"))
                g.stroke(VPath().moveTo(0f, -610f).quadTo(10f, -660f, 70f, -650f), p("#3a3f4a"), 12f)
                if (on) {
                    g.fill(VPath().moveTo(56f, -640f).lineTo(-80f, 0f).lineTo(220f, 0f).close(), Paint.Linear(0f, -640f, 0f, 0f, intArrayOf(Col.withA(Col.hex("#ffd98a"), 0.28f), Col.withA(Col.hex("#ffd98a"), 0f)), floatArrayOf(0f, 1f)))
                    g.fill(VPath().ellipse(70f, -630f, 160f, 160f), Paint.glow(70f, -630f, 160f, Col.withA(Col.hex("#ffd98a"), 0.6f)))
                }
                g.fill(VPath().roundRect(44f, -652f, 52f, 26f, 8f), Paint.of(if (on) Col.hex("#fff0c4") else c("#8a8f96")))
            }
            // ---- iconos (estilo infografía; grandes y legibles) --------------------------------
            "icono_cerebro" -> {
                val k = c("#f28fb0")
                g.fill(VPath().smoothClosed(floatArrayOf(-120f, -90f, -20f, 60f, 120f, 130f, 80f, -60f), floatArrayOf(-80f, -170f, -200f, -195f, -150f, -70f, -20f, -20f)), Paint.vertical(-200f, -20f, Col.lighter(k, 0.12f), Col.darker(k, 0.1f)))
                val d = Paint.of(Col.darker(k, 0.3f))
                g.stroke(VPath().moveTo(-80f, -140f).quadTo(-40f, -110f, -70f, -70f), d, 7f)
                g.stroke(VPath().moveTo(0f, -190f).quadTo(-10f, -120f, 20f, -90f).quadTo(40f, -60f, 10f, -30f), d, 7f)
                g.stroke(VPath().moveTo(60f, -170f).quadTo(90f, -120f, 70f, -70f), d, 7f)
                g.fill(VPath().roundRect(20f, -40f, 40f, 70f, 16f), Paint.of(Col.darker(k, 0.2f)))
            }
            "icono_corazon" -> {
                val beat = 1f + 0.08f * maxOf(0f, sin(t * 7f)).let { it * it }
                g.save(); g.translate(0f, -100f); g.scale(beat, beat)
                g.fill(VPath().moveTo(0f, 90f).cubicTo(-150f, -10f, -100f, -130f, 0f, -60f).cubicTo(100f, -130f, 150f, -10f, 0f, 90f).close(), Paint.vertical(-120f, 90f, c("#ff6b6b"), c("#c0392b")))
                g.fillEllipse(-50f, -50f, 22f, 14f, Paint.of(Col.withA(Col.WHITE, 0.5f)))
                g.restore()
            }
            "bombilla" -> {
                if (on) g.fill(VPath().ellipse(0f, -150f, 220f, 220f), Paint.glow(0f, -150f, 220f, Col.withA(Col.hex("#fff3a0"), 0.55f)))
                g.fillCircle(0f, -160f, 90f, Paint.of(if (on) Col.hex("#ffe873") else c("#e8e3c2")))
                g.fill(VPath().roundRect(-44f, -84f, 88f, 70f, 12f), p("#9aa4ae"))
                g.line(-40f, -60f, 40f, -60f, p("#6b737d"), 6f); g.line(-40f, -38f, 40f, -38f, p("#6b737d"), 6f)
            }
            "interrogacion", "exclamacion" -> {
                g.fillCircle(0f, -120f, 120f, Paint.of(Col.withA(c(if (id == "interrogacion") "#7c5cd6" else "#d9443a"), 0.95f)))
                g.text(if (id == "interrogacion") "?" else "!", 0f, -60f, TextStyle(170f, Col.WHITE, bold = true, align = 0.5f))
            }
            "calendario" -> {
                g.fill(VPath().roundRect(-120f, -250f, 240f, 240f, 22f), p("#ffffff"))
                g.fill(VPath().roundRect(-120f, -250f, 240f, 70f, 22f), p("#d9443a"))
                g.text(v.toInt().toString(), 0f, -56f, TextStyle(120f, c("#2a2f38"), bold = true, align = 0.5f))
            }
            "reloj_arena" -> {
                g.fill(VPath().moveTo(-80f, -260f).lineTo(80f, -260f).lineTo(10f, -140f).lineTo(80f, -20f).lineTo(-80f, -20f).lineTo(-10f, -140f).close(), Paint.of(Col.withA(c("#dff3ff"), 0.85f)))
                val f = ((t * 0.15f) % 1f)
                g.fill(VPath().moveTo(-70f * (1f - f), -250f + 110f * f).lineTo(70f * (1f - f), -250f + 110f * f).lineTo(0f, -145f).close(), p("#f2c14e"))
                g.fill(VPath().moveTo(-70f * f, -30f).lineTo(70f * f, -30f).lineTo(0f, -30f - 90f * f).close(), p("#f2c14e"))
                g.fill(VPath().roundRect(-100f, -282f, 200f, 24f, 8f), p("#7a4f33")); g.fill(VPath().roundRect(-100f, -22f, 200f, 24f, 8f), p("#7a4f33"))
            }
            "bateria" -> {
                val lv = v.coerceIn(0f, 1f)
                g.fill(VPath().roundRect(-80f, -280f, 160f, 270f, 20f), p("#2a2f38")); g.fill(VPath().roundRect(-30f, -300f, 60f, 26f, 6f), p("#2a2f38"))
                val col = when { lv < 0.25f -> "#ff4d4d"; lv < 0.55f -> "#f2c14e"; else -> "#3ddc84" }
                g.fill(VPath().roundRect(-64f, -26f - 238f * lv, 128f, 238f * lv, 10f), Paint.of(Col.hex(col)))
            }
            "flecha" -> {
                g.fill(VPath().moveTo(-120f, -110f).lineTo(40f, -110f).lineTo(40f, -160f).lineTo(140f, -80f).lineTo(40f, 0f).lineTo(40f, -50f).lineTo(-120f, -50f).close(), p("#f2c14e"))
            }
            "zzz" -> {
                for (i in 0..2) {
                    val ph = ((t * 0.5f + i / 3f) % 1f)
                    g.text("Z", 40f * ph + i * 10f, -60f - ph * 160f, TextStyle(40f + ph * 50f, Col.withA(Col.hex("#e6ecff"), 1f - ph), bold = true, align = 0.5f))
                }
            }
            "advertencia" -> {
                g.fill(VPath().moveTo(0f, -260f).lineTo(150f, -10f).lineTo(-150f, -10f).close(), p("#f2c14e"))
                g.text("!", 0f, -40f, TextStyle(150f, Col.hex("#2a2f38"), bold = true, align = 0.5f))
            }
            "check" -> { g.fillCircle(0f, -120f, 120f, p("#3ddc84")); g.stroke(VPath().moveTo(-60f, -120f).lineTo(-15f, -75f).lineTo(65f, -165f), Paint.of(Col.WHITE), 26f) }
            "equis" -> { g.fillCircle(0f, -120f, 120f, p("#ff4d4d")); g.line(-55f, -175f, 55f, -65f, Paint.of(Col.WHITE), 26f); g.line(55f, -175f, -55f, -65f, Paint.of(Col.WHITE), 26f) }
            "lupa" -> { g.stroke(VPath().ellipse(-20f, -150f, 80f, 80f), p("#3a3f4a"), 22f); g.fillCircle(-20f, -150f, 70f, Paint.of(Col.withA(c("#bfe6ff"), 0.4f))); g.line(40f, -90f, 110f, -20f, p("#3a3f4a"), 30f) }
            else -> {
                // Nunca debería ocurrir: el validador rechaza ids desconocidos.
                g.fill(VPath().roundRect(-60f, -120f, 120f, 120f, 12f), Paint.of(Col.hex("#ff00ff")))
            }
        }
    }
}
