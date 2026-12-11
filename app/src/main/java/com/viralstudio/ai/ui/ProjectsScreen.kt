package com.viralstudio.ai.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.viralstudio.ai.engine.project.QualityLevel
import com.viralstudio.ai.engine.project.Styles
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.ChipRow
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.ListRow
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.Segmented
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.Stepper
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsField
import com.viralstudio.ai.ui.design.VsTopBar
import kotlinx.coroutines.launch
import java.util.Locale

private val DURATIONS = listOf(15, 30, 60, 90)

private fun copy(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, title: String, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(i, title)) }
}

private fun describe(p: com.viralstudio.ai.data.StoredProject) =
    if (p.isComposition) "Composición · ${p.scenes} planos" + if (p.audio != null) " · con narración" else " · sin narración"
    else "${p.scenes} escenas"

/** Biblioteca › Proyectos: mis proyectos, demos, importación y borrador desde una idea. */
@Composable
fun ProjectsHome(vm: ProjectsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val demos by vm.demos.collectAsState()
    val mine by vm.mine.collectAsState()
    val message by vm.message.collectAsState()
    var idea by rememberSaveable { mutableStateOf("") }
    var style by rememberSaveable { mutableStateOf("cinematico") }
    var seconds by rememberSaveable { mutableIntStateOf(30) }
    var pasteOpen by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    val openJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importJsonFile(it) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        message?.let { m -> Notice(m, Tone.Neutral) { VsButton("Cerrar", vm::clearMessage, kind = ButtonKind.Ghost) } }

        if (mine.isNotEmpty()) Column {
            SectionLabel("Mis proyectos")
            mine.forEachIndexed { i, p ->
                if (i > 0) Hairline()
                ListRow(p.title, describe(p), Icons.Outlined.Movie, onClick = { vm.open(p) }, trailing = {
                    VsButton("Eliminar", { vm.delete(p) }, kind = ButtonKind.Ghost)
                })
            }
        }
        Column {
            SectionLabel("Demostraciones")
            demos.forEachIndexed { i, p ->
                if (i > 0) Hairline()
                ListRow(p.title, describe(p) + " · ${p.id}", Icons.Outlined.Movie, onClick = { vm.open(p) })
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Importar proyecto o composición JSON")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VsButton("Archivo", { openJson.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, kind = ButtonKind.Secondary,
                    icon = Icons.Outlined.FileOpen, modifier = Modifier.weight(1f))
                VsButton("Pegar", { pasted = ""; pasteOpen = true }, kind = ButtonKind.Secondary, icon = Icons.Outlined.ContentPaste, modifier = Modifier.weight(1f))
            }
            Text("Un proyecto v2 se valida con su esquema (los errores indican su ruta, p. ej. scenes[2].nodes[0]). Una composición declarativa (frases, entidades, eventos, planos y gráficos) se compila en el teléfono; su narración WAV se asigna en «Diagnóstico».",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("Borrador 3D desde una idea")
            VsField(idea, { idea = it.take(300) }, "Idea", placeholder = "¿Qué pasaría si la Luna desapareciera?", minLines = 2)
            ChipRow(Styles.NAMES.map { it to (Styles.LABELS[it] ?: it) }, style, { style = it })
            Segmented(DURATIONS.map { it to "$it s" }, seconds, { seconds = it })
            VsButton("Crear borrador con plantilla", { vm.generateDraft(idea, style, seconds) }, enabled = idea.isNotBlank(), modifier = Modifier.fillMaxWidth())
            Text("La plantilla crea 4 escenas y elige objetos por palabras clave; los textos son de relleno y debes editarlos. No interpreta la idea.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            VsButton("Paquete para asistente externo", {
                scope.launch {
                    val prompt = vm.agentPrompt(idea, style, seconds)
                    copy(context, "Paquete para asistente", prompt)
                    shareText(context, "Enviar a un asistente", prompt)
                }
            }, kind = ButtonKind.Secondary, enabled = idea.isNotBlank(), icon = Icons.Outlined.ContentCopy, modifier = Modifier.fillMaxWidth())
            Text("Copia instrucciones, esquema y biblioteca para el asistente que prefieras; pega aquí su respuesta con «Pegar». La app no se conecta a ningún servicio.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            VsButton("Plan de director (experimental)", {
                val (sys, user) = com.viralstudio.ai.engine.compose.PlanExpander.prompt(idea, seconds, vm.assets.library)
                val prompt = sys + "\n\n" + user
                copy(context, "Plan de director", prompt)
                shareText(context, "Pedir un plan de director", prompt)
            }, kind = ButtonKind.Secondary, enabled = idea.isNotBlank(), icon = Icons.Outlined.ContentCopy, modifier = Modifier.fillMaxWidth())
            Text("Pide a Gemini o Qwen un plan compacto (reparto, planos, acciones y gráficos por frase, sin coordenadas). Al pegarlo, la app lo convierte en una composición y muestra qué recursos faltan.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        }
        Spacer(Modifier.height(24.dp))
    }

    if (pasteOpen) {
        AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text("Pegar JSON del proyecto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VsField(pasted, { pasted = it }, "JSON", modifier = Modifier.heightIn(min = 160.dp, max = 320.dp))
                    TextButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.let { pasted = it.toString() }
                    }) { Text("Pegar del portapapeles") }
                }
            },
            confirmButton = { TextButton(onClick = { pasteOpen = false; vm.importJson(pasted.trim().removePrefix("```json").removePrefix("```").removeSuffix("```")) }, enabled = pasted.isNotBlank()) { Text("Importar") } },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("Cancelar") } },
        )
    }
}

