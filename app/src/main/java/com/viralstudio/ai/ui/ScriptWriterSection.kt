package com.viralstudio.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.factory.FactoryBatch
import com.viralstudio.ai.generator.ScriptProvider
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.ChipRow
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ParamSlider
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.Segmented
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.SwitchRow
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsField

/** Modo de producción y guionista (IA local o Gemini), con los ajustes de Gemini para guiones. */
@Composable
fun ScriptWriterSection(vm: FactoryViewModel, enabled: Boolean, openModel: () -> Unit) {
    val r by vm.request.collectAsState()
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Guion")
        Segmented(listOf("profesional" to "Profesional", "autonomo" to "Autónomo", "personalizado" to "Personal"), r.mode, vm::setMode, enabled)
        Text(when (r.mode) {
            "profesional" -> "Gemini escribe; narra Gemini TTS o Chatterbox. Animación y render, en el teléfono."
            "autonomo" -> "Qwen escribe y Chatterbox narra. Todo en el teléfono, sin Internet."
            else -> "Combina libremente guionista y voz."
        }, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        Text("Modelo de guion", style = MaterialTheme.typography.bodyMedium)
        ModelPicker(vm, com.viralstudio.ai.generator.AiModels.Task.SCRIPT, enabled)
        val problem = vm.scriptProviderProblem(r.scriptProvider)
        StatusLine(problem ?: ("Listo" + if (r.scriptProvider == ScriptProvider.GEMINI) " · ${vm.geminiScript.model} · límite local ${vm.geminiScript.used()}/${vm.geminiScript.dailyLimit} hoy" else ""),
            if (problem != null) Tone.Warn else Tone.Ok)
        if (r.scriptProvider == ScriptProvider.QWEN && problem != null) VsButton("Instalar modelo de IA", openModel, kind = ButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
        if (r.scriptProvider == ScriptProvider.GEMINI) GeminiScriptSettings(vm, enabled)
        Text("Si el modelo de guion agota su cuota, el lote se pausa y te ofrece otro modelo gratuito: nunca lo cambia sin tu autorización.",
            style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
    }
}

@Composable
private fun GeminiScriptSettings(vm: FactoryViewModel, enabled: Boolean) {
    val s = vm.geminiScript
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    var model by remember { mutableStateOf(s.model) }
    Column {
        Hairline()
        Expandable("Ajustes de Gemini", subtitle = if (s.consent) "Autorizado · límite ${s.dailyLimit}/día" else "Falta tu autorización", initiallyOpen = !s.consent) {
            SwitchRow("Autorizo enviar a Google la idea, el contexto de la skill (instrucciones, 2 guiones de ejemplo y hechos verificados) y el guion para escribirlo y corregirlo",
                s.consent, vm::setGeminiScriptConsent, enabled = enabled)
            Text("Nunca se envían imágenes, audio, proyectos ni archivos. En el nivel gratuito Google puede usar lo enviado para mejorar sus productos. " +
                "Usa la conexión configurada en Voz › Gemini. Sin facturación, Google responde «cuota agotada» y no cobra.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            VsField(model, { model = it }, "Modelo", singleLine = true, enabled = enabled)
            val known = s.knownModels
            ChipRow((known.ifEmpty { com.viralstudio.ai.generator.GeminiText.SUGGESTED }).take(10).map { it to it }, model, { m -> model = m; vm.setGeminiScriptModel(m) }, enabled)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VsButton("Usar modelo", { vm.setGeminiScriptModel(model) }, enabled = enabled && model != s.model, modifier = Modifier.weight(1f))
                VsButton("Ver modelos disponibles", vm::fetchGeminiModels, kind = ButtonKind.Secondary, enabled = enabled && s.consent, modifier = Modifier.weight(1f))
            }
            Text(if (known.isEmpty()) "Sugerencias sin comprobar: «Ver modelos disponibles» lista los que ofrece tu conexión." else "Modelos que informó tu conexión.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            ParamSlider("Límite diario", "${s.dailyLimit} · usadas ${s.used()}", s.dailyLimit.toFloat(), { vm.setGeminiScriptLimit(it.toInt()) }, 1f..200f, enabled,
                hint = if (s.oneRequest) "Cada guion usa 1 petición (idea, guion y storyboard juntos). Se reinicia a medianoche del Pacífico."
                    else "Cada guion usa 1 petición (2 si hay que corregir líneas). Se reinicia a medianoche del Pacífico.")
            SwitchRow("Ahorro de solicitudes: una por guion", s.oneRequest, vm::setGeminiOneRequest, enabled = enabled,
                subtitle = if (s.oneRequest) "Idea, guion y storyboard en una sola solicitud; sin petición de corrección (lo dudoso pasa a revisión)."
                else "Se permite una segunda solicitud para corregir líneas con problemas.")
            SwitchRow("Respaldar datos con la búsqueda de Google", s.grounding, vm::setGeminiGrounding, enabled = enabled,
                subtitle = if (s.grounding) "Su cuota gratuita no está clara; si Google la rechaza verás el error exacto." else "Sin búsqueda, los datos sólo se aceptan si coinciden con la base verificada.")
        }
        Hairline()
    }
}

/** Guiones bloqueados por datos sin respaldo: se aprueban o descartan a mano, nunca solos. */
@Composable
fun ReviewCard(b: FactoryBatch, vm: FactoryViewModel) {
    val items = b.items.filter { it.status == BatchItem.REVIEW }
    if (items.isEmpty()) return
    Notice("Guiones en revisión: ${items.size}", Tone.Warn, body = "Presentan como hechos afirmaciones sin respaldo verificado. No se exportan automáticamente.") {
        items.forEach { it ->
            Text("Video ${it.index + 1} · ${it.title}", style = MaterialTheme.typography.titleSmall)
            it.claims.forEach { c -> Text("· $c", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VsButton("Aprobar bajo mi revisión", { vm.approveReviewed(it.index) }, kind = ButtonKind.Secondary)
                VsButton("Descartar", { vm.discardReviewed(it.index) }, kind = ButtonKind.Ghost)
            }
        }
    }
}

/** Datos, humor, skill y comparación de guionistas en la prueba del guion. */
@Composable
fun ScriptInsights(p: FactoryViewModel.ScriptPreview, vm: FactoryViewModel, busy: Boolean) {
    if (p.claims.isNotEmpty()) Notice(if (p.blocked) "Datos sin respaldo" else "Datos revisados", if (p.blocked) Tone.Error else Tone.Ok, body = p.claimsSummary) {
        p.claims.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
        if (p.blocked) Text("Corrige esas líneas (editar o regenerar la escena) o apruébalo explícitamente. En los lotes automáticos quedaría en revisión.",
            style = MaterialTheme.typography.bodySmall, color = Vs.Fg)
    }
    if (p.provider.isNotBlank() || p.skill.isNotEmpty()) Column {
        Hairline()
        Expandable("Guionista", subtitle = p.provider) { p.skill.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) } }
        if (p.humor.isNotEmpty()) {
            Hairline()
            Expandable("Remates evaluados", subtitle = "Puntuación orientativa; escúchalo para juzgar") {
                p.humor.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
            }
        }
        Hairline()
    }
    if (p.details.isNotEmpty()) VsButton("Comparar con el otro guionista (misma idea)", vm::compareProviders, kind = ButtonKind.Secondary, enabled = !busy,
        icon = Icons.Outlined.CompareArrows, modifier = Modifier.fillMaxWidth())
    p.providerComparison?.let { c ->
        Panel {
            Text("Comparación de guionistas", style = MaterialTheme.typography.titleSmall)
            Text(c.substringBefore("\n\n=== Auditoría").take(6000), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Vs.Muted)
            VsButton("Copiar comparación completa", { vm.copyText("Comparación de guionistas", c) }, kind = ButtonKind.Ghost, icon = Icons.Outlined.ContentCopy)
        }
    }
}

/** Comparar voces del mismo motor con la misma escena (las narraciones se guardan en caché). */
@Composable
fun VoiceCompareCard(vm: FactoryViewModel, scenes: Int, busy: Boolean) {
    val voices by vm.engineVoices.collectAsState()
    var scene by remember { mutableIntStateOf(0) }
    Panel {
        Text("Comparar voces con el mismo guion", style = MaterialTheme.typography.titleSmall)
        if (voices.isEmpty()) VsButton("Cargar voces del motor elegido", vm::loadEngineVoices, kind = ButtonKind.Secondary)
        else {
            Text("Escena", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            ChipRow((0 until scenes).map { it to "${it + 1}" }, scene, { scene = it })
            Text("Escuchar con la voz actual (A) y con:", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            voices.take(16).forEach { v ->
                VsButton(v.label.take(40), { vm.compareVoice(scene, v.id) }, kind = ButtonKind.Secondary, enabled = !busy, modifier = Modifier.fillMaxWidth())
            }
            Text("Las narraciones se guardan: repetir una comparación no vuelve a pedirla al servicio.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        }
    }
}
