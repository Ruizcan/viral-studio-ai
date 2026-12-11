package com.viralstudio.ai.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda en el teléfono un secreto que escribe el usuario (clave de Gemini o token de su
 * servidor), cifrado con AES-GCM cuya llave vive en Android Keystore.
 *
 * Límites, dichos con claridad: esto protege el secreto EN REPOSO (copias de seguridad,
 * lectura de archivos). NO lo vuelve completamente seguro: la app tiene que descifrarlo para
 * usarlo, de modo que en un teléfono rooteado o comprometido se puede extraer. Por eso se
 * recomienda el servidor propio (la clave de Gemini nunca llega al teléfono).
 *
 * El secreto nunca se escribe en registros, diagnósticos ni archivos de proyecto.
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("voice_secrets", Context.MODE_PRIVATE)

    fun has(name: String): Boolean = prefs.contains(name)

    fun put(name: String, value: String) {
        if (value.isBlank()) { remove(name); return }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        val enc = c.doFinal(value.trim().toByteArray())
        prefs.edit().putString(name, Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }

    fun get(name: String): String? {
        val s = prefs.getString(name, null) ?: return null
        return runCatching {
            val (iv, data) = s.split(':').let { Base64.decode(it[0], Base64.NO_WRAP) to Base64.decode(it[1], Base64.NO_WRAP) }
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(c.doFinal(data))
        }.getOrNull()
    }

    fun remove(name: String) = prefs.edit().remove(name).apply()

    /** "…a1b2" para mostrar que hay un secreto guardado sin revelarlo. */
    fun hint(name: String): String? = get(name)?.takeLast(4)?.let { "…$it" }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return g.generateKey()
    }

    companion object {
        private const val ALIAS = "viralstudio_voice_secret"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        const val GEMINI_KEY = "gemini_api_key"
        const val PROXY_TOKEN = "gemini_proxy_token"
    }
}