/**
 * Editor de proyecto: la vista previa y la línea temporal ocupan la parte alta; textos, ajustes
 * y exportación van en pestañas debajo para no alejar el video.
 */
@Composable
fun ProjectEditor(vm: ProjectsViewModel) {
    val context = LocalContext.current
    val p = vm.draft.collectAsState().value ?: return
    val errors by vm.errors.collectAsState()
    val source by vm.source.collectAsState()
    val notes by vm.notes.collectAsState()
    val quality by vm.quality.collectAsState()
    val batch by vm.batch.collectAsState()
    val state by vm.exportState.collectAsState()
    val message by vm.message.collectAsState()
    val comp by vm.composition.collectAsState()
    val openWav = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importNarration(it) } }
    var jump by remember { mutableStateOf<Int?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.writeJson(it) } }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.render() }
    BackHandler { vm.close() }
    val timeline = source?.evaluator?.timeline
    val scenes = remember(p, timeline) {
        timeline?.let { t -> p.scenes.mapIndexed { i, s -> TimelineScene("${i + 1} ${s.name.ifBlank { s.id }}", t.sceneStartFrame(i)) } }.orEmpty()
    }
    val screenH = LocalConfiguration.current.screenHeightDp

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar(p.title.ifBlank { p.id }, onBack = vm::close, subtitle = "${p.width}×${p.height} · ${p.fps} FPS · ${QualityLevel.of(quality).label}", actions = {
            VsButton("Guardar", vm::save, kind = ButtonKind.Ghost)
        })
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            message?.let { m -> Notice(m, Tone.Neutral) { VsButton("Cerrar", vm::clearMessage, kind = ButtonKind.Ghost) } }
            PreviewPlayer(source, exporting = state is ExportState.Running, jumpTo = jump, scenes = scenes, height = (screenH * 0.52f).dp.coerceIn(320.dp, 560.dp), audio = comp?.previewMix ?: comp?.audio)
            if (errors.isNotEmpty()) Notice("El proyecto tiene ${errors.size} error${if (errors.size > 1) "es" else ""}", Tone.Error,
                body = "Corrige el JSON o los textos para previsualizar y renderizar.") {
                errors.take(30).forEach { Text("${it.path}: ${it.message}", style = MaterialTheme.typography.bodySmall, color = Vs.Fg) }
            }
            if (notes.isNotEmpty()) Notice("Sobre este borrador", Tone.Neutral) { notes.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) } }

            Segmented(listOf(0 to "Escenas", 1 to "Ajustes", 2 to "Exportar", 3 to "Diagnóstico"), tab, { tab = it })
            when (tab) {
                3 -> Diagnostics(p, comp, source, errors.size) { openWav.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }
                0 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val stretch = timeline?.stretch ?: 1f
                    p.scenes.forEachIndexed { si, s ->
                        Panel(spacing = 10.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${si + 1}. ${s.name.ifBlank { s.id }}", style = MaterialTheme.typography.titleSmall)
                                    Text(String.format(Locale.US, "%.1f s · %d objetos · %d textos", s.durationSeconds * stretch, s.nodes.size, s.texts.size),
                                        style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                                }
                                VsButton("Ir", { timeline?.let { jump = it.sceneStartFrame(si) + 1 } }, kind = ButtonKind.Ghost, enabled = timeline != null)
                            }
                            s.texts.forEachIndexed { ti, t ->
                                VsField(t.text, { vm.editText(si, ti, it) }, t.style + if (t.text.contains("{n}")) " · {n} = contador" else "")
                            }
                        }
                    }
                }
                1 -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    VsField(p.title, { vm.setTitle(it) }, "Título del proyecto", singleLine = true)
                    SectionLabel("Estilo visual")
                    ChipRow(Styles.NAMES.map { it to (Styles.LABELS[it] ?: it) }, p.style, { vm.setStyle(it) })
                    SectionLabel("Duración final")
                    Segmented(listOf<Pair<Int?, String>>(null to "Natural") + DURATIONS.map { it to "$it s" },
                        p.targetDurationSeconds?.toInt()?.takeIf { it in DURATIONS }, { vm.setDuration(it) })
                    SectionLabel("Calidad de render")
                    Segmented(QualityLevel.ALL.map { it.id to it.label }, quality, { vm.setQuality(it) })
                    val q = QualityLevel.of(quality)
                    Text("MSAA ${if (q.msaa > 0) "${q.msaa}×" else "no"} · sombras ${q.shadowSize} px · DOF ${if (q.dof) "sí" else "no"} · escala interna ${(q.renderScale * 100).toInt()} %",
                        style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Videos en lote", style = MaterialTheme.typography.bodyMedium)
                            Text("Una semilla distinta por video", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                        }
                        Stepper(batch, 1..ExportService.MAX_BATCH, vm::setBatch, enabled = state !is ExportState.Running)
                    }
                    ExportProgress(state, vm::cancelExport) {
                        VsButton("Renderizar y guardar en la galería", {
                            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.render()
                        }, enabled = errors.isEmpty() && source != null, large = true, modifier = Modifier.fillMaxWidth())
                    }
                    ExportResults(state, vm::acknowledgeExport)
                    Hairline()
                    SectionLabel("Proyecto JSON")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        VsButton("Guardar", vm::save, kind = ButtonKind.Secondary, modifier = Modifier.weight(1f))
                        VsButton("Exportar", { saveJson.launch("${p.id}.json") }, kind = ButtonKind.Secondary, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.json()?.let { shareText(context, "Compartir proyecto JSON", it) } }) {
                            Icon(Icons.Outlined.Share, contentDescription = "Compartir JSON", tint = Vs.Fg)
                        }
                    }
                    StatusLine("El JSON se abre en otro teléfono con la app, sin conexión.", Tone.Neutral)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}


