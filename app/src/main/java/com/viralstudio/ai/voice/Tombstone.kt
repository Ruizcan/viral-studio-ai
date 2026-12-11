package com.viralstudio.ai.voice

/**
 * Resumen legible del «tombstone» que Android guarda cuando un proceso muere por un fallo nativo
 * (ApplicationExitInfo.getTraceInputStream() en REASON_CRASH_NATIVE, formato protobuf de
 * system/core/debuggerd/proto/tombstone.proto). Sin dependencias: decodifica sólo los campos útiles
 * (señal, mensaje de abort, pila del hilo que falló). JVM pura para poder probarlo.
 */
object Tombstone {
    private class Field(val num: Int, val varint: Long?, val bytes: ByteArray?)

    private fun parse(b: ByteArray): List<Field>? {
        val out = ArrayList<Field>()
        var i = 0
        fun varint(): Long? {
            var r = 0L; var s = 0
            while (i < b.size && s < 64) { val c = b[i++].toInt() and 0xff; r = r or ((c and 0x7f).toLong() shl s); if (c < 0x80) return r; s += 7 }
            return null
        }
        while (i < b.size) {
            val key = varint() ?: return null
            val num = (key ushr 3).toInt(); if (num <= 0) return null
            when ((key and 7).toInt()) {
                0 -> out += Field(num, varint() ?: return null, null)
                1 -> { if (i + 8 > b.size) return null; var v = 0L; for (k in 0 until 8) v = v or ((b[i + k].toLong() and 0xff) shl (8 * k)); i += 8; out += Field(num, v, null) }
                2 -> { val n = varint()?.toInt() ?: return null; if (n < 0 || i + n > b.size) return null; out += Field(num, null, b.copyOfRange(i, i + n)); i += n }
                5 -> { if (i + 4 > b.size) return null; var v = 0L; for (k in 0 until 4) v = v or ((b[i + k].toLong() and 0xff) shl (8 * k)); i += 4; out += Field(num, v, null) }
                else -> return null
            }
        }
        return out
    }

    private fun List<Field>.str(n: Int) = firstOrNull { it.num == n && it.bytes != null }?.bytes?.toString(Charsets.UTF_8)
    private fun List<Field>.num(n: Int) = firstOrNull { it.num == n && it.varint != null }?.varint

    /** Devuelve el resumen, o null si los bytes no parecen un tombstone. */
    fun summarize(bytes: ByteArray, maxFrames: Int = 40): String? {
        val top = parse(bytes) ?: return null
        val tid = top.num(6)
        val sig = top.firstOrNull { it.num == 10 && it.bytes != null }?.let { parse(it.bytes!!) }
        val sb = StringBuilder()
        if (sig != null) {
            sb.append("Señal ${sig.num(1) ?: "?"} ${sig.str(2) ?: ""} (${sig.str(4) ?: "código ${sig.num(3) ?: "?"}"})")
            if ((sig.num(8) ?: 0L) != 0L) sb.append(" · dirección 0x").append(java.lang.Long.toHexString(sig.num(9) ?: 0))
            sb.append('\n')
        }
        top.str(14)?.takeIf { it.isNotBlank() }?.let { sb.append("Mensaje de abort: ").append(it.trim()).append('\n') }
        top.filter { it.num == 15 && it.bytes != null }.mapNotNull { parse(it.bytes!!)?.str(1) }.forEach { sb.append("Causa probable: ").append(it).append('\n') }
        val threads = top.filter { it.num == 16 && it.bytes != null }.mapNotNull { parse(it.bytes!!) }
            .mapNotNull { e -> e.firstOrNull { it.num == 2 && it.bytes != null }?.let { parse(it.bytes!!) }?.let { (e.num(1) ?: -1L) to it } }
        val crash = threads.firstOrNull { it.first == tid }?.second ?: threads.firstOrNull()?.second
        if (crash != null) {
            sb.append("Hilo ${crash.num(1) ?: tid ?: "?"} «${crash.str(2) ?: ""}»:\n")
            crash.filter { it.num == 4 && it.bytes != null }.mapNotNull { parse(it.bytes!!) }.take(maxFrames).forEachIndexed { k, f ->
                val fn = f.str(4)?.takeIf { it.isNotEmpty() }?.let { " ($it+${f.num(5) ?: 0})" } ?: ""
                sb.append("  #%02d pc %08x  %s%s\n".format(k, f.num(1) ?: 0L, f.str(6) ?: "?", fn))
            }
        }
        return sb.toString().trimEnd().ifEmpty { null }
    }
}
