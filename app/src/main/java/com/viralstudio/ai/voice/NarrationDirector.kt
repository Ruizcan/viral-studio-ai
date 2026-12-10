package com.viralstudio.ai.voice

/**
 * Director de narración: decide CÓMO debe narrarse cada escena (no QUÉ se dice). Es puro
 * (sin Android): se prueba en la JVM.
 *
 * Produce, para cada escena, ajustes que sólo se aplican si el motor los admite de verdad:
 *  - [SceneDirection.instructions]: notas de interpretación en lenguaje natural (Gemini). Van
 *    SIEMPRE separadas del texto a pronunciar (ver [GeminiTts]): el narrador no las lee.
 *  - [SceneDirection.rate]/[SceneDirection.pitch]: variaciones suaves para el TTS de Android.
 *  - [SceneDirection.exaggeration]/[SceneDirection.cfgWeight]: parámetros de Chatterbox.
 *  - [SceneDirection.pauseAfter]: silencio natural tras la escena (se añade en la mezcla).
 *
 * Los ajustes son deliberadamente moderados: exagerar el tono, el ritmo o los efectos hace
 * que la voz suene menos humana.
 */
object NarrationDirector {

    enum class Style(val id: String, val label: String, val brief: String) {
        CURIOSIDAD("curiosidad", "Curiosidades virales",
            "Narrador de videos virales de curiosidades: dinámico, con sorpresa genuina, cambios naturales de entonación y énfasis en el dato clave."),
        MEDICO("medico", "Anatomía médica",
            "Divulgador de salud: voz clara, cálida, segura y educativa, con un ritmo atractivo; pronuncia los términos médicos con precisión."),
        TERROR("terror", "Terror",
            "Narrador de historias de terror: voz contenida y cercana, tensión que crece poco a poco, pausas dramáticas antes de lo inquietante. Sin gritar ni sobreactuar."),
        HISTORIA("historia", "Historias",
            "Narrador de historias: conversacional, expresivo y emocional, como si se lo contara a un amigo."),
        HUMOR("humor", "Humor",
            "Narrador de humor: ritmo ágil, pausas cómicas antes del remate y cambios de intensidad naturales, con una sonrisa en la voz.");

        companion object {
            fun of(id: String?): Style? = values().firstOrNull { it.id == id }
        }
    }

    /** Estilo a partir del tipo de video y del género narrativo. */
    fun styleFor(kind: String, genre: String?): Style = when {
        kind == "medico" -> Style.MEDICO
        genre == "terror" -> Style.TERROR
        genre == "humor" -> Style.HUMOR
        genre == "historia" -> Style.HISTORIA
        else -> Style.CURIOSIDAD
    }

    data class SceneDirection(
        val style: Style,
        /** Notas de interpretación (no se pronuncian). */
        val instructions: String,
        val rate: Float,
        val pitch: Float,
        val exaggeration: Float,
        val cfgWeight: Float,
        /** Silencio adicional (s) después de la frase. */
        val pauseAfter: Float,
        /** Papel de la escena: gancho | desarrollo | giro | cierre. */
        val role: String,
        /**
         * Estilo CORTO para `speech_metadata.style` de Gemini 3.8 TTS. La guía oficial pide
         * frases breves (los bloques largos de «Director's Notes» hacen que la voz derive).
         */
        val shortStyle: String,
        /** Intención del fragmento (ver VoiceIntent) o null si se dedujo sólo del estilo. */
        val intent: String? = null,
        /** Silencio REAL antes de la frase (s): se inserta en la mezcla, no se pide al motor. */
        val pauseBefore: Float = 0f,
        /** Palabras con énfasis: sólo Gemini las recibe (en MAYÚSCULAS dentro del texto). */
        val emphasis: List<String> = emptyList(),
    )

    /**
     * Ajustes REALES por intención. Chatterbox: `exaggeration` escala el vector de emoción y
     * `cfg` es la guía del modelo de lenguaje (más baja = ritmo más pausado, según su
     * documentación). Android: rate/pitch suaves. Gemini: [VoiceIntent.english] como estilo.
     */
    private data class IntentMap(val exag: Float, val cfg: Float, val rate: Float, val pitch: Float)

