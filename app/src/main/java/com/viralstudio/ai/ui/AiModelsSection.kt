package com.viralstudio.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.factory.FactoryBatch
import com.viralstudio.ai.generator.AiModels
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.ListRow
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton

/**
 * Selector de modelo para UNA tarea (guion o voz): los modelos se eligen por separado. Cada fila
 * muestra el estado real del modelo (cuota alcanzada y hasta cuándo, solicitudes de hoy,
 * credencial o instalación pendiente). Elegir es siempre una acción del usuario.
 */
@Composable
fun ModelPicker(vm: FactoryViewModel, task: AiModels.Task, enabled: Boolean) {
    val r by vm.request.collectAsState()
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    val current = if (task == AiModels.Task.SCRIPT) vm.scriptModelId(r) else vm.voiceModelId(r)
    val models = if (task == AiModels.Task.SCRIPT) AiModels.SCRIPT else AiModels.VOICE
    Column {
        models.forEach { m ->
            val st = vm.modelStatus(m.id)
            val selected = m.id == current
            Hairline()
            ListRow(
                title = m.label,
                subtitle = m.note + if (m.remote) " · gratis, en línea" else "",
                icon = if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                onClick = if (enabled) ({ if (task == AiModels.Task.SCRIPT) vm.selectScriptModel(m.id) else vm.selectVoiceModel(m.id) }) else null,
                status = st.status to (if (st.usable) Tone.Ok else Tone.Warn),
                trailing = {},
            )
        }
        Hairline()
        // Un modelo de guion que no está en el catálogo (p. ej. uno que informó tu conexión)
        if (task == AiModels.Task.SCRIPT && current != AiModels.QWEN && AiModels.of(current) == null)
            StatusLine("Modelo personalizado: $current · ${vm.modelStatus(current).status}", Tone.Neutral)
    }
}

/**
 * Tarjeta de error de un modelo, CORTA: una frase con qué falló y, debajo, las acciones —
 * reanudar con otro proveedor autorizado (elige el usuario), probar la disponibilidad del modelo y
 * copiar el diagnóstico completo (sin la clave). Los detalles técnicos quedan plegados.
 */
