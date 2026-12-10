package com.viralstudio.ai.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.ai.ModelCatalog
import com.viralstudio.ai.ai.RecommendedModel
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.factory.FactoryProgress
import com.viralstudio.ai.factory.FactoryRequest
import com.viralstudio.ai.factory.FactoryStages
import com.viralstudio.ai.narrative.NarrativeCatalog

private val GENRE_LABELS = mapOf("auto" to "Automático", "curiosidad" to "Curiosidad", "historia" to "Historia", "hipotetico" to "Hipotético",
    "terror" to "Terror/misterio", "humor" to "Humor", "educativo" to "Educativo")

private fun time(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d h %02d min".format(s / 3600, (s % 3600) / 60) else "%d:%02d".format(s / 60, s % 60)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactoryScreen(vm: FactoryViewModel, openVideos: () -> Unit, modifier: Modifier = Modifier) {
    val r by vm.request.collectAsState()
    val ideas by vm.ideasText.collectAsState()
    val progress by vm.progress.collectAsState()
    val model by vm.selectedModel.collectAsState()
    val message by vm.message.collectAsState()
    val last by vm.lastBatch.collectAsState()
    val preview by vm.scriptPreview.collectAsState()
    val scriptBusy by vm.scriptBusy.collectAsState()
    var showModel by rememberSaveable { mutableStateOf(false) }
    var showVoiceHelp by rememberSaveable { mutableStateOf(false) }
    val running = progress?.running == true
    val modelBusy by vm.modelBusy.collectAsState()

    // Mientras la IA o el render trabajan con la app visible, la pantalla no se apaga: con la
    // pantalla apagada Android frena la CPU y la IA local va varias veces más lenta.
    val view = LocalView.current
    val keepOn = running || scriptBusy != null || modelBusy != null
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    LaunchedEffect(progress?.running) { if (progress?.running == false) vm.refreshBatch() }

    if (showModel) { ModelDialog(vm, modifier) { showModel = false; vm.refreshModels() }; return }
    preview?.let { ScriptPreviewScreen(it, vm, modifier); return }
    if (showVoiceHelp) VoiceHelpDialog { showVoiceHelp = false }
    message?.let { m ->
        AlertDialog(onDismissRequest = vm::dismissMessage, confirmButton = { TextButton(onClick = vm::dismissMessage) { Text("Entendido") } }, text = { Text(m) })
    }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        progress?.let { ProgressPanel(it, vm, openVideos) }
        if (!running && progress == null) last?.let { b ->
            if (!b.finished && b.items.any { it.status != BatchItem.DONE && it.status != BatchItem.ERROR && it.status != BatchItem.REVIEW }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Lote interrumpido: ${b.done} de ${b.items.size} videos terminados", fontWeight = FontWeight.Bold)
                        Text("Los guiones escritos y los videos terminados se conservan.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = vm::resume, modifier = Modifier.padding(top = 6.dp)) { Text("Continuar lote (motor ${b.request.voice.engine})") }
                        b.items.firstOrNull { it.status == BatchItem.SCRIPTED && it.error != null }?.let { p -> Text("Pausa de voz: ${p.error}", style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("android" to "Android", "gemini" to "Gemini", "chatterbox" to "Chatterbox").filter { it.first != b.request.voice.engine }.forEach { (id, name) ->
                                OutlinedButton(onClick = { vm.resumeWithEngine(id) }) { Text("Seguir con $name") }
                            }
                        }
                    }
                }
            }
        }

        if (!running && progress == null) last?.let { ReviewCard(it, vm) }

        // ---- Modelo
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("IA local", fontWeight = FontWeight.Bold)
                    Text(model?.let { "Instalado: ${it.name} · ${it.sizeMb} MB" } ?: "No instalado: necesario para generar desde una idea",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (model == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { showModel = true }) { Text("Modelo de IA") }
            }
        }

        // ---- Tipo
        Text("Tipo de video", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(r.kind == "narrativo", onClick = { vm.update { it.copy(kind = "narrativo") } }, label = { Text("Animación narrativa 2D") }, enabled = !running)
            FilterChip(r.kind == "medico", onClick = { vm.update { it.copy(kind = "medico") } }, label = { Text("Anatomía médica 3D") }, enabled = !running)
        }
        if (r.kind == "narrativo") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf("auto") + NarrativeCatalog.GENRES).forEach { g ->
                    FilterChip(r.genre == g, onClick = { vm.update { it.copy(genre = g) } }, label = { Text(GENRE_LABELS[g] ?: g) }, enabled = !running)
                }
            }
        }

        // ---- Modo y guionista
        ScriptWriterSection(vm, !running)

        // ---- Ideas
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ideas automáticas", fontWeight = FontWeight.Bold)
                Text(if (r.kind == "medico") "Se usan los temas médicos verificados (no se inventan temas)" else "El guionista elegido propone una idea distinta para cada video",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(r.autoIdeas, onCheckedChange = { v -> vm.update { it.copy(autoIdeas = v) } }, enabled = !running)
        }
        if (!r.autoIdeas) {
            OutlinedTextField(ideas, vm::setIdeas, Modifier.fillMaxWidth(), enabled = !running, minLines = 2,
                label = { Text("Idea o temática (una por línea)") },
                placeholder = { Text(if (r.kind == "medico") "¿Cómo cicatriza una herida?" else "¿Qué pasaría si nunca pudieras dormir?") })
            if (r.kind == "medico") Text("Temas con datos verificados: ${vm.topics.joinToString(" · ")}", style = MaterialTheme.typography.bodySmall)
        }

        // ---- Duración y cantidad
        Text("Duración", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FactoryRequest.DURATIONS.forEach { d -> FilterChip(r.seconds == d, onClick = { vm.update { it.copy(seconds = d) } }, label = { Text("$d s") }, enabled = !running) }
        }
        Text("Cantidad de videos: ${r.count}", fontWeight = FontWeight.Bold)
        Slider(r.count.toFloat(), onValueChange = { v -> vm.update { it.copy(count = v.toInt().coerceIn(1, FactoryRequest.MAX_VIDEOS)) } },
            valueRange = 1f..FactoryRequest.MAX_VIDEOS.toFloat(), steps = FactoryRequest.MAX_VIDEOS - 2, enabled = !running)

        // ---- Voz
        VoiceSection(vm, !running) { showVoiceHelp = true }

        // ---- Subtítulos y calidad
        Text("Subtítulos", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("narrativo" to "Narrativo", "medico" to "Médico", "ninguno" to "Sin subtítulos").forEach { (k, l) ->
                FilterChip(r.subtitleStyle == k, onClick = { vm.update { it.copy(subtitleStyle = k) } }, label = { Text(l) }, enabled = !running)
            }
        }
        if (r.subtitleStyle != "ninguno") {
            Text("Posición vertical: ${(r.subtitleY * 100).toInt()} % (TikTok tapa la parte baja: 65–75 % es seguro)", style = MaterialTheme.typography.bodySmall)
            Slider(r.subtitleY, onValueChange = { v -> vm.update { it.copy(subtitleY = v) } }, valueRange = 0.15f..0.8f, enabled = !running)
        }
        Text("Calidad gráfica", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("bajo" to "Rápida", "medio" to "Media", "alto" to "Alta").forEach { (k, l) ->
                FilterChip(r.quality == k, onClick = { vm.update { it.copy(quality = k) } }, label = { Text(l) }, enabled = !running)
            }
        }
        Text("1080×1920 a 30 FPS siempre. La calidad cambia antialiasing, sombras y efectos del 3D.", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Música y efectos de sonido", Modifier.weight(1f))
            Switch(r.music, onCheckedChange = { v -> vm.update { it.copy(music = v) } }, enabled = !running)
        }

        // ---- Acciones
        val canWrite = r.scriptProvider == com.viralstudio.ai.generator.ScriptProvider.GEMINI || model != null
        Button(onClick = vm::generate, enabled = !running && canWrite, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (r.count == 1) "Generar video" else "Generar ${r.count} videos", fontWeight = FontWeight.Bold)
        }
        if (!canWrite) Text("Para generar desde una idea instala el modelo de IA o elige Gemini como guionista. Mientras tanto puedes probar el proceso con las demostraciones.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = vm::testScript, enabled = !running && canWrite && scriptBusy == null, modifier = Modifier.fillMaxWidth()) {
            Text("Probar solo el guion (sin renderizar)")
        }
        scriptBusy?.let { Text(it, style = MaterialTheme.typography.bodySmall); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        OutlinedButton(onClick = vm::generateDemos, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text("Renderizar demostraciones incluidas (sin IA)")
        }
        TextButton(onClick = vm::copyDiagnostics, modifier = Modifier.fillMaxWidth()) { Text("Copiar diagnóstico completo") }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun VoiceSection(vm: FactoryViewModel, enabled: Boolean, help: () -> Unit) {
    val r by vm.request.collectAsState()
    val voices by vm.voices.collectAsState()
    val status by vm.voiceStatus.collectAsState()
    var open by remember { mutableStateOf(false) }
    Text("Voz", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("android" to "Android", "gemini" to "Gemini", "chatterbox" to "Chatterbox").forEach { (id, name) ->
            FilterChip(selected = r.voice.engine == id, enabled = enabled, onClick = { vm.update { it.copy(voice = it.voice.copy(engine = id, name = null)) } }, label = { Text(name) })
        }
    }
    val problem = vm.engineProblem(r.voice.engine)
    Text(problem?.let { "⛔ $it" } ?: "✅ ${vm.voiceRegistry.get(r.voice.engine).availability().status}", style = MaterialTheme.typography.bodySmall,
        color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    Text("Estilo de narración", style = MaterialTheme.typography.labelMedium)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = r.voice.style == null, enabled = enabled, onClick = { vm.update { it.copy(voice = it.voice.copy(style = null)) } }, label = { Text("Automático") })
        com.viralstudio.ai.voice.NarrationDirector.Style.values().forEach { st ->
            FilterChip(selected = r.voice.style == st.id, enabled = enabled, onClick = { vm.update { it.copy(voice = it.voice.copy(style = st.id)) } }, label = { Text(st.label) })
        }
    }
    val caps = vm.voiceRegistry.get(r.voice.engine).capabilities
    if (caps.expressiveness) {
        Text("Expresividad: ${"%.2f".format(r.voice.expressiveness)} (0,5 = normal)", style = MaterialTheme.typography.bodySmall)
        Slider(r.voice.expressiveness, onValueChange = { v -> vm.update { it.copy(voice = it.voice.copy(expressiveness = (v * 20).toInt() / 20f)) } }, valueRange = 0f..1f, enabled = enabled)
    }
    if (r.voice.engine != "android") {
        Text("La voz de cada estilo se elige y se escucha en la pestaña Voz.", style = MaterialTheme.typography.bodySmall)
        if (caps.rate) {
            Text("Ritmo: ${"%.2f".format(r.voice.rate)}×", style = MaterialTheme.typography.bodySmall)
            Slider(r.voice.rate, onValueChange = { v -> vm.update { it.copy(voice = it.voice.copy(rate = (v * 20).toInt() / 20f)) } }, valueRange = 0.8f..1.25f, enabled = enabled)
        }
        return
    }
    Text("Voz del sistema", style = MaterialTheme.typography.labelMedium)
    Text(status, style = MaterialTheme.typography.bodySmall)
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it && enabled }) {
        val label = voices.firstOrNull { it.name == r.voice.name }?.label ?: "Predeterminada (la mejor voz latinoamericana sin conexión)"
        OutlinedTextField(label, {}, readOnly = true, enabled = enabled, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Predeterminada") }, onClick = { vm.update { it.copy(voice = it.voice.copy(name = null)) }; open = false })
            voices.forEach { v ->
                DropdownMenuItem(text = { Text(v.label) }, onClick = { vm.update { it.copy(voice = it.voice.copy(name = v.name, locale = v.locale)) }; open = false })
            }
        }
    }
    Text("Velocidad: ${"%.2f".format(r.voice.rate)}×", style = MaterialTheme.typography.bodySmall)
    Slider(r.voice.rate, onValueChange = { v -> vm.update { it.copy(voice = it.voice.copy(rate = (v * 20).toInt() / 20f)) } }, valueRange = 0.7f..1.5f, enabled = enabled)
    Text("Tono: ${"%.2f".format(r.voice.pitch)}", style = MaterialTheme.typography.bodySmall)
    Slider(r.voice.pitch, onValueChange = { v -> vm.update { it.copy(voice = it.voice.copy(pitch = (v * 20).toInt() / 20f)) } }, valueRange = 0.8f..1.25f, enabled = enabled)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = vm::previewVoice, enabled = enabled) { Text("Escuchar voz") }
        TextButton(onClick = help) { Text("Voces sin Internet") }
    }
}

