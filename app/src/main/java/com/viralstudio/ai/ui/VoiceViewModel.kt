package com.viralstudio.ai.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.viralstudio.ai.ai.DeviceState
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.VoicePost
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.factory.FactoryController
import com.viralstudio.ai.factory.MemoryPeak
import com.viralstudio.ai.voice.AudioDecoder
import com.viralstudio.ai.voice.GeminiApi
import com.viralstudio.ai.voice.NarrationDirector
import com.viralstudio.ai.voice.SecretStore
import com.viralstudio.ai.voice.SpeechRequest
import com.viralstudio.ai.voice.VoiceChoice
import com.viralstudio.ai.voice.VoiceException
import com.viralstudio.ai.voice.VoiceOption
import com.viralstudio.ai.voice.VoicePrefs
import com.viralstudio.ai.voice.VoiceProvider
import com.viralstudio.ai.voice.VoiceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Estudio de voz: probar motores y voces SIN generar un video. Cada prueba sintetiza de verdad
 * con el motor elegido y mide carga, síntesis, duración, memoria máxima y temperatura.
 */
class VoiceViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app
    val registry = VoiceRegistry(app)
    val prefs = VoicePrefs(app)
    private val secrets = SecretStore(app)
    private val samplesDir = File(app.filesDir, "voice-samples").apply { mkdirs() }

    /** Una toma (interpretación) sintetizada y medida. */
    data class Take(
        val id: Long, val label: String, val file: File, val seconds: Float,
        val metrics: String, val engine: String, val voice: String?, val style: String,
    )

    data class UiState(
        val engine: String,
        val style: String = NarrationDirector.Style.CURIOSIDAD.id,
        val voice: String? = null,
        val rate: Float = 1f,
        val pitch: Float = 1f,
        val expressiveness: Float = 0.5f,
        val text: String = SAMPLE_SHORT,
    )

    private val _ui = MutableStateFlow(UiState(prefs.engine, rate = prefs.rate, expressiveness = prefs.expressiveness))
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    private val _voices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val voices: StateFlow<List<VoiceOption>> = _voices.asStateFlow()
    private val _voicesStatus = MutableStateFlow("")
    val voicesStatus: StateFlow<String> = _voicesStatus.asStateFlow()
    private val _takes = MutableStateFlow<List<Take>>(emptyList())
    val takes: StateFlow<List<Take>> = _takes.asStateFlow()
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _playing = MutableStateFlow<Long?>(null)
    val playing: StateFlow<Long?> = _playing.asStateFlow()
    private val _refresh = MutableStateFlow(0)
    /** Cambia cuando cambian ajustes (para recomponer estados de disponibilidad). */
    val refresh: StateFlow<Int> = _refresh.asStateFlow()
    private var job: Job? = null
    private var player: MediaPlayer? = null

    fun provider(): VoiceProvider = registry.get(_ui.value.engine)
    fun update(f: (UiState) -> UiState) {
        val n = f(_ui.value)
        _ui.value = n
        prefs.engine = n.engine; prefs.rate = n.rate; prefs.expressiveness = n.expressiveness
    }

    fun selectEngine(id: String) {
        if (id == _ui.value.engine) return
        update { it.copy(engine = id, voice = prefs.defaultFor(it.style)?.takeIf { c -> c.engine == id }?.voice) }
        _voices.value = emptyList(); _voicesStatus.value = ""
    }

    fun dismissMessage() { _message.value = null }
    private fun bump() { _refresh.value++ }

    private fun busyElsewhere(): Boolean = ExportController.state.value is ExportState.Running || FactoryController.state.value?.running == true

    fun loadVoices() {
        if (job?.isActive == true) return
        job = viewModelScope.launch(Dispatchers.Default) {
            _voicesStatus.value = "Buscando voces…"
            try {
                val v = provider().voices()
                _voices.value = v
                _voicesStatus.value = if (v.isEmpty()) "Este motor no tiene voces para elegir." else "${v.size} voces"
            } catch (e: Throwable) {
                _voicesStatus.value = "No se pudieron listar las voces: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    /** Sintetiza el texto con el motor, voz y estilo elegidos y lo añade como toma para comparar. */
    fun synthesize() {
        if (job?.isActive == true) return
        if (busyElsewhere()) { _message.value = "Espera a que termine la Fábrica o la exportación: no se cargan dos motores pesados a la vez."; return }
        val u = _ui.value
        if (u.text.isBlank()) { _message.value = "Escribe un texto."; return }
        val p = provider()
        val av = p.availability()
        if (!av.ready) { _message.value = "${p.title}: ${av.status} ${av.action ?: ""}"; return }
        job = viewModelScope.launch(Dispatchers.Default) {
            val pm = ctx.getSystemService(PowerManager::class.java)
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:voz").apply { setReferenceCounted(false); acquire(30 * 60 * 1000L) }
            val mem = MemoryPeak(ctx)
            val thermal0 = DeviceState.snapshot(ctx)
            try {
                val style = NarrationDirector.Style.of(u.style) ?: NarrationDirector.Style.HISTORIA
                // Un párrafo = una toma; el director lo trata como frase de desarrollo con el estilo elegido.
                val dir = NarrationDirector.direct(listOf("", u.text, ""), style, u.expressiveness, u.rate)[1]
                    .let { if (p.capabilities.pitch) it.copy(pitch = it.pitch * u.pitch) else it }
                _busy.value = "Cargando ${p.title}…"
                val t0 = SystemClock.elapsedRealtime()
                val session = p.open()
                val load = (SystemClock.elapsedRealtime() - t0) / 1000.0
                val work = File(ctx.cacheDir, "voice-test").apply { mkdirs() }
                val (sp, synth) = session.use { s ->
                    _busy.value = "Sintetizando con ${p.title}…"
                    val t1 = SystemClock.elapsedRealtime()
                    val r = s.speak(SpeechRequest(u.text.trim(), u.voice, "es-US", dir), work)
                    r to (SystemClock.elapsedRealtime() - t1) / 1000.0
                }
                work.listFiles()?.forEach { it.delete() }
                mem.close()
                val post = VoicePost.process(sp)
                val pcm = post.scene.pcm
                val id = System.currentTimeMillis()
                val f = File(samplesDir, "toma-$id.wav"); Pcm.writeWav(pcm, f)
                val rtf = if (pcm.seconds > 0) synth / pcm.seconds else 0.0
                val metrics = "carga %.1f s · síntesis %.1f s · audio %.1f s (%.2f× tiempo real) · %d Hz mono 16 bits · nivel %.1f dBFS (ganancia %+.1f dB, pico original %.2f)\n"
                    .format(load + session.loadSeconds, synth, pcm.seconds, rtf, pcm.rate, VoicePost.speechDb(pcm), post.gainDb, post.peakBefore) +
                    "memoria: ${mem.summary()}\nantes: $thermal0\ndespués: ${DeviceState.snapshot(ctx)}"
                val voiceLabel = u.voice ?: "predeterminada"
                val label = "${p.title} · $voiceLabel · ${style.label}" + (if (p.capabilities.expressiveness) " · expresividad %.2f".format(u.expressiveness) else "") +
                    (if (p.capabilities.rate) " · ritmo %.2f".format(u.rate) else "")
                _takes.value = (listOf(Take(id, label, f, pcm.seconds, metrics, p.id, u.voice, style.id)) + _takes.value).take(8)
                log("PRUEBA ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())} · $label · ${session.model}\n$metrics")
                play(_takes.value.first())
            } catch (e: VoiceException) {
                _message.value = e.message
                log("ERROR (${e.kind}): ${e.message}" + (e.cause?.let { "\n" + com.viralstudio.ai.voice.ErrorReport.full(it) } ?: ""))
            } catch (e: Throwable) {
                _message.value = "La prueba falló: ${com.viralstudio.ai.voice.ErrorReport.short(e)}"
                log("ERROR: ${com.viralstudio.ai.voice.ErrorReport.full(e)}")
            } finally {
                mem.close()
                if (wl.isHeld) wl.release()
                System.gc()
                _busy.value = null
            }
        }
    }

    fun cancel() { job?.cancel(); _busy.value = null }

    fun play(t: Take) {
        stop()
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(t.file.absolutePath); prepare(); start()
                setOnCompletionListener { _playing.value = null }
            }
            _playing.value = t.id
        }.onFailure { _message.value = "No se pudo reproducir: ${it.message}" }
    }

    fun stop() { runCatching { player?.stop(); player?.release() }; player = null; _playing.value = null }

    fun removeTake(t: Take) { if (_playing.value == t.id) stop(); t.file.delete(); _takes.value = _takes.value - t }

    /** Guarda la toma en Música/ViralStudio (visible en el teléfono). */
    fun saveTake(t: Take) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val cv = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "ViralStudio_voz_${t.id}.wav")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/ViralStudio")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv) ?: error("sin acceso al almacenamiento")
                ctx.contentResolver.openOutputStream(uri)!!.use { o -> t.file.inputStream().use { it.copyTo(o) } }
            }.onSuccess { _message.value = "Muestra guardada en Música/ViralStudio." }
                .onFailure { _message.value = "No se pudo guardar: ${it.message}" }
        }
    }

    /** Importa una narración externa (WAV/MP3/M4A) para escucharla, compararla o guardarla. */
    fun importAudio(uri: Uri) {
        viewModelScope.launch(Dispatchers.Default) {
            _busy.value = "Importando audio…"
            try {
                val pcm = AudioDecoder.decode(ctx, uri)
                val id = System.currentTimeMillis()
                val f = File(samplesDir, "importada-$id.wav"); Pcm.writeWav(pcm, f)
                val t = Take(id, "Narración importada", f, pcm.seconds, "%.1f s · %d Hz · nivel %.1f dBFS".format(pcm.seconds, pcm.rate, VoicePost.speechDb(pcm)), "importado", null, _ui.value.style)
                _takes.value = (listOf(t) + _takes.value).take(8)
            } catch (e: Throwable) { _message.value = e.message ?: "No se pudo importar el audio" } finally { _busy.value = null }
        }
    }

    // ---- Chatterbox (paquete local)
    val chatterbox get() = registry.chatterbox
    fun importChatterbox(uri: Uri) {
        if (job?.isActive == true) return
        if (busyElsewhere()) { _message.value = "Espera a que termine la Fábrica o la exportación."; return }
        job = viewModelScope.launch(Dispatchers.IO) {
            _busy.value = "Importando paquete Chatterbox…"
            try { _message.value = chatterbox.import(uri) { _busy.value = it } }
            catch (e: Throwable) { _message.value = "No se instaló: ${e.message ?: e.javaClass.simpleName}" }
            finally { _busy.value = null; bump() }
        }
    }
    fun uninstallChatterbox() { chatterbox.uninstall(); _message.value = "Paquete Chatterbox borrado."; bump() }
    fun setChatterboxSteps(n: Int) { chatterbox.flowSteps = n; bump() }

    // ---- Prueba de Chatterbox por etapas (sin PC ni ADB)
    private val _cbReport = MutableStateFlow<String?>(null)
    val cbReport: StateFlow<String?> = _cbReport.asStateFlow()
    private val cbDiag get() = com.viralstudio.ai.voice.ChatterboxDiagnostics(ctx, chatterbox)

    /** Informe de una prueba anterior que quedó a medias (el proceso murió durante una etapa). */
    fun interruptedReport(): String? = cbDiag.reportFile.takeIf { it.isFile }?.readText()?.takeIf { "EN CURSO" in it }

    fun runChatterboxStages() {
        if (job?.isActive == true) return
        if (busyElsewhere()) { _message.value = "Espera a que termine la Fábrica o la exportación: no se cargan dos motores pesados a la vez."; return }
        stop()
        job = viewModelScope.launch(Dispatchers.Default) {
            val wl = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:voz-etapas")
                .apply { setReferenceCounted(false); acquire(30 * 60 * 1000L) }
            try {
                val d = cbDiag
                val r = d.run(CHATTERBOX_TEST, _ui.value.voice) { _busy.value = "Prueba por etapas · $it" }
                val wav = r.wav
                if (wav != null) {
                    val pcmSeconds = (wav.length() - 44) / 2f / 24000f
                    val t = Take(System.currentTimeMillis(), "Chatterbox · prueba por etapas", wav, pcmSeconds, "Ver el informe de la prueba por etapas", "chatterbox", _ui.value.voice, _ui.value.style)
                    _takes.value = (listOf(t) + _takes.value).take(8)
                    val playback = runCatching {
                        play(t)
                        Thread.sleep(400)
                        val p = player ?: error("el reproductor no se creó")
                        check(p.isPlaying) { "el reproductor no está sonando" }
                        "OK: reproduciendo %.1f s (escúchala y comprueba la calidad)".format(p.duration / 1000f)
                    }.getOrElse { "ERROR: " + com.viralstudio.ai.voice.ErrorReport.short(it) }
                    d.appendPlayback(playback)
                } else d.appendPlayback("OMITIDA (no hay audio)")
                _cbReport.value = d.reportFile.readText()
                log("PRUEBA POR ETAPAS ${if (r.ok) "OK" else "CON ERRORES"}\n" + _cbReport.value)
            } catch (e: Throwable) {
                _cbReport.value = (runCatching { cbDiag.reportFile.readText() }.getOrDefault("") + "\nERROR inesperado:\n" + com.viralstudio.ai.voice.ErrorReport.full(e))
            } finally {
                if (wl.isHeld) wl.release()
                System.gc()
                _busy.value = null; bump()
            }
        }
    }

    fun showStageReport() {
        viewModelScope.launch(Dispatchers.IO) { _cbReport.value = cbDiag.savedReport() ?: "Todavía no se ha hecho ninguna prueba por etapas." }
    }
    fun closeStageReport() { _cbReport.value = null }
    fun copyStageReport() {
        val t = _cbReport.value ?: return
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Prueba Chatterbox", t))
        _message.value = "Informe copiado (${t.length} caracteres)."
    }

    /** Reinicia el proceso de la app (necesario tras un fallo de inicialización estática o nativa). */
    fun restartApp() {
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
        val restart = android.content.Intent.makeRestartActivityTask(launch.component)
        ctx.startActivity(restart.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        Runtime.getRuntime().exit(0)
    }

    fun toggleFavorite(v: VoiceOption) {
        val e = _ui.value.engine
        val favs = prefs.favorites
        prefs.favorites = if (favs.any { it.engine == e && it.voice == v.id }) favs.filterNot { it.engine == e && it.voice == v.id } else favs + VoiceChoice(e, v.id, v.label)
        bump()
    }

    fun isFavorite(v: VoiceOption) = prefs.favorites.any { it.engine == _ui.value.engine && it.voice == v.id }

    /** Asigna la voz actual como predeterminada del estilo actual (la usa la Fábrica). */
    fun setDefaultForStyle() {
        val u = _ui.value
        prefs.setDefault(u.style, VoiceChoice(u.engine, u.voice, provider().title + " · " + (u.voice ?: "predeterminada")))
        _message.value = "Voz predeterminada para «${NarrationDirector.Style.of(u.style)?.label}»: ${provider().title} · ${u.voice ?: "predeterminada"}"
        bump()
    }

    // ---- Gemini (los secretos nunca se muestran ni se registran)
    val gemini get() = registry.gemini.settings
    fun setGeminiConsent(v: Boolean) { gemini.consent = v; bump() }
    fun setGeminiMode(m: String) { gemini.mode = m; bump() }
    fun setGeminiModel(m: String) { if (m in GeminiApi.MODELS) { gemini.model = m; bump() } }
    fun setGeminiProxy(url: String, token: String) {
        val u = url.trim()
        if (u.isNotEmpty() && !u.startsWith("https://")) { _message.value = "La dirección del servidor debe empezar por https://"; return }
        gemini.proxyUrl = u
        if (token.isNotBlank()) secrets.put(SecretStore.PROXY_TOKEN, token)
        _message.value = "Servidor guardado." ; bump()
    }
    fun setGeminiKey(key: String) {
        if (key.isBlank()) return
        secrets.put(SecretStore.GEMINI_KEY, key); _message.value = "Clave guardada cifrada en este teléfono."; bump()
    }
    fun forgetGeminiSecrets() { secrets.remove(SecretStore.GEMINI_KEY); secrets.remove(SecretStore.PROXY_TOKEN); _message.value = "Clave y token borrados del teléfono."; bump() }
    fun secretHint(name: String) = secrets.hint(name)
    fun setGeminiVoice(v: String) { gemini.voice = v; bump() }

    // ---- Diagnóstico (sin claves ni credenciales)
    private val logFile = File(app.filesDir, "voice-samples/pruebas.txt")
    private fun log(s: String) { runCatching { logFile.appendText(s + "\n\n"); if (logFile.length() > 200_000) logFile.writeText(logFile.readText().takeLast(100_000)) } }

    fun diagnostics(): String = buildString {
        appendLine("=== Diagnóstico de voz · Viral Studio AI ===")
        appendLine("Fecha: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}")
        appendLine("Motor seleccionado: ${provider().title} · voz ${_ui.value.voice ?: "predeterminada"} · estilo ${_ui.value.style}")
        appendLine("Dispositivo: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} · ${DeviceState.cpu()}")
        appendLine("Estado: ${DeviceState.snapshot(ctx)}")
        appendLine("App: ${com.viralstudio.ai.BuildConfig.VERSION_NAME} · ${com.viralstudio.ai.BuildConfig.BUILD_TYPE} · commit ${com.viralstudio.ai.BuildConfig.GIT_SHA} · ofuscada: ${if (com.viralstudio.ai.BuildConfig.MINIFIED) "sí" else "no"} · ABI ${android.os.Build.SUPPORTED_ABIS.joinToString()}")
        registry.all.forEach { p -> appendLine("- ${p.title}: ${p.availability().status}") }
        registry.gemini.diagnostics().forEach { appendLine(it) }
        appendLine("Voces predeterminadas por estilo: " + prefs.defaults.entries.joinToString(" · ") { "${it.key}=${it.value.label}" }.ifEmpty { "ninguna" })
        val c = com.viralstudio.ai.voice.VoiceCache(File(ctx.filesDir, "voice-cache"))
        appendLine("Caché de narraciones: ${c.count()} frases · ${c.sizeBytes() / 1024} KB")
        appendLine()
        com.viralstudio.ai.voice.ChatterboxProvider.firstFailure?.let { appendLine("--- Chatterbox: PRIMER error de este proceso ---"); appendLine(it) }
        appendLine("--- Pruebas recientes ---")
        append(runCatching { logFile.readText().takeLast(12_000) }.getOrDefault("(ninguna)"))
    }.replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[clave oculta]")

    fun copyDiagnostics() {
        val t = diagnostics()
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Diagnóstico de voz", t))
        _message.value = "Diagnóstico de voz copiado (${t.length} caracteres)."
    }

    fun clearCache() { com.viralstudio.ai.voice.VoiceCache(File(ctx.filesDir, "voice-cache")).clear(); _message.value = "Caché de narraciones vaciada."; bump() }

    override fun onCleared() { stop() }

    companion object {
        const val SAMPLE_SHORT = "¿Sabías que tu cerebro sigue trabajando mientras duermes? Ordena recuerdos, limpia desechos y prepara el día siguiente."
        /** ≈ 15 s de narración: para la prueba de rendimiento de un motor local. */
        const val CHATTERBOX_TEST = "¿Sabías que tu corazón late unas cien mil veces al día? Y nunca descansa, ni siquiera mientras duermes."
        const val SAMPLE_15S = "Esa noche, Laura escuchó un ruido en la cocina. Pensó que era el gato, pero el gato dormía a su lado. " +
            "Bajó las escaleras despacio, con el corazón acelerado. La luz del refrigerador estaba encendida... y la puerta, abierta. " +
            "Entonces vio una nota sobre la mesa, escrita con su propia letra."
    }
}
