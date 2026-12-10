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
 * Lote en pausa por un modelo (cuota, credencial, red): dice qué tarea y qué modelo se detuvo y
 * ofrece continuar con el mismo o con OTRO modelo gratuito y autorizado que elija el usuario.
 */
@Composable
fun PausedBatchCard(b: FactoryBatch, vm: FactoryViewModel) {
    val voicePause = b.items.firstOrNull { it.status == BatchItem.SCRIPTED && it.error != null }
    val scriptPause = b.scriptPause?.takeIf { b.items.any { it.status == BatchItem.PENDING } }
    Notice("Lote en pausa · ${b.done} de ${b.items.size} terminados", Tone.Warn,
        body = "Los guiones, storyboards, narraciones en caché y videos terminados se conservan: continuar no repite nada.") {
        scriptPause?.let { StatusLine("Guion: $it", Tone.Warn) }
        voicePause?.let { StatusLine("Voz (${it.failedStage ?: "narración"}): ${it.error}", Tone.Warn) }
        VsButton("Continuar con los mismos modelos", vm::resume, modifier = Modifier.fillMaxWidth())
        val r = b.request
        if (scriptPause != null) Alternatives(vm, AiModels.Task.SCRIPT, vm.scriptModelId(r))
        if (voicePause != null) Alternatives(vm, AiModels.Task.VOICE, vm.voiceModelId(r))
        Text("Ningún modelo se cambia solo y nunca se activa un pago.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
    }
}

@Composable
private fun Alternatives(vm: FactoryViewModel, task: AiModels.Task, current: String) {
    val alts = vm.alternatives(task, current)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (alts.isEmpty()) Text("No hay otro modelo de ${task.label.lowercase()} gratuito y autorizado disponible ahora.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        alts.forEach { a ->
            VsButton("${task.label}: continuar con ${a.label}", { vm.continueWithModel(task, a.id) }, kind = ButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
        }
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
            com.viralstudio.ai.ui.design.ParamSlider("Límite diario anotado", st.limit?.let { "$it · usadas ${st.today}" } ?: "sin límite local · usadas ${st.today}",
                (st.limit ?: 0).toFloat(), { vm.setModelLimit(m.id, it.toInt()) }, 0f..500f, enabled,
                hint = "Copia el valor de AI Studio › Rate limit (0 = no limitar). Se reinicia a medianoche del Pacífico.")
            if (!st.usable && st.today >= 0) VsButton("Marcar como disponible", { vm.resetModelStatus(m.id) }, kind = ButtonKind.Ghost)
        }
        Hairline()
        VsButton("Copiar registro de solicitudes (diagnóstico)", vm::copyDiagnostics, kind = ButtonKind.Ghost)
    }
}
