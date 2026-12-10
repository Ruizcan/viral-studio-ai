package com.viralstudio.ai.voice

import android.content.Context
import android.content.pm.PackageManager
import com.viralstudio.ai.generator.GeminiTransport
import com.viralstudio.ai.generator.RemoteModelException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.viralstudio.ai.generator.AiModels
import com.viralstudio.ai.generator.QuotaError
import com.viralstudio.ai.generator.QuotaInfo
import com.viralstudio.ai.generator.UsageLedger

/**
 * Conexión HTTP con Gemini compartida por la voz (Gemini TTS) y el guion (Gemini texto). Usa la
 * MISMA configuración que el usuario puso en Voz › Gemini: su servidor propio (la clave queda
 * fuera del teléfono) o su clave guardada cifrada en el teléfono. Nunca registra la clave.
 */
class GeminiHttp(private val context: Context) {
    val settings = GeminiSettings(context)
    private val secrets = SecretStore(context)

    /** ¿Hay conexión configurada? (null = sí; si no, el motivo). */
    fun connectionProblem(): String? = when {
        settings.mode == "proxy" && settings.proxyUrl.isBlank() -> "Falta la dirección de tu servidor (Voz › Gemini)."
        settings.mode == "proxy" && !secrets.has(SecretStore.PROXY_TOKEN) -> "Falta el token de tu servidor (Voz › Gemini)."
        settings.mode == "clave" && !secrets.has(SecretStore.GEMINI_KEY) -> "Falta tu clave de Gemini (Voz › Gemini)."
        else -> null
    }

    fun describe(): String = if (settings.mode == "proxy") "servidor propio (${runCatching { URL(settings.proxyUrl).host }.getOrDefault("—")})" else "clave guardada en el teléfono"

    /** Registro de uso y estado de cuotas por modelo (compartido por guion y voz). */
    val ledger = UsageLedger(File(context.filesDir, "ai-usage"))

    /** Para qué tarea y con qué modelo es una solicitud (los errores lo nombran). */
    data class CallTag(val task: AiModels.Task, val model: String)

    private class Raw(val code: Int, val text: String, val retryAfter: String?)

    fun localTime(ms: Long): String = SimpleDateFormat(if (ms - System.currentTimeMillis() > 20 * 3600_000L) "EEE HH:mm" else "HH:mm", Locale.getDefault()).format(Date(ms))

    /**
     * Llamada bloqueante. Con [tag]:
     *  - si el modelo tiene una cuota alcanzada que aún no se reinició, NO se envía (no se gasta
     *    una solicitud que fallaría) y se informa;
     *  - cada solicitud queda registrada con modelo, tarea, etapa y video ([UsageScope]);
     *  - un límite POR MINUTO con espera ≤ 65 s se espera una vez y se reintenta con el MISMO
     *    modelo. Nunca se cambia de modelo ni se activa un pago.
     * Los errores se devuelven como [VoiceException] con su tipo, la cuota y el modelo.
     */
    fun request(method: String, path: String, body: String?, timeoutMs: Int, tag: CallTag? = null, onOpen: ((HttpURLConnection) -> Unit)? = null): String {
        if (tag != null) {
            val st = ledger.status(tag.model, ::localTime)
            if (!st.usable) {
                ledger.record(tag.task, tag.model, "omitida", detail = st.label)
                val kind = if (st is UsageLedger.Status.Blocked) VoiceException.Kind.AUTH else VoiceException.Kind.QUOTA
                throw VoiceException("${tag.task.label} · ${tag.model}: ${st.label}. No se envió la solicitud para no gastar cuota. " +
                    "Puedes elegir otro modelo gratuito o esperar; nada se cambia sin tu autorización.", kind, model = tag.model)
            }
        }
        var waited = false
        while (true) {
            val t0 = System.currentTimeMillis()
            val raw = try { once(method, path, body, timeoutMs, onOpen) } catch (e: VoiceException) {
                tag?.let { ledger.record(it.task, it.model, "red", System.currentTimeMillis() - t0, e.message ?: "") }
                throw e
            }
            val ms = System.currentTimeMillis() - t0
            if (raw.code in 200..299) {
                tag?.let { ledger.record(it.task, it.model, "ok", ms) }
                return raw.text
            }
            val e = GeminiApi.error(raw.code, raw.text, tag?.task ?: AiModels.Task.VOICE, tag?.model ?: "Gemini", raw.retryAfter, localTime = ::localTime)
            val q = e.quota
            if (tag != null) {
                ledger.record(tag.task, tag.model, when (e.kind) { VoiceException.Kind.QUOTA -> "cuota"; VoiceException.Kind.AUTH -> "credencial"; else -> "error" },
                    ms, q?.detail() ?: ("${raw.code} " + QuotaError.redact(raw.text.take(160))))
                if (q != null) {
                    val wait = q.retryAfterSec ?: if (q.scope == QuotaInfo.Scope.UNKNOWN) null else 60.0
                    if (!waited && q.transient && wait != null && wait <= 65.0) {
                        waited = true
                        Thread.sleep((wait * 1000).toLong() + 500)
                        continue
                    }
                    ledger.markQuota(tag.model, q, e.message ?: "")
                }
            }
            throw e
        }
    }

    private fun once(method: String, path: String, body: String?, timeoutMs: Int, onOpen: ((HttpURLConnection) -> Unit)?): Raw {
        val base = if (settings.mode == "proxy") settings.proxyUrl else GeminiApi.OFFICIAL_BASE
        val conn = (URL(base + path).openConnection() as HttpURLConnection)
        onOpen?.invoke(conn)
        try {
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
            return Raw(code, text, conn.getHeaderField("Retry-After"))
        } catch (e: UnknownHostException) {
            throw VoiceException("Sin conexión a Internet (no se encontró el servidor). El progreso se conserva; reintenta cuando haya conexión.", VoiceException.Kind.NETWORK, e)
        } catch (e: SocketTimeoutException) {
            throw VoiceException("La conexión con Gemini tardó demasiado. Se puede reintentar.", VoiceException.Kind.NETWORK, e)
        } catch (e: IOException) {
            throw VoiceException("Error de conexión con Gemini: ${e.message}", VoiceException.Kind.NETWORK, e)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * El mismo transporte para el guion (los errores pasan a [RemoteModelException] con la cuota).
     * El modelo se toma de la ruta (`/v1beta/models/{modelo}:generateContent`).
     */
    fun textTransport(): GeminiTransport = object : GeminiTransport {
        private fun tagOf(path: String) = path.substringAfter("/models/", "").substringBefore(':').takeIf { it.isNotBlank() && ':' in path }
            ?.let { CallTag(AiModels.Task.SCRIPT, it) }
        private fun wrap(block: () -> String): String = try { block() } catch (e: VoiceException) {
            val kind = when (e.kind) {
                VoiceException.Kind.QUOTA -> RemoteModelException.Kind.QUOTA
                VoiceException.Kind.AUTH -> RemoteModelException.Kind.AUTH
                VoiceException.Kind.NETWORK -> RemoteModelException.Kind.NETWORK
                else -> RemoteModelException.Kind.ERROR
            }
            throw RemoteModelException(e.message ?: "Error de Gemini", kind, e, e.quota, e.model)
        }
        override fun post(path: String, body: String, timeoutMs: Int) = wrap { request("POST", path, body, timeoutMs, tagOf(path)) }
        override fun get(path: String, timeoutMs: Int) = wrap { request("GET", path, null, timeoutMs) }
    }

    /** Huella SHA-1 del certificado de firma (para la restricción por app de la clave). */
    private fun certSha1(): String? = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrNull()
}
