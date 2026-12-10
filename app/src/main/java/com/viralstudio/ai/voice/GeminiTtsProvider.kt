package com.viralstudio.ai.voice

import android.content.Context
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import com.viralstudio.ai.generator.AiModels
import java.net.URL
import java.net.URLEncoder

/** Ajustes de Gemini (sin secretos: los secretos van en [SecretStore]). */
class GeminiSettings(context: Context) {
    private val p = context.getSharedPreferences("voice_gemini", Context.MODE_PRIVATE)
    /** proxy = servidor propio (recomendado) · clave = clave del usuario guardada en el teléfono. */
    var mode: String get() = p.getString("mode", "proxy")!!; set(v) = p.edit().putString("mode", v).apply()
    var proxyUrl: String get() = p.getString("proxy", "")!!; set(v) = p.edit().putString("proxy", v.trim().trimEnd('/')).apply()
    /** Modelo de VOZ (independiente del de guion). Un modelo retirado pasa a su sustituto. */
    var model: String
        get() { val m = p.getString("model", GeminiApi.MODELS[0])!!; return AiModels.migrate(m, AiModels.Task.VOICE)?.also { model = it } ?: m }
        set(v) = p.edit().putString("model", v).apply()
    /** Narrar todo el video en una sola solicitud cuando sea viable (ahorra cuota). */
    var wholeNarration: Boolean get() = p.getBoolean("whole", true); set(v) = p.edit().putBoolean("whole", v).apply()
    /** Modelos que rechazaron la narración completa con varias frases (se narra frase a frase). */
    var multiUnsupported: Set<String> get() = p.getStringSet("multi_no", emptySet())!!; set(v) = p.edit().putStringSet("multi_no", v).apply()
    /** Cuenta un rechazo (400) de la narración completa y devuelve los seguidos. */
    fun multiFailure(model: String): Int { val n = p.getInt("multi_fail_$model", 0) + 1; p.edit().putInt("multi_fail_$model", n).apply(); return n }
    fun multiOk(model: String) = p.edit().remove("multi_fail_$model").apply()
    var voice: String get() = p.getString("voice", "Kore")!!; set(v) = p.edit().putString("voice", v).apply()
    /** Autorización explícita para enviar el TEXTO de la narración a Google. */
    var consent: Boolean get() = p.getBoolean("consent", false); set(v) = p.edit().putBoolean("consent", v).apply()
    var requests: Int get() = p.getInt("requests", 0); set(v) = p.edit().putInt("requests", v).apply()
}

/**
 * Gemini TTS (en línea, opcional). Sólo se envía el texto de cada frase y su estilo corto;
 * nunca imágenes, proyectos ni archivos. Requiere autorización explícita ([GeminiSettings.consent]).
 *
 * Dos formas de conexión, ninguna con claves en el código ni en la APK:
 *  - «proxy»: el servidor propio del usuario (p. ej. el Worker gratuito de
 *    `tools/gemini-proxy`) guarda la clave; el teléfono sólo tiene un token revocable.
 *  - «clave»: la clave del usuario guardada cifrada en el teléfono ([SecretStore]). Se envían
 *    además las cabeceras de restricción por app Android (paquete + huella del certificado),
 *    para que la clave pueda restringirse a esta app en Google Cloud.
 *
 * Gratis: con un proyecto SIN facturación, Google responde 429 cuando se agota la cuota y no
 * cobra nada. La app nunca activa facturación ni cambia de modelo a uno de pago.
 */
class GeminiTtsProvider(private val context: Context) : VoiceProvider {
    companion object {
        /**
         * Texto máximo (texto + estilos) para narrar todo de una vez: ≈ 1000 tokens, muy por debajo
         * de la entrada del modelo (8192) y por debajo del tope de 4000 del servidor propio.
         */
        const val MAX_WHOLE_CHARS = 3800
    }
    val settings = GeminiSettings(context)
    private val secrets = SecretStore(context)

