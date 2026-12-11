package com.viralstudio.ai.engine.project

import com.viralstudio.ai.core.timeline.Easing
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Motion graphics (Etapa B): componentes gráficos declarativos que se dibujan SOBRE el 3D.
 *
 * Un GraphicSpec describe un componente (contador, flecha, gráfico de barras, minimapa,
 * subtítulos por palabra…) con posición, duración, animación de entrada/salida y datos. El
 * evaluador lo convierte, para cada instante, en una lista de primitivas vectoriales
 * (OverlayOp) en píxeles de un lienzo de referencia de 1080×1920. Android las dibuja con
 * Canvas y el arnés de verificación con Canvas2D: los dos parten de los MISMOS datos.
 *
 * Todo depende sólo del tiempo: sin reloj ni aleatoriedad.
 */

@Serializable
data class GraphicItem(
    val label: String = "",
    val value: Float = 0f,
    val color: String? = null,
    /** Segundo (tiempo local del componente) en que aparece o se alcanza este valor. */
    val at: Float = 0f,
)

@Serializable
data class MapRoute(
    /** Polilínea en coordenadas del mundo [x, z]. */
    val points: List<List<Float>>,
    val color: String = "#3a7bff",
    val width: Float = 9f,
    /** Segundo local en que empieza a dibujarse y lo que tarda. */
    val from: Float = 0f,
    val duration: Float = 1.2f,
)

@Serializable
data class WordTime(
    val w: String,
    /** Inicio y fin en tiempo LOCAL del componente (s). */
    val t: Float,
    val e: Float,
    val key: Boolean = false,
    /** Índice del grupo (línea de subtítulo) al que pertenece. */
    val g: Int = 0,
)

@Serializable
data class GraphicSpec(
    /** Ver [MotionGraphics.TYPES]. */
    val type: String,
    val id: String = "",
    /** Visible entre from y to (s de escena). */
    val from: Float = 0f,
    val to: Float? = null,
    /** Tiempo local del componente en `from` (continuidad entre planos). */
    val t0: Float = 0f,
    /** Vida total (s); con ella la salida se anima sólo al final real, aunque cruce planos. */
    val life: Float? = null,
    /** Centro (0..1) y tamaño (fracción del ancho / alto de pantalla). */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val w: Float = 0.8f,
    val h: Float = 0.25f,
    /** Engancha el componente a la posición en pantalla de un nodo 3D. */
    val follow: String? = null,
    val followOffset: List<Float> = listOf(0f, 0f, 0f),
    /** Segundo nodo (flechas, conexiones, reglas). */
    val target: String? = null,
    val targetOffset: List<Float> = listOf(0f, 0f, 0f),
    /** Orden de dibujo: mayor = delante. */
    val layer: Int = 0,
    /** auto | fade | pop | slide | rise | palabras | mascara | escala | cinetica | trazo | none */
    val enter: String = "auto",
    /** auto | fade | slide | none */
    val exit: String = "auto",
    val animDuration: Float = 0.45f,
    val text: String? = null,
    val subtitle: String? = null,
    /** Palabras que se resaltan con el color de acento. */
    val highlight: List<String> = emptyList(),
    val color: String = "#ffffff",
    val accent: String = "#ffd23f",
    val background: String? = null,
    /** Tamaño de letra base en px (lienzo 1080×1920). */
    val size: Float? = null,
    val value: Float? = null,
    val valueFrom: Float? = null,
    val valueTo: Float? = null,
    val max: Float? = null,
    val decimals: Int = 0,
    val prefix: String = "",
    val suffix: String = "",
    /** Duración y retardo (s locales) del recorrido valueFrom → valueTo. */
    val countDuration: Float = 1.5f,
    val countDelay: Float = 0f,
    val items: List<GraphicItem> = emptyList(),
    /** Puntos en pantalla (0..1) para flechas y líneas. */
    val points: List<List<Float>> = emptyList(),
    /** Curvatura de flechas (fracción de la longitud). */
    val bend: Float = 0.15f,
    val dashed: Boolean = false,
    val stroke: Float = 8f,
    /** Minimapa: límites del mundo [minX, minZ, maxX, maxZ], calles y rutas. */
    val bounds: List<Float> = emptyList(),
    val streets: List<List<List<Float>>> = emptyList(),
    val routes: List<MapRoute> = emptyList(),
    /** Nodos que se dibujan como puntos en el minimapa (color = acento para el primero). */
    val tracks: List<String> = emptyList(),
    /** Fecha: aaaa-mm-dd inicial y final. */
    val dateFrom: String? = null,
    val dateTo: String? = null,
    /** Subtítulos por palabra. */
    val words: List<WordTime> = emptyList(),
    val outline: String? = "#000000",
    val outlineWidth: Float = 0f,
    val shadow: Boolean = true,
    /** horizontal | vertical (proceso, comparación). */
    val direction: String = "horizontal",
    /** Ruta 3D: puntos del mundo [x, y, z] que se proyectan con la cámara en cada fotograma. */
    val world: List<List<Float>> = emptyList(),
)

@Serializable
data class TextRun(
    val t: String,
    /** Color ARGB. */
    val c: Int,
    /** Fondo resaltador (0 = ninguno). */
    val bg: Int = 0,
    /** Escala de la palabra. */
    val s: Float = 1f,
    /** Desplazamiento vertical en px. */
    val dy: Float = 0f,
    val a: Float = 1f,
)

/**
 * Primitiva vectorial en px del lienzo 1080×1920.
 * op: 0 rect · 1 polilínea · 2 arco · 3 texto · 4 recorte (push) · 5 fin de recorte · 6 círculo
 */
@Serializable
data class OverlayOp(
    val op: Int,
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 0f,
    val h: Float = 0f,
    /** Radio de esquina (rect) o radio (arco/círculo). */
    val r: Float = 0f,
    val pts: List<Float>? = null,
    val fill: Int = 0,
    val stroke: Int = 0,
    val sw: Float = 0f,
    /** Arco: ángulo inicial y barrido en grados (0 = derecha, horario). */
    val a0: Float = 0f,
    val a1: Float = 0f,
    val runs: List<TextRun>? = null,
    val size: Float = 0f,
    /** 0 centro · 1 izquierda · 2 derecha. */
    val align: Int = 0,
    val maxW: Float = 0f,
    val bold: Boolean = true,
    val outline: Int = 0,
    val ow: Float = 0f,
    val shadow: Boolean = false,
    /** Tamaño de la punta de flecha al final de la polilínea (0 = sin punta). */
    val arrow: Float = 0f,
    val dash: Float = 0f,
    val alpha: Float = 1f,
    val spacing: Float = 0f,
)

/** Evaluador de componentes: GraphicSpec + tiempo → primitivas. */
object MotionGraphics {
    const val W = 1080f
    const val H = 1920f

    /** Margen seguro de los formatos verticales (interfaz de las apps encima del video). */
    const val SAFE_TOP = 0.08f
    const val SAFE_BOTTOM = 0.86f
    const val SAFE_SIDE = 0.06f

