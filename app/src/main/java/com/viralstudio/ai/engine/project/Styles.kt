package com.viralstudio.ai.engine.project

/** Estilos visuales: valores por defecto de postproceso y de los textos. */
object Styles {
    val NAMES = listOf("cinematico", "documental", "neon", "pastel", "medico")
    val LABELS = mapOf("cinematico" to "Cinematográfico", "documental" to "Documental", "neon" to "Neón", "pastel" to "Pastel", "medico" to "Médico 3D")

    fun post(style: String): PostFrame = when (style) {
        "documental" -> PostFrame(1.0f, 0.18f, 0.8f, 0.96f, 1.03f, 0.22f, 0.015f, Rgba.parse("#f4f7ff").rgb())
        "neon" -> PostFrame(1.0f, 0.85f, 0.55f, 1.28f, 1.12f, 0.42f, 0.02f, Rgba.parse("#f6ecff").rgb())
        "pastel" -> PostFrame(1.08f, 0.3f, 0.75f, 0.85f, 0.94f, 0.14f, 0.01f, Rgba.parse("#fff3f6").rgb())
        // Estudio médico: limpio y luminoso, poco bloom, viñeta suave, sin grano.
        "medico" -> PostFrame(0.96f, 0.08f, 0.92f, 1.06f, 1.06f, 0.14f, 0.004f, Rgba.parse("#f3fcff").rgb())
        else -> PostFrame(1.0f, 0.38f, 0.8f, 1.06f, 1.08f, 0.36f, 0.025f, Rgba.parse("#fff6ea").rgb())
    }

    fun accent(style: String): String = when (style) {
        "documental" -> "#ffd166"
        "neon" -> "#ff4fd8"
        "pastel" -> "#ff8fab"
        "medico" -> "#14b8c6"
        else -> "#ffb347"
    }

    fun withOverrides(base: PostFrame, o: PostSpec?): PostFrame {
        if (o == null) return base
        return PostFrame(
            o.exposure ?: base.exposure, o.bloom ?: base.bloom, o.bloomThreshold ?: base.bloomThreshold,
            o.saturation ?: base.saturation, o.contrast ?: base.contrast, o.vignette ?: base.vignette,
            o.grain ?: base.grain, o.tint?.let { Rgba.parseOr(it, Rgba.WHITE).rgb() } ?: base.tint,
        )
    }
}

/** Niveles de calidad configurables. */
data class QualityLevel(
    val id: String,
    val label: String,
    /** Muestras MSAA (0 = sin antialiasing por hardware). */
    val msaa: Int,
    val shadowSize: Int,
    /** Filtrado PCF de sombras (muestras por lado). */
    val pcf: Int,
    val bloom: Boolean,
    val dof: Boolean,
    /** Multiplicador de detalle geométrico procedural. */
    val detail: Float,
    /** Escala de resolución interna (1 = nativa). */
    val renderScale: Float,
    /** Resolución de las texturas procedurales horneadas (ancho; alto = ancho/2). */
    val bakeSize: Int,
) {
    companion object {
        val LOW = QualityLevel("bajo", "Bajo (rápido)", 0, 1024, 1, true, false, 0.6f, 0.75f, 512)
        val MEDIUM = QualityLevel("medio", "Medio", 4, 1024, 2, true, true, 1f, 1f, 1024)
        val HIGH = QualityLevel("alto", "Alto (lento)", 4, 2048, 3, true, true, 1.3f, 1f, 2048)
        val ALL = listOf(LOW, MEDIUM, HIGH)
        fun of(id: String): QualityLevel = ALL.firstOrNull { it.id == id } ?: MEDIUM
    }
}

/** Índices de las texturas procedurales que hornea el shader bake.frag. */
object ProceduralTextures {
    val NAMES = listOf(
        "earth", "moon", "mars", "mercury", "venus", "jupiter", "saturn", "uranus", "neptune", "sun",
        "brain", "skin", "wood", "marble", "rock", "sand", "grass", "water", "leaves", "metal",
        "checker", "stripes", "noise", "nebula", "clouds", "rings", "lava", "fabric", "bark", "snow",
        // histología (fase 3)
        "fat", "collagen", "muscle", "epithelium", "bone",
        // sombra de contacto suave (opacidad radial en alfa, para discos bajo objetos)
        "sombra",
    )
    fun index(name: String?): Int = if (name == null) -1 else NAMES.indexOf(name)
    val CLOUDS = NAMES.indexOf("clouds")
    val SOMBRA = NAMES.indexOf("sombra")
}