    override val id = "gemini"
    override val title = "Gemini TTS (en línea)"
    override val capabilities = Capabilities(
        offline = false, sendsTextOnline = true, styleInstructions = true, rate = true, pitch = false,
        expressiveness = true, wordTimings = false, emphasis = true,
    )
    override val requirements = listOf(
        "Conexión a Internet mientras se narra.",
        "Un proyecto gratuito de Google AI Studio SIN facturación (cuota gratuita).",
        "Tu propio servidor (recomendado, gratis con Cloudflare Workers) o tu clave guardada en este teléfono.",
        "Tu autorización para enviar a Google el texto de la narración (sólo el texto).",
    )
    override val limitations = listOf(
        "En el nivel gratuito, Google indica que puede usar los datos enviados para mejorar sus productos.",
        "La cuota gratuita es limitada: al agotarse se pausa la voz y se continúa más tarde.",
        "No informa el instante de cada palabra: los subtítulos se reparten dentro de la duración real de cada frase.",
        "El acento depende de la voz elegida: para acento latinoamericano usa una voz de la biblioteca es-MX / es-US.",
    )

    override fun availability(): Availability = when {
        !settings.consent -> Availability(false, "Falta tu autorización para enviar el texto a Google.", "Actívala en Voz › Gemini.")
        settings.mode == "proxy" && settings.proxyUrl.isBlank() -> Availability(false, "Falta la dirección de tu servidor.", "Configúrala en Voz › Gemini.")
        settings.mode == "proxy" && !secrets.has(SecretStore.PROXY_TOKEN) -> Availability(false, "Falta el token de tu servidor.", "Configúralo en Voz › Gemini.")
        settings.mode == "clave" && !secrets.has(SecretStore.GEMINI_KEY) -> Availability(false, "Falta tu clave de Gemini.", "Configúrala en Voz › Gemini.")
        else -> http.ledger.status(settings.model, http::localTime).let { st ->
            if (!st.usable) Availability(false, "${settings.model}: ${st.label}.", "Elige el otro modelo de voz gratuito o Chatterbox, o espera.")
            else Availability(true, "Listo · ${settings.model} · voz ${settings.voice} · " + if (settings.mode == "proxy") "servidor propio" else "clave en el teléfono")
        }
    }

    override suspend fun voices(): List<VoiceOption> {
        val pre = GeminiApi.PREBUILT.map { (n, d) -> VoiceOption(n, "$n · $d", "Voz prediseñada (multilingüe; el idioma se detecta del texto)", "auto", false) }
        if (!availability().ready) return pre
        // Biblioteca ampliada: voces con acento latinoamericano (si el servicio las ofrece).
        val q = GeminiApi.LATAM_CODES.joinToString("&") { "language_code=" + URLEncoder.encode(it, "UTF-8") } + "&page_size=200"
        val lib = runCatching { GeminiApi.parseVoices(call("GET", "/v1beta/voices?$q", null, 30_000)) }.getOrDefault(emptyList())
        return lib + pre
    }

