package com.viralstudio.ai.ui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.export.Scene3DSource
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.export.ExportedVideo
import com.viralstudio.ai.preview.PreviewRenderer
import com.viralstudio.ai.preview.PreviewSurfaceView
import com.viralstudio.ai.skills.SkillParams
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StudioScreen(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val scene by vm.scene.collectAsState()
    val params by vm.params.collectAsState()
    val sceneError by vm.sceneError.collectAsState()
    val skill by vm.skill.collectAsState()

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("Skill") {
            vm.skills.forEach { s ->
                val selected = s.id == skill.id
                OutlinedButton(onClick = { vm.selectSkill(s) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (selected) "✓ ${s.displayName}" else s.displayName)
                }
            }
            Text(skill.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        val exportState by vm.exportState.collectAsState()
        PreviewCard(scene, exporting = exportState is ExportState.Running)

        SectionCard("Parámetros") {
            ParamsEditor(params, vm)
            sceneError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        ExportCard(vm)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun PreviewCard(scene: com.viralstudio.ai.engine.scene.Scene3D, exporting: Boolean) {
    val source = remember(scene) { Scene3DSource(scene) }
    FramePreviewCard(source, exporting)
}

/**
 * Vista previa de cualquier [FrameSource] (escena v1 o proyecto v2) con el MISMO renderer que
 * la exportación, a 540×960. [title] permite indicar qué se está viendo.
 */
@Composable
internal fun FramePreviewCard(source: FrameSource?, exporting: Boolean, title: String = "Vista previa en tiempo real", jumpTo: Int? = null) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var frame by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val cfg = source?.config ?: com.viralstudio.ai.core.timeline.VideoConfig()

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
    LaunchedEffect(jumpTo) { jumpTo?.let { view.previewRenderer.seek(it); frame = it } }
    // Durante la exportación la vista previa se congela para dejar toda la GPU al render del MP4.
    LaunchedEffect(exporting) {
        view.renderMode = if (exporting) GLSurfaceView.RENDERMODE_WHEN_DIRTY else GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    SectionCard(title) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .height(440.dp)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black),
            ) {
                AndroidView(factory = { view }, modifier = Modifier.matchParentSize())
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.align(Alignment.Center).padding(12.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = {
                if (playing) view.previewRenderer.pause() else view.previewRenderer.play()
                playing = !playing
            }) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pausar" else "Reproducir")
            }
            Slider(
                value = frame.toFloat().coerceIn(0f, (cfg.durationInFrames - 1).toFloat()),
                onValueChange = {
                    if (playing) { view.previewRenderer.pause(); playing = false }
                    frame = it.toInt()
                    view.previewRenderer.seek(it.toInt())
                },
                valueRange = 0f..(cfg.durationInFrames - 1).toFloat(),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
        }
        Text(
            String.format(Locale.US, "Frame %d / %d · %.1f s / %.1f s · vista previa 540×960",
                frame, cfg.durationInFrames, frame / cfg.fps.toFloat(), cfg.durationSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ParamsEditor(params: SkillParams, vm: StudioViewModel) {
    OutlinedTextField(
        value = params.title,
        onValueChange = { v -> vm.updateParams { it.copy(title = v.take(60)) } },
        label = { Text("Título") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = params.subtitle,
        onValueChange = { v -> vm.updateParams { it.copy(subtitle = v.take(80)) } },
        label = { Text("Subtítulo") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    LabeledSlider(
        "Duración: ${params.durationSeconds} s",
        params.durationSeconds.toFloat(),
        SkillParams.MIN_DURATION.toFloat()..SkillParams.MAX_DURATION.toFloat(),
        steps = SkillParams.MAX_DURATION - SkillParams.MIN_DURATION - 1,
    ) { v -> vm.updateParams { it.copy(durationSeconds = v.roundToInt()) } }
    LabeledSlider("Densidad de partículas: ${(params.particleDensity * 100).toInt()} %", params.particleDensity, 0f..1f) { v ->
        vm.updateParams { it.copy(particleDensity = v) }
    }
    LabeledSlider("Cobertura de nubes: ${(params.cloudCoverage * 100).toInt()} %", params.cloudCoverage, 0f..1f) { v ->
        vm.updateParams { it.copy(cloudCoverage = v) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Semilla: ${params.seed}", style = MaterialTheme.typography.bodyMedium)
            Text("Cambia la órbita, la luz y la paleta", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = { vm.randomizeSeed() }) {
            Icon(Icons.Filled.Casino, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Nueva variación")
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportCard(vm: StudioViewModel) {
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
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.startExport()
        }
    }

    SectionCard("Exportación MP4") {
        encoder?.let {
            Text(it.text, style = MaterialTheme.typography.bodySmall,
                color = if (it.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
        }
        Text("Videos a generar automáticamente (una semilla distinta por video):", style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            for (n in 1..ExportService.MAX_BATCH) {
                SegmentedButton(
                    selected = batch == n,
                    onClick = { vm.setBatch(n) },
                    shape = SegmentedButtonDefaults.itemShape(n - 1, ExportService.MAX_BATCH),
                    enabled = state !is ExportState.Running,
                ) { Text("$n") }
            }
        }
        when (val s = state) {
            is ExportState.Running -> {
                Text("Video ${s.videoIndex} de ${s.videoCount} · frame ${s.frame} / ${s.totalFrames}")
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                Text(String.format(Locale.US, "Velocidad de render: %.1f frames/s", s.renderFps),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Puedes apagar la pantalla: la exportación continúa en segundo plano.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { vm.cancelExport() }) { Text("Cancelar") }
            }
            else -> {
                Button(
                    onClick = { export() },
                    enabled = sceneError == null && encoder?.ok != false,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Generar y exportar MP4 · 1080×1920 · 30 FPS") }
            }
        }
        when (val s = state) {
            is ExportState.Finished -> ResultList("Exportación completada", s.videos) { vm.acknowledgeExport() }
            is ExportState.Cancelled -> ResultList("Exportación cancelada", s.completed) { vm.acknowledgeExport() }
            is ExportState.Failed -> {
                Text("Error: ${s.message}", color = MaterialTheme.colorScheme.error)
                ResultList(null, s.completed) { vm.acknowledgeExport() }
            }
            else -> Unit
        }
    }
}

@Composable
internal fun ResultList(title: String?, videos: List<ExportedVideo>, onAck: () -> Unit) {
    val context = LocalContext.current
    title?.let { Text(it, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) }
    videos.forEach { v ->
        val st = v.stats
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(v.displayName, style = MaterialTheme.typography.bodyMedium)
            if (st.samplesInFile != st.framesRendered) {
                Text(
                    "Aviso: el MP4 contiene ${st.samplesInFile} frames de ${st.framesRendered} renderizados.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                String.format(
                    Locale.US,
                    "%d×%d%s · %d FPS · %d/%d frames verificados en el MP4 · %.1f s · %.1f MB · render %.1f s · %s",
                    st.width, st.height, if (st.rotated) " (rotación 90°)" else "", st.fps, st.samplesInFile, st.framesRendered,
                    st.durationUs / 1_000_000.0, st.sizeBytes / 1_048_576.0, st.elapsedMs / 1000.0, st.encoderName,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            v.audio?.let { a ->
                Text(
                    String.format(Locale.US, "Audio AAC leído del MP4: %d Hz · %.1f s de audio · %.1f s de video", a.sampleRate, a.audioSeconds, a.videoSeconds),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            v.notes.forEach { n -> Text("• $n", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (st.timings.renderMs > 0) {
                Text("Tiempos: " + st.timings.summary(st.framesRendered), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { openVideo(context, v.uri) }) { Text("Reproducir") }
                FilledTonalButton(onClick = { shareVideo(context, v.uri) }) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Compartir")
                }
            }
        }
    }
    OutlinedButton(onClick = onAck) { Text("Aceptar") }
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
