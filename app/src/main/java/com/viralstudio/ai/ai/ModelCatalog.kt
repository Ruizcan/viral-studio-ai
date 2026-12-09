package com.viralstudio.ai.ai

/**
 * Modelos recomendados para la IA local. Datos tomados de fuentes oficiales (tabla de
 * LiteRT-LM de Google AI Edge y fichas de litert-community). Las cifras de velocidad y RAM
 * de las fuentes se midieron en OTRO teléfono: la velocidad real se mide en el propio
 * teléfono con «Probar modelo» y aparece en el diagnóstico.
 */
data class RecommendedModel(
    val name: String,
    val pageUrl: String,
    val format: String,
    val sizeMb: Int,
    val ramEstimate: String,
    val referenceSpeed: String,
    val license: String,
    val notes: String,
)

object ModelCatalog {
    val RECOMMENDED = RecommendedModel(
        name = "Qwen2.5-1.5B-Instruct (8 bits, LiteRT-LM)",
        pageUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/tree/main",
        format = ".litertlm (variante q8)",
        sizeMb = 1598,
        ramEstimate = "≈ 1,7 GB durante la generación (medido por Google en un Samsung S25 Ultra); se recomienda un teléfono con 6 GB de RAM o más",
        referenceSpeed = "34 tok/s de generación en CPU en un Samsung S25 Ultra (gama alta); en gamas medias será bastante menor",
        license = "Apache-2.0 (uso comercial permitido)",
        notes = "Mejor equilibrio entre calidad en español y tamaño. No requiere cuenta para descargar.",
    )

    val LIGHTER = RecommendedModel(
        name = "Gemma 3 1B IT (4 bits, LiteRT-LM)",
        pageUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT/tree/main",
        format = ".litertlm (variante int4)",
        sizeMb = 529,
        ramEstimate = "Google recomienda teléfonos con ≥ 4 GB de RAM",
        referenceSpeed = "Sin cifra oficial de generación; mídela con «Probar modelo»",
        license = "Gemma Terms of Use (hay que iniciar sesión en Hugging Face y aceptar las condiciones)",
        notes = "Más ligero; guiones de menor calidad. Alternativa si el teléfono tiene poca memoria.",
    )

    val ALL = listOf(RECOMMENDED, LIGHTER)
}
