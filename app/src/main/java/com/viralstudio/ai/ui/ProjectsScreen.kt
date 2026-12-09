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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.viralstudio.ai.engine.project.QualityLevel
import com.viralstudio.ai.engine.project.Styles
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.generator.LocalLlmGenerator
import kotlinx.coroutines.launch
import java.util.Locale

private val DURATIONS = listOf(15, 30, 60, 90)

@Composable
fun ProjectsScreen(vm: ProjectsViewModel, modifier: Modifier = Modifier) {
    val draft by vm.draft.collectAsState()
    val message by vm.message.collectAsState()
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        message?.let { m ->
            SectionCard("Aviso") {
                Text(m, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.clearMessage() }) { Text("Cerrar") }
            }
        }
        if (draft == null) ProjectHome(vm) else ProjectEditor(vm)
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StylePicker(selected: String, onSelect: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Styles.NAMES.forEachIndexed { i, s ->
            SegmentedButton(selected = selected == s, onClick = { onSelect(s) }, shape = SegmentedButtonDefaults.itemShape(i, Styles.NAMES.size)) {
                Text(Styles.LABELS[s] ?: s, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DurationPicker(selected: Int?, allowNatural: Boolean, onSelect: (Int?) -> Unit) {
    val options: List<Int?> = (if (allowNatural) listOf<Int?>(null) else emptyList()) + DURATIONS
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, d ->
            SegmentedButton(selected = selected == d, onClick = { onSelect(d) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                Text(if (d == null) "Natural" else "$d s", maxLines = 1)
            }
        }
    }
}

private fun copy(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, title: String, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(i, title)) }
}

@Composable
private fun ProjectHome(vm: ProjectsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val demos by vm.demos.collectAsState()
    val mine by vm.mine.collectAsState()
    var idea by rememberSaveable { mutableStateOf("") }
    var style by rememberSaveable { mutableStateOf("cinematico") }
    var seconds by rememberSaveable { mutableIntStateOf(30) }
    var pasteOpen by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    val openJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importJsonFile(it) } }

    SectionCard("Nuevo video desde una idea") {
        OutlinedTextField(
            value = idea, onValueChange = { idea = it.take(300) }, label = { Text("Escribe tu idea") },
            placeholder = { Text("¿Qué pasaría si la Luna desapareciera?") },
            modifier = Modifier.fillMaxWidth(), minLines = 2,
        )
        Text("Estilo", style = MaterialTheme.typography.labelLarge)
        StylePicker(style) { style = it }
        Text("Duración", style = MaterialTheme.typography.labelLarge)
        DurationPicker(seconds, allowNatural = false) { seconds = it ?: 30 }
        Button(onClick = { vm.generateDraft(idea, style, seconds) }, enabled = idea.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Crear borrador con plantilla (sin IA)")
        }
        Text(
            "La plantilla crea 4 escenas 3D y elige objetos por palabras clave; los textos son de relleno (✏️) y debes editarlos. No interpreta tu idea.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(
            onClick = {
                scope.launch {
                    val prompt = vm.agentPrompt(idea, style, seconds)
                    copy(context, "Paquete para asistente", prompt)
                    shareText(context, "Enviar a un asistente", prompt)
                }
            },
            enabled = idea.isNotBlank(), modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null); Spacer(Modifier.width(6.dp))
            Text("Paquete para asistente externo")
        }
        Text(
            "Copia instrucciones + esquema + biblioteca para pegarlas en el asistente que prefieras (Claude u otro). Pega aquí su respuesta con «Pegar JSON». La app no se conecta a ningún servicio.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "${LocalLlmGenerator.label}: no disponible. ${LocalLlmGenerator.unavailableReason}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
        )
    }

    SectionCard("Importar proyecto JSON") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { openJson.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Desde archivo") }
            OutlinedButton(onClick = { pasted = ""; pasteOpen = true }) { Text("Pegar JSON") }
        }
        Text("Se valida con el esquema v2: los errores se muestran con su ruta (p. ej. scenes[2].nodes[0]).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    SectionCard("Demos incluidas") {
        demos.forEach { p -> ProjectRow(p.title, "${p.scenes} escenas · ${p.id}", onOpen = { vm.open(p) }) }
    }
    if (mine.isNotEmpty()) {
        SectionCard("Mis proyectos") {
            mine.forEach { p -> ProjectRow(p.title, "${p.scenes} escenas · ${p.id}", onOpen = { vm.open(p) }, onDelete = { vm.delete(p) }) }
        }
    }

    if (pasteOpen) {
        AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text("Pegar JSON del proyecto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pasted, onValueChange = { pasted = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp))
                    TextButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.let { pasted = it.toString() }
                    }) { Text("Pegar del portapapeles") }
                }
            },
            confirmButton = { Button(onClick = { pasteOpen = false; vm.importJson(pasted.trim().removePrefix("```json").removePrefix("```").removeSuffix("```")) }, enabled = pasted.isNotBlank()) { Text("Importar") } },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ProjectRow(title: String, subtitle: String, onOpen: () -> Unit, onDelete: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        onDelete?.let { TextButton(onClick = it) { Text("Eliminar") } }
        FilledTonalButton(onClick = onOpen) { Text("Abrir") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectEditor(vm: ProjectsViewModel) {
    val context = LocalContext.current
    val p = vm.draft.collectAsState().value ?: return
    val errors by vm.errors.collectAsState()
    val source by vm.source.collectAsState()
    val notes by vm.notes.collectAsState()
    val quality by vm.quality.collectAsState()
    val batch by vm.batch.collectAsState()
    val state by vm.exportState.collectAsState()
    var jump by remember { mutableStateOf<Int?>(null) }
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.writeJson(it) } }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.render() }
    BackHandler { vm.close() }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver a proyectos") }
        Text(p.id, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
    }
    if (notes.isNotEmpty()) SectionCard("Sobre este borrador") { notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) } }
    if (errors.isNotEmpty()) {
        SectionCard("El proyecto tiene ${errors.size} error(es)") {
            errors.take(30).forEach { Text("${it.path}: ${it.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text("Corrige el JSON (o los textos) para poder previsualizar y renderizar.", style = MaterialTheme.typography.bodySmall)
        }
    }

    FramePreviewCard(source, exporting = state is ExportState.Running, title = "Vista previa · ${QualityLevel.of(quality).label}", jumpTo = jump)

    SectionCard("Ajustes") {
        OutlinedTextField(value = p.title, onValueChange = { vm.setTitle(it) }, label = { Text("Título del proyecto") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Estilo visual", style = MaterialTheme.typography.labelLarge)
        StylePicker(p.style) { vm.setStyle(it) }
        Text("Duración final (reescala todo el proyecto)", style = MaterialTheme.typography.labelLarge)
        DurationPicker(p.targetDurationSeconds?.toInt()?.takeIf { it in DURATIONS }, allowNatural = true) { vm.setDuration(it) }
        Text("Calidad de render", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            QualityLevel.ALL.forEachIndexed { i, q ->
                SegmentedButton(selected = quality == q.id, onClick = { vm.setQuality(q.id) }, shape = SegmentedButtonDefaults.itemShape(i, QualityLevel.ALL.size)) { Text(q.label, maxLines = 1) }
            }
        }
        val q = QualityLevel.of(quality)
        Text(
            "MSAA ${if (q.msaa > 0) "${q.msaa}×" else "no"} · sombras ${q.shadowSize}px · DOF ${if (q.dof) "sí" else "no"} · resolución interna ${(q.renderScale * 100).toInt()} %",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SectionCard("Escenas y textos") {
        val stretch = source?.evaluator?.timeline?.stretch ?: 1f
        p.scenes.forEachIndexed { si, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${si + 1}. ${s.name.ifBlank { s.id }}", fontWeight = FontWeight.SemiBold)
                    Text(String.format(Locale.US, "%.1f s · %d objetos · %d textos", s.durationSeconds * stretch, s.nodes.size, s.texts.size),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { source?.evaluator?.timeline?.let { jump = it.sceneStartFrame(si) + 1 } }, enabled = source != null) { Text("Ver") }
            }
            s.texts.forEachIndexed { ti, t ->
                OutlinedTextField(
                    value = t.text, onValueChange = { vm.editText(si, ti, it) },
                    label = { Text(t.style + if (t.text.contains("{n}")) " · {n} = contador" else "") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    SectionCard("Guardar y compartir") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.save() }) { Text("Guardar") }
            OutlinedButton(onClick = { saveJson.launch("${p.id}.json") }) { Text("Exportar JSON") }
            IconButton(onClick = { vm.json()?.let { shareText(context, "Compartir proyecto JSON", it) } }) {
                Icon(Icons.Filled.Share, contentDescription = "Compartir JSON")
            }
        }
        Text("El JSON se puede abrir en otro teléfono con la app, sin conexión y sin Claude.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    SectionCard("Renderizar MP4 · ${p.width}×${p.height} · ${p.fps} FPS") {
        Text("Videos en lote (cada uno con una semilla distinta):", style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            for (n in 1..ExportService.MAX_BATCH) {
                SegmentedButton(selected = batch == n, onClick = { vm.setBatch(n) }, shape = SegmentedButtonDefaults.itemShape(n - 1, ExportService.MAX_BATCH),
                    enabled = state !is ExportState.Running) { Text("$n") }
            }
        }
        when (val s = state) {
            is ExportState.Running -> {
                Text("Video ${s.videoIndex} de ${s.videoCount} · " + if (s.totalFrames == 0 && s.phase.isNotEmpty()) s.phase else "frame ${s.frame} / ${s.totalFrames}")
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                Text(String.format(Locale.US, "Velocidad de render: %.1f frames/s", s.renderFps), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { vm.cancelExport() }) { Text("Cancelar") }
            }
            else -> Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else vm.render()
                },
                enabled = errors.isEmpty() && source != null, modifier = Modifier.fillMaxWidth(),
            ) { Text("Renderizar y guardar en la galería") }
        }
        when (val s = state) {
            is ExportState.Finished -> ResultList("Exportación completada", s.videos) { vm.acknowledgeExport() }
            is ExportState.Cancelled -> ResultList("Exportación cancelada", s.completed) { vm.acknowledgeExport() }
            is ExportState.Failed -> { Text("Error: ${s.message}", color = MaterialTheme.colorScheme.error); ResultList(null, s.completed) { vm.acknowledgeExport() } }
            else -> Unit
        }
    }
}