@Composable
private fun ProgressPanel(p: FactoryProgress, vm: FactoryViewModel, openVideos: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (p.running) "Generando · video ${p.videoIndex} de ${p.videoCount}" else (p.finishedMessage ?: "Terminado"), fontWeight = FontWeight.Bold)
            if (p.running) {
                Text(if (p.stage > 0) "Etapa ${p.stage}/10: ${p.stageName}" else p.detail)
                if (p.stage > 0 && p.detail != p.stageName) Text(p.detail, style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { p.overall }, modifier = Modifier.fillMaxWidth())
                Text("Progreso total ${(p.overall * 100).toInt()} % · transcurrido ${time(p.elapsedMs)} · restante " +
                    (p.etaMs?.let { "≈ ${time(it)}" } ?: "se calculará con el primer video"), style = MaterialTheme.typography.bodySmall)
                if (p.totalFrames > 0) Text("Render: frame ${p.frame}/${p.totalFrames} · ${"%.1f".format(p.renderFps)} fps", style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Completados: ${p.completed} · con error: ${p.failed}", style = MaterialTheme.typography.bodySmall)
            Text("IA local: ${p.modelStatus}", style = MaterialTheme.typography.bodySmall)
            Text("Memoria: ${p.memory}", style = MaterialTheme.typography.bodySmall)
            Text("Temperatura: ${p.thermal}", style = MaterialTheme.typography.bodySmall)
            p.errors.forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                if (p.running) OutlinedButton(onClick = vm::stop) { Text("Detener") }
                else {
                    if (p.completed < p.videoCount && p.failed == 0) Button(onClick = vm::resume) { Text("Continuar") }
                    if (p.failed > 0) Button(onClick = vm::retryFailed) { Text("Reintentar fallidos") }
                    if (p.completed > 0) OutlinedButton(onClick = openVideos) { Text("Ver videos") }
                }
            }
            if (p.running) Text("Puedes apagar la pantalla: la generación sigue en segundo plano (notificación activa).", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun VoiceHelpDialog(close: () -> Unit) {
    AlertDialog(onDismissRequest = close, confirmButton = { TextButton(onClick = close) { Text("Cerrar") } },
        title = { Text("Voces en español sin Internet") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("La app usa el motor de voz de tu teléfono. Para narrar sin conexión, la voz debe estar descargada:")
                Text("1. Abre Ajustes › Sistema (o Accesibilidad) › Idiomas › Salida de texto a voz.")
                Text("2. Motor preferido: «Servicios de voz de Google» (o el de tu marca).")
                Text("3. Toca el engranaje del motor › Instalar datos de voz › Español (Estados Unidos) o Español (México).")
                Text("4. Descarga el paquete (una sola vez, con Wi-Fi). Después funciona sin Internet.")
                Text("5. Vuelve aquí: la voz aparecerá en la lista sin la marca «requiere conexión».")
                Text("En teléfonos Xiaomi el motor de la marca puede no tener español latino: instala «Servicios de voz de Google» desde la tienda y elígelo como preferido.")
            }
        })
}

@Composable
private fun ModelDialog(vm: FactoryViewModel, modifier: Modifier = Modifier, close: () -> Unit) {
    val models by vm.models.collectAsState()
    val selected by vm.selectedModel.collectAsState()
    val busy by vm.modelBusy.collectAsState()
    val bench by vm.benchmark.collectAsState()
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importModel) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Modelo de IA local", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = close) { Text("Volver") }
        }
        Text("Estado: " + (selected?.let { "instalado (${it.name}, ${it.sizeMb} MB)" } ?: "no instalado"), fontWeight = FontWeight.Bold)
        busy?.let { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        Text("Velocidad medida en este teléfono: " + (bench ?: "sin medir (pulsa «Probar modelo»)"), style = MaterialTheme.typography.bodySmall)

        Button(onClick = { pick.launch(arrayOf("*/*")) }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) { Text("Importar archivo descargado (.litertlm)") }
        val threads by vm.threads.collectAsState()
        Text("Hilos de CPU para la IA (compara con «Probar modelo» y deja el más rápido):", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 2, 4, 6).forEach { n ->
                FilterChip(selected = threads == n, onClick = { vm.setThreads(n) }, enabled = busy == null, label = { Text(if (n == 0) "Auto" else "$n") })
            }
        }
        Button(onClick = vm::benchmarkModel, enabled = busy == null && selected != null, modifier = Modifier.fillMaxWidth()) { Text("Probar modelo (mide tokens/s y memoria)") }
        Text("Mantén la app abierta durante la prueba: la pantalla no se apagará sola.", style = MaterialTheme.typography.bodySmall)

        Text("Instalar desde el teléfono (sin computador)", fontWeight = FontWeight.Bold)
        Text("1. Pulsa «Abrir página oficial»: se abre en tu navegador la lista de archivos del modelo en Hugging Face.\n" +
            "2. Descarga el archivo que termina en .litertlm (con Wi-Fi; ~1,6 GB). Queda en «Descargas».\n" +
            "3. Vuelve aquí y pulsa «Importar archivo descargado» (botón de arriba). Elige ese archivo en Descargas.\n" +
            "4. Pulsa «Probar modelo» para medir su velocidad en tu teléfono.\n" +
            "5. Después puedes borrar el archivo de Descargas para liberar espacio (la app guarda su copia).",
            style = MaterialTheme.typography.bodySmall)
        Text("La app no tiene permiso de Internet: la descarga la hace tu navegador.", style = MaterialTheme.typography.bodySmall)

        ModelCatalog.ALL.forEachIndexed { i, m -> ModelCard(m, recommended = i == 0) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.pageUrl))) } }


        if (models.isNotEmpty()) Text("Modelos instalados", fontWeight = FontWeight.Bold)
        models.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${m.name} · ${m.sizeMb} MB" + if (m.name == selected?.name) " (en uso)" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                if (m.name != selected?.name) TextButton(onClick = { vm.selectModel(m) }) { Text("Usar") }
                TextButton(onClick = { vm.deleteModel(m) }) { Text("Borrar") }
            }
        }
    }
}

