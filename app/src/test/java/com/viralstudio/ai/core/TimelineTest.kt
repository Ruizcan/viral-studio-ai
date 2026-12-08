package com.viralstudio.ai.core

import com.viralstudio.ai.core.timeline.Easing
import com.viralstudio.ai.core.timeline.Extrapolate
import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.core.timeline.Sequence
import com.viralstudio.ai.core.timeline.SpringConfig
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.core.timeline.interpolate
import com.viralstudio.ai.core.timeline.spring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineTest {
    private val eps = 1e-4f

    @Test fun interpolateLinearAndClamp() {
        val r = floatArrayOf(0f, 10f)
        val o = floatArrayOf(0f, 100f)
        assertEquals(50f, interpolate(5f, r, o), eps)
        assertEquals(0f, interpolate(-5f, r, o), eps)
        assertEquals(100f, interpolate(15f, r, o), eps)
    }

    @Test fun interpolateExtendAndIdentity() {
        val r = floatArrayOf(0f, 10f)
        val o = floatArrayOf(0f, 100f)
        assertEquals(150f, interpolate(15f, r, o, extrapolateRight = Extrapolate.EXTEND), eps)
        assertEquals(-50f, interpolate(-5f, r, o, extrapolateLeft = Extrapolate.EXTEND), eps)
        assertEquals(15f, interpolate(15f, r, o, extrapolateRight = Extrapolate.IDENTITY), eps)
    }

    @Test fun interpolateMultiSegment() {
        val r = floatArrayOf(0f, 10f, 20f)
        val o = floatArrayOf(0f, 1f, 0f)
        assertEquals(1f, interpolate(10f, r, o), eps)
        assertEquals(0.5f, interpolate(15f, r, o), eps)
        assertEquals(0.5f, interpolate(5f, r, o), eps)
    }

    @Test(expected = IllegalArgumentException::class)
    fun interpolateRejectsNonMonotonicRange() {
        interpolate(1f, floatArrayOf(0f, 0f), floatArrayOf(0f, 1f))
    }

    @Test fun easingsHitEndpoints() {
        val all = listOf(Easing.linear, Easing.inQuad, Easing.outQuad, Easing.inOutCubic, Easing.outCubic,
            Easing.inOutSine, Easing.outExpo, Easing.cinematic, Easing.bezier(0.25f, 0.1f, 0.25f, 1f))
        all.forEach {
            assertEquals(0f, it(0f), 1e-3f)
            assertEquals(1f, it(1f), 1e-3f)
        }
    }

    @Test fun bezierIsMonotonicForMonotonicCurve() {
        val e = Easing.bezier(0.45f, 0.05f, 0.15f, 1f)
        var prev = -1f
        for (i in 0..200) {
            val v = e(i / 200f)
            assertTrue("no monótona en $i", v >= prev - 1e-4f)
            prev = v
        }
        // Curva CSS "ease" conocida: ease(0.5) ≈ 0.8024
        assertEquals(0.8024f, Easing.bezier(0.25f, 0.1f, 0.25f, 1f)(0.5f), 2e-3f)
    }

    @Test fun springStartsAtFromAndSettles() {
        assertEquals(0f, spring(0f, 30), eps)
        assertEquals(1f, spring(300f, 30), 1e-3f)
        assertEquals(10f, spring(0f, 30, from = 10f, to = 20f), eps)
        assertEquals(20f, spring(600f, 30, from = 10f, to = 20f), 1e-2f)
    }

    @Test fun underdampedSpringOvershoots() {
        val cfg = SpringConfig(damping = 4f, stiffness = 200f)
        val max = (0..90).maxOf { spring(it.toFloat(), 30, cfg) }
        assertTrue("debería sobrepasar 1, max=$max", max > 1.05f)
    }

    @Test fun overdampedSpringNeverOvershoots() {
        val cfg = SpringConfig(damping = 60f, stiffness = 100f)
        (0..300).forEach { assertTrue(spring(it.toFloat(), 30, cfg) <= 1f + 1e-4f) }
    }

    @Test fun sequenceWindow() {
        val s = Sequence(30, 60)
        assertTrue(!s.isActive(29))
        assertTrue(s.isActive(30))
        assertTrue(s.isActive(89))
        assertTrue(!s.isActive(90))
        assertEquals(15, s.localFrame(45))
        assertEquals(0.5f, s.progress(60f), eps)
    }

    @Test fun seededRandomIsDeterministicAndInRange() {
        val a = SeededRandom(42)
        val b = SeededRandom(42)
        val c = SeededRandom(43)
        val va = List(1000) { a.nextFloat() }
        val vb = List(1000) { b.nextFloat() }
        val vc = List(1000) { c.nextFloat() }
        assertEquals(va, vb)
        assertNotEquals(va, vc)
        va.forEach { assertTrue(it >= 0f && it < 1f) }
        val mean = va.average()
        assertEquals(0.5, mean, 0.05)
    }

    @Test fun videoConfigTiktok() {
        val c = VideoConfig.tiktok(10)
        assertEquals(1080, c.width)
        assertEquals(1920, c.height)
        assertEquals(30, c.fps)
        assertEquals(300, c.durationInFrames)
        assertEquals(0L, c.presentationTimeUs(0))
        assertEquals(1_000_000L, c.presentationTimeUs(30))
        assertEquals(33_333L, c.presentationTimeUs(1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun videoConfigRejectsOddSizes() {
        VideoConfig(1081, 1920, 30, 10)
    }
}
