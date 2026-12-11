package com.viralstudio.ai.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.generator.ScriptProvider
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.EmptyState
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.ListRow
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.ThinProgress
import com.viralstudio.ai.ui.design.ThumbBadge
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VideoThumb
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsTopBar
import com.viralstudio.ai.ui.design.duration
import java.text.DateFormat
import java.util.Date

/** Inicio: producción en curso, último video, recientes (miniaturas reales) y estado del equipo. */
@Composable
fun HomeScreen(
    vm: StudioViewModel,
    factory: FactoryViewModel,
    create: () -> Unit,
    openLibrary: (Int) -> Unit,
    openVoice: () -> Unit,
    openSettings: () -> Unit,
    openModel: () -> Unit,
    openScenes: () -> Unit,
    openTests: () -> Unit = {},
) {
    val context = LocalContext.current
    val videos by vm.library.collectAsState()
    val progress by factory.progress.collectAsState()
    val last by factory.lastBatch.collectAsState()
    val model by factory.selectedModel.collectAsState()
    val r by factory.request.collectAsState()
    LaunchedEffect(Unit) { vm.refreshLibrary(); factory.refreshBatch() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar(actions = {
            IconButton(onClick = openSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Configuración avanzada", tint = Vs.Fg) }
        })
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            // ---- Producción en curso / pendiente
            progress?.let { p ->
                if (p.running) Panel {
                    Text("En producción", style = MaterialTheme.typography.labelSmall, color = Vs.Muted)
                    Text("Video ${p.videoIndex} de ${p.videoCount}" + if (p.stage > 0) " · ${p.stageName}" else "", style = MaterialTheme.typography.titleMedium)
                    ThinProgress(p.overall)
                    Text("${(p.overall * 100).toInt()} %" + (p.etaMs?.let { " · quedan ≈ ${minutes(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                    VsButton("Ver producción", create, kind = ButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
                }
            }
            if (progress?.running != true) last?.let { b ->
                val review = b.items.count { it.status == BatchItem.REVIEW }
                val pending = !b.finished && b.items.any { it.status != BatchItem.DONE && it.status != BatchItem.ERROR && it.status != BatchItem.REVIEW }
                if (review > 0) Notice("$review guion${if (review > 1) "es" else ""} en revisión", Tone.Warn,
                    body = "Tienen datos presentados como hechos sin respaldo. No se exportan sin tu aprobación.") {
                    VsButton("Revisar", create, kind = ButtonKind.Secondary)
                }
                if (pending) Notice("Lote interrumpido · ${b.done} de ${b.items.size} terminados", Tone.Warn, body = "Los guiones y videos terminados se conservan.") {
                    VsButton("Continuar", create, kind = ButtonKind.Secondary)
                }
            }

            // ---- Último video (la miniatura real pone el color)
            val latest = videos.firstOrNull()
            if (latest != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    VideoThumb(latest.uri, Modifier.width(132.dp).clickable(role = Role.Button) { openVideo(context, latest.uri) }
                        .semantics { contentDescription = "Reproducir ${latest.name}" }, corner = 12.dp) { ThumbBadge(duration(latest.durationMs)) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Último video", style = MaterialTheme.typography.labelSmall, color = Vs.Muted)
                        Text(latest.name.substringBeforeLast('.'), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(latest.dateAddedSec * 1000)),
                            style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                        Spacer(Modifier.height(4.dp))
                        VsButton("Reproducir", { openVideo(context, latest.uri) }, icon = Icons.Outlined.PlayArrow, modifier = Modifier.fillMaxWidth())
                        VsButton("Compartir", { shareVideo(context, latest.uri) }, kind = ButtonKind.Secondary, icon = Icons.Outlined.Share, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else {
                EmptyState("Tu primer video empieza aquí", "Escribe una idea, elige formato y voz; la app escribe el guion, narra, anima y exporta un MP4 vertical 1080×1920.")
            }

            VsButton("Nuevo video", create, icon = Icons.Outlined.Add, large = true, modifier = Modifier.fillMaxWidth())

            // ---- Recientes
            if (videos.size > 1) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Recientes") { VsButton("Ver todo", { openLibrary(LibrarySection.VIDEOS) }, kind = ButtonKind.Ghost) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    videos.drop(1).take(12).forEach { v ->
                        VideoThumb(v.uri, Modifier.width(104.dp).clickable(role = Role.Button) { openVideo(context, v.uri) }
                            .semantics { contentDescription = "Reproducir ${v.name}" }) { ThumbBadge(duration(v.durationMs)) }
                    }
                }
            }

            // ---- Estado del equipo de producción
            Column {
                SectionLabel("Producción")
                val writer = if (r.scriptProvider == ScriptProvider.GEMINI) "Gemini · ${factory.geminiScript.model}" else model?.let { "IA local · ${it.name}" } ?: "IA local · sin modelo"
                val writerProblem = factory.scriptProviderProblem(r.scriptProvider)
                ListRow("Guionista", icon = Icons.Outlined.Memory, onClick = if (r.scriptProvider == ScriptProvider.GEMINI) create else openModel,
                    status = (writerProblem ?: writer) to (if (writerProblem == null) Tone.Ok else Tone.Warn))
                Hairline()
                val voiceProblem = factory.engineProblem(r.voice.engine)
                ListRow("Voz", icon = Icons.Outlined.GraphicEq, onClick = openVoice,
                    status = (voiceProblem ?: factory.voiceRegistry.get(r.voice.engine).title) to (if (voiceProblem == null) Tone.Ok else Tone.Warn))
            }

            // ---- Herramientas
            Column {
                SectionLabel("Herramientas")
                ListRow("Asistente de pruebas", "Prueba cada parte en este teléfono: tiempos, memoria y temperatura", Icons.Outlined.Speed, onClick = openTests)
                Hairline()
                ListRow("Proyectos 3D", "Editor con vista previa y línea temporal", Icons.Outlined.Folder, onClick = { openLibrary(LibrarySection.PROJECTS) })
                Hairline()
                ListRow("Estudio de escenas", "Escenas 3D procedurales por skill", Icons.Outlined.Public, onClick = openScenes)
                Hairline()
                ListRow("Recursos 3D", "Objetos, anatomía y archivos importados", Icons.Outlined.Category, onClick = { openLibrary(LibrarySection.ASSETS) })
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun minutes(ms: Long): String { val m = (ms / 60_000).coerceAtLeast(1); return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" }