    private fun intentMap(i: com.viralstudio.ai.narrative.story.VoiceIntent) = when (i) {
        com.viralstudio.ai.narrative.story.VoiceIntent.CALMA -> IntentMap(0.35f, 0.5f, 0.95f, 0.99f)
        com.viralstudio.ai.narrative.story.VoiceIntent.SERIEDAD -> IntentMap(0.4f, 0.5f, 0.97f, 0.98f)
        com.viralstudio.ai.narrative.story.VoiceIntent.TRISTEZA -> IntentMap(0.4f, 0.45f, 0.92f, 0.97f)
        com.viralstudio.ai.narrative.story.VoiceIntent.CURIOSIDAD -> IntentMap(0.55f, 0.45f, 1.02f, 1.02f)
        com.viralstudio.ai.narrative.story.VoiceIntent.SORPRESA -> IntentMap(0.8f, 0.35f, 1.04f, 1.04f)
        com.viralstudio.ai.narrative.story.VoiceIntent.ENTUSIASMO -> IntentMap(0.85f, 0.35f, 1.07f, 1.04f)
        com.viralstudio.ai.narrative.story.VoiceIntent.URGENCIA -> IntentMap(0.75f, 0.6f, 1.1f, 1.02f)
        com.viralstudio.ai.narrative.story.VoiceIntent.SUSPENSO -> IntentMap(0.6f, 0.3f, 0.92f, 0.97f)
        com.viralstudio.ai.narrative.story.VoiceIntent.MIEDO -> IntentMap(0.7f, 0.3f, 0.95f, 0.98f)
        com.viralstudio.ai.narrative.story.VoiceIntent.HUMOR -> IntentMap(0.7f, 0.4f, 1.05f, 1.03f)
        com.viralstudio.ai.narrative.story.VoiceIntent.IRONIA -> IntentMap(0.6f, 0.4f, 0.98f, 1.0f)
        com.viralstudio.ai.narrative.story.VoiceIntent.REVELACION -> IntentMap(0.75f, 0.3f, 0.96f, 1.0f)
    }

