package com.viralstudio.ai.narrative.draw

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * API de dibujo vectorial 2D independiente de Android.
 *
 * El motor narrativo dibuja cada frame llamando a esta interfaz; en el teléfono la implementa
 * `CanvasGfx` (android.graphics.Canvas) y en las pruebas JVM `AwtGfx` (java.awt), lo que permite
 * verificar visualmente los frames sin dispositivo. Sólo se usa lo que ambos ofrecen igual:
 * trazados, degradados lineales/radiales, transformaciones, capas con opacidad y texto.
 */
interface Gfx {
    val width: Int
    val height: Int
    fun save()
    fun restore()
    fun translate(x: Float, y: Float)
    fun rotate(degrees: Float)
    fun scale(sx: Float, sy: Float)
    fun fill(path: VPath, paint: Paint)
    fun stroke(path: VPath, paint: Paint, width: Float, round: Boolean = true)
    /** Capa con opacidad de grupo (fundidos de escena, personajes semitransparentes). */
    fun beginLayer(alpha: Float)
    fun endLayer()
    fun clipRect(x: Float, y: Float, w: Float, h: Float)
    /** Máscara con forma arbitraria (lente, ventana, viñeta circular); se deshace con restore(). */
    fun clipPath(path: VPath)
    fun text(s: String, x: Float, y: Float, style: TextStyle)
    /** Ancho del texto con el estilo dado (para maquetar subtítulos palabra a palabra). */
    fun measure(s: String, style: TextStyle): Float

    // --- atajos -----------------------------------------------------------------------------
    fun fillRect(x: Float, y: Float, w: Float, h: Float, paint: Paint) = fill(VPath().rect(x, y, w, h), paint)
    fun fillEllipse(cx: Float, cy: Float, rx: Float, ry: Float, paint: Paint) = fill(VPath().ellipse(cx, cy, rx, ry), paint)
    fun fillCircle(cx: Float, cy: Float, r: Float, paint: Paint) = fillEllipse(cx, cy, r, r, paint)
    fun line(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint, w: Float) =
        stroke(VPath().moveTo(x0, y0).lineTo(x1, y1), paint, w)
}

data class TextStyle(
    val size: Float,
    val color: Int = Col.WHITE,
    val bold: Boolean = false,
    /** 0 = izquierda, 0.5 = centro, 1 = derecha. */
    val align: Float = 0f,
    val outline: Int = 0,
    val outlineWidth: Float = 0f,
    /** Sombra paralela suave (0 = sin sombra). */
    val shadow: Int = 0,
)

/** Pintura: color sólido o degradado. Las coordenadas de los degradados son locales. */
sealed class Paint {
    data class Solid(val color: Int) : Paint()
    data class Linear(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val colors: IntArray, val stops: FloatArray) : Paint()
    data class Radial(val cx: Float, val cy: Float, val r: Float, val colors: IntArray, val stops: FloatArray) : Paint()

    companion object {
        fun of(c: Int): Paint = Solid(c)
        fun vertical(y0: Float, y1: Float, top: Int, bottom: Int) = Linear(0f, y0, 0f, y1, intArrayOf(top, bottom), floatArrayOf(0f, 1f))
        fun radial(cx: Float, cy: Float, r: Float, inner: Int, outer: Int) = Radial(cx, cy, r, intArrayOf(inner, outer), floatArrayOf(0f, 1f))
        /** Halo: color en el centro que se desvanece a transparente. */
        fun glow(cx: Float, cy: Float, r: Float, c: Int) = Radial(cx, cy, r, intArrayOf(c, Col.alpha(c, 0f)), floatArrayOf(0f, 1f))
    }
}

/** Trazado vectorial: comandos M/L/Q/C/Z en un arreglo plano (sin dependencias de plataforma). */
class VPath {
    var cmds = ByteArray(16); private set
    var pts = FloatArray(64); private set
    var nCmd = 0; private set
    var nPts = 0; private set

    private fun cmd(c: Byte, vararg p: Float): VPath {
        if (nCmd == cmds.size) cmds = cmds.copyOf(nCmd * 2)
        if (nPts + p.size > pts.size) pts = pts.copyOf(maxOf(pts.size * 2, nPts + p.size))
        cmds[nCmd++] = c
        for (v in p) pts[nPts++] = v
        return this
    }