    val TYPES = listOf(
        "titulo", "etiqueta", "contador", "porcentaje", "velocimetro", "cronometro", "fecha", "comparacion",
        "barras", "lineas", "flecha", "conexion", "proceso", "indicador", "regla", "minimapa", "tarjeta",
        "direccion", "franja", "cortina", "subtitulos", "ruta", "ondas", "distancia",
    )
    val ENTERS = listOf("auto", "fade", "pop", "slide", "rise", "palabras", "mascara", "escala", "cinetica", "trazo", "none")
    val EXITS = listOf("auto", "fade", "slide", "none")

    private val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    fun argb(hex: String?, alpha: Float = 1f): Int {
        if (hex == null) return 0
        val c = Rgba.parse(hex)
        val a = (c.a * alpha * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or ((c.r * 255f).toInt().coerceIn(0, 255) shl 16) or ((c.g * 255f).toInt().coerceIn(0, 255) shl 8) or (c.b * 255f).toInt().coerceIn(0, 255)
    }

    private fun withAlpha(c: Int, k: Float): Int = (((c ushr 24) * k.coerceIn(0f, 1f)).toInt() shl 24) or (c and 0xFFFFFF)

    /** Proyección al lienzo de un punto 3D de un nodo (o null si está detrás de la cámara). */
    fun interface Projector { fun project(id: String, offset: List<Float>): FloatArray? }

    /** Contexto por frame: proyección y posiciones mundiales de los nodos. */
    class Ctx(
        val projector: Projector,
        val worldPos: (String) -> FloatArray?,
        /** Proyecta un punto del mundo al lienzo (null si queda detrás de la cámara). */
        val world: (Float, Float, Float) -> FloatArray? = { _, _, _ -> null },
    )

    fun evaluate(g: GraphicSpec, sceneTime: Float, sceneDuration: Float, ctx: Ctx): List<OverlayOp> {
        val end = g.to ?: sceneDuration
        if (sceneTime < g.from || sceneTime >= end) return emptyList()
        val tau = sceneTime - g.from + g.t0
        val life = g.life ?: (end - g.from + g.t0)
        val ad = g.animDuration.coerceAtLeast(0.05f)
        val e = (tau / ad).coerceIn(0f, 1f)
        val x = if (g.exit == "none") 1f else ((life - tau) / ad).coerceIn(0f, 1f)
        val s = State(g, tau, life, e, x, ctx)
        val out = when (g.type) {
            "titulo" -> title(s)
            "etiqueta" -> label(s)
            "contador" -> counter(s)
            "porcentaje" -> percent(s)
            "velocimetro" -> gauge(s)
            "cronometro" -> stopwatch(s)
            "fecha" -> date(s)
            "comparacion" -> comparison(s)
            "barras" -> bars(s)
            "lineas" -> lineChart(s)
            "flecha" -> arrow(s, connection = false)
            "conexion" -> arrow(s, connection = true)
            "proceso" -> process(s)
            "indicador" -> indicator(s)
            "regla" -> ruler(s)
            "minimapa" -> minimap(s)
            "tarjeta" -> card(s)
            "direccion" -> direction(s)
            "franja" -> band(s)
            "cortina" -> curtain(s)
            "subtitulos" -> subtitles(s)
            "ruta" -> route3d(s)
            "ondas" -> waves(s)
            "distancia" -> distance(s)
            else -> emptyList()
        }
        return out
    }

    // ------------------------------------------------------------------ utilidades

    private class State(val g: GraphicSpec, val tau: Float, val life: Float, val enter: Float, val exit: Float, val ctx: Ctx) {
        /** Opacidad global por entrada/salida (los modos especiales la ajustan). */
        val alpha: Float get() = Easing.inOutSine(min(enter, 1f)) * Easing.inOutSine(exit)
        fun cx() = g.x * W
        fun cy() = g.y * H
        val accent = argb(g.accent)
        val color = argb(g.color)

        /** Centro: posición fija o la del nodo seguido (con desfase en px hacia arriba si hace falta). */
        fun anchor(): FloatArray? {
            val f = g.follow ?: return floatArrayOf(cx(), cy())
            return ctx.projector.project(f, g.followOffset)
        }
    }

    private val outBack = EasingNames.of("outBack")

    private fun fmt(v: Float, d: Int) = ProjectEvaluator.formatNumber(v, d)

    /** Tamaño mínimo legible de las etiquetas secundarias en un teléfono (px del lienzo). */
    private fun lab(px: Float) = max(px, 32f)

    /** Valor animado: keyframes en items (at, value) o recorrido valueFrom → valueTo. */
    private fun animatedValue(g: GraphicSpec, tau: Float): Float {
        if (g.items.size >= 2 && g.type in listOf("contador", "velocimetro", "porcentaje")) {
            val k = g.items
            if (tau <= k.first().at) return k.first().value
            for (i in 1 until k.size) if (tau <= k[i].at) {
                val u = (tau - k[i - 1].at) / (k[i].at - k[i - 1].at).coerceAtLeast(1e-4f)
                return k[i - 1].value + (k[i].value - k[i - 1].value) * u
            }
            return k.last().value
        }
        val a = g.valueFrom ?: g.value ?: 0f
        val b = g.valueTo ?: g.value ?: a
        val u = ((tau - g.countDelay) / g.countDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        return a + (b - a) * Easing.outCubic(u)
    }

    private fun text(
        runs: List<TextRun>, x: Float, y: Float, size: Float, align: Int = 0, maxW: Float = W * 0.84f, bold: Boolean = true,
        alpha: Float = 1f, outline: Int = 0, ow: Float = 0f, shadow: Boolean = false, spacing: Float = 0f,
    ) = OverlayOp(3, x = x, y = y, runs = runs, size = size, align = align, maxW = maxW, bold = bold, alpha = alpha, outline = outline, ow = ow, shadow = shadow, spacing = spacing)

    private fun plain(t: String, c: Int) = t.split(Regex("\\s+")).filter { it.isNotBlank() }.map { TextRun(it, c) }

    private fun rect(x: Float, y: Float, w: Float, h: Float, fill: Int, r: Float = 0f, alpha: Float = 1f, stroke: Int = 0, sw: Float = 0f) =
        OverlayOp(0, x = x, y = y, w = w, h = h, r = r, fill = fill, alpha = alpha, stroke = stroke, sw = sw)

    private fun line(pts: List<Float>, color: Int, width: Float, alpha: Float = 1f, arrow: Float = 0f, dash: Float = 0f) =
        OverlayOp(1, pts = pts, stroke = color, sw = width, alpha = alpha, arrow = arrow, dash = dash)

    private fun circle(x: Float, y: Float, r: Float, fill: Int, alpha: Float = 1f, stroke: Int = 0, sw: Float = 0f) =
        OverlayOp(6, x = x, y = y, r = r, fill = fill, alpha = alpha, stroke = stroke, sw = sw)

    private fun arc(x: Float, y: Float, r: Float, a0: Float, sweep: Float, color: Int, width: Float, alpha: Float = 1f) =
        OverlayOp(2, x = x, y = y, r = r, a0 = a0, a1 = sweep, stroke = color, sw = width, alpha = alpha)

    /** Recorta una polilínea a la fracción [u] de su longitud. */
    fun trim(pts: List<Float>, u: Float): List<Float> {
        if (u >= 1f || pts.size < 4) return pts
        var total = 0f
        for (i in 2 until pts.size step 2) total += hypot(pts[i] - pts[i - 2], pts[i + 1] - pts[i - 1])
        var left = total * u.coerceAtLeast(0f)
        val out = arrayListOf(pts[0], pts[1])
        for (i in 2 until pts.size step 2) {
            val seg = hypot(pts[i] - pts[i - 2], pts[i + 1] - pts[i - 1])
            if (seg >= left) {
                val k = if (seg > 0f) left / seg else 0f
                out += pts[i - 2] + (pts[i] - pts[i - 2]) * k; out += pts[i - 1] + (pts[i + 1] - pts[i - 1]) * k
                return out
            }
            left -= seg; out += pts[i]; out += pts[i + 1]
        }
        return out
    }

    /** Curva cuadrática muestreada entre a y b con flecha (curvatura perpendicular). */
    private fun curve(a: FloatArray, b: FloatArray, bend: Float, n: Int = 24): List<Float> {
        val mx = (a[0] + b[0]) / 2f; val my = (a[1] + b[1]) / 2f
        val dx = b[0] - a[0]; val dy = b[1] - a[1]
        val cx = mx - dy * bend; val cy = my + dx * bend
        val out = ArrayList<Float>(n * 2 + 2)
        for (i in 0..n) {
            val t = i / n.toFloat(); val u = 1 - t
            out += u * u * a[0] + 2 * u * t * cx + t * t * b[0]
            out += u * u * a[1] + 2 * u * t * cy + t * t * b[1]
        }
        return out
    }

    /** Desplazamiento de entrada por "slide"/"rise" (px). */
    private fun enterOffset(s: State): Pair<Float, Float> {
        val k = 1f - Easing.outCubic(s.enter)
        val xk = 1f - Easing.outCubic(s.exit)
        return when (s.g.enter) {
            "slide" -> -W * 0.25f * k + (if (s.g.exit == "slide") W * 0.25f * xk else 0f) to 0f
            "rise", "auto" -> 0f to H * 0.02f * k
            else -> 0f to 0f
        }
    }

    private fun popScale(s: State): Float = if (s.g.enter == "pop") {
        val t = s.tau / s.g.animDuration.coerceAtLeast(0.05f)
        if (t >= 1.6f) 1f else (1f + 0.18f * sin(PI.toFloat() * t.coerceAtMost(1f)) * (1f - t / 1.6f)).let { it * (0.6f + 0.4f * Easing.outCubic(t.coerceAtMost(1f))) }
    } else 1f

    // ------------------------------------------------------------------ tipografía

    /** Palabras con revelación escalonada, resaltado, máscara y tipografía cinética. */
    private fun wordRuns(s: State, text: String, base: Int, stagger: Float = 0.07f): List<TextRun> {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        val hl = s.g.highlight.map { it.lowercase() }
        return words.mapIndexed { i, w ->
            val clean = w.lowercase().trim(',', '.', ';', ':', '¿', '?', '¡', '!', '"', '«', '»')
            val isHl = hl.any { h -> clean == h || h.split(' ').contains(clean) }
            val tw = s.tau - i * stagger
            val u = (tw / 0.35f).coerceIn(0f, 1f)
            var a = 1f; var dy = 0f; var sc = 1f
            when (s.g.enter) {
                "palabras" -> { a = Easing.outCubic(u); dy = (1f - Easing.outCubic(u)) * 28f }
                "mascara" -> { a = if (u > 0f) 1f else 0f; dy = (1f - Easing.outCubic(u)) * 90f }
                "cinetica" -> { a = (u * 1.6f).coerceAtMost(1f); sc = 1.7f - 0.7f * outBack(u) }
                "escala" -> { a = Easing.outCubic(u); sc = 0.4f + 0.6f * outBack(u) }
            }
            // El resaltado se "pinta" un instante después de que aparezca la palabra.
            val hlU = ((tw - 0.25f) / 0.3f).coerceIn(0f, 1f)
            TextRun(w, if (isHl) s.accent else base, if (isHl) withAlpha(argb("#000000"), 0.55f * hlU) else 0, sc * (if (isHl) 1f + 0.06f * hlU else 1f), dy, a)
        }
    }

    private fun title(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val size = g.size ?: 96f
        val (ox, oy) = enterOffset(s)
        val alpha = if (g.enter in listOf("palabras", "mascara", "cinetica", "escala")) Easing.inOutSine(s.exit) else s.alpha
        val out = ArrayList<OverlayOp>()
        g.background?.let { bg -> out += rect(c[0] - W * g.w / 2, c[1] - size * 0.9f, W * g.w, size * 1.8f + (if (g.subtitle != null) size * 0.6f else 0f), argb(bg), size * 0.3f, alpha) }
        val runs = wordRuns(s, g.text ?: "", s.color)
        if (g.enter == "mascara") {
            // La máscara es una línea horizontal: las palabras suben desde debajo de ella.
            // Altura del recorte según las líneas que ocupará el texto (si no, se cortaría la 2.ª).
            val lines = kotlin.math.ceil(approxWidth(g.text ?: "", size) / (W * g.w)).toInt().coerceAtLeast(1)
            out += OverlayOp(4, x = 0f, y = c[1] - size * 2.2f, w = W, h = size * 2.85f + (lines - 1) * size * 1.18f)
            out += text(runs, c[0] + ox, c[1] + oy, size * popScale(s), maxW = W * g.w, alpha = alpha, outline = argb(g.outline), ow = g.outlineWidth, shadow = g.shadow)
            out += OverlayOp(5)
        } else {
            out += text(runs, c[0] + ox, c[1] + oy, size * popScale(s), maxW = W * g.w, alpha = alpha, outline = argb(g.outline), ow = g.outlineWidth, shadow = g.shadow)
        }
        g.subtitle?.let { sub ->
            val subA = ((s.tau - 0.35f) / 0.4f).coerceIn(0f, 1f) * Easing.inOutSine(s.exit)
            out += text(plain(sub, s.accent), c[0] + ox, c[1] + oy + size * 1.05f, size * 0.42f, maxW = W * g.w, alpha = subA, bold = false, shadow = g.shadow, spacing = 0.04f)
        }
        return out
    }

    private fun label(s: State): List<OverlayOp> {
        val g = s.g
        val p = s.anchor() ?: return emptyList()
        val size = g.size ?: 38f
        val txt = (g.text ?: "").uppercase()
        val a = s.alpha
        val out = ArrayList<OverlayOp>()
        val lift = if (g.follow != null) 120f else 0f
        val lx = p[0]; val ly = p[1] - lift
        if (g.follow != null) {
            // Punto de anclaje + línea guía hasta la etiqueta.
            out += circle(p[0], p[1], 9f, s.accent, a)
            out += line(trim(listOf(p[0], p[1], lx, ly + size * 0.8f), Easing.outCubic(s.enter)), s.accent, 4f, a)
        }
        val wEst = txt.length * size * 0.62f + size * 1.2f
        out += rect(lx - wEst / 2, ly - size * 0.8f, wEst, size * 1.6f, argb(g.background ?: "#000000cc"), size * 0.4f, a, s.accent, 3f)
        out += text(plain(txt, s.color), lx, ly, size * popScale(s), maxW = W * 0.8f, alpha = a, spacing = 0.06f)
        return out
    }

    // ------------------------------------------------------------------ números

    private fun counter(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val size = g.size ?: 150f
        val v = animatedValue(g, s.tau)
        val (ox, oy) = enterOffset(s)
        val a = s.alpha
        val out = ArrayList<OverlayOp>()
        val y = c[1] - (if (g.follow != null) size * 1.2f else 0f)
        g.background?.let { out += rect(c[0] - W * g.w / 2, y - size * 0.75f, W * g.w, size * (if (g.text != null) 2.05f else 1.5f), argb(it), size * 0.25f, a) }
        out += text(listOf(TextRun(g.prefix + fmt(v, g.decimals), s.color), TextRun(g.suffix, s.accent, s = 0.45f)).filter { it.t.isNotEmpty() },
            c[0] + ox, y + oy, size * popScale(s), alpha = a, outline = argb(g.outline), ow = g.outlineWidth, shadow = g.shadow)
        g.text?.let { out += text(plain(it.uppercase(), s.accent), c[0] + ox, y + oy + size * 0.85f, lab(size * 0.26f), alpha = a, spacing = 0.12f, shadow = g.shadow) }
        return out
    }

    private fun percent(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val r = (g.size ?: 150f)
        val v = animatedValue(g, s.tau)
        val maxV = g.max ?: 100f
        val a = s.alpha
        return listOfNotNull(
            g.background?.let { circle(c[0], c[1], r * 1.25f, argb(it), a) },
            arc(c[0], c[1], r, -90f, 360f, argb("#ffffff33"), r * 0.16f, a),
            arc(c[0], c[1], r, -90f, 360f * (v / maxV).coerceIn(0f, 1f), s.accent, r * 0.16f, a),
            text(listOf(TextRun(fmt(v, g.decimals), s.color), TextRun(g.suffix.ifEmpty { "%" }, s.accent, s = 0.5f)), c[0], c[1], r * 0.62f, alpha = a, shadow = g.shadow),
            g.text?.let { text(plain(it.uppercase(), s.color), c[0], c[1] + r * 1.55f, lab(r * 0.22f), alpha = a, spacing = 0.12f, shadow = g.shadow) },
        )
    }

    private fun gauge(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val r = g.size ?: 170f
        val maxV = g.max ?: 120f
        val v = animatedValue(g, s.tau)
        val a = s.alpha
        val start = 150f; val sweep = 240f
        val k = (v / maxV).coerceIn(0f, 1f)
        val ang = Math.toRadians((start + sweep * k).toDouble())
        val out = ArrayList<OverlayOp>()
        out += circle(c[0], c[1], r * 1.22f, argb(g.background ?: "#000000b3"), a)
        out += arc(c[0], c[1], r, start, sweep, argb("#ffffff2e"), r * 0.13f, a)
        out += arc(c[0], c[1], r, start, sweep * k, s.accent, r * 0.13f, a)
        // Marcas cada 1/6 del recorrido.
        for (i in 0..6) {
            val t = Math.toRadians((start + sweep * i / 6f).toDouble())
            out += line(listOf(c[0] + cos(t).toFloat() * r * 0.78f, c[1] + sin(t).toFloat() * r * 0.78f, c[0] + cos(t).toFloat() * r * 0.9f, c[1] + sin(t).toFloat() * r * 0.9f), argb("#ffffffaa"), 4f, a)
        }
        out += line(listOf(c[0], c[1], c[0] + cos(ang).toFloat() * r * 0.82f, c[1] + sin(ang).toFloat() * r * 0.82f), s.color, 8f, a)
        out += circle(c[0], c[1], r * 0.09f, s.color, a)
        out += text(listOf(TextRun(fmt(v, g.decimals), s.color)), c[0], c[1] + r * 0.48f, r * 0.42f, alpha = a)
        out += text(plain(g.suffix.ifEmpty { "km/h" }, s.accent), c[0], c[1] + r * 0.84f, lab(r * 0.17f), alpha = a, spacing = 0.1f)
        return out
    }

    private fun stopwatch(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val size = g.size ?: 120f
        // value = segundos iniciales; max = velocidad (segundos de reloj por segundo de video).
        val secs = (g.value ?: 0f) + max(0f, s.tau - g.countDelay) * (g.max ?: 1f)
        val m = floor(secs / 60f).toInt(); val sec = secs - m * 60
        val str = "%02d:%04.1f".format(m, sec).replace('.', ',')
        val a = s.alpha
        return listOfNotNull(
            g.background?.let { rect(c[0] - size * 2.4f, c[1] - size * 0.8f, size * 4.8f, size * 1.6f, argb(it), size * 0.3f, a) },
            text(listOf(TextRun(str, s.color)), c[0], c[1], size, alpha = a, shadow = g.shadow),
            g.text?.let { text(plain(it.uppercase(), s.accent), c[0], c[1] + size * 0.95f, lab(size * 0.28f), alpha = a, spacing = 0.12f, shadow = g.shadow) },
        )
    }

    /** Días desde 1970-01-01 (calendario gregoriano proléptico) y vuelta: sin java.time. */
    fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468
    }

    fun civilFromDays(z0: Long): Triple<Int, Int, Int> {
        val z = z0 + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = (z - era * 146097).toInt()
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = (yoe + era * 400).toInt() + (if (m <= 2) 1 else 0)
        return Triple(y, m, d)
    }

    fun parseDate(s: String): Long? = Regex("^(-?\\d{1,5})-(\\d{1,2})-(\\d{1,2})$").find(s.trim())?.destructured?.let { (y, m, d) ->
        val mi = m.toInt(); val di = d.toInt()
        if (mi !in 1..12 || di !in 1..31) null else daysFromCivil(y.toInt(), mi, di)
    }

    fun formatDate(days: Long): String = civilFromDays(days).let { (y, m, d) -> "$d ${MONTHS[m - 1]} $y" }

    private fun date(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val size = g.size ?: 100f
        val a0 = g.dateFrom?.let(::parseDate) ?: return emptyList()
        val a1 = g.dateTo?.let(::parseDate) ?: a0
        val u = ((s.tau - g.countDelay) / g.countDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val days = a0 + ((a1 - a0) * Easing.inOutCubic(u)).toLong()
        val a = s.alpha
        val (ox, oy) = enterOffset(s)
        val box = g.background ?: "#000000b8"
        return listOfNotNull(
            rect(c[0] - W * g.w / 2 + ox, c[1] - size * 0.85f + oy, W * g.w, size * 1.7f + (if (g.text != null) size * 0.5f else 0f), argb(box), size * 0.25f, a),
            rect(c[0] - W * g.w / 2 + ox, c[1] - size * 0.85f + oy, 12f, size * 1.7f + (if (g.text != null) size * 0.5f else 0f), s.accent, 0f, a),
            text(listOf(TextRun(formatDate(days), s.color)), c[0] + ox, c[1] + oy, size, alpha = a),
            g.text?.let { text(plain(it.uppercase(), s.accent), c[0] + ox, c[1] + oy + size * 0.88f, lab(size * 0.3f), alpha = a, spacing = 0.12f) },
        )
    }

    // ------------------------------------------------------------------ gráficos

    private fun itemColor(s: State, it: GraphicItem, i: Int) = argb(it.color ?: if (i == 0) s.g.accent else "#ffffff")

    private fun comparison(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val a = s.alpha
        val bw = W * g.w; val bh = H * g.h
        val left = c[0] - bw / 2; val top = c[1] - bh / 2
        val out = arrayListOf(rect(left, top, bw, bh, argb(g.background ?: "#000000b8"), 28f, a))
        val maxV = g.max ?: (g.items.maxOfOrNull { it.value } ?: 1f)
        val n = g.items.size.coerceAtLeast(1)
        val rowH = bh / n
        g.items.forEachIndexed { i, it ->
            val u = Easing.outCubic(((s.tau - it.at) / 0.8f).coerceIn(0f, 1f))
            val y = top + rowH * (i + 0.5f)
            val barX = left + bw * 0.36f; val barW = bw * 0.56f * (it.value / maxV).coerceIn(0f, 1f) * u
            out += text(plain(it.label, s.color), left + bw * 0.17f, y, min(rowH * 0.42f, 50f), maxW = bw * 0.3f, alpha = a, bold = false)
            out += rect(barX, y - rowH * 0.18f, bw * 0.56f, rowH * 0.36f, argb("#ffffff1f"), rowH * 0.1f, a)
            out += rect(barX, y - rowH * 0.18f, max(barW, 2f), rowH * 0.36f, itemColor(s, it, i), rowH * 0.1f, a)
            // Valor dentro de la barra si cabe; si no, a su derecha.
            val vs = min(rowH * 0.36f, 44f)
            val label = fmt(it.value * u, g.decimals) + g.suffix
            val inside = barW > approxWidth(label, vs) + 30f
            out += text(listOf(TextRun(label, if (inside) argb("#000000") else s.color)), if (inside) barX + barW / 2 else barX + max(barW, 2f) + approxWidth(label, vs) / 2 + 16f, y, vs, alpha = a * u)
        }
        return out
    }

    private fun bars(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val a = s.alpha
        val bw = W * g.w; val bh = H * g.h
        val left = c[0] - bw / 2; val top = c[1] - bh / 2
        val out = arrayListOf(rect(left, top, bw, bh, argb(g.background ?: "#000000b8"), 28f, a))
        val maxV = g.max ?: (g.items.maxOfOrNull { it.value } ?: 1f)
        val n = g.items.size.coerceAtLeast(1)
        val slot = bw * 0.9f / n; val base = top + bh * 0.8f; val maxH = bh * 0.58f
        g.text?.let { out += text(plain(it.uppercase(), s.accent), c[0], top + bh * 0.09f, 34f, alpha = a, spacing = 0.12f) }
        g.items.forEachIndexed { i, it ->
            val u = Easing.outCubic(((s.tau - it.at) / 0.7f).coerceIn(0f, 1f))
            val x = left + bw * 0.05f + slot * (i + 0.5f)
            val hh = maxH * (it.value / maxV).coerceIn(0f, 1f) * u
            out += rect(x - slot * 0.32f, base - hh, slot * 0.64f, max(hh, 2f), itemColor(s, it, i), 10f, a)
            out += text(listOf(TextRun(fmt(it.value * u, g.decimals) + g.suffix, s.color)), x, base - hh - 34f, 36f, alpha = a * u)
            out += text(plain(it.label, s.color), x, base + 44f, 34f, maxW = slot * 0.95f, alpha = a, bold = false)
        }
        return out
    }

    private fun lineChart(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val a = s.alpha
        val bw = W * g.w; val bh = H * g.h
        val left = c[0] - bw / 2; val top = c[1] - bh / 2
        val out = arrayListOf(rect(left, top, bw, bh, argb(g.background ?: "#000000b8"), 28f, a))
        if (g.items.size < 2) return out
        val lo = min(0f, g.items.minOf { it.value }); val hi = g.max ?: g.items.maxOf { it.value }
        val px = { i: Int -> left + bw * 0.1f + bw * 0.8f * i / (g.items.size - 1) }
        val py = { v: Float -> top + bh * 0.8f - bh * 0.6f * ((v - lo) / (hi - lo).coerceAtLeast(1e-4f)) }
        out += line(listOf(left + bw * 0.08f, top + bh * 0.8f, left + bw * 0.92f, top + bh * 0.8f), argb("#ffffff55"), 3f, a)
        val pts = g.items.flatMapIndexed { i, it -> listOf(px(i), py(it.value)) }
        val u = ((s.tau - g.countDelay) / g.countDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        out += line(trim(pts, Easing.inOutCubic(u)), s.accent, 8f, a)
        g.items.forEachIndexed { i, it ->
            val shown = i.toFloat() / (g.items.size - 1) <= Easing.inOutCubic(u) + 1e-3f
            if (shown) {
                out += circle(px(i), py(it.value), 11f, s.accent, a)
                out += text(plain(it.label, s.color), px(i), top + bh * 0.88f, 32f, maxW = bw / g.items.size, alpha = a, bold = false)
            }
        }
        val lastShown = g.items.indices.lastOrNull { it.toFloat() / (g.items.size - 1) <= Easing.inOutCubic(u) + 1e-3f }
        lastShown?.let { i -> out += text(listOf(TextRun(fmt(g.items[i].value, g.decimals) + g.suffix, s.color)), px(i), py(g.items[i].value) - 44f, 40f, alpha = a) }
        g.text?.let { out += text(plain(it.uppercase(), s.accent), c[0], top + bh * 0.09f, 34f, alpha = a, spacing = 0.12f) }
        return out
    }

    private fun endpoints(s: State): Pair<FloatArray, FloatArray>? {
        val g = s.g
        val a = when {
            g.follow != null -> s.ctx.projector.project(g.follow, g.followOffset)
            g.points.isNotEmpty() -> floatArrayOf(g.points[0][0] * W, g.points[0][1] * H)
            else -> null
        } ?: return null
        val b = when {
            g.target != null -> s.ctx.projector.project(g.target, g.targetOffset)
            g.points.size >= 2 -> floatArrayOf(g.points[1][0] * W, g.points[1][1] * H)
            else -> null
        } ?: return null
        return a to b
    }

    private fun arrow(s: State, connection: Boolean): List<OverlayOp> {
        val g = s.g
        val (a, b) = endpoints(s) ?: return emptyList()
        val pts = if (connection) listOf(a[0], a[1], b[0], b[1]) else curve(a, b, g.bend)
        val u = Easing.inOutCubic(((s.tau) / (g.animDuration * 1.6f).coerceAtLeast(0.1f)).coerceIn(0f, 1f))
        val al = Easing.inOutSine(s.exit)
        val col = s.accent
        val out = ArrayList<OverlayOp>()
        out += line(trim(pts, u), col, g.stroke, al, arrow = if (connection) 0f else g.stroke * 3.2f, dash = if (g.dashed || connection) g.stroke * 2.5f else 0f)
        if (connection) { out += circle(a[0], a[1], g.stroke * 1.3f, col, al); if (u >= 1f) out += circle(b[0], b[1], g.stroke * 1.3f, col, al) }
        g.text?.let { t ->
            val m0 = trim(pts, 0.5f).takeLast(2)
            val ta = ((s.tau - g.animDuration) / 0.3f).coerceIn(0f, 1f) * al
            // La etiqueta se mantiene dentro del encuadre aunque la flecha apunte a un borde.
            val half = t.length * 17f + 24f
            val m = listOf(m0[0].coerceIn(half + 20f, W - half - 20f), m0[1].coerceIn(SAFE_TOP * H + 80f, SAFE_BOTTOM * H))
            out += rect(m[0] - half, m[1] - 74f, half * 2, 64f, argb(g.background ?: "#000000cc"), 18f, ta)
            out += text(plain(t.uppercase(), s.color), m[0], m[1] - 42f, 36f, alpha = ta, spacing = 0.06f)
        }
        return out
    }

    private fun process(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val n = g.items.size.coerceAtLeast(1)
        val vertical = g.direction == "vertical"
        val bw = W * g.w; val bh = H * g.h
        val out = ArrayList<OverlayOp>()
        val a = Easing.inOutSine(s.exit)
        val stepW = if (vertical) bw else bw / n
        val stepH = if (vertical) bh / n else bh
        var prev: FloatArray? = null
        g.items.forEachIndexed { i, it ->
            val u = Easing.outCubic(((s.tau - it.at) / 0.45f).coerceIn(0f, 1f))
            if (u <= 0f) return@forEachIndexed
            val cx = if (vertical) c[0] else c[0] - bw / 2 + stepW * (i + 0.5f)
            val cy = if (vertical) c[1] - bh / 2 + stepH * (i + 0.5f) else c[1]
            val boxW = stepW * 0.8f; val boxH = stepH * 0.62f
            prev?.let { p ->
                val from = if (vertical) floatArrayOf(p[0], p[1] + boxH / 2 + 8f) else floatArrayOf(p[0] + boxW / 2 + 8f, p[1])
                val to = if (vertical) floatArrayOf(cx, cy - boxH / 2 - 10f) else floatArrayOf(cx - boxW / 2 - 10f, cy)
                out += line(trim(listOf(from[0], from[1], to[0], to[1]), u), s.accent, 6f, a, arrow = 20f)
            }
            out += rect(cx - boxW / 2, cy - boxH / 2 + (1f - u) * 30f, boxW, boxH, argb(it.color ?: g.background ?: "#000000cc"), 22f, a * u, if (i == g.items.lastIndex) s.accent else argb("#ffffff55"), 3f)
            out += text(plain(it.label, s.color), cx, cy + (1f - u) * 30f, min(42f, boxH * 0.3f), maxW = boxW * 0.88f, alpha = a * u)
            prev = floatArrayOf(cx, cy)
        }
        return out
    }

    private fun indicator(s: State): List<OverlayOp> {
        val g = s.g
        val p = s.anchor() ?: return emptyList()
        val a = s.alpha
        val ph = (s.tau % 1.4f) / 1.4f
        val r = g.size ?: 26f
        val out = arrayListOf(
            circle(p[0], p[1], r * (1f + 2.2f * ph), 0, a * (1f - ph), s.accent, 5f),
            circle(p[0], p[1], r, s.accent, a, argb("#ffffff"), 5f),
        )
        g.text?.let { out += text(plain(it, s.color), p[0], p[1] - r * 2.6f, 36f, alpha = a, shadow = true) }
        return out
    }

    private fun ruler(s: State): List<OverlayOp> {
        val g = s.g
        val (a, b) = endpoints(s) ?: return emptyList()
        val u = Easing.inOutCubic((s.tau / 0.8f).coerceIn(0f, 1f))
        val al = Easing.inOutSine(s.exit)
        val dx = b[0] - a[0]; val dy = b[1] - a[1]
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val nx = -dy / len * 22f; val ny = dx / len * 22f
        val mx = a[0] + dx * u; val my = a[1] + dy * u
        val out = arrayListOf(
            line(listOf(a[0], a[1], mx, my), s.color, 6f, al),
            line(listOf(a[0] - nx, a[1] - ny, a[0] + nx, a[1] + ny), s.color, 6f, al),
        )
        if (u >= 1f) out += line(listOf(b[0] - nx, b[1] - ny, b[0] + nx, b[1] + ny), s.color, 6f, al)
        g.text?.let { t ->
            val ta = ((s.tau - 0.6f) / 0.3f).coerceIn(0f, 1f) * al
            val cx = ((a[0] + b[0]) / 2 + nx * 3f).coerceIn(t.length * 14f + 40f, W - t.length * 14f - 40f); val cy = ((a[1] + b[1]) / 2 + ny * 3f).coerceIn(80f, H - 80f)
            out += rect(cx - t.length * 14f - 24f, cy - 32f, t.length * 28f + 48f, 64f, argb(g.background ?: "#000000cc"), 18f, ta, s.accent, 3f)
            out += text(plain(t, s.color), cx, cy, 36f, alpha = ta)
        }
        return out
    }

    /**
     * Ruta sobre el mundo 3D: la polilínea [GraphicSpec.world] se proyecta con la cámara de cada
     * fotograma y se traza progresivamente (countDelay → countDuration) con halo y cabeza.
     */
    private fun route3d(s: State): List<OverlayOp> {
        val g = s.g
        if (g.world.size < 2) return emptyList()
        // Subdivide para que la proyección siga la perspectiva (tramos de ≤ 4 m).
        val dense = ArrayList<FloatArray>()
        for (i in 0 until g.world.size - 1) {
            val a = g.world[i]; val b = g.world[i + 1]
            val n = max(1, (hypot(b[0] - a[0], b[2] - a[2]) / 4f).toInt())
            for (k in 0 until n) { val u = k.toFloat() / n; dense += FloatArray(3) { a[it] + (b[it] - a[it]) * u } }
        }
        dense += g.world.last().toFloatArray()
        val u = Easing.inOutCubic(((s.tau - g.countDelay) / g.countDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f))
        if (u <= 0f) return emptyList()
        val upto = (dense.size - 1) * u
        val pts = ArrayList<Float>()
        val al = Easing.inOutSine(s.exit)
        val out = ArrayList<OverlayOp>()
        fun flush(head: Boolean) {
            if (pts.size >= 4) {
                out += line(pts.toList(), s.accent, g.stroke * 2.6f, al * 0.28f)
                out += line(pts.toList(), s.accent, g.stroke, al, arrow = if (head && u >= 1f) g.stroke * 3f else 0f)
            }
            pts.clear()
        }
        var last: FloatArray? = null
        for (i in 0..upto.toInt().coerceAtMost(dense.size - 1)) {
            val p = dense[i]
            val q = s.ctx.world(p[0], p[1] + 0.25f, p[2])
            if (q == null) { flush(false); continue }
            pts += q[0]; pts += q[1]; last = q
        }
        // Tramo parcial hasta la cabeza.
        val i0 = upto.toInt()
        if (i0 < dense.size - 1) {
            val f = upto - i0; val a = dense[i0]; val b = dense[i0 + 1]
            s.ctx.world(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f + 0.25f, a[2] + (b[2] - a[2]) * f)?.let { pts += it[0]; pts += it[1]; last = it }
        }
        flush(true)
        last?.let { h -> if (u < 1f) { out += circle(h[0], h[1], g.stroke * 1.6f, s.accent, al, argb("#ffffff"), 4f) } }
        g.text?.let { t ->
            val anchor = last ?: return@let
            val ta = ((s.tau - g.countDelay - g.countDuration) / 0.35f).coerceIn(0f, 1f) * al
            if (ta <= 0f) return@let
            val half = t.length * 15f + 26f
            val x = anchor[0].coerceIn(half + 24f, W - half - 24f); val y = (anchor[1] - 90f).coerceIn(SAFE_TOP * H + 60f, SAFE_BOTTOM * H - 60f)
            out += rect(x - half, y - 34f, half * 2, 68f, argb(g.background ?: "#000000cc"), 20f, ta, s.accent, 3f)
            out += text(plain(t, s.color), x, y, 36f, alpha = ta)
        }
        return out
    }

    /** Ondas de señal que salen de un objeto (envío de datos, GPS, antena). */
    private fun waves(s: State): List<OverlayOp> {
        val g = s.g
        val p = s.anchor() ?: return emptyList()
        val a = s.alpha
        val r = g.size ?: 46f
        val period = 1.1f
        val out = ArrayList<OverlayOp>()
        for (k in 0 until 3) {
            val ph = ((s.tau / period) + k / 3f) % 1f
            val rr = r * (0.6f + 1.9f * ph)
            out += arc(p[0], p[1], rr, -140f, 100f, s.accent, max(6f, r * 0.16f), a * (1f - ph) * 0.95f)
        }
        out += circle(p[0], p[1], r * 0.2f, s.accent, a)
        g.text?.let { t -> out += text(plain(t.uppercase(), s.color), p[0], p[1] - r * 2.9f, lab(34f), alpha = a, shadow = true, spacing = 0.06f) }
        return out
    }

    /** Distancia real (m) entre dos objetos, medida en el mundo en cada fotograma. */
    private fun distance(s: State): List<OverlayOp> {
        val g = s.g
        val (a, b) = endpoints(s) ?: return emptyList()
        val wa = g.follow?.let { s.ctx.worldPos(it) }; val wb = g.target?.let { s.ctx.worldPos(it) }
        val meters = g.value ?: if (wa != null && wb != null) hypot(wb[0] - wa[0], wb[2] - wa[2]) else return emptyList()
        val u = Easing.inOutCubic((s.tau / 0.6f).coerceIn(0f, 1f))
        val al = Easing.inOutSine(s.exit) * Easing.inOutSine(min(1f, s.tau / 0.25f))
        val mx = a[0] + (b[0] - a[0]) * u; val my = a[1] + (b[1] - a[1]) * u
        val out = arrayListOf(
            line(listOf(a[0], a[1], mx, my), s.accent, g.stroke, al, dash = g.stroke * 2.2f),
            circle(a[0], a[1], g.stroke * 1.4f, s.accent, al, argb("#ffffff"), 3f),
        )
        if (u >= 1f) out += circle(b[0], b[1], g.stroke * 1.4f, s.accent, al, argb("#ffffff"), 3f)
        val t = (g.prefix + fmt(meters, g.decimals) + (g.suffix.ifEmpty { " m" })).trim()
        val half = t.length * 16f + 26f
        val cx = ((a[0] + b[0]) / 2).coerceIn(half + 24f, W - half - 24f); val cy = ((a[1] + b[1]) / 2 - 50f).coerceIn(SAFE_TOP * H + 60f, SAFE_BOTTOM * H - 60f)
        out += rect(cx - half, cy - 36f, half * 2, 72f, argb(g.background ?: "#000000d0"), 22f, al * u, s.accent, 3f)
        out += text(plain(t, s.color), cx, cy, lab(g.size ?: 40f), alpha = al * u)
        return out
    }

    private fun minimap(s: State): List<OverlayOp> {
        val g = s.g
        if (g.bounds.size != 4) return emptyList()
        val (ox, oy) = enterOffset(s)
        val a = s.alpha
        val bw = W * g.w; val bh = H * g.h
        val left = g.x * W - bw / 2 + ox; val top = g.y * H - bh / 2 + oy
        val (x0, z0, x1, z1) = g.bounds
        val sx = bw * 0.86f / (x1 - x0).coerceAtLeast(1e-3f); val sz = bh * 0.86f / (z1 - z0).coerceAtLeast(1e-3f)
        val sc = min(sx, sz)
        val cxm = left + bw / 2; val czm = top + bh / 2
        val mx = (x0 + x1) / 2; val mz = (z0 + z1) / 2
        // +Z del mundo hacia arriba en el mapa.
        fun map(x: Float, z: Float) = listOf(cxm + (x - mx) * sc, czm - (z - mz) * sc)
        val out = ArrayList<OverlayOp>()
        out += rect(left, top, bw, bh, argb(g.background ?: "#101215e6"), 30f, a, argb("#ffffff40"), 3f)
        out += OverlayOp(4, x = left, y = top, w = bw, h = bh)
        g.streets.forEach { st -> out += line(st.flatMap { map(it[0], it[1]) }, argb("#ffffff40"), 12f, a) }
        g.routes.forEach { r ->
            val u = ((s.tau - r.from) / r.duration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            if (u > 0f) out += line(trim(r.points.flatMap { map(it[0], it[1]) }, Easing.inOutCubic(u)), argb(r.color), r.width, a)
        }
        g.tracks.forEachIndexed { i, id ->
            val p = s.ctx.worldPos(id) ?: return@forEachIndexed
            val (px, pz) = map(p[0], p[2])
            out += circle(px, pz, if (i == 0) 13f else 8f, if (i == 0) s.accent else s.color, a, argb("#000000"), 3f)
        }
        out += OverlayOp(5)
        g.text?.let { out += text(plain(it.uppercase(), s.color), left + bw / 2, top - 34f, 34f, alpha = a, spacing = 0.12f, shadow = true) }
        return out
    }

    // ------------------------------------------------------------------ composición

    private fun card(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val (ox, oy) = enterOffset(s)
        val a = s.alpha
        val bw = W * g.w; val bh = H * g.h
        val left = c[0] - bw / 2 + ox; val top = c[1] - bh / 2 + oy
        val size = g.size ?: 58f
        val out = arrayListOf(
            rect(left, top, bw, bh, argb(g.background ?: "#0d0f12eb"), 26f, a),
            rect(left, top, 12f, bh, s.accent, 0f, a),
        )
        g.text?.let { out += text(wordRuns(s.copyEnter("fade"), it, s.color), left + 48f, top + bh * 0.3f, size, align = 1, maxW = bw - 80f, alpha = a) }
        g.subtitle?.let { out += text(plain(it, argb("#ffffffcc")), left + 48f, top + bh * 0.68f, size * 0.66f, align = 1, maxW = bw - 80f, alpha = a, bold = false) }
        return out
    }

    private fun State.copyEnter(mode: String) = State(g.copy(enter = mode), tau, life, enter, exit, ctx)

    private fun direction(s: State): List<OverlayOp> {
        val g = s.g
        val c = s.anchor() ?: return emptyList()
        val (ox, oy) = enterOffset(s)
        val a = s.alpha
        val bw = W * g.w; val bh = 150f
        val left = c[0] - bw / 2 + ox; val top = c[1] - bh / 2 + oy
        // value = giro en grados (−90 izquierda, 90 derecha, 0 recto).
        val turn = Math.toRadians((g.value ?: 90f).toDouble())
        val ix = left + 90f; val iy = top + bh / 2
        val tip = floatArrayOf(ix + sin(turn).toFloat() * 46f, iy - 6f - cos(turn).toFloat() * 46f)
        return listOfNotNull(
            rect(left, top, bw, bh, argb(g.background ?: "#1b5e3b"), 30f, a),
            line(listOf(ix, iy + 46f, ix, iy - 6f, tip[0], tip[1]), argb("#ffffff"), 14f, a, arrow = 36f),
            text(plain(g.text ?: "", s.color), left + 170f + (bw - 200f) / 2, iy - 18f, 50f, maxW = bw - 200f, alpha = a),
            g.subtitle?.let { text(plain(it, argb("#ffffffcc")), left + 170f + (bw - 200f) / 2, iy + 34f, 34f, maxW = bw - 200f, alpha = a, bold = false) },
        )
    }

    private fun band(s: State): List<OverlayOp> {
        val g = s.g
        val a = s.alpha
        val u = Easing.outCubic(s.enter)
        val bh = (g.size ?: 54f) * 2.3f
        val top = g.y * H - bh / 2
        return listOfNotNull(
            rect(0f, top, W * u, bh, argb(g.background ?: "#000000cc"), 0f, a),
            rect(0f, top, 14f, bh, s.accent, 0f, a),
            g.text?.let { text(wordRuns(s.copyEnter("palabras"), it, s.color), W * 0.08f, g.y * H, g.size ?: 54f, align = 1, maxW = W * 0.86f, alpha = a) },
        )
    }

    /** Cortina: un panel de color cubre la pantalla y se retira (revelación / transición). */
    private fun curtain(s: State): List<OverlayOp> {
        val g = s.g
        val d = g.animDuration.coerceAtLeast(0.1f)
        val k = Easing.inOutCubic((s.tau / d).coerceIn(0f, 1f))
        val col = argb(g.background ?: "#000000")
        return when (g.direction) {
            "vertical" -> listOf(rect(0f, H * k, W, H * (1 - k), col), rect(0f, H * k - 10f, W, 10f, s.accent))
            else -> listOf(rect(W * k, 0f, W * (1 - k), H, col), rect(W * k - 12f, 0f, 12f, H, s.accent))
        }.filter { (it.w > 0f && it.h > 0f) }
    }

    // ------------------------------------------------------------------ subtítulos

    /**
     * Subtítulos por palabra: muestra el grupo activo, resalta la palabra que suena y colorea
     * las palabras clave. Fondo con contorno y sombra; siempre dentro de la zona segura.
     */
    private fun subtitles(s: State): List<OverlayOp> {
        val g = s.g
        if (g.words.isEmpty()) return emptyList()
        val tau = s.tau
        // Grupo activo: el último cuyo inicio ya pasó y que no terminó hace más de 0,35 s.
        val groups = g.words.groupBy { it.g }
        val active = groups.entries.lastOrNull { (_, ws) -> tau >= ws.first().t - 0.05f } ?: return emptyList()
        val ws = active.value
        val next = groups[active.key + 1]?.first()?.t
        val endT = next ?: (ws.last().e + 0.35f)
        if (tau > endT) return emptyList()
        val size = g.size ?: 64f
        val y = g.y.coerceIn(SAFE_TOP + 0.04f, SAFE_BOTTOM - 0.02f) * H
        val appear = ((tau - ws.first().t + 0.05f) / 0.12f).coerceIn(0f, 1f)
        // Entrada del grupo: sube unos px con rebote; la palabra que se oye crece y se eleva.
        val rise = (1f - outBack(((tau - ws.first().t + 0.05f) / 0.22f).coerceIn(0f, 1f))) * size * 0.35f
        val runs = ws.map { w ->
            val speaking = tau >= w.t && tau < w.e + 0.05f
            val spoken = tau >= w.t
            val pop = if (speaking) outBack(((tau - w.t) / 0.16f).coerceIn(0f, 1f)) else 0f
            val col = when {
                speaking && w.key -> argb("#111111")
                speaking -> s.accent
                w.key -> argb("#7fd4ff")
                spoken -> s.color
                else -> withAlpha(s.color, 0.78f)
            }
            // Palabra clave mientras se pronuncia: resaltador de color de acento detrás.
            TextRun(if (g.outline == "upper") w.w.uppercase() else w.w, col, bg = if (speaking && w.key) s.accent else 0,
                s = 1f + 0.12f * pop, dy = rise - size * 0.06f * pop)
        }
        return listOf(
            text(runs, W / 2, y, size, maxW = W * (1f - 2 * SAFE_SIDE) * 0.92f, alpha = appear,
                outline = argb(g.outline?.takeIf { it.startsWith("#") } ?: "#000000"), ow = if (g.outlineWidth > 0f) g.outlineWidth else size * 0.12f, shadow = g.shadow),
        )
    }

    /** Ancho aproximado de un texto (para comprobaciones de recorte sin fuente real). */
    fun approxWidth(text: String, size: Float): Float = text.length * size * 0.56f

}