    /**
     * Dirección a partir de las intenciones por fragmento del guion ([cues], una por escena; si
     * una falta se usa [direct]). La identidad vocal no cambia: sólo varían los controles que
     * cada motor admite, dentro de rangos moderados.
     */
    fun fromCues(narrations: List<String>, cues: List<com.viralstudio.ai.narrative.VoiceCueSpec?>, style: Style,
                 expressiveness: Float = 0.5f, userRate: Float = 1f): List<SceneDirection> {
        val fallback = direct(narrations, style, expressiveness, userRate)
        val e = expressiveness.coerceIn(0f, 1f)
        return narrations.indices.map { i ->
            val c = cues.getOrNull(i) ?: return@map fallback[i]
            val intent = com.viralstudio.ai.narrative.story.VoiceIntent.of(c.intent) ?: return@map fallback[i]
            val m = intentMap(intent)
            val k = c.intensity.coerceIn(0f, 1f)
            val tags = c.acting.mapNotNull { com.viralstudio.ai.narrative.comp.ActingTag.of(it) }
            if (tags.isNotEmpty()) {
                // Actuación explícita del guion: cada motor recibe sólo lo que sabe interpretar.
                val a = com.viralstudio.ai.narrative.comp.ActingDirection.of(
                    com.viralstudio.ai.narrative.comp.VoiceLine(narrations[i], tags, 0, narrations[i].length, pauseBefore = c.pauseBefore, pauseAfter = c.pauseAfter))
                return@map fallback[i].copy(
                    instructions = style.brief + " Actuación: " + tags.joinToString { it.label } + ". Español latinoamericano neutro, natural y humano; nada robótico.",
                    // Android TTS: velocidad y tono son sus únicos controles reales
                    rate = (a.androidRate * userRate).coerceIn(0.5f, 2f),
                    pitch = a.androidPitch,
                    // Chatterbox LATAM: sin control de emoción comprobado → valores neutros fijos;
                    // la actuación llega por pausas reales y puntuación (nunca se leen las etiquetas)
                    exaggeration = 0.5f, cfgWeight = 0.5f,
                    pauseAfter = c.pauseAfter.coerceIn(0f, 3f),
                    pauseBefore = c.pauseBefore.coerceIn(0f, 3f),
                    // Gemini TTS: indicación expresiva corta en inglés (risas incluidas)
                    shortStyle = a.geminiStyle.ifBlank { styleWords(style) },
                    intent = a.intent?.id ?: intent.id,
                    emphasis = c.emphasis,
                )
            }
            val paceRate = when (c.pace) { "lento" -> 0.93f; "rapido" -> 1.07f; else -> 1f }
            val paceCfg = when (c.pace) { "lento" -> -0.08f; "rapido" -> 0.08f; else -> 0f }
            val degree = when { k < 0.35f -> "subtly"; k > 0.75f -> "intensely"; else -> null }
            val paceWords = when (c.pace) { "lento" -> "slow pace"; "rapido" -> "brisk pace"; else -> null }
            val short = listOfNotNull(styleWords(style), listOfNotNull(degree, intent.english).joinToString(" "), paceWords,
                if (userRate < 0.95f) "speaking slowly" else if (userRate > 1.1f) "speaking rapidly" else null).joinToString(", ")
            fallback[i].copy(
                instructions = style.brief + " Intención de esta frase: ${intent.label.lowercase()} (intensidad ${(k * 100).toInt()} %). " +
                    "Español latinoamericano neutro, natural y humano; nada robótico." + (if (c.pace != "normal") " Ritmo ${c.pace}." else ""),
                rate = (m.rate * paceRate * userRate).coerceIn(0.5f, 2f),
                pitch = m.pitch.coerceIn(0.8f, 1.2f),
                exaggeration = (m.exag + (k - 0.5f) * 0.4f + (e - 0.5f) * 0.3f).coerceIn(0.25f, 1f),
                cfgWeight = (m.cfg + paceCfg).coerceIn(0.2f, 0.7f),
                pauseAfter = c.pauseAfter.coerceIn(0f, 3f),
                pauseBefore = c.pauseBefore.coerceIn(0f, 3f),
                shortStyle = short,
                intent = intent.id,
                emphasis = c.emphasis,
            )
        }
    }

    private fun styleWords(s: Style) = when (s) {
        Style.CURIOSIDAD -> "energetic and curious, with natural surprise"
        Style.MEDICO -> "clear, warm and confident, educational"
        Style.TERROR -> "low, tense and restrained, building suspense"
        Style.HISTORIA -> "conversational and expressive storytelling"
        Style.HUMOR -> "playful and lively, with comic timing"
    }

    private data class Base(val rate: Float, val pitch: Float, val exaggeration: Float, val cfg: Float, val pause: Float)

    private fun base(s: Style) = when (s) {
        Style.CURIOSIDAD -> Base(1.04f, 1.02f, 0.6f, 0.45f, 0.10f)
        Style.MEDICO -> Base(0.98f, 1.0f, 0.45f, 0.5f, 0.15f)
        Style.TERROR -> Base(0.92f, 0.96f, 0.55f, 0.3f, 0.35f)
        Style.HISTORIA -> Base(1.0f, 1.0f, 0.55f, 0.5f, 0.15f)
        Style.HUMOR -> Base(1.05f, 1.03f, 0.65f, 0.4f, 0.20f)
    }

