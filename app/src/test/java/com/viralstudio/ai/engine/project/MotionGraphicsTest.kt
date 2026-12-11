package com.viralstudio.ai.engine.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionGraphicsTest {
    private val ctx = MotionGraphics.Ctx(
        { id, _ -> if (id == "a") floatArrayOf(300f, 900f) else if (id == "b") floatArrayOf(800f, 1200f) else null },
        { id -> if (id == "b") floatArrayOf(30f, 0f, 40f) else floatArrayOf(0f, 0f, 0f) },
        // Proyección de prueba: vista cenital simple (x, z) → píxeles.
        { x, _, z -> floatArrayOf(540f + x * 10f, 960f - z * 10f) },
    )

    private fun sample(type: String) = GraphicSpec(
        type = type, text = "Texto de prueba", follow = if (type in listOf("etiqueta", "indicador", "ondas", "distancia")) "a" else null,
        target = if (type in listOf("flecha", "conexion", "regla", "distancia")) "b" else null,
        world = listOf(listOf(0f, 0f, 0f), listOf(0f, 0f, 30f), listOf(20f, 0f, 30f)), countDuration = 0.5f,
        points = listOf(listOf(0.2f, 0.2f), listOf(0.8f, 0.6f)), valueFrom = 0f, valueTo = 50f,
        items = listOf(GraphicItem("A", 3f), GraphicItem("B", 7f, at = 0.3f)), dateFrom = "2026-12-11", dateTo = "2027-01-11",
        bounds = listOf(0f, 0f, 100f, 100f), streets = listOf(listOf(listOf(0f, 0f), listOf(100f, 100f))),
        routes = listOf(MapRoute(listOf(listOf(0f, 0f), listOf(50f, 80f)))), tracks = listOf("a"),
        words = listOf(WordTime("Hola", 0f, 0.4f, g = 0), WordTime("mundo", 0.4f, 0.9f, key = true, g = 0)),
    )

    @Test fun everyTypeDrawsSomethingAndIsDeterministic() {
        MotionGraphics.TYPES.forEach { t ->
            val g = sample(t)
            val a = MotionGraphics.evaluate(g, 0.6f, 4f, ctx)
            assertTrue("$t no dibuja nada", a.isNotEmpty() || t == "cortina")
            assertEquals(t, a, MotionGraphics.evaluate(g, 0.6f, 4f, ctx))
        }
    }

    @Test fun outsideItsWindowNothingIsDrawn() {
        val g = sample("titulo").copy(from = 1f, to = 2f)
        assertTrue(MotionGraphics.evaluate(g, 0.5f, 4f, ctx).isEmpty())
        assertTrue(MotionGraphics.evaluate(g, 2.1f, 4f, ctx).isEmpty())
        assertTrue(MotionGraphics.evaluate(g, 1.5f, 4f, ctx).isNotEmpty())
    }

    @Test fun counterFollowsKeyframedItemsAndValueRange() {
        val c = GraphicSpec(type = "contador", items = listOf(GraphicItem(value = 30f, at = 0f), GraphicItem(value = 30f, at = 1f), GraphicItem(value = 5f, at = 2f)))
        fun shown(t: Float) = MotionGraphics.evaluate(c, t, 4f, ctx).first { it.op == 3 }.runs!!.first().t
        assertEquals("30", shown(0.9f)); assertEquals("18", shown(1.48f)); assertEquals("5", shown(3f))
    }

    @Test fun datesInterpolateByCalendar() {
        val d0 = MotionGraphics.parseDate("2026-12-11")!!
        assertEquals("11 dic 2026", MotionGraphics.formatDate(d0))
        assertEquals("1 ene 2027", MotionGraphics.formatDate(d0 + 21))
        assertEquals("29 feb 2028", MotionGraphics.formatDate(MotionGraphics.parseDate("2028-02-29")!!))
        assertEquals(null, MotionGraphics.parseDate("2026-13-01"))
    }

    @Test fun subtitlesHighlightTheSpokenWordAndStayInsideTheSafeZone() {
        val g = sample("subtitulos").copy(y = 0.98f)
        val op = MotionGraphics.evaluate(g, 0.6f, 4f, ctx).single()
        assertTrue(op.y <= MotionGraphics.SAFE_BOTTOM * MotionGraphics.H)
        // «mundo» es palabra clave: mientras se oye lleva el resaltador de acento detrás y crece.
        val mundo = op.runs!!.first { it.t == "mundo" }
        assertEquals(MotionGraphics.argb("#ffd23f"), mundo.bg)
        assertTrue(mundo.s > 1f)
        assertTrue(op.runs!!.first { it.t == "Hola" }.c != MotionGraphics.argb("#ffd23f"))
    }

    @Test fun routeIsTracedProgressivelyAndDistanceIsMeasuredInTheWorld() {
        val r = sample("ruta").copy(countDuration = 2f, text = null)
        fun len(t: Float) = MotionGraphics.evaluate(r, t, 4f, ctx).filter { it.op == 1 }.maxOf { it.pts!!.size }
        assertTrue("la ruta debe crecer", len(0.5f) < len(2.5f))
        val d = MotionGraphics.evaluate(sample("distancia"), 1f, 4f, ctx)
        // a = (0, 0, 0), b = (30, 0, 40): 50 m reales, no un número escrito a mano.
        assertTrue(d.any { op -> op.runs?.any { it.t == "50" } == true })
    }

    @Test fun trimShortensPolylineProportionally() {
        val half = MotionGraphics.trim(listOf(0f, 0f, 100f, 0f), 0.5f)
        assertEquals(50f, half[2], 1e-3f)
    }

    @Test fun localTimeContinuesAcrossShots() {
        // El mismo componente partido en dos planos: en el segundo empieza con t0 = lo ya vivido.
        val a = GraphicSpec(type = "contador", valueFrom = 0f, valueTo = 100f, countDuration = 2f, from = 0f, to = 1f, life = 2f)
        val b = a.copy(from = 0f, to = 1f, t0 = 1f)
        val endA = MotionGraphics.evaluate(a, 0.999f, 1f, ctx).first { it.op == 3 }.runs!!.first().t
        val startB = MotionGraphics.evaluate(b, 0f, 1f, ctx).first { it.op == 3 }.runs!!.first().t
        assertEquals(endA.toInt().toFloat(), startB.toInt().toFloat(), 1f)
    }
}
