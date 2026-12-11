package com.viralstudio.ai.engine.project

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Control de calidad del MOVIMIENTO a partir de lo que el motor va a dibujar (sin GPU).
 *
 * Separa tres cosas que un espectador percibe distinto:
 *  - movimiento de cámara (la cámara se desplaza o gira),
 *  - movimiento de objetos (una entidad cambia de sitio en pantalla con la cámara congelada:
 *    se proyectan la posición anterior y la actual con la MISMA cámara),
 *  - eventos visuales (aparece, desaparece, cambia de escala o de brillo algo; entra o cambia
 *    un gráfico que no es subtítulo).
 * Un tramo con sólo cámara o sólo subtítulos NO cuenta como escena dinámica.
 *
 * También comprueba sujetos fuera de cuadro y textos de gráficos recortados, fuera de la zona
 * segura o demasiado pequeños para leerse en un teléfono.
 */
object MotionQc {
    /** Desplazamiento mínimo en pantalla (px del lienzo 1080×1920) para contar como movimiento. */
    const val MOVE_PX = 6f
    /** Tamaño mínimo legible de letra en el lienzo 1080×1920. */
    const val MIN_TEXT_PX = 30f
    /** Tramos sin acción visible más largos que esto se señalan. */
    const val MAX_STATIC_S = 2.5f

    data class Sample(
        val t: Float,
        val camera: Boolean,
        /** Entidades que se mueven en pantalla por sí mismas. */
        val movingObjects: Int,
        /** Piezas que aparecen, desaparecen o cambian de escala/brillo. */
        val visualEvents: Int,
        /** Cambia algún gráfico (no subtítulo). */
        val graphics: Boolean,
        /** Sólo cambian los subtítulos. */
        val subtitlesOnly: Boolean,
    ) {
        val action get() = movingObjects > 0 || visualEvents > 0 || graphics
    }

    data class Issue(val t: Float, val kind: String, val detail: String)

    data class Report(
        val samples: List<Sample>,
        val issues: List<Issue>,
        /** Fracción del tiempo con acción real (objetos, eventos o gráficos). */
        val actionShare: Float,
        val cameraOnlyShare: Float,
        val subtitlesOnlyShare: Float,
        val longestStaticSeconds: Float,
        val longestStaticAt: Float,
    ) {
        fun summary(): String = "acción real %.0f %% · sólo cámara %.0f %% · sólo subtítulos %.0f %% · tramo más largo sin acción %.1f s (en %.1f s) · %d avisos".format(
            actionShare * 100, cameraOnlyShare * 100, subtitlesOnlyShare * 100, longestStaticSeconds, longestStaticAt, issues.size)
    }

    private fun project(vp: FloatArray, p: FloatArray): FloatArray? {
        val c = M4.transformPoint(vp, p[0], p[1], p[2])
        if (c[3] <= 0.01f) return null
        return floatArrayOf(((c[0] / c[3]) * 0.5f + 0.5f) * MotionGraphics.W, (0.5f - (c[1] / c[3]) * 0.5f) * MotionGraphics.H)
    }

