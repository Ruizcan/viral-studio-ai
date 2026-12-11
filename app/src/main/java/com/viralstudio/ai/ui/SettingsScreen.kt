package com.viralstudio.ai.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.BuildConfig
import com.viralstudio.ai.ai.ModelCatalog
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.KeyValue
import com.viralstudio.ai.ui.design.ListRow
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.Segmented
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.ThinProgress
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsTopBar

/** Configuración avanzada: modelo de IA, diagnósticos técnicos y créditos. Fuera de la interfaz principal. */
@Composable
fun SettingsScreen(vm: StudioViewModel, factory: FactoryViewModel, voice: VoiceViewModel, back: () -> Unit, openModel: () -> Unit, openTests: () -> Unit = {}) {
    val model by factory.selectedModel.collectAsState()
    val encoder by vm.encoder.collectAsState()
    val fMsg by factory.message.collectAsState()
    val vMsg by voice.message.collectAsState()
    val busy by voice.busy.collectAsState()
    val refresh by voice.refresh.collectAsState()
    BackHandler(onBack = back)
    fMsg?.let { MessageDialog(it, factory::dismissMessage) }
    vMsg?.let { MessageDialog(it, voice::dismissMessage) }
    StageReportDialog(voice)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Configuración avanzada", onBack = back)
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column {
                SectionLabel("IA local")
                ListRow("Modelo de IA", icon = Icons.Outlined.Memory, onClick = openModel,
                    status = (model?.let { "${it.name} · ${it.sizeMb} MB" } ?: "No instalado") to (if (model != null) Tone.Ok else Tone.Warn))
            }
            Column {
                SectionLabel("Diagnóstico")
                ListRow("Asistente de pruebas", "Diez pruebas independientes en este teléfono", Icons.Outlined.Speed, onClick = openTests)
                Hairline()
                ListRow("Copiar diagnóstico de producción", "Lote, guiones, modelo, memoria y temperatura", Icons.Outlined.ContentCopy, onClick = factory::copyDiagnostics)
                Hairline()
                ListRow("Copiar diagnóstico de voz", "Motores, voces, caché y últimas pruebas", Icons.Outlined.ContentCopy, onClick = voice::copyDiagnostics)
                Hairline()
                val cb = voice.chatterbox
                val cbPresent = remember(refresh) { cb.packageProblems().isEmpty() || cb.manifestPresent() }
                ListRow("Prueba por etapas de Chatterbox", if (cbPresent) "Bibliotecas, runtime, SHA-256, tokenizador, modelos, síntesis y reproducción" else "Instala primero el paquete en Voz",
                    Icons.Outlined.BugReport, onClick = if (cbPresent && busy == null) voice::runChatterboxStages else null)
                if (remember(refresh) { voice.interruptedReport() } != null)
                    StatusLine("La última prueba se interrumpió durante una etapa. Abre el informe para ver en cuál.", Tone.Warn, Modifier.padding(bottom = 8.dp))
                busy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vs.Muted); ThinProgress(null) }
                Hairline()
                ListRow("Último informe de Chatterbox", icon = Icons.Outlined.Description, onClick = voice::showStageReport)
                Hairline()
                ListRow("Vaciar caché de narraciones", "Las tomas guardadas y los videos no se tocan", Icons.Outlined.DeleteSweep, onClick = voice::clearCache)
            }
            Column {
                SectionLabel("Codificador de video")
                encoder?.let { StatusLine(it.text, if (it.ok) Tone.Ok else Tone.Error, Modifier.padding(vertical = 8.dp)) }
                    ?: Text("Comprobando el codificador…", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }
            Column {
                SectionLabel("Acerca de")
                Panel(spacing = 2.dp) {
                    KeyValue("Aplicación", "Viral Studio AI")
                    KeyValue("Versión", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${BuildConfig.BUILD_TYPE}")
                    KeyValue("Compilación", BuildConfig.GIT_SHA)
                    KeyValue("Tipografía", "Inter — SIL Open Font License 1.1")
                    KeyValue("Red", "Sólo Gemini (opcional, con tu autorización)")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun MessageDialog(text: String, dismiss: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, confirmButton = { TextButton(onClick = dismiss) { Text("Entendido") } },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) })
}

/** Informe de la prueba por etapas (Chatterbox), en monoespaciada y copiable. */
@Composable
internal fun StageReportDialog(vm: VoiceViewModel) {
    val report by vm.cbReport.collectAsState()
    report?.let { r ->
        AlertDialog(onDismissRequest = vm::closeStageReport,
            confirmButton = { TextButton(onClick = vm::copyStageReport) { Text("Copiar informe") } },
            dismissButton = { TextButton(onClick = vm::closeStageReport) { Text("Cerrar") } },
            title = { Text("Prueba por etapas · Chatterbox") },
            text = {
                Text(r, Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            })
    }
}

/** Gestión del modelo de IA local: importar, elegir, medir y borrar. */
@Composable
fun ModelScreen(vm: FactoryViewModel, back: () -> Unit) {
    val models by vm.models.collectAsState()
    val selected by vm.selectedModel.collectAsState()
    val busy by vm.modelBusy.collectAsState()
    val bench by vm.benchmark.collectAsState()
    val threads by vm.threads.collectAsState()
    val msg by vm.message.collectAsState()
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importModel) }
    BackHandler(onBack = back)
    msg?.let { MessageDialog(it, vm::dismissMessage) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Modelo de IA local", onBack = back)
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Panel {
                StatusLine(selected?.let { "Instalado: ${it.name} · ${it.sizeMb} MB" } ?: "No instalado", if (selected != null) Tone.Ok else Tone.Warn,
                    style = MaterialTheme.typography.bodyMedium)
                Text("Velocidad en este teléfono: " + (bench ?: "sin medir"), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                busy?.let { Text(it, style = MaterialTheme.typography.bodySmall); ThinProgress(null) }
                VsButton("Importar archivo .litertlm", { pick.launch(arrayOf("*/*")) }, enabled = busy == null, icon = Icons.Outlined.FileOpen, modifier = Modifier.fillMaxWidth())
                VsButton("Medir velocidad y memoria", vm::benchmarkModel, kind = ButtonKind.Secondary, enabled = busy == null && selected != null,
                    icon = Icons.Outlined.Speed, modifier = Modifier.fillMaxWidth())
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Hilos de CPU")
                Segmented(listOf(0 to "Auto", 2 to "2", 4 to "4", 6 to "6"), threads, vm::setThreads, enabled = busy == null)
                Text("Compara con «Medir velocidad» y deja el más rápido. Durante la medición la pantalla no se apaga.",
                    style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }
            if (models.isNotEmpty()) Column {
                SectionLabel("Instalados")
                models.forEachIndexed { i, m ->
                    if (i > 0) Hairline()
                    ListRow(m.name, "${m.sizeMb} MB" + if (m.name == selected?.name) " · en uso" else "", trailing = {
                        if (m.name != selected?.name) VsButton("Usar", { vm.selectModel(m) }, kind = ButtonKind.Ghost)
                        VsButton("Borrar", { vm.deleteModel(m) }, kind = ButtonKind.Ghost)
                    })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionLabel("Instalar desde el teléfono")
                Text("1. Abre la página oficial y descarga el archivo .litertlm (≈ 1,6 GB, con Wi-Fi).\n" +
                    "2. Vuelve aquí y pulsa «Importar archivo». La app guarda su propia copia.\n" +
                    "3. Mide la velocidad. Después puedes borrar la descarga.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                ModelCatalog.ALL.forEachIndexed { i, m ->
                    Expandable((if (i == 0) "Recomendado · " else "") + m.name, subtitle = "${m.format} · ≈ ${m.sizeMb} MB", initiallyOpen = i == 0) {
                        KeyValue("Memoria", m.ramEstimate)
                        KeyValue("Velocidad de referencia", m.referenceSpeed)
                        KeyValue("Licencia", m.license)
                        Text(m.notes, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                        VsButton("Abrir página oficial", { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.pageUrl))) },
                            kind = ButtonKind.Secondary, icon = Icons.Outlined.OpenInNew)
                    }
                    Hairline()
                }
                Notice("La descarga la hace tu navegador", Tone.Neutral, body = "La app no descarga modelos: sólo usa Internet para Gemini, si lo autorizas.")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
