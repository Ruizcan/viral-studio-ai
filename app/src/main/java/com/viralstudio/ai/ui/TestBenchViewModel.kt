package com.viralstudio.ai.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.factory.BenchResult
import com.viralstudio.ai.factory.TestBench
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Asistente de pruebas físicas: ejecuta cada prueba en segundo plano y guarda sus resultados. */
class TestBenchViewModel(app: Application) : AndroidViewModel(app) {
    private val bench = TestBench(app)
    private val _results = MutableStateFlow(bench.results().associateBy { it.id })
    val results: StateFlow<Map<String, BenchResult>> = _results.asStateFlow()
    private val _running = MutableStateFlow<String?>(null)
    val running: StateFlow<String?> = _running.asStateFlow()
    private val _step = MutableStateFlow("")
    val step: StateFlow<String> = _step.asStateFlow()
    private val _queue = MutableStateFlow<List<String>>(emptyList())
    val queue: StateFlow<List<String>> = _queue.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    @Volatile private var stopAfterCurrent = false
    private var player: MediaPlayer? = null

    /** Pruebas sin conexión en un orden que no acumula memoria (cada una libera lo suyo). */
    val offline = listOf("composicion", "narrativo", "gles", "motion", "mezcla", "chatterbox", "qwen", "mp4")

    fun runOne(id: String) = start(listOf(id))
    fun runOffline() = start(offline)
    fun stop() { stopAfterCurrent = true; _queue.value = emptyList() }

    private fun start(ids: List<String>) {
        if (_running.value != null) { _message.value = "Espera a que termine la prueba en curso."; return }
        if (ExportController.state.value is ExportState.Running) { _message.value = "Hay una exportación o un lote en curso. Espera a que termine."; return }
        stopAfterCurrent = false
        _queue.value = ids
        viewModelScope.launch(Dispatchers.Default) {
            val pm = getApplication<Application>().getSystemService(PowerManager::class.java)
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:pruebas").apply { setReferenceCounted(false); acquire(60 * 60_000L) }
            try {
                for (id in ids) {
                    if (stopAfterCurrent) break
                    _queue.value = _queue.value.filter { it != id }
                    _running.value = id; _step.value = "Preparando…"
                    val r = bench.run(id) { _step.value = it }
                    _results.value = _results.value + (r.id to r)
                }
            } finally {
                if (lock.isHeld) lock.release()
                _running.value = null; _step.value = ""; _queue.value = emptyList()
            }
        }
    }

    fun copyReport() {
        val text = bench.report()
        getApplication<Application>().getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Pruebas Viral Studio", text))
        _message.value = "Informe copiado (${text.length} caracteres). Pégalo en el chat."
    }

    fun clear() {
        if (_running.value != null) return
        bench.clear(); _results.value = emptyMap()
    }

    /** Reproduce el WAV de una prueba o abre el video exportado en el reproductor del sistema. */
    fun open(artifact: String) {
        val ctx = getApplication<Application>()
        if (artifact.startsWith("content:")) {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(artifact), "video/mp4")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { _message.value = "No se pudo abrir el video: ${it.message}" }
            return
        }
        val f = File(artifact)
        if (!f.isFile) { _message.value = "El archivo ya no existe."; return }
        if (f.extension == "txt") {
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Auditoría", f.readText()))
            _message.value = "Auditoría copiada (${f.length()} bytes)."
            return
        }
        stopPlayback()
        player = runCatching { MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); setOnCompletionListener { stopPlayback() }; start() } }
            .onFailure { _message.value = "No se pudo reproducir: ${it.message}" }.getOrNull()
    }

    fun stopPlayback() { player?.release(); player = null }
    fun dismissMessage() { _message.value = null }

    override fun onCleared() { stopPlayback() }
}