    private fun scaleOf(m: FloatArray) = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])

    /**
     * @param tracked entidades cuyo movimiento cuenta (null = todos los nodos con id).
     * @param subjects sujeto de cada escena (índice → id), para comprobar que está en cuadro.
     */
    fun analyze(ev: ProjectEvaluator, step: Float = 0.25f, tracked: Set<String>? = null, subjects: Map<Int, String> = emptyMap()): Report {
        val fps = ev.timeline.fps
        val total = ev.timeline.durationInFrames
        val stepF = max(1, (step * fps).toInt())
        val samples = ArrayList<Sample>()
        val issues = ArrayList<Issue>()
        var prev: SceneFrame? = null
        var f = 0
        val reportedText = HashSet<String>()
        while (f < total) {
            val sf = ev.evaluate(f).primary
            val t = f / fps.toFloat()
            val p = prev
            if (p != null && p.sceneIndex == sf.sceneIndex) {
                val cam = hypot(hypot(sf.camera.position[0] - p.camera.position[0], sf.camera.position[1] - p.camera.position[1]), sf.camera.position[2] - p.camera.position[2]) > 0.02f ||
                    hypot(hypot(sf.camera.target[0] - p.camera.target[0], sf.camera.target[1] - p.camera.target[1]), sf.camera.target[2] - p.camera.target[2]) > 0.02f
                var moving = 0
                for ((id, pos) in sf.positions) {
                    if (tracked != null && id !in tracked) continue
                    val old = p.positions[id] ?: continue
                    val a = project(sf.camera.viewProj, old) ?: continue
                    val b = project(sf.camera.viewProj, pos) ?: continue
                    val onScreen = b[0] in 0f..MotionGraphics.W && b[1] in 0f..MotionGraphics.H
                    if (onScreen && hypot(b[0] - a[0], b[1] - a[1]) > MOVE_PX) moving++
                }
                val before = HashMap<String, Pair<Float, Float>>(p.draws.size)
                p.draws.forEach { d -> before[d.nodeId] = scaleOf(d.model) to d.material.emissive.sum() }
                var events = 0
                val nowIds = HashSet<String>()
                sf.draws.forEach { d ->
                    nowIds += d.nodeId
                    val o = before[d.nodeId]
                    if (o == null) events++
                    else {
                        val s = scaleOf(d.model); val e = d.material.emissive.sum()
                        if (abs(s - o.first) > 0.04f * max(o.first, 1e-3f) || abs(e - o.second) > 0.08f) events++
                    }
                }
                events += before.keys.count { it !in nowIds }
                val gNow = sf.overlay.dropLast(sf.subtitleOps); val gOld = p.overlay.dropLast(p.subtitleOps)
                val graphics = gNow != gOld
                val subsChanged = sf.overlay.takeLast(sf.subtitleOps) != p.overlay.takeLast(p.subtitleOps)
                samples += Sample(t, cam, moving, events, graphics, subsChanged && !graphics && moving == 0 && events == 0)
            }
            // Sujeto del plano en cuadro.
            subjects[sf.sceneIndex]?.let { id ->
                val pos = sf.positions[id]
                val s = pos?.let { project(sf.camera.viewProj, it) }
                if (pos != null && (s == null || s[0] !in -40f..MotionGraphics.W + 40f || s[1] !in -40f..MotionGraphics.H + 40f))
                    issues += Issue(t, "sujeto_fuera", "El sujeto '$id' está fuera de cuadro")
            }
            // Textos de gráficos: recortes, zona segura y legibilidad.
            sf.overlay.filter { it.op == 3 && it.alpha > 0.5f }.forEach { op ->
                val runs = op.runs ?: return@forEach
                val words = runs.joinToString(" ") { it.t }
                val width = MotionGraphics.approxWidth(words, op.size)
                val lineW = if (op.maxW > 0f) minOf(width, op.maxW) else width
                val left = when (op.align) { 1 -> op.x; 2 -> op.x - lineW; else -> op.x - lineW / 2 }
                val key = "${words.take(24)}|${op.size.toInt()}"
                if ((left < 0f || left + lineW > MotionGraphics.W || op.y < 0f || op.y > MotionGraphics.H) && reportedText.add("cut$key"))
                    issues += Issue(t, "texto_recortado", "«${words.take(40)}» se sale del encuadre")
                else if ((op.y < MotionGraphics.SAFE_TOP * MotionGraphics.H * 0.6f || op.y > MotionGraphics.SAFE_BOTTOM * MotionGraphics.H + 40f) && reportedText.add("safe$key"))
                    issues += Issue(t, "zona_segura", "«${words.take(40)}» queda bajo la interfaz de las apps verticales")
                if (op.size < MIN_TEXT_PX && reportedText.add("small$key"))
                    issues += Issue(t, "texto_pequeno", "«${words.take(40)}» mide ${op.size.toInt()} px: poco legible en un teléfono")
            }
            prev = sf
            f += stepF
        }
        // Tramos sin acción real (aunque se mueva la cámara o cambien los subtítulos).
        var longest = 0f; var longestAt = 0f; var run = 0f; var runStart = 0f
        samples.forEach { s ->
            if (s.action) { run = 0f } else { if (run == 0f) runStart = s.t - step; run += step; if (run > longest) { longest = run; longestAt = runStart } }
        }
        var cur = 0f; var curStart = -1f
        samples.forEach { s ->
            if (!s.action) { if (curStart < 0) curStart = s.t - step; cur += step } else {
                if (cur > MAX_STATIC_S) issues += Issue(curStart, "sin_accion", "%.1f s sin movimiento de objetos ni eventos visuales".format(cur))
                cur = 0f; curStart = -1f
            }
        }
        if (cur > MAX_STATIC_S) issues += Issue(curStart, "sin_accion", "%.1f s sin movimiento de objetos ni eventos visuales".format(cur))
        val n = samples.size.coerceAtLeast(1).toFloat()
        return Report(
            samples, issues.sortedBy { it.t },
            samples.count { it.action } / n,
            samples.count { !it.action && it.camera } / n,
            samples.count { it.subtitlesOnly && !it.camera } / n,
            longest, longestAt,
        )
    }
}