    /**
     * Dirección de cada escena. [expressiveness] (0–1, 0,5 = normal) escala sólo la parte
     * expresiva; [userRate] multiplica el ritmo elegido por el usuario.
     */
    fun direct(narrations: List<String>, style: Style, expressiveness: Float = 0.5f, userRate: Float = 1f): List<SceneDirection> {
        val n = narrations.size
        val e = expressiveness.coerceIn(0f, 1f)
        val b = base(style)
        return narrations.mapIndexed { i, raw ->
            val text = raw.trim()
            val role = when {
                i == 0 -> "gancho"
                i == n - 1 && n > 2 -> "cierre"
                n >= 4 && i == (n * 2) / 3 -> "giro"
                else -> "desarrollo"
            }
            val question = text.endsWith("?")
            val exclaim = text.endsWith("!")
            val suspense = text.contains("...") || text.contains("…")
            val notes = buildList {
                add(style.brief)
                add("Español latinoamericano neutro, natural y humano; nada robótico.")
                add(when (role) {
                    "gancho" -> "Es la primera frase: engancha desde la primera palabra, con intención."
                    "giro" -> "Aquí llega el giro: marca el cambio con un matiz de sorpresa."
                    "cierre" -> "Es el cierre: baja un poco la intensidad y termina con seguridad."
                    else -> "Mantén el hilo y la energía de la historia."
                })
                if (question) add("Entonación de pregunta real, con curiosidad.")
                if (exclaim) add("Sube la energía sin gritar.")
                if (suspense) add("Respeta los puntos suspensivos con una pausa breve.")
                when {
                    e < 0.35f -> add("Interpretación sobria y contenida.")
                    e > 0.7f -> add("Interpretación muy expresiva, pero creíble.")
                }
                if (userRate < 0.95f) add("Ritmo pausado.") else if (userRate > 1.1f) add("Ritmo ágil.")
            }
            val roleRate = when (role) { "gancho" -> 1.02f; "cierre" -> 0.97f; else -> 1f }
            val expr = (e - 0.5f) // -0.5..0.5
            val short = buildList {
                add(styleWords(style))
                when (role) { "gancho" -> add("hooking opening"); "giro" -> add("a hint of surprise"); "cierre" -> add("calmer conclusion") }
                if (e < 0.35f) add("subtle") else if (e > 0.7f) add("very expressive")
                if (userRate < 0.95f) add("speaking slowly") else if (userRate > 1.1f) add("speaking rapidly")
            }.joinToString(", ")
            SceneDirection(
                style = style,
                instructions = notes.joinToString(" "),
                rate = (b.rate * roleRate * userRate).coerceIn(0.5f, 2f),
                pitch = (b.pitch + if (question) 0.02f else 0f).coerceIn(0.8f, 1.2f),
                exaggeration = (b.exaggeration + expr * 0.5f + if (role == "gancho" || exclaim) 0.05f else 0f).coerceIn(0.25f, 1f),
                cfgWeight = b.cfg,
                pauseAfter = b.pause + if (suspense || role == "giro") 0.15f else 0f,
                role = role,
                shortStyle = short,
            )
        }
    }

    /**
     * Transcripción para Gemini 3.8 TTS (el campo `text` se lee LITERALMENTE): sin
     * instrucciones. Sólo se aplican recursos que la documentación oficial define como parte
     * del texto: palabras clave (*así*) en MAYÚSCULAS para el énfasis y, en terror, una pausa
     * breve (`<short pause>`) tras los puntos suspensivos.
     */
    fun geminiText(text: String, style: Style, emphasis: List<String> = emptyList()): String {
        var t = Regex("\\*([^*]+)\\*").replace(text.trim()) { it.groupValues[1].uppercase() }
        // Énfasis decidido por el director (palabras de 4+ letras; nunca siglas cortas que se deletrearían).
        emphasis.filter { it.length >= 4 }.forEach { w -> t = Regex("(?<![\\p{L}])" + Regex.escape(w) + "(?![\\p{L}])").replaceFirst(t, w.uppercase()) }
        t = t.replace("*", "").replace(Regex("\\s+"), " ")
        if (style == Style.TERROR) t = t.replace(Regex("(\\.\\.\\.|…)(?!\\s*<)"), "$1 <short pause>")
        return t.trim()
    }
}
