package com.viralstudio.ai.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.factory.BenchResult
import com.viralstudio.ai.factory.TestBench
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.ThinProgress
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsTopBar
import java.text.DateFormat
import java.util.Date

/**
 * Asistente de pruebas físicas: diez pruebas independientes que se ejecutan en el teléfono,
 * sin computador. Cada una muestra su resultado medido y el informe completo se copia de una vez.
 */
@Composable
fun TestBenchScreen(vm: TestBenchViewModel, back: () -> Unit) {
    val results by vm.results.collectAsState()
    val running by vm.running.collectAsState()
    val step by vm.step.collectAsState()
    val queue by vm.queue.collectAsState()
    val msg by vm.message.collectAsState()
    BackHandler(onBack = back)
    msg?.let { MessageDialog(it, vm::dismissMessage) }
    // Con la pantalla apagada Android limita la CPU y los tiempos medidos no serían reales.
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running != null
        onDispose { view.keepScreenOn = false }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Asistente de pruebas", onBack = back, subtitle = "${results.size} de ${TestBench.TESTS.size} ejecutadas")
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("Prueba cada parte de la producción por separado en este teléfono. Se mide el tiempo, la memoria máxima, " +
                "la temperatura y los errores. Los modelos ya instalados se usan tal cual: nada se descarga. Mantén la app abierta " +
                "durante las pruebas (la pantalla no se apagará).", style = MaterialTheme.typography.bodyMedium, color = Vs.Muted)

            if (running != null) {
                val t = TestBench.TESTS.first { it.id == running }
                Notice("En curso: ${t.title}", Tone.Neutral, body = step + if (queue.isNotEmpty()) "\nDespués: ${queue.size} prueba(s)" else "") {
                    ThinProgress(null)
                    VsButton("Detener después de esta", vm::stop, kind = ButtonKind.Secondary)
                }
            } else {
                VsButton("Ejecutar las pruebas sin conexión", vm::runOffline, icon = Icons.Outlined.PlayArrow, large = true, modifier = Modifier.fillMaxWidth())
                Text("Las dos pruebas de Gemini no se incluyen: gastan 1 solicitud cada una y se ejecutan sólo si las pulsas.",
                    style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }

            Column {
                SectionLabel("Pruebas")
                TestBench.TESTS.forEachIndexed { i, t ->
                    if (i > 0) Hairline()
                    TestRow(t, results[t.id], running, vm)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VsButton("Copiar informe", vm::copyReport, icon = Icons.Outlined.ContentCopy, modifier = Modifier.weight(1f), enabled = results.isNotEmpty())
                VsButton("Borrar resultados", vm::clear, kind = ButtonKind.Ghost, enabled = running == null && results.isNotEmpty())
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun tone(status: String) = when (status) { "OK" -> Tone.Ok; "AVISO" -> Tone.Warn; "FALLO" -> Tone.Error; else -> Tone.Neutral }

@Composable
private fun TestRow(t: TestBench.Test, r: BenchResult?, running: String?, vm: TestBenchViewModel) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t.title, style = MaterialTheme.typography.bodyLarge)
        Text(t.what + " · " + t.minutes + if (t.online) " · en línea" else "", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        if (r != null) {
            StatusLine("${r.status} · ${r.summary}", tone(r.status))
            Text("%.1f s · pico %d MB · RAM libre mín. %d MB · %s → %s%s · %s".format(r.ms / 1000.0, r.peakPssMb, r.minFreeMb, r.thermalBefore, r.thermalAfter,
                if (r.batteryBeforeC != null && r.batteryAfterC != null) " · %.1f → %.1f °C".format(r.batteryBeforeC, r.batteryAfterC) else "",
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(r.at))), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            if (r.details.isNotEmpty() || r.error != null) Expandable("Detalles") {
                Text((r.details + listOfNotNull(r.error?.let { "Error técnico: $it" })).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Vs.Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VsButton(if (r == null) "Ejecutar" else "Repetir", { vm.runOne(t.id) }, kind = ButtonKind.Secondary, enabled = running == null)
            r?.artifact?.let { a ->
                val label = when {
                    a.startsWith("content:") -> "Ver video"
                    a.endsWith(".txt") -> "Copiar auditoría"
                    else -> "Reproducir"
                }
                VsButton(label, { vm.open(a) }, kind = ButtonKind.Ghost)
            }
        }
    }
}
