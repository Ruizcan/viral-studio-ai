package com.viralstudio.ai.engine.project

/**
 * Preprocesado de los shaders v2 (Kotlin puro, probado en JVM). Es el MISMO algoritmo que
 * usan scripts/validate-shaders.sh y el arnés WebGL2:
 *  - `#include "x.glsl"` se sustituye por el contenido del archivo;
 *  - los `#define` de la variante se insertan justo después de la línea 1 (`#version`).
 */
object ShaderSource {
    private val INCLUDE = Regex("""^\s*#include\s+"([^"]+)"""")

    fun preprocess(name: String, read: (String) -> String, defines: List<String> = emptyList()): String {
        val lines = read(name).split('\n')
        val out = ArrayList<String>(lines.size + defines.size + 8)
        lines.forEachIndexed { i, l ->
            val m = INCLUDE.find(l)
            out += if (m != null) read(m.groupValues[1]) else l
            if (i == 0) defines.forEach { out += "#define $it" }
        }
        return out.joinToString("\n")
    }
}
