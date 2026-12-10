package com.viralstudio.ai.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavPeaksTest {
    private fun wav(samples: ShortArray, channels: Int = 1, bits: Int = 16, extraChunk: Boolean = false): File {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { data.putShort(it) }
        val extra = if (extraChunk) 8 + 5 + 1 else 0
        val b = ByteBuffer.allocate(44 + extra + data.capacity()).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + extra + data.capacity()).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(24000)
            .putInt(24000 * channels * 2).putShort((channels * 2).toShort()).putShort(bits.toShort())
        if (extraChunk) { b.put("LIST".toByteArray()).putInt(5).put(ByteArray(5)).put(0) }
        b.put("data".toByteArray()).putInt(data.capacity()).put(data.array())
        return File.createTempFile("peaks", ".wav").apply { writeBytes(b.array()); deleteOnExit() }
    }

    @Test fun silenceThenLoudIsReflectedInOrder() {
        val s = ShortArray(9600) { i -> if (i < 4800) 0 else (if (i % 2 == 0) 30000 else -30000).toShort() }
        val p = WavPeaks.read(wav(s, extraChunk = true), bins = 8)!!
        assertEquals(8, p.size)
        for (i in 0 until 4) assertEquals(0f, p[i], 1e-6f)
        for (i in 4 until 8) assertTrue("bin $i = ${p[i]}", p[i] > 0.9f)
    }

    @Test fun largeBinsStayAlignedToTheirOwnSegment() {
        // 2 tramos de ~2,4 MB cada uno: el segundo debe leer su propio audio, no el final del primero
        val n = 2_400_000
        val s = ShortArray(n) { i -> if (i < n / 2) 0 else 20000 }
        val p = WavPeaks.read(wav(s), bins = 2)!!
        assertEquals(0f, p[0], 1e-6f)
        assertTrue(p[1] > 0.5f)
    }

    @Test fun nonPcm16OrNonWavReturnsNull() {
        assertNull(WavPeaks.read(wav(ShortArray(100), bits = 24)))
        val mp3 = File.createTempFile("notwav", ".mp3").apply { writeBytes(byteArrayOf(0x49, 0x44, 0x33, 3, 0, 0, 0, 0, 0, 0, 0, 0)); deleteOnExit() }
        assertNull(WavPeaks.read(mp3))
    }
}