@Composable
private fun ModelCard(m: RecommendedModel, recommended: Boolean, open: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text((if (recommended) "Recomendado: " else "Alternativa: ") + m.name, fontWeight = FontWeight.Bold)
            Text("Formato: ${m.format}", style = MaterialTheme.typography.bodySmall)
            Text("Tamaño: ≈ ${m.sizeMb} MB", style = MaterialTheme.typography.bodySmall)
            Text("Memoria: ${m.ramEstimate}", style = MaterialTheme.typography.bodySmall)
            Text("Velocidad de referencia: ${m.referenceSpeed}", style = MaterialTheme.typography.bodySmall)
            Text("Licencia: ${m.license}", style = MaterialTheme.typography.bodySmall)
            Text(m.notes, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = open, modifier = Modifier.padding(top = 4.dp)) { Text("Abrir página oficial") }
        }
    }
}

/** Resultado de «Probar solo el guion»: guion, escenas compiladas, avisos, errores y auditoría. */
@Composable
private fun ScriptPreviewScreen(p: FactoryViewModel.ScriptPreview, vm: FactoryViewModel, modifier: Modifier) {
    var showAudit by rememberSaveable { mutableStateOf(false) }
    val busy by vm.scriptBusy.collectAsState()
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Prueba del guion", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::dismissPreview) { Text("Volver") }
        }
        Text((if (p.ok) "✅ Guion válido: " else "❌ Sin guion válido: ") + p.title, fontWeight = FontWeight.Bold,
            color = if (p.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        if (p.summary.isNotBlank()) Text(p.summary, style = MaterialTheme.typography.bodySmall)
        busy?.let { Text(it, style = MaterialTheme.typography.bodySmall); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (p.plan.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Plan narrativo", fontWeight = FontWeight.Bold)
                p.plan.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
        ScriptInsights(p, vm, busy != null)
        if (p.voiceInfo.isNotBlank()) Text("Voz — ${p.voiceInfo}", style = MaterialTheme.typography.bodySmall)
        p.qcGlobal.forEach { Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (p.ok && p.projectPath != null) {
            var confirm by remember { mutableStateOf(false) }
            if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                confirmButton = { TextButton(onClick = { confirm = false; vm.renderPreview(confirmUnsupported = true) }) { Text("Aprobar bajo mi responsabilidad") } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Revisar primero") } },
                title = { Text("Datos sin respaldo") },
                text = { Text("Este guion presenta como hechos afirmaciones que no coinciden con ningún hecho verificado:\n\n" +
                    p.claims.filter { "SIN RESPALDO" in it }.joinToString("\n") + "\n\nSe recomienda corregirlas antes de publicar.") })
            Button(onClick = { if (p.blocked) confirm = true else vm.renderPreview() }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text((if (p.blocked) "⚠ " else "") + if (p.importedSeconds != null) "Aprobar y renderizar con la narración importada (%.1f s)".format(p.importedSeconds) else "Aprobar y renderizar")
            }
            if (p.details.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::listenNarration, enabled = busy == null, modifier = Modifier.weight(1f)) { Text("Escuchar narración") }
                OutlinedButton(onClick = vm::stopPlayback, modifier = Modifier.weight(0.6f)) { Text("Detener") }
            }
            if (p.details.isNotEmpty()) VoiceCompareCard(vm, p.details.size, busy != null)
            val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importNarration) }
            OutlinedButton(onClick = { importer.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Importar mi narración para este guion (WAV, MP3, M4A)") }
        }
        p.compare?.let { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Comparar interpretaciones — escena ${c.scene + 1}", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.playFile(c.a) }, modifier = Modifier.weight(1f)) { Text(c.aLabel) }
                        OutlinedButton(onClick = { vm.playFile(c.b) }, modifier = Modifier.weight(1f)) { Text(c.bLabel) }
                    }
                    Text("Escucha las dos: el selector de intención no garantiza por sí solo que el motor suene distinto.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        p.errors.forEach { Text("Error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (p.details.isNotEmpty()) {
            Text("Guion escena por escena (${p.details.size})", fontWeight = FontWeight.Bold)
            p.details.forEach { d -> SceneCard(d, vm, busy == null) }
        } else {
            if (p.scenes.isNotEmpty()) Text("Escenas compiladas (${p.scenes.size})", fontWeight = FontWeight.Bold)
            p.scenes.forEach { sc -> Card(Modifier.fillMaxWidth()) { Text(sc, Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall) } }
        }
        if (p.warnings.isNotEmpty()) {
            Text("Avisos y alternativas (${p.warnings.size})", fontWeight = FontWeight.Bold)
            p.warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
        p.voiceReport?.let { r -> TextButton(onClick = { vm.copyText("Informe de voz", r) }) { Text("Copiar informe de la voz escuchada") } }
        Button(onClick = { vm.copyText("Auditoría del guion", p.audit) }, modifier = Modifier.fillMaxWidth()) { Text("Copiar auditoría completa") }
        TextButton(onClick = { showAudit = !showAudit }) { Text(if (showAudit) "Ocultar auditoría" else "Ver auditoría (prompts y respuestas del modelo)") }
        if (showAudit) Text(p.audit, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(24.dp))
    }
}

/** Una escena del guion: texto, papel, intención de voz editable, plan visual y avisos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneCard(d: FactoryViewModel.SceneView, vm: FactoryViewModel, enabled: Boolean) {
    var editing by remember(d) { mutableStateOf(false) }
    var text by remember(d) { mutableStateOf(d.narration) }
    var intent by remember(d) { mutableStateOf(d.cue?.intent ?: "curiosidad") }
    var intensity by remember(d) { mutableStateOf(d.cue?.intensity ?: 0.5f) }
    var pace by remember(d) { mutableStateOf(d.cue?.pace ?: "normal") }
    var before by remember(d) { mutableStateOf(d.cue?.pauseBefore ?: 0f) }
    var after by remember(d) { mutableStateOf(d.cue?.pauseAfter ?: 0.15f) }
    var alt by remember(d) { mutableStateOf(if (d.cue?.intent == "calma") "sorpresa" else "calma") }
    Card(Modifier.fillMaxWidth(), colors = if (d.issues.isNotEmpty()) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer) else CardDefaults.cardColors()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Escena ${d.index + 1} · ${d.role ?: "—"}", fontWeight = FontWeight.Bold)
            if (!editing) {
                Text("🎙 ${d.narration}")
                d.cue?.let { c ->
                    Text("Voz: ${c.intent} · intensidad ${(c.intensity * 100).toInt()} % · ritmo ${c.pace} · pausa antes ${c.pauseBefore} s / después ${c.pauseAfter} s" +
                        (if (c.emphasis.isNotEmpty()) " · énfasis: ${c.emphasis.joinToString()}" else ""), style = MaterialTheme.typography.bodySmall)
                }
                if (d.visual.isNotBlank()) Text("Imagen: ${d.visual}", style = MaterialTheme.typography.bodySmall)
                d.issues.forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { editing = true }, enabled = enabled) { Text("Editar") }
                    TextButton(onClick = { vm.regenerateScene(d.index) }, enabled = enabled) { Text("Regenerar esta escena") }
                    TextButton(onClick = { vm.compareScene(d.index, alt) }, enabled = enabled) { Text("Comparar con «$alt»") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.viralstudio.ai.narrative.story.VoiceIntent.values().filter { it.id != d.cue?.intent }.forEach { v ->
                        FilterChip(selected = alt == v.id, onClick = { alt = v.id }, label = { Text(v.label, style = MaterialTheme.typography.bodySmall) })
                    }
                }
            } else {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Narración") })
                Text("Intención", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.viralstudio.ai.narrative.story.VoiceIntent.values().forEach { v ->
                        FilterChip(selected = intent == v.id, onClick = { intent = v.id }, label = { Text(v.label, style = MaterialTheme.typography.bodySmall) })
                    }
                }
                Text("Intensidad ${(intensity * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                Slider(intensity, { intensity = it }, valueRange = 0f..1f)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    NarrativeCatalog.PACES.forEach { v -> FilterChip(selected = pace == v, onClick = { pace = v }, label = { Text(v) }) }
                }
                Text("Pausa antes %.1f s".format(before), style = MaterialTheme.typography.bodySmall)
                Slider(before, { before = it }, valueRange = 0f..1.5f)
                Text("Pausa después %.1f s".format(after), style = MaterialTheme.typography.bodySmall)
                Slider(after, { after = it }, valueRange = 0f..1.5f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        editing = false
                        vm.editScene(d.index, text, com.viralstudio.ai.narrative.VoiceCueSpec(intent, (intensity * 100).toInt() / 100f, pace,
                            (before * 10).toInt() / 10f, (after * 10).toInt() / 10f, d.cue?.emphasis.orEmpty()))
                    }) { Text("Guardar") }
                    TextButton(onClick = { editing = false }) { Text("Cancelar") }
                }
            }
        }
    }
}
