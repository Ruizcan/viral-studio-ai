package com.viralstudio.ai.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.factory.FactoryProgress
import com.viralstudio.ai.factory.FactoryRequest
import com.viralstudio.ai.generator.ScriptProvider
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.ChipRow
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.KeyValue
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ParamSlider
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.Segmented
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.Stepper
import com.viralstudio.ai.ui.design.SwitchRow
import com.viralstudio.ai.ui.design.Tabular
import com.viralstudio.ai.ui.design.ThinProgress
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsChip
import com.viralstudio.ai.ui.design.VsField
import com.viralstudio.ai.ui.design.VsTopBar

private val GENRE_LABELS = mapOf("auto" to "Automático", "curiosidad" to "Curiosidad", "historia" to "Historia", "hipotetico" to "Hipotético",
    "terror" to "Terror", "humor" to "Humor", "educativo" to "Educativo")

private val VOICE_ENGINES = listOf("android" to "Android", "gemini" to "Gemini", "chatterbox" to "Chatterbox")

private fun time(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d h %02d min".format(s / 3600, (s % 3600) / 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Crear: idea, formato, duración, guion y voz en una pantalla; el resto en «Más opciones». */
@Composable
fun FactoryScreen(vm: FactoryViewModel, openVideos: () -> Unit, openModel: () -> Unit) {
    val r by vm.request.collectAsState()
    val ideas by vm.ideasText.collectAsState()
    val progress by vm.progress.collectAsState()
    val model by vm.selectedModel.collectAsState()
    val message by vm.message.collectAsState()
    val last by vm.lastBatch.collectAsState()
    val preview by vm.scriptPreview.collectAsState()
    val scriptBusy by vm.scriptBusy.collectAsState()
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

    preview?.let { ScriptPreviewScreen(it, vm); return }
    if (showVoiceHelp) VoiceHelpDialog { showVoiceHelp = false }
    message?.let { m -> MessageDialog(m, vm::dismissMessage) }

    val enabled = !running
    val writer = if (r.scriptProvider == ScriptProvider.GEMINI) "Gemini" else "IA local"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Crear", subtitle = "$writer · voz ${VOICE_ENGINES.firstOrNull { it.first == r.voice.engine }?.second ?: r.voice.engine} · ${r.seconds} s")
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            progress?.let { ProgressPanel(it, vm, openVideos) }
            if (!running && progress == null) last?.let { b ->
                if (!b.finished && b.items.any { it.status != BatchItem.DONE && it.status != BatchItem.ERROR && it.status != BatchItem.REVIEW }) {
                    Notice("Lote interrumpido · ${b.done} de ${b.items.size} terminados", Tone.Warn, body = "Los guiones escritos y los videos terminados se conservan.") {
                        b.items.firstOrNull { it.status == BatchItem.SCRIPTED && it.error != null }?.let { p -> StatusLine("Pausa de voz: ${p.error}", Tone.Warn) }
                        VsButton("Continuar con ${VOICE_ENGINES.firstOrNull { it.first == b.request.voice.engine }?.second ?: b.request.voice.engine}", vm::resume, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VOICE_ENGINES.filter { it.first != b.request.voice.engine }.forEach { (id, name) ->
                                VsButton("Seguir con $name", { vm.resumeWithEngine(id) }, kind = ButtonKind.Secondary, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                ReviewCard(b, vm)
            }

            // ---- Idea
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!r.autoIdeas) {
                    VsField(ideas, vm::setIdeas, "Idea", enabled = enabled, minLines = 3,
                        placeholder = if (r.kind == "medico") "¿Cómo cicatriza una herida?" else "¿Qué pasaría si nunca pudieras dormir?")
                    Text(if (r.count > 1) "Una idea por línea; si faltan, se repite la última." else "Describe el tema con tus palabras.",
                        style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                    if (r.kind == "medico") Text("Temas con datos verificados: ${vm.topics.joinToString(" · ")}", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                }
                SwitchRow("Ideas automáticas", r.autoIdeas, { v -> vm.update { it.copy(autoIdeas = v) } }, enabled = enabled,
                    subtitle = if (r.kind == "medico") "Usa los temas médicos verificados" else "El guionista propone una idea distinta por video")
            }

            // ---- Formato
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Formato")
                Segmented(listOf("narrativo" to "Animación 2D", "medico" to "Anatomía 3D"), r.kind, { k -> vm.update { it.copy(kind = k) } }, enabled)
                if (r.kind == "narrativo") ChipRow((listOf("auto") + NarrativeCatalog.GENRES).map { it to (GENRE_LABELS[it] ?: it) }, r.genre,
                    { g -> vm.update { it.copy(genre = g) } }, enabled)
            }

            // ---- Duración y cantidad
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Duración")
                Segmented(FactoryRequest.DURATIONS.map { it to "$it s" }, r.seconds, { d -> vm.update { it.copy(seconds = d) } }, enabled)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Videos", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Stepper(r.count, 1..FactoryRequest.MAX_VIDEOS, { n -> vm.update { it.copy(count = n) } }, enabled)
                }
            }

            // ---- Guion y voz
            ScriptWriterSection(vm, enabled, openModel)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Voz")
                Segmented(VOICE_ENGINES, r.voice.engine, { id -> vm.update { it.copy(voice = it.voice.copy(engine = id, name = null)) } }, enabled)
                val problem = vm.engineProblem(r.voice.engine)
                StatusLine(problem ?: vm.voiceRegistry.get(r.voice.engine).availability().status, if (problem != null) Tone.Warn else Tone.Ok)
            }

            // ---- Acciones
            val canWrite = r.scriptProvider == ScriptProvider.GEMINI || model != null
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VsButton(if (r.count == 1) "Generar video" else "Generar ${r.count} videos", vm::generate, enabled = enabled && canWrite, large = true, modifier = Modifier.fillMaxWidth())
                VsButton("Probar sólo el guion", vm::testScript, kind = ButtonKind.Secondary, enabled = enabled && canWrite && scriptBusy == null,
                    icon = Icons.Outlined.Description, modifier = Modifier.fillMaxWidth())
                if (r.kind == "narrativo") VsButton("Producción creativa (director + storyboard)", vm::produceCreative, kind = ButtonKind.Secondary,
                    enabled = enabled && (canWrite || com.viralstudio.ai.narrative.comp.CreativeDirector.isScript(ideas)) && scriptBusy == null, icon = Icons.Outlined.Description, modifier = Modifier.fillMaxWidth())
                scriptBusy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted); ThinProgress(null) }
            }

            // ---- Más opciones
            Column {
                Hairline()
                Expandable("Voz e interpretación", subtitle = "Estilo de narración, ritmo y voz del sistema") { VoiceOptions(vm, enabled) { showVoiceHelp = true } }
                Hairline()
                Expandable("Subtítulos, calidad y sonido") {
                    SectionLabel("Subtítulos")
                    Segmented(listOf("narrativo" to "Narrativo", "medico" to "Médico", "ninguno" to "Ninguno"), r.subtitleStyle, { k -> vm.update { it.copy(subtitleStyle = k) } }, enabled)
                    if (r.subtitleStyle != "ninguno") ParamSlider("Posición vertical", "${(r.subtitleY * 100).toInt()} %", r.subtitleY,
                        { v -> vm.update { it.copy(subtitleY = v) } }, 0.15f..0.8f, enabled, hint = "TikTok tapa la parte baja: 65–75 % es seguro.")
                    SectionLabel("Calidad gráfica")
                    Segmented(listOf("bajo" to "Rápida", "medio" to "Media", "alto" to "Alta"), r.quality, { k -> vm.update { it.copy(quality = k) } }, enabled)
                    Text("Siempre 1080×1920 a 30 FPS; la calidad cambia antialiasing, sombras y efectos del 3D.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                    SwitchRow("Música y efectos de sonido", r.music, { v -> vm.update { it.copy(music = v) } }, enabled = enabled)
                }
                Hairline()
                Expandable("Demostraciones", subtitle = "Renderiza los proyectos incluidos, sin IA") {
                    VsButton("Renderizar demostraciones", vm::generateDemos, kind = ButtonKind.Secondary, enabled = enabled, modifier = Modifier.fillMaxWidth())
                }
                Hairline()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceOptions(vm: FactoryViewModel, enabled: Boolean, help: () -> Unit) {
    val r by vm.request.collectAsState()
    val voices by vm.voices.collectAsState()
    val status by vm.voiceStatus.collectAsState()
    var open by remember { mutableStateOf(false) }
    Text("Estilo de narración", style = MaterialTheme.typography.bodyMedium)
    ChipRow(listOf<Pair<String?, String>>(null to "Automático") + com.viralstudio.ai.voice.NarrationDirector.Style.values().map { it.id to it.label },
        r.voice.style, { s -> vm.update { it.copy(voice = it.voice.copy(style = s)) } }, enabled)
    val caps = vm.voiceRegistry.get(r.voice.engine).capabilities
    if (caps.expressiveness) ParamSlider("Expresividad", "%.2f".format(r.voice.expressiveness), r.voice.expressiveness,
        { v -> vm.update { it.copy(voice = it.voice.copy(expressiveness = (v * 20).toInt() / 20f)) } }, 0f..1f, enabled, hint = "0,50 = normal")
    if (r.voice.engine != "android") {
        if (caps.rate) ParamSlider("Ritmo", "%.2f×".format(r.voice.rate), r.voice.rate,
            { v -> vm.update { it.copy(voice = it.voice.copy(rate = (v * 20).toInt() / 20f)) } }, 0.8f..1.25f, enabled)
        Text("La voz de cada estilo se elige y se escucha en Voz.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        return
    }
    Text("Voz del sistema", style = MaterialTheme.typography.bodyMedium)
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it && enabled }) {
        val label = voices.firstOrNull { it.name == r.voice.name }?.label ?: "Predeterminada (la mejor voz latinoamericana sin conexión)"
        VsField(label, {}, "Voz", readOnly = true, enabled = enabled, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable),
            trailing = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Vs.Surface) {
            DropdownMenuItem(text = { Text("Predeterminada") }, onClick = { vm.update { it.copy(voice = it.voice.copy(name = null)) }; open = false })
            voices.forEach { v ->
                DropdownMenuItem(text = { Text(v.label) }, onClick = { vm.update { it.copy(voice = it.voice.copy(name = v.name, locale = v.locale)) }; open = false })
            }
        }
    }
    ParamSlider("Velocidad", "%.2f×".format(r.voice.rate), r.voice.rate, { v -> vm.update { it.copy(voice = it.voice.copy(rate = (v * 20).toInt() / 20f)) } }, 0.7f..1.5f, enabled)
    ParamSlider("Tono", "%.2f".format(r.voice.pitch), r.voice.pitch, { v -> vm.update { it.copy(voice = it.voice.copy(pitch = (v * 20).toInt() / 20f)) } }, 0.8f..1.25f, enabled)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VsButton("Escuchar", vm::previewVoice, kind = ButtonKind.Secondary, enabled = enabled, icon = Icons.Outlined.Headphones)
        VsButton("Voces sin Internet", help, kind = ButtonKind.Ghost)
    }
}

