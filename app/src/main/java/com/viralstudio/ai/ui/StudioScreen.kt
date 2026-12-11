package com.viralstudio.ai.ui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.export.ExportedVideo
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.export.Scene3DSource
import com.viralstudio.ai.preview.PreviewRenderer
import com.viralstudio.ai.preview.PreviewSurfaceView
import com.viralstudio.ai.skills.SkillParams
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.ChipRow
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.KeyValue
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ParamSlider
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.Stepper
import com.viralstudio.ai.ui.design.Tabular
import com.viralstudio.ai.ui.design.ThinProgress
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.TransportButton
import com.viralstudio.ai.ui.design.VideoThumb
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsField
import com.viralstudio.ai.ui.design.VsTopBar
import java.util.Locale
import kotlin.math.roundToInt

/** Estudio de escenas 3D por skill (p. ej. la Tierra cinemática): vista previa primero. */
@Composable
fun SceneStudioScreen(vm: StudioViewModel, back: () -> Unit) {
    val scene by vm.scene.collectAsState()
    val params by vm.params.collectAsState()
    val sceneError by vm.sceneError.collectAsState()
    val skill by vm.skill.collectAsState()
    val exportState by vm.exportState.collectAsState()
    BackHandler(onBack = back)
    val source = remember(scene) { Scene3DSource(scene) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Estudio de escenas", onBack = back, subtitle = skill.displayName)
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            PreviewPlayer(source, exporting = exportState is ExportState.Running)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Skill")
                ChipRow(vm.skills.map { it to it.displayName }, skill, vm::selectSkill)
                Text(skill.description, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Parámetros")
                VsField(params.title, { v -> vm.updateParams { it.copy(title = v.take(60)) } }, "Título", singleLine = true)
                VsField(params.subtitle, { v -> vm.updateParams { it.copy(subtitle = v.take(80)) } }, "Subtítulo", singleLine = true)
                ParamSlider("Duración", "${params.durationSeconds} s", params.durationSeconds.toFloat(), { v -> vm.updateParams { it.copy(durationSeconds = v.roundToInt()) } },
                    SkillParams.MIN_DURATION.toFloat()..SkillParams.MAX_DURATION.toFloat(), steps = SkillParams.MAX_DURATION - SkillParams.MIN_DURATION - 1)
                ParamSlider("Partículas", "${(params.particleDensity * 100).toInt()} %", params.particleDensity, { v -> vm.updateParams { it.copy(particleDensity = v) } }, 0f..1f)
                ParamSlider("Nubes", "${(params.cloudCoverage * 100).toInt()} %", params.cloudCoverage, { v -> vm.updateParams { it.copy(cloudCoverage = v) } }, 0f..1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Semilla ${params.seed}", style = Tabular.copy(fontSize = 14.sp), color = Vs.Fg)
                        Text("Cambia la órbita, la luz y la paleta", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                    }
                    VsButton("Variación", vm::randomizeSeed, kind = ButtonKind.Secondary, icon = Icons.Outlined.Casino)
                }
                sceneError?.let { StatusLine(it, Tone.Error) }
            }
            ExportPanel(vm)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Escena dentro de la línea temporal: nombre y frame de inicio. */
data class TimelineScene(val label: String, val startFrame: Int)

/**
 * Vista previa de cualquier [FrameSource] con el MISMO renderer que la exportación (540×960),
 * transporte y línea temporal por escenas. [jumpTo] permite saltar desde fuera.
 */
@Composable
internal fun PreviewPlayer(
    source: FrameSource?,
    exporting: Boolean,
    jumpTo: Int? = null,
    scenes: List<TimelineScene> = emptyList(),
    height: Dp = 420.dp,
    caption: String? = null,
    /** Narración que suena sincronizada con la vista previa (composiciones). */
    audio: java.io.File? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var frame by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val cfg = source?.config ?: com.viralstudio.ai.core.timeline.VideoConfig()
    val total = cfg.durationInFrames.coerceAtLeast(1)

    val view = remember {
        lateinit var v: PreviewSurfaceView
        val renderer = PreviewRenderer(
            assets = context.assets,
            onFrame = { f -> if (f % 2 == 0) v.post { frame = f } },
            onError = { msg -> v.post { error = msg } },
        )
        v = PreviewSurfaceView(context, renderer)
        v
    }
    LaunchedEffect(source) { error = null; source?.let { view.previewRenderer.setSource(it) } }
    // Narración: MediaPlayer cuyo reloj gobierna los fotogramas de la vista previa.
    val player = remember(audio) {
        audio?.let { f -> runCatching { android.media.MediaPlayer().apply { setDataSource(f.absolutePath); prepare() } }.getOrNull() }
    }
    var fpsText by remember { mutableStateOf("") }
    DisposableEffect(player) {
        val r = view.previewRenderer
        r.audioClock = player?.let { mp -> { runCatching { if (mp.isPlaying) mp.currentPosition.toLong() else null }.getOrNull() } }
        r.onLoop = player?.let { mp -> { view.post { runCatching { mp.seekTo(0); mp.start() } } } }
        if (player != null && playing) runCatching { player.seekTo(frame * 1000 / cfg.fps.coerceAtLeast(1)); player.start() }
        onDispose { r.audioClock = null; r.onLoop = null; runCatching { player?.release() } }
    }
    LaunchedEffect(view) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            val r = view.previewRenderer
            fpsText = if (r.measuredFps > 0f) String.format(Locale.US, "Vista previa medida: %.0f fps · %.1f ms/fotograma", r.measuredFps, r.frameMs) else ""
        }
    }
    LaunchedEffect(jumpTo) { jumpTo?.let { view.previewRenderer.seek(it); frame = it } }
    // Durante la exportación la vista previa se congela para dejar toda la GPU al render del MP4.
    LaunchedEffect(exporting) {
        view.renderMode = if (exporting) GLSurfaceView.RENDERMODE_WHEN_DIRTY else GLSurfaceView.RENDERMODE_CONTINUOUSLY
        if (exporting) runCatching { player?.pause() }
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> { view.onPause(); runCatching { player?.pause() } }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    fun seek(f: Int) {
        if (playing) { view.previewRenderer.pause(); playing = false; runCatching { player?.pause() } }
        val c = f.coerceIn(0, total - 1)
        frame = c
        view.previewRenderer.seek(c)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.height(height).aspectRatio(9f / 16f).clip(RoundedCornerShape(12.dp)).background(Color.Black).border(1.dp, Vs.Line, RoundedCornerShape(12.dp))) {
                AndroidView(factory = { view }, modifier = Modifier.matchParentSize())
                error?.let { Text(it, color = Vs.Error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.Center).padding(12.dp)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TransportButton(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playing) "Pausar" else "Reproducir", {
                if (playing) { view.previewRenderer.pause(); runCatching { player?.pause() } }
                else {
                    view.previewRenderer.play()
                    player?.let { mp -> runCatching { mp.seekTo(frame * 1000 / cfg.fps.coerceAtLeast(1)); mp.start() } }
                }
                playing = !playing
            }, size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(String.format(Locale.US, "%s / %s", clock(frame, cfg.fps), clock(total, cfg.fps)), style = Tabular.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = Vs.Fg)
                Text(caption ?: "Frame $frame de $total · vista previa 540×960" + if (player != null) " · con narración" else "", style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
                if (fpsText.isNotEmpty()) Text(fpsText, style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
            }
        }
        Timeline(frame, total, scenes, ::seek)
    }
}

private fun clock(frame: Int, fps: Int): String {
    val s = frame / fps.coerceAtLeast(1).toFloat()
    return String.format(Locale.US, "%d:%04.1f", (s / 60).toInt(), s % 60)
}

/** Línea temporal: bloques por escena proporcionales a su duración + cabezal. Toca o arrastra para buscar. */
@Composable
private fun Timeline(frame: Int, total: Int, scenes: List<TimelineScene>, seek: (Int) -> Unit) {
    val blocks = scenes.ifEmpty { listOf(TimelineScene("", 0)) }
    val onSeek by rememberUpdatedState(seek)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp)).background(Vs.Bg).border(1.dp, Vs.Line, RoundedCornerShape(8.dp))
            .semantics { contentDescription = "Línea temporal. Toca o arrastra para ir a otro momento." }
            .pointerInput(total) {
                detectTapGestures { o -> onSeek((o.x / size.width * total).toInt()) }
            }
            .pointerInput(total) {
                detectHorizontalDragGestures { change, _ -> onSeek((change.position.x / size.width * total).toInt()) }
            },
    ) {
        val w = maxWidth
        Row(Modifier.fillMaxSize()) {
            blocks.forEachIndexed { i, s ->
                val end = blocks.getOrNull(i + 1)?.startFrame ?: total
                val len = (end - s.startFrame).coerceAtLeast(1)
                val active = frame in s.startFrame until end
                Box(
                    Modifier.weight(len.toFloat()).fillMaxHeight().padding(horizontal = 1.dp, vertical = 4.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (active && scenes.isNotEmpty()) Vs.Line else Vs.Surface),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (s.label.isNotEmpty()) Text(s.label, style = MaterialTheme.typography.labelMedium, color = if (active) Vs.Fg else Vs.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
        }
        val x = w * (frame.toFloat() / total).coerceIn(0f, 1f)
        Box(Modifier.offset(x = x - 1.dp).width(2.dp).fillMaxHeight().background(Vs.Fg))
    }
}

/** Exportación del estudio de escenas: lote, progreso y resultados. */
@Composable
private fun ExportPanel(vm: StudioViewModel) {
    val context = LocalContext.current
    val state by vm.exportState.collectAsState()
    val batch by vm.batch.collectAsState()
    val encoder by vm.encoder.collectAsState()
    val sceneError by vm.sceneError.collectAsState()
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // La exportación funciona aunque se deniegue: sólo se oculta la notificación de progreso.
        vm.startExport()
    }
    fun export() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.startExport()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("Exportar · MP4 1080×1920 · 30 FPS")
        encoder?.takeIf { !it.ok }?.let { StatusLine(it.text, Tone.Error) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Videos", style = MaterialTheme.typography.bodyMedium)
                Text("Una semilla distinta por video", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }
            Stepper(batch, 1..ExportService.MAX_BATCH, vm::setBatch, enabled = state !is ExportState.Running)
        }
        ExportProgress(state, vm::cancelExport) {
            VsButton("Exportar", ::export, enabled = sceneError == null && encoder?.ok != false, large = true, modifier = Modifier.fillMaxWidth())
        }
        ExportResults(state, vm::acknowledgeExport)
    }
}