@Composable
fun ModelErrorCard(vm: FactoryViewModel, task: AiModels.Task, model: String, message: String, onResumeWith: ((String) -> Unit)?,
                   title: String = "${task.label}: ${AiModels.label(model)} no respondió") {
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    val probes by vm.probes.collectAsState()
    val remote = AiModels.of(model)?.remote ?: true
    Notice(title, Tone.Warn, body = message) {
        if (onResumeWith != null) {
            val alts = vm.alternatives(task, model)
            if (alts.isEmpty()) Text("No hay otro proveedor de ${task.label.lowercase()} autorizado y disponible ahora.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            alts.forEach { a -> VsButton("Reanudar con ${a.label}", { onResumeWith(a.id) }, kind = ButtonKind.Secondary, modifier = Modifier.fillMaxWidth()) }
        }
        if (remote) {
            val p = probes[model]
            val busy = probes.containsKey(model) && p == null
            VsButton(if (busy) "Probando ${AiModels.label(model)}…" else "Probar disponibilidad (1 solicitud)", { vm.probeModel(model) }, kind = ButtonKind.Ghost, enabled = !busy)
            p?.let { StatusLine(it.message, if (it.ok) Tone.Ok else Tone.Warn) }
            VsButton("Copiar diagnóstico de Gemini", { vm.copyModelDiagnostic(model) }, kind = ButtonKind.Ghost)
            ModelTechDetails(vm, model)
        }
        Text("Nada cambia de proveedor solo y nunca se activa un pago.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
    }
}

/** Detalles técnicos plegados: totales de hoy y el diagnóstico del último error. */
@Composable
private fun ModelTechDetails(vm: FactoryViewModel, model: String) {
    com.viralstudio.ai.ui.design.Expandable("Detalles técnicos") {
        val d = vm.modelDay(model)
        com.viralstudio.ai.ui.design.KeyValue("Hoy", "${d.sent} enviadas · ${d.ok} exitosas · ${d.failed} fallidas" + if (d.skipped > 0) " · ${d.skipped} no enviadas" else "")
        com.viralstudio.ai.ui.design.KeyValue("Tokens hoy", if (d.prompt == null && d.output == null) "el servicio no los informó" else
            "entrada ${d.prompt ?: 0} · salida ${d.output ?: 0}" + (d.thought?.let { " · razonamiento $it" } ?: ""))
        val diag = vm.modelDiagnostic(model)
        Text(diag.ifBlank { "Sin errores registrados." }.take(1800), style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            color = Vs.Muted)
    }
}

/**
 * Lote en pausa por un modelo (cuota, credencial, red): dice qué tarea y qué modelo se detuvo y
 * ofrece continuar con el mismo o con OTRO modelo gratuito y autorizado que elija el usuario.
 */
@Composable
fun PausedBatchCard(b: FactoryBatch, vm: FactoryViewModel) {
    val voicePause = b.items.firstOrNull { it.status == BatchItem.SCRIPTED && it.error != null }
    val scriptPause = b.scriptPause?.takeIf { b.items.any { it.status == BatchItem.PENDING } }
    Notice("Lote en pausa · ${b.done} de ${b.items.size} terminados", Tone.Warn,
        body = "Los guiones, storyboards, narraciones en caché y videos terminados se conservan: continuar no repite nada.") {
        val r = b.request
        VsButton("Continuar con los mismos modelos", vm::resume, modifier = Modifier.fillMaxWidth())
        scriptPause?.let { ModelErrorCard(vm, AiModels.Task.SCRIPT, vm.scriptModelId(r), it, { id -> vm.continueWithModel(AiModels.Task.SCRIPT, id) }) }
        voicePause?.let { ModelErrorCard(vm, AiModels.Task.VOICE, vm.voiceModelId(r), it.error ?: "", { id -> vm.continueWithModel(AiModels.Task.VOICE, id) },
            title = "Voz (${it.failedStage ?: "narración"}): ${AiModels.label(vm.voiceModelId(r))} no respondió") }
    }
}

/** Estado y límites de los modelos en línea (registro local por modelo, etapa y video). */
@Composable
fun ModelQuotaDetails(vm: FactoryViewModel, enabled: Boolean) {
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("La API no informa la cuota restante. La app aprende el estado de cada modelo de sus respuestas (qué límite se alcanzó y hasta cuándo) " +
            "y no envía solicitudes que fallarían. Si en AI Studio ves el modelo disponible otra vez, márcalo aquí.",
            style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        AiModels.ALL.filter { it.remote }.forEach { m ->
            val st = vm.modelStatus(m.id)
            Hairline()
            Text("${m.task.label} · ${m.label}", style = MaterialTheme.typography.bodyMedium)
            StatusLine(st.status, if (st.usable) Tone.Ok else Tone.Warn)
            val probes by vm.probes.collectAsState()
            val p = probes[m.id]; val busy = probes.containsKey(m.id) && p == null
            VsButton(if (busy) "Probando…" else "Probar disponibilidad (gasta 1 solicitud)", { vm.probeModel(m.id) }, kind = ButtonKind.Ghost, enabled = enabled && !busy)
            p?.let { StatusLine(it.message, if (it.ok) Tone.Ok else Tone.Warn) }
            if (vm.hasDiagnostic(m.id)) VsButton("Copiar diagnóstico de Gemini", { vm.copyModelDiagnostic(m.id) }, kind = ButtonKind.Ghost)
            ModelTechDetails(vm, m.id)
            com.viralstudio.ai.ui.design.ParamSlider("Límite diario anotado", st.limit?.let { "$it · usadas ${st.today}" } ?: "sin límite local · usadas ${st.today}",
                (st.limit ?: 0).toFloat(), { vm.setModelLimit(m.id, it.toInt()) }, 0f..500f, enabled,
                hint = "Copia el valor de AI Studio › Rate limit (0 = no limitar). Se reinicia a medianoche del Pacífico.")
            if (!st.usable && st.today >= 0) VsButton("Marcar como disponible", { vm.resetModelStatus(m.id) }, kind = ButtonKind.Ghost)
        }
        Hairline()
        VsButton("Copiar registro de solicitudes (diagnóstico)", vm::copyDiagnostics, kind = ButtonKind.Ghost)
    }
}