@Composable
private fun ProgressPanel(p: FactoryProgress, vm: FactoryViewModel, openVideos: () -> Unit) {
    Panel {
        Text(if (p.running) "En producción" else "Producción terminada", style = MaterialTheme.typography.labelSmall, color = Vs.Muted)
        Text(if (p.running) "Video ${p.videoIndex} de ${p.videoCount}" + (if (p.stage > 0) " · ${p.stageName}" else "") else (p.finishedMessage ?: "Terminado"),
            style = MaterialTheme.typography.titleMedium)
        if (p.running) {
            if (p.stage > 0 && p.detail != p.stageName) Text(p.detail, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            else if (p.stage == 0) Text(p.detail, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            ThinProgress(p.overall)
            Text("${(p.overall * 100).toInt()} % · ${time(p.elapsedMs)} transcurrido · " + (p.etaMs?.let { "quedan ≈ ${time(it)}" } ?: "estimando con el primer video") +
                if (p.stage > 0) " · etapa ${p.stage}/10" else "", style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
            if (p.totalFrames > 0) Text("Render ${p.frame}/${p.totalFrames} · ${"%.1f".format(p.renderFps)} fps", style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
        }
        StatusLine("${p.completed} completado${if (p.completed != 1) "s" else ""}" + if (p.failed > 0) " · ${p.failed} con error" else "",
            if (p.failed > 0) Tone.Warn else if (p.completed > 0) Tone.Ok else Tone.Neutral)
        p.errors.forEach { StatusLine(it, Tone.Error) }
        Expandable("Detalles técnicos") {
            KeyValue("IA local", p.modelStatus)
            KeyValue("Memoria", p.memory)
            KeyValue("Temperatura", p.thermal)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.running) VsButton("Detener", vm::stop, kind = ButtonKind.Secondary, icon = Icons.Outlined.Stop)
            else {
                if (p.completed < p.videoCount && p.failed == 0) VsButton("Continuar", vm::resume)
                if (p.failed > 0) VsButton("Reintentar fallidos", vm::retryFailed)
                if (p.completed > 0) VsButton("Ver videos", openVideos, kind = ButtonKind.Secondary)
            }
        }
        if (p.running) Text("Puedes apagar la pantalla: la producción sigue en segundo plano.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
    }
}

@Composable
private fun VoiceHelpDialog(close: () -> Unit) {
    AlertDialog(onDismissRequest = close, confirmButton = { TextButton(onClick = close) { Text("Cerrar") } },
        title = { Text("Voces en español sin Internet") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("La app usa el motor de voz de tu teléfono. Para narrar sin conexión, la voz debe estar descargada:")
                Text("1. Ajustes › Sistema (o Accesibilidad) › Idiomas › Salida de texto a voz.")
                Text("2. Motor preferido: «Servicios de voz de Google» (o el de tu marca).")
                Text("3. Engranaje del motor › Instalar datos de voz › Español (Estados Unidos) o Español (México).")
                Text("4. Descarga el paquete una vez, con Wi-Fi. Después funciona sin Internet.")
                Text("5. Vuelve aquí: la voz aparecerá sin la marca «requiere conexión».")
                Text("En teléfonos Xiaomi el motor de la marca puede no tener español latino: instala «Servicios de voz de Google» y elígelo como preferido.",
                    color = Vs.Muted)
            }
        })
}

/** Resultado de «Probar sólo el guion»: guion, escenas, datos, voz y auditoría. */
@Composable
private fun ScriptPreviewScreen(p: FactoryViewModel.ScriptPreview, vm: FactoryViewModel) {
    val busy by vm.scriptBusy.collectAsState()
    BackHandler(onBack = vm::dismissPreview)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Prueba del guion", onBack = vm::dismissPreview, subtitle = p.title)
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            StatusLine(if (p.ok) "Guion válido" else "Sin guion válido", if (p.ok) Tone.Ok else Tone.Error, style = MaterialTheme.typography.bodyMedium)
            if (p.summary.isNotBlank()) Text(p.summary, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            busy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted); ThinProgress(null) }
            p.qcGlobal.forEach { StatusLine(it, Tone.Warn) }
            p.errors.forEach { StatusLine(it, Tone.Error) }

            if (p.ok && p.projectPath != null) {
                var confirm by remember { mutableStateOf(false) }
                if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                    confirmButton = { TextButton(onClick = { confirm = false; vm.renderPreview(confirmUnsupported = true) }) { Text("Aprobar bajo mi responsabilidad") } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Revisar primero") } },
                    title = { Text("Datos sin respaldo") },
                    text = { Text("Este guion presenta como hechos afirmaciones que no coinciden con ningún hecho verificado:\n\n" +
                        p.claims.filter { "SIN RESPALDO" in it }.joinToString("\n") + "\n\nSe recomienda corregirlas antes de publicar.") })
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VsButton(if (p.importedSeconds != null) "Aprobar y renderizar con mi narración (%.1f s)".format(p.importedSeconds) else "Aprobar y renderizar",
                        { if (p.blocked) confirm = true else vm.renderPreview() }, enabled = busy == null, large = true, modifier = Modifier.fillMaxWidth())
                    if (p.blocked) StatusLine("Tiene datos sin respaldo: se pedirá confirmación.", Tone.Warn)
                    if (p.details.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VsButton("Escuchar narración", vm::listenNarration, kind = ButtonKind.Secondary, enabled = busy == null, icon = Icons.Outlined.Headphones, modifier = Modifier.weight(1f))
                        VsButton("Detener", vm::stopPlayback, kind = ButtonKind.Secondary, icon = Icons.Outlined.Stop)
                    }
                }
            }

            ScriptInsights(p, vm, busy != null)
            if (p.plan.isNotEmpty()) Column { Hairline(); Expandable("Plan narrativo") { p.plan.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) } } }
            if (p.voiceInfo.isNotBlank()) StatusLine("Voz: ${p.voiceInfo}", Tone.Neutral)

            p.compare?.let { c ->
                Panel {
                    Text("Comparar interpretaciones · escena ${c.scene + 1}", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VsButton(c.aLabel, { vm.playFile(c.a) }, kind = ButtonKind.Secondary, modifier = Modifier.weight(1f))
                        VsButton(c.bLabel, { vm.playFile(c.b) }, kind = ButtonKind.Secondary, modifier = Modifier.weight(1f))
                    }
                    Text("Escucha las dos: el selector de intención no garantiza por sí solo que el motor suene distinto.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                }
            }

            if (p.details.isNotEmpty()) {
                SectionLabel("Escenas (${p.details.size})")
                p.details.forEach { d -> SceneCard(d, vm, busy == null) }
            } else if (p.scenes.isNotEmpty()) {
                SectionLabel("Escenas compiladas (${p.scenes.size})")
                p.scenes.forEach { sc -> Panel { Text(sc, style = MaterialTheme.typography.bodySmall) } }
            }
            if (p.ok && p.projectPath != null) {
                if (p.details.isNotEmpty()) VoiceCompareCard(vm, p.details.size, busy != null)
                val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importNarration) }
                VsButton("Importar mi narración (WAV, MP3, M4A)", { importer.launch(arrayOf("audio/*")) }, kind = ButtonKind.Secondary,
                    icon = Icons.Outlined.FileUpload, modifier = Modifier.fillMaxWidth())
            }
            if (p.warnings.isNotEmpty()) Column {
                Hairline()
                Expandable("Avisos y alternativas (${p.warnings.size})") { p.warnings.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) } }
            }
            Column {
                Hairline()
                Expandable("Auditoría", subtitle = "Prompts y respuestas del modelo") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VsButton("Copiar auditoría", { vm.copyText("Auditoría del guion", p.audit) }, kind = ButtonKind.Secondary, icon = Icons.Outlined.ContentCopy)
                        p.voiceReport?.let { rep -> VsButton("Informe de voz", { vm.copyText("Informe de voz", rep) }, kind = ButtonKind.Ghost) }
                    }
                    Text(p.audit.take(20_000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), color = Vs.Muted)
                }
                Hairline()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Una escena del guion: narración, papel, intención de voz editable, imagen y avisos. */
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
    val intents = com.viralstudio.ai.narrative.story.VoiceIntent.values()
    Panel(spacing = 10.dp, border = if (d.issues.isNotEmpty()) Vs.Warning.copy(alpha = 0.5f) else Vs.Line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${d.index + 1}", style = Tabular.copy(fontSize = 13.sp), color = Vs.Muted, modifier = Modifier.padding(end = 10.dp))
            Text((d.role ?: "escena").uppercase(), style = MaterialTheme.typography.labelSmall, color = Vs.Muted, modifier = Modifier.weight(1f))
        }
        if (!editing) {
            Text(d.narration, style = MaterialTheme.typography.bodyLarge)
            d.cue?.let { c ->
                Text("${c.intent} · intensidad ${(c.intensity * 100).toInt()} % · ritmo ${c.pace} · pausas ${c.pauseBefore}/${c.pauseAfter} s" +
                    (if (c.emphasis.isNotEmpty()) " · énfasis: ${c.emphasis.joinToString()}" else ""), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }
            if (d.visual.isNotBlank()) Text("Imagen: ${d.visual}", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            d.issues.forEach { StatusLine(it, Tone.Warn) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                VsButton("Editar", { editing = true }, kind = ButtonKind.Ghost, enabled = enabled)
                VsButton("Regenerar", { vm.regenerateScene(d.index) }, kind = ButtonKind.Ghost, enabled = enabled)
                VsButton("Comparar", { vm.compareScene(d.index, alt) }, kind = ButtonKind.Ghost, enabled = enabled)
            }
            Text("Comparar con la intención:", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            ChipRow(intents.filter { it.id != d.cue?.intent }.map { it.id to it.label }, alt, { alt = it })
        } else {
            VsField(text, { text = it }, "Narración")
            Text("Intención", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            ChipRow(intents.map { it.id to it.label }, intent, { intent = it })
            ParamSlider("Intensidad", "${(intensity * 100).toInt()} %", intensity, { intensity = it }, 0f..1f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NarrativeCatalog.PACES.forEach { v -> VsChip(v, pace == v, { pace = v }) } }
            ParamSlider("Pausa antes", "%.1f s".format(before), before, { before = it }, 0f..1.5f)
            ParamSlider("Pausa después", "%.1f s".format(after), after, { after = it }, 0f..1.5f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VsButton("Guardar", {
                    editing = false
                    vm.editScene(d.index, text, com.viralstudio.ai.narrative.VoiceCueSpec(intent, (intensity * 100).toInt() / 100f, pace,
                        (before * 10).toInt() / 10f, (after * 10).toInt() / 10f, d.cue?.emphasis.orEmpty()))
                })
                VsButton("Cancelar", { editing = false }, kind = ButtonKind.Ghost)
            }
        }
    }
}