/** Diagnóstico del proyecto abierto: lo que se compiló, lo medido y lo estimado. */
@Composable
private fun Diagnostics(
    p: com.viralstudio.ai.engine.project.VideoProject,
    comp: ProjectsViewModel.OpenComposition?,
    source: com.viralstudio.ai.export.ProjectSource?,
    errorCount: Int,
    pickWav: () -> Unit,
) {
    fun line(t: String, tone: Tone = Tone.Neutral) = t to tone
    val rows = buildList {
        val secs = source?.evaluator?.timeline?.let { it.durationInFrames / it.fps.toFloat() }
        add(line(String.format(Locale.US, "Duración: %s · %d escenas · %d×%d a %d fps", secs?.let { String.format(Locale.US, "%.2f s", it) } ?: "—", p.scenes.size, p.width, p.height, p.fps)))
        add(line(if (errorCount == 0) "Validación del motor: sin errores" else "Validación del motor: $errorCount errores", if (errorCount == 0) Tone.Ok else Tone.Error))
        val nodes = p.scenes.maxOfOrNull { it.nodes.size } ?: 0
        add(line("Gráficos (motion graphics) por escena: máx. ${p.scenes.maxOfOrNull { it.graphics.size } ?: 0} · referencias a nodos por escena: máx. $nodes"))
        p.meta["tiempos"]?.let { add(line("Tiempos de frase: $it", if (it == "medidos") Tone.Ok else Tone.Warn)) }
        p.meta["subtitulos"]?.let { add(line("Subtítulos: $it", if (it.contains("medida")) Tone.Ok else Tone.Warn)) }
        p.meta["alineacion"]?.let { add(line("Alineación: $it")) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { (t, tone) -> StatusLine(t, tone) }
        if (comp != null) {
            Hairline()
            SectionLabel("Composición")
            val r = comp.report
            StatusLine("Compilada en el teléfono en ${comp.compileMs} ms · ${r.shots.size} planos · ${r.graphics} gráficos anclados a la voz", Tone.Neutral)
            if (r.estimatedAnchors > 0) StatusLine("${r.estimatedAnchors} anclas con tiempo ESTIMADO (sin tiempos por palabra)", Tone.Warn)
            val audioLine = when {
                comp.audio == null -> "Sin narración: el video se exportará sin voz" to Tone.Warn
                comp.audioSeconds == null -> "Narración ilegible: ${comp.audio.name}" to Tone.Error
                kotlin.math.abs(comp.audioSeconds - r.totalSeconds) > 0.5f ->
                    String.format(Locale.US, "Narración %.2f s ≠ video %.2f s (diferencia %.2f s)", comp.audioSeconds, r.totalSeconds, comp.audioSeconds - r.totalSeconds) to Tone.Warn
                else -> String.format(Locale.US, "Narración %.2f s · video %.2f s: coinciden", comp.audioSeconds, r.totalSeconds) to Tone.Ok
            }
            StatusLine(audioLine.first, audioLine.second)
            VsButton(if (comp.audio == null) "Asignar narración (WAV)" else "Cambiar narración (WAV)", pickWav, kind = ButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
            SectionLabel("Planos")
            r.shots.forEachIndexed { i, s ->
                Text(String.format(Locale.US, "%d. %.2f–%.2f s · %s%s", i + 1, s.start, s.end, s.type, s.subject?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = Vs.Fg)
            }
            if (r.warnings.isNotEmpty()) {
                SectionLabel("Avisos del compilador")
                r.warnings.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
            }
        }
        Text("Las métricas de rendimiento se miden en este teléfono: los fps de la vista previa aparecen bajo el video; las de exportación (fotogramas/s, tiempo total, memoria pico, temperatura) en el resultado de «Exportar».",
            style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
    }
}