    fun moveTo(x: Float, y: Float) = cmd(M, x, y)
    fun lineTo(x: Float, y: Float) = cmd(L, x, y)
    fun quadTo(cx: Float, cy: Float, x: Float, y: Float) = cmd(Q, cx, cy, x, y)
    fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) = cmd(C, c1x, c1y, c2x, c2y, x, y)
    fun close() = cmd(Z)

    fun rect(x: Float, y: Float, w: Float, h: Float) = moveTo(x, y).lineTo(x + w, y).lineTo(x + w, y + h).lineTo(x, y + h).close()

    fun roundRect(x: Float, y: Float, w: Float, h: Float, r0: Float): VPath {
        val r = minOf(r0, w / 2, h / 2)
        val k = 0.5523f * r
        moveTo(x + r, y).lineTo(x + w - r, y).cubicTo(x + w - r + k, y, x + w, y + r - k, x + w, y + r)
        lineTo(x + w, y + h - r).cubicTo(x + w, y + h - r + k, x + w - r + k, y + h, x + w - r, y + h)
        lineTo(x + r, y + h).cubicTo(x + r - k, y + h, x, y + h - r + k, x, y + h - r)
        lineTo(x, y + r).cubicTo(x, y + r - k, x + r - k, y, x + r, y)
        return close()
    }

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float): VPath {
        val kx = 0.5523f * rx
        val ky = 0.5523f * ry
        moveTo(cx + rx, cy)
        cubicTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry)
        cubicTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy)
        cubicTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry)
        cubicTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy)
        return close()
    }

    /** Polígono suave (spline de Catmull-Rom cerrada) que pasa por los puntos dados. */
    fun smoothClosed(xs: FloatArray, ys: FloatArray, tension: Float = 1f): VPath {
        val n = xs.size
        moveTo(xs[0], ys[0])
        for (i in 0 until n) {
            val i0 = (i - 1 + n) % n; val i2 = (i + 1) % n; val i3 = (i + 2) % n
            val t = tension / 6f
            cubicTo(
                xs[i] + (xs[i2] - xs[i0]) * t, ys[i] + (ys[i2] - ys[i0]) * t,
                xs[i2] - (xs[i3] - xs[i]) * t, ys[i2] - (ys[i3] - ys[i]) * t,
                xs[i2], ys[i2],
            )
        }
        return close()
    }

    /** Polígono regular / estrella. */
    fun star(cx: Float, cy: Float, r: Float, inner: Float, points: Int, rot: Float = -90f): VPath {
        for (i in 0 until points * 2) {
            val rr = if (i % 2 == 0) r else inner
            val a = ((rot + i * 180f / points) * PI / 180).toFloat()
            val x = cx + cos(a) * rr; val y = cy + sin(a) * rr
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        return close()
    }

    /** Recorre los comandos (para las implementaciones de [Gfx]). */
    inline fun forEach(m: (Float, Float) -> Unit, l: (Float, Float) -> Unit, q: (Float, Float, Float, Float) -> Unit,
                       c: (Float, Float, Float, Float, Float, Float) -> Unit, z: () -> Unit) {
        var p = 0
        for (i in 0 until nCmd) {
            when (cmds[i]) {
                M -> { m(pts[p], pts[p + 1]); p += 2 }
                L -> { l(pts[p], pts[p + 1]); p += 2 }
                Q -> { q(pts[p], pts[p + 1], pts[p + 2], pts[p + 3]); p += 4 }
                C -> { c(pts[p], pts[p + 1], pts[p + 2], pts[p + 3], pts[p + 4], pts[p + 5]); p += 6 }
                else -> z()
            }
        }
    }

    companion object {
        const val M: Byte = 0; const val L: Byte = 1; const val Q: Byte = 2; const val C: Byte = 3; const val Z: Byte = 4
    }
}

/** Colores ARGB empaquetados en Int. */
object Col {
    const val WHITE = -0x1
    const val BLACK = -0x1000000
    const val CLEAR = 0

    fun argb(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun a(c: Int) = (c ushr 24) and 255
    fun r(c: Int) = (c shr 16) and 255
    fun g(c: Int) = (c shr 8) and 255
    fun b(c: Int) = c and 255

    fun hex(s: String): Int {
        val h = s.removePrefix("#")
        return when (h.length) {
            6 -> (0xFF000000 or h.toLong(16)).toInt()
            8 -> { val v = h.toLong(16); argb((v and 255).toInt(), ((v shr 24) and 255).toInt(), ((v shr 16) and 255).toInt(), ((v shr 8) and 255).toInt()) }
            else -> throw IllegalArgumentException("Color no válido: $s")
        }
    }

    fun alpha(c: Int, a: Float): Int = (c and 0xFFFFFF) or ((a(c) * a.coerceIn(0f, 1f)).roundToInt() shl 24)
    fun withA(c: Int, a: Float): Int = (c and 0xFFFFFF) or ((255 * a.coerceIn(0f, 1f)).roundToInt() shl 24)

    fun mix(x: Int, y: Int, t0: Float): Int {
        val t = t0.coerceIn(0f, 1f)
        fun m(p: Int, q: Int) = (p + (q - p) * t).roundToInt()
        return argb(m(a(x), a(y)), m(r(x), r(y)), m(g(x), g(y)), m(b(x), b(y)))
    }

    /** k > 0 aclara hacia el blanco, k < 0 oscurece hacia el negro; conserva el alfa. */
    fun shade(c: Int, k: Float): Int = if (k >= 0) mix(c, c or 0xFFFFFF, k) else mix(c, c and BLACK, -k)

    fun darker(c: Int, k: Float = 0.2f) = shade(c, -k)
    fun lighter(c: Int, k: Float = 0.2f) = shade(c, k)

    /** Multiplica (tinte de iluminación ambiental). */
    fun mul(c: Int, t: Int): Int = argb(a(c), r(c) * r(t) / 255, g(c) * g(t) / 255, b(c) * b(t) / 255)
}
