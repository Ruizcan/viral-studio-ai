package com.viralstudio.ai.voice

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Todos los motores de voz de la app. */
class VoiceRegistry(context: Context) {
    val android = AndroidTtsProvider(context)
    val gemini = GeminiTtsProvider(context)
    val chatterbox = ChatterboxProvider(context)
    val imported = ImportedAudioProvider(context)
    val all: List<VoiceProvider> = listOf(gemini, chatterbox, android, imported)

    fun get(id: String): VoiceProvider = all.firstOrNull { it.id == id }
        ?: throw VoiceException("Motor de voz desconocido: $id")
}

/** Voz elegida para un motor (y su etiqueta legible). */
@Serializable
data class VoiceChoice(val engine: String, val voice: String? = null, val label: String = "")

/**
 * Preferencias del estudio de voz: motor por defecto, voz predeterminada por estilo de video,
 * favoritas y ajustes de ritmo y expresividad (sólo se aplican en los motores que los admiten).
 */
class VoicePrefs(context: Context) {
    private val p = context.getSharedPreferences("voice_studio", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var engine: String get() = p.getString("engine", "android")!!; set(v) = p.edit().putString("engine", v).apply()
    var rate: Float get() = p.getFloat("rate", 1f); set(v) = p.edit().putFloat("rate", v).apply()
    var expressiveness: Float get() = p.getFloat("expr", 0.5f); set(v) = p.edit().putFloat("expr", v).apply()

    /** Estilo → voz predeterminada. */
    var defaults: Map<String, VoiceChoice>
        get() = p.getString("defaults", null)?.let { runCatching { json.decodeFromString(MapSerializer(String.serializer(), VoiceChoice.serializer()), it) }.getOrNull() } ?: emptyMap()
        set(v) = p.edit().putString("defaults", json.encodeToString(MapSerializer(String.serializer(), VoiceChoice.serializer()), v)).apply()

    var favorites: List<VoiceChoice>
        get() = p.getString("favs", null)?.let { runCatching { json.decodeFromString(ListSerializer(VoiceChoice.serializer()), it) }.getOrNull() } ?: emptyList()
        set(v) = p.edit().putString("favs", json.encodeToString(ListSerializer(VoiceChoice.serializer()), v)).apply()

    fun defaultFor(style: String): VoiceChoice? = defaults[style]
    fun setDefault(style: String, c: VoiceChoice?) { defaults = defaults.toMutableMap().apply { if (c == null) remove(style) else put(style, c) } }
}
