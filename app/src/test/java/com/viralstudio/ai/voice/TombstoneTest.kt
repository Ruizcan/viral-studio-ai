package com.viralstudio.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Tombstone de prueba construido con el esquema de debuggerd (tombstone.proto). */
class TombstoneTest {
    private class P { val o = ByteArrayOutputStream()
        fun v(x: Long) { var y = x; while (y and 0x7fL.inv() != 0L) { o.write(((y and 0x7f) or 0x80).toInt()); y = y ushr 7 }; o.write(y.toInt()) }
        fun int(n: Int, x: Long) = apply { v((n shl 3).toLong()); v(x) }
        fun bytes(n: Int, b: ByteArray) = apply { v(((n shl 3) or 2).toLong()); v(b.size.toLong()); o.write(b) }
        fun str(n: Int, s: String) = bytes(n, s.toByteArray())
        fun msg(n: Int, p: P) = bytes(n, p.o.toByteArray())
    }

    @Test fun summarizesSignalAbortAndCrashingThread() {
        val frame0 = P().int(1, 0x1234).str(4, "MlasGemmU8X8Operation").int(5, 88).str(6, "/data/app/x/lib/arm64/libonnxruntime.so")
        val frame1 = P().int(1, 0x50).str(6, "/apex/com.android.runtime/lib64/bionic/libc.so")
        val crashing = P().int(1, 4242).str(2, "DefaultDispatch").msg(4, frame0).msg(4, frame1)
        val other = P().int(1, 4000).str(2, "main").msg(4, P().int(1, 1).str(6, "libart.so"))
        val t = P().int(5, 4000).int(6, 4242)
            .msg(10, P().int(1, 11).str(2, "SIGSEGV").int(3, 1).str(4, "SEGV_MAPERR").int(8, 1).int(9, 0xdead))
            .str(14, "")
            .msg(16, P().int(1, 4000).msg(2, other))
            .msg(16, P().int(1, 4242).msg(2, crashing))
        val s = Tombstone.summarize(t.o.toByteArray())!!
        assertTrue(s, s.startsWith("Señal 11 SIGSEGV (SEGV_MAPERR) · dirección 0xdead"))
        assertTrue(s, "Hilo 4242 «DefaultDispatch»" in s)
        assertTrue(s, "#00 pc 00001234  /data/app/x/lib/arm64/libonnxruntime.so (MlasGemmU8X8Operation+88)" in s)
        assertTrue(s, "#01 pc 00000050  /apex/com.android.runtime/lib64/bionic/libc.so" in s)
        assertTrue(s, "libart.so" !in s)
        assertEquals(1, Regex("Mensaje de abort").findAll(Tombstone.summarize(P().str(14, "abort: boom").o.toByteArray())!!).count())
    }

    @Test fun rejectsGarbage() {
        assertNull(Tombstone.summarize(byteArrayOf(0x07, 0x01)))
        assertNull(Tombstone.summarize(ByteArray(0)))
    }
}