    override suspend fun open(): VoiceSession {
        val a = availability()
        if (!a.ready) throw VoiceException("Gemini no está listo: ${a.status} ${a.action ?: ""}".trim(),
            if (!settings.consent) VoiceException.Kind.CONSENT else VoiceException.Kind.AUTH)
        val model = settings.model
        return object : VoiceSession {
            override val model = model
            override val loadSeconds = 0.0
            override suspend fun speak(request: SpeechRequest, workDir: File): SpokenScene {
                val text = NarrationDirector.geminiText(request.text, request.direction.style, request.direction.emphasis)
                val body = GeminiApi.requestBody(model, text, request.direction.shortStyle, request.voice ?: settings.voice)
                val resp = call("POST", "/v1beta/interactions", body, 120_000, GeminiHttp.CallTag(AiModels.Task.VOICE, model))
                settings.requests = settings.requests + 1
                val bytes = GeminiApi.audioBytes(resp) ?: throw VoiceException("Voz · $model: Gemini respondió sin audio. Respuesta: ${resp.take(200)}", model = model)
                val pcm = decode(bytes)
                if (pcm.seconds < 0.2f) throw VoiceException("Voz · $model: Gemini devolvió un audio vacío.", model = model)
                return SpokenScene(pcm, null)
            }

            override suspend fun speakAll(requests: List<SpeechRequest>, workDir: File): BatchSpeech? {
                if (!settings.wholeNarration || requests.size < 2 || model in settings.multiUnsupported) return null
                // Viable: muy por debajo de la entrada máxima (8192 tokens) y del audio máximo (≈ 10 min).
                val voice = requests.first().voice ?: settings.voice
                val parts = requests.map { NarrationDirector.geminiText(it.text, it.direction.style, it.direction.emphasis) to it.direction.shortStyle }
                if (parts.sumOf { it.first.length + (it.second?.length ?: 0) } > MAX_WHOLE_CHARS) return null
                val resp = try {
                    call("POST", "/v1beta/interactions", GeminiApi.requestBodyMulti(model, parts, voice), 240_000, GeminiHttp.CallTag(AiModels.Task.VOICE, model))
                } catch (e: VoiceException) {
                    // 400: el servicio no aceptó esta solicitud → este video se narra frase a frase. Tras
                    // dos rechazos seguidos se deja de intentar con ese modelo (no se gasta cuota).
                    if (e.http == 400) {
                        if (settings.multiFailure(model) >= 2) settings.multiUnsupported = settings.multiUnsupported + model
                        return null
                    }
                    throw e
                }
                settings.multiOk(model)
                settings.requests = settings.requests + 1
                val blocks = GeminiApi.audioBlocks(resp).map(::decode).filter { it.seconds > 0.05f }
                if (blocks.isEmpty()) throw VoiceException("Voz · $model: Gemini respondió sin audio. Respuesta: ${resp.take(200)}", model = model)
                if (blocks.size == requests.size)
                    return BatchSpeech(blocks.map { SpokenScene(it, null) }, listOf("Narración completa en 1 solicitud: el servicio devolvió un audio por frase (división exacta)."))
                val rate = blocks.first().rate
                val full = Pcm(rate, blocks.flatMap { it.data.asIterable() }.toFloatArray())
                val split = com.viralstudio.ai.audio.NarrationSplitter.split(full, requests.map { it.text }, requests.map { it.direction.rate })
                if (split.scenes.any { it.seconds < 0.15f }) throw VoiceException("Voz · $model: no se pudo dividir la narración completa en frases (una quedó vacía).", model = model)
                return BatchSpeech(split.scenes.map { SpokenScene(it, null) },
                    listOf("Narración completa en 1 solicitud (en vez de ${requests.size}): %.1f s de audio.".format(full.seconds)) + split.notes)
            }
            override fun close() {}
        }
    }

    private val http = GeminiHttp(context)

    private fun decode(bytes: ByteArray): Pcm = runCatching { Pcm.readWav(bytes) }.getOrElse {
        // Por si el servicio devolviera PCM sin cabecera (audio/l16, 24 kHz, mono)
        val n = bytes.size / 2
        Pcm(24_000, FloatArray(n) { i -> ((bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)).toShort() / 32768f })
    }

    /** Llamada HTTP cancelable (transporte compartido con el guion): al cancelar se corta la conexión. */
    private suspend fun call(method: String, path: String, body: String?, timeoutMs: Int, tag: GeminiHttp.CallTag? = null): String = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            val ref = java.util.concurrent.atomic.AtomicReference<java.net.HttpURLConnection?>()
            cont.invokeOnCancellation { runCatching { ref.get()?.disconnect() } }
            val r = runCatching { http.request(method, path, body, timeoutMs, tag) { ref.set(it) } }
            if (cont.isActive) cont.resumeWith(r.recoverCatching { e -> throw (e as? VoiceException ?: VoiceException("Error con Gemini: ${e.message}", cause = e)) })
        }
    }

    /** Para el diagnóstico (sin secretos). */
    fun diagnostics(): List<String> = listOf(
        "Gemini: ${availability().status}",
        "Modo: " + if (settings.mode == "proxy") "servidor propio (${hostOf(settings.proxyUrl)})" else "clave guardada en el teléfono (${secrets.has(SecretStore.GEMINI_KEY).let { if (it) "configurada" else "no configurada" }})",
        "Peticiones de síntesis realizadas: ${settings.requests}",
        "Modelo de voz: ${settings.model} · " + http.ledger.status(settings.model, http::localTime).label,
        "Narración completa en una solicitud: " + (if (settings.wholeNarration) "activada" else "desactivada") +
            settings.multiUnsupported.takeIf { it.isNotEmpty() }?.let { " (rechazada por ${it.joinToString()}: frase a frase)" }.orEmpty(),
        "La cuota restante no la informa la API en cada respuesta; consúltala en AI Studio › Rate limit.",
    )

    private fun hostOf(u: String) = runCatching { URL(u).host }.getOrDefault("—")
}