/** Progreso de exportación compartido (o el botón de inicio si no hay exportación en curso). */
@Composable
internal fun ExportProgress(state: ExportState, cancel: () -> Unit, idle: @Composable () -> Unit) {
    when (val s = state) {
        is ExportState.Running -> Panel {
            Text("Video ${s.videoIndex} de ${s.videoCount} · " + if (s.totalFrames == 0 && s.phase.isNotEmpty()) s.phase else "frame ${s.frame} de ${s.totalFrames}",
                style = MaterialTheme.typography.bodyMedium)
            ThinProgress(s.progress)
            Text(String.format(Locale.US, "%.1f frames/s · puedes apagar la pantalla", s.renderFps), style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
            VsButton("Cancelar", cancel, kind = ButtonKind.Secondary)
        }
        else -> idle()
    }
}

@Composable
internal fun ExportResults(state: ExportState, ack: () -> Unit) {
    when (val s = state) {
        is ExportState.Finished -> ResultList("Exportación completada", s.videos, ack)
        is ExportState.Cancelled -> ResultList("Exportación cancelada", s.completed, ack)
        is ExportState.Failed -> { StatusLine("Error: ${s.message}", Tone.Error); ResultList(null, s.completed, ack) }
        else -> Unit
    }
}

/** Videos exportados: miniatura real, acciones y ficha técnica plegada. */
@Composable
internal fun ResultList(title: String?, videos: List<ExportedVideo>, onAck: () -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        title?.let { StatusLine(it, if (videos.isNotEmpty()) Tone.Ok else Tone.Neutral, style = MaterialTheme.typography.bodyMedium) }
        videos.forEach { v ->
            val st = v.stats
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    VideoThumb(v.uri, Modifier.width(72.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(v.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(String.format(Locale.US, "%.1f s · %.1f MB", st.durationUs / 1_000_000.0, st.sizeBytes / 1_048_576.0), style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
                        if (st.samplesInFile != st.framesRendered) StatusLine("El MP4 contiene ${st.samplesInFile} frames de ${st.framesRendered} renderizados.", Tone.Warn)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VsButton("Reproducir", { openVideo(context, v.uri) }, icon = Icons.Outlined.PlayArrow)
                            VsButton("Compartir", { shareVideo(context, v.uri) }, kind = ButtonKind.Secondary, icon = Icons.Outlined.Share)
                        }
                    }
                }
                Expandable("Ficha técnica") {
                    KeyValue("Resolución", "${st.width}×${st.height}" + if (st.rotated) " (rotación 90°)" else "")
                    KeyValue("Frames", "${st.samplesInFile}/${st.framesRendered} verificados · ${st.fps} FPS")
                    KeyValue("Render", String.format(Locale.US, "%.1f s · %s", st.elapsedMs / 1000.0, st.encoderName))
                    v.audio?.let { a -> KeyValue("Audio AAC", String.format(Locale.US, "%d Hz · %.1f s de audio · %.1f s de video", a.sampleRate, a.audioSeconds, a.videoSeconds)) }
                    if (st.timings.renderMs > 0) KeyValue("Tiempos", st.timings.summary(st.framesRendered))
                    v.notes.forEach { n -> Text("· $n", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
                }
            }
        }
        VsButton("Aceptar", onAck, kind = ButtonKind.Secondary)
    }
}

fun openVideo(context: android.content.Context, uri: Uri) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(i) }
}

fun shareVideo(context: android.content.Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    val chooser = Intent.createChooser(send, "Compartir video").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    chooser.clipData = send.clipData
    runCatching { context.startActivity(chooser) }
}

