package com.viralstudio.ai.voice

import android.content.Context
import android.content.pm.PackageManager
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import kotlin.coroutines.resume

/** Ajustes de Gemini (sin secretos: los secretos van en [SecretStore]). */
class GeminiSettings(context: Context) {
    private val p = context.getSharedPreferences("voice_gemini", Context.MODE_PRIVATE)
    /** proxy = servidor propio (recomendado) · clave = clave del usuario guardada en el teléfono. */
    var mode: String get() = p.getString("mode", "proxy")!!; set(v) = p.edit().putString("mode", v).apply()
    var proxyUrl: String get() = p.getString("proxy", "")!!; set(v) = p.edit().putString("proxy", v.trim().trimEnd('/')).apply()
    var model: String get() = p.getString("model", GeminiApi.MODELS[0])!!; set(v) = p.edit().putString("model", v).apply()
    var voice: String get() = p.getString("voice", "Kore")!!; set(v) = p.edit().putString("voice", v).apply()
    /** Autorización explícita para enviar el TEXTO de la narración a Google. */
    var consent: Boolean get() = p.getBoolean("consent", false); set(v) = p.edit().putBoolean("consent", v).apply()
    /** Último error de cuota (ms) para informar en el diagnóstico. */
    var lastQuotaError: Long get() = p.getLong("quota_at", 0); set(v) = p.edit().putLong("quota_at", v).apply()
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
        else -> Availability(true, "Listo · ${settings.model} · voz ${settings.voice} · " + if (settings.mode == "proxy") "servidor propio" else "clave en el teléfono")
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
                val resp = call("POST", "/v1beta/interactions", body, 120_000)
                settings.requests = settings.requests + 1
                val bytes = GeminiApi.audioBytes(resp) ?: throw VoiceException("Gemini respondió sin audio. Respuesta: ${resp.take(200)}")
                val pcm = runCatching { Pcm.readWav(bytes) }.getOrElse {
                    // Por si el servicio devolviera PCM sin cabecera (audio/l16, 24 kHz, mono)
                    val n = bytes.size / 2
                    Pcm(24_000, FloatArray(n) { i -> ((bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)).toShort() / 32768f })
                }
                if (pcm.seconds < 0.2f) throw VoiceException("Gemini devolvió un audio vacío.")
                return SpokenScene(pcm, null)
            }
            override fun close() {}
        }
    }

    /** Llamada HTTP cancelable (al cancelar la corrutina se corta la conexión). */
    private suspend fun call(method: String, path: String, body: String?, timeoutMs: Int): String = withContext(Dispatchers.IO) {
        val base = if (settings.mode == "proxy") settings.proxyUrl else GeminiApi.OFFICIAL_BASE
        val conn = (URL(base + path).openConnection() as HttpURLConnection)
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { conn.disconnect() } }
            val result = runCatching {
                conn.requestMethod = method
                conn.connectTimeout = 20_000; conn.readTimeout = timeoutMs
                conn.setRequestProperty("Content-Type", "application/json")
                if (settings.mode == "proxy") conn.setRequestProperty("Authorization", "Bearer " + (secrets.get(SecretStore.PROXY_TOKEN) ?: ""))
                else {
                    conn.setRequestProperty("x-goog-api-key", secrets.get(SecretStore.GEMINI_KEY) ?: "")
                    conn.setRequestProperty("X-Android-Package", context.packageName)
                    certSha1()?.let { conn.setRequestProperty("X-Android-Cert", it) }
                }
                if (body != null) { conn.doOutput = true; conn.outputStream.use { it.write(body.toByteArray()) } }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    val e = GeminiApi.error(code, text)
                    if (e.kind == VoiceException.Kind.QUOTA) settings.lastQuotaError = System.currentTimeMillis()
                    throw e
                }
                text
            }
            conn.disconnect()
            result.fold({ if (cont.isActive) cont.resume(it) }, { e ->
                if (!cont.isActive) return@fold
                val ve = when (e) {
                    is VoiceException -> e
                    is UnknownHostException -> VoiceException("Sin conexión a Internet (no se encontró el servidor). El progreso se conserva; reintenta cuando haya conexión.", VoiceException.Kind.NETWORK, e)
                    is SocketTimeoutException -> VoiceException("La conexión con Gemini tardó demasiado. Se puede reintentar.", VoiceException.Kind.NETWORK, e)
                    is IOException -> VoiceException("Error de conexión con Gemini: ${e.message}", VoiceException.Kind.NETWORK, e)
                    else -> VoiceException("Error con Gemini: ${e.message}", cause = e)
                }
                cont.resumeWith(Result.failure(ve))
            })
        }
    }

    /** Huella SHA-1 del certificado de firma (para la restricción por app de la clave). */
    private fun certSha1(): String? = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrNull()

    /** Para el diagnóstico (sin secretos). */
    fun diagnostics(): List<String> = listOf(
        "Gemini: ${availability().status}",
        "Modo: " + if (settings.mode == "proxy") "servidor propio (${hostOf(settings.proxyUrl)})" else "clave guardada en el teléfono (${secrets.has(SecretStore.GEMINI_KEY).let { if (it) "configurada" else "no configurada" }})",
        "Peticiones de síntesis realizadas: ${settings.requests}",
        "Último aviso de cuota agotada: " + (settings.lastQuotaError.takeIf { it > 0 }?.let { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(it)) } ?: "ninguno"),
        "La cuota restante no la informa la API en cada respuesta; consúltala en AI Studio › Rate limit.",
    )

    private fun hostOf(u: String) = runCatching { URL(u).host }.getOrDefault("—")
}
