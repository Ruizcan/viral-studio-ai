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

    /** Llamada bloqueante. Los errores se devuelven como [VoiceException] con su tipo. */
    fun request(method: String, path: String, body: String?, timeoutMs: Int, onOpen: ((HttpURLConnection) -> Unit)? = null): String {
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
            if (code !in 200..299) {
                val e = GeminiApi.error(code, text)
                if (e.kind == VoiceException.Kind.QUOTA) settings.lastQuotaError = System.currentTimeMillis()
                throw e
            }
            return text
        } catch (e: VoiceException) {
            throw e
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

    /** El mismo transporte para el guion (los errores pasan a [RemoteModelException]). */
    fun textTransport(): GeminiTransport = object : GeminiTransport {
        private fun wrap(block: () -> String): String = try { block() } catch (e: VoiceException) {
            val kind = when (e.kind) {
                VoiceException.Kind.QUOTA -> RemoteModelException.Kind.QUOTA
                VoiceException.Kind.AUTH -> RemoteModelException.Kind.AUTH
                VoiceException.Kind.NETWORK -> RemoteModelException.Kind.NETWORK
                else -> RemoteModelException.Kind.ERROR
            }
            throw RemoteModelException(e.message ?: "Error de Gemini", kind, e)
        }
        override fun post(path: String, body: String, timeoutMs: Int) = wrap { request("POST", path, body, timeoutMs) }
        override fun get(path: String, timeoutMs: Int) = wrap { request("GET", path, null, timeoutMs) }
    }

    /** Huella SHA-1 del certificado de firma (para la restricción por app de la clave). */
    private fun certSha1(): String? = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrNull()
}
