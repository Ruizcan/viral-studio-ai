package com.viralstudio.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.factory.FactoryBatch
import com.viralstudio.ai.generator.ScriptProvider

/** Modo de producción y guionista (IA local o Gemini), con los ajustes de Gemini para guiones. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptWriterSection(vm: FactoryViewModel, enabled: Boolean) {
    val r by vm.request.collectAsState()
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    Text("Modo de producción", fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("profesional" to "Profesional", "autonomo" to "Autónomo (sin conexión)", "personalizado" to "Personalizado").forEach { (id, l) ->
            FilterChip(r.mode == id, onClick = { vm.setMode(id) }, label = { Text(l) }, enabled = enabled)
        }
    }
    Text(when (r.mode) {
        "profesional" -> "Gemini escribe el guion; narra Gemini TTS o Chatterbox. La animación y el render siguen siendo locales. Usa tu cuota gratuita."
        "autonomo" -> "Qwen (IA local) escribe y Chatterbox narra: todo en el teléfono, sin Internet ni cuotas."
        else -> "Elige libremente guionista y voz (cualquier combinación)."
    }, style = MaterialTheme.typography.bodySmall)
    Text("Guionista", fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(r.scriptProvider == ScriptProvider.QWEN, onClick = { vm.setScriptProvider(ScriptProvider.QWEN) }, label = { Text("IA local (Qwen)") }, enabled = enabled)
        FilterChip(r.scriptProvider == ScriptProvider.GEMINI, onClick = { vm.setScriptProvider(ScriptProvider.GEMINI) }, label = { Text("Gemini (en línea)") }, enabled = enabled)
    }
    val problem = vm.scriptProviderProblem(r.scriptProvider)
    Text(problem?.let { "⛔ $it" } ?: "✅ Listo" + if (r.scriptProvider == ScriptProvider.GEMINI) " · ${vm.geminiScript.model} · usadas hoy ${vm.geminiScript.used()}/${vm.geminiScript.dailyLimit}" else "",
        style = MaterialTheme.typography.bodySmall, color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    Text("Si el guionista elegido falla o se agota su cuota, el lote se detiene y te avisa: nunca se cambia de guionista sin tu autorización.",
        style = MaterialTheme.typography.bodySmall)
    if (r.scriptProvider == ScriptProvider.GEMINI) GeminiScriptCard(vm, enabled)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeminiScriptCard(vm: FactoryViewModel, enabled: Boolean) {
    val s = vm.geminiScript
    @Suppress("UNUSED_VARIABLE") val cfg by vm.scriptCfg.collectAsState()
    var model by remember { mutableStateOf(s.model) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Gemini para guiones", fontWeight = FontWeight.Bold)
            Text("Usa la misma conexión que configuraste en Voz › Gemini (tu servidor propio o tu clave guardada en el teléfono). " +
                "Con un proyecto SIN facturación, Google responde «cuota agotada» y no cobra nada; la app nunca activa pagos.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Autorizo enviar a Google la idea, el contexto de la skill (instrucciones, 2 guiones de ejemplo y hechos verificados) y el guion para escribirlo y corregirlo",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(s.consent, onCheckedChange = vm::setGeminiScriptConsent, enabled = enabled)
            }
            Text("Nunca se envían imágenes, audio, proyectos ni archivos. En el nivel gratuito Google puede usar lo enviado para mejorar sus productos.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Modelo") }, singleLine = true, enabled = enabled)
            val known = s.knownModels
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (known.ifEmpty { com.viralstudio.ai.generator.GeminiText.SUGGESTED }).take(10).forEach { m ->
                    FilterChip(model == m, onClick = { model = m; vm.setGeminiScriptModel(m) }, label = { Text(m, style = MaterialTheme.typography.bodySmall) }, enabled = enabled)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.setGeminiScriptModel(model) }, enabled = enabled && model != s.model) { Text("Usar este modelo") }
                OutlinedButton(onClick = vm::fetchGeminiModels, enabled = enabled && s.consent) { Text("Ver modelos disponibles") }
            }
            Text(if (known.isEmpty()) "Sugerencias sin comprobar: pulsa «Ver modelos disponibles» para listar los que ofrece tu conexión." else "Modelos que informó tu conexión.",
                style = MaterialTheme.typography.bodySmall)
            Text("Límite diario propio: ${s.dailyLimit} peticiones · usadas hoy: ${s.used()} (se reinicia a medianoche del Pacífico)", style = MaterialTheme.typography.bodySmall)
            Slider(s.dailyLimit.toFloat(), onValueChange = { vm.setGeminiScriptLimit(it.toInt()) }, valueRange = 1f..200f, enabled = enabled)
            Text("Cada guion usa 1 petición (2 si hay que corregir líneas). Pon el límite por debajo de la cuota gratuita de tu modelo (consúltala en AI Studio › Rate limit).",
                style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Respaldar datos con la búsqueda de Google (grounding)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(s.grounding, onCheckedChange = vm::setGeminiGrounding, enabled = enabled)
            }
            if (s.grounding) Text("La cuota gratuita de la búsqueda no está clara en la documentación; si Google la rechaza verás el error exacto. Sin búsqueda, los datos sólo se aceptan si coinciden con la base de hechos verificados de la app.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Guiones bloqueados por datos sin respaldo: se aprueban o descartan a mano, nunca solos. */
@Composable
fun ReviewCard(b: FactoryBatch, vm: FactoryViewModel) {
    val items = b.items.filter { it.status == BatchItem.REVIEW }
    if (items.isEmpty()) return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Guiones en revisión: ${items.size}", fontWeight = FontWeight.Bold)
            Text("Tienen afirmaciones presentadas como hechos sin respaldo verificado. No se exportan automáticamente.", style = MaterialTheme.typography.bodySmall)
            items.forEach { it ->
                Text("Video ${it.index + 1}: «${it.title}»", fontWeight = FontWeight.Bold)
                it.claims.forEach { c -> Text("• $c", style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.approveReviewed(it.index) }) { Text("Aprobar bajo mi revisión") }
                    TextButton(onClick = { vm.discardReviewed(it.index) }) { Text("Descartar") }
                }
            }
        }
    }
}

/** Datos, humor, skill y comparación de guionistas en la prueba del guion. */
@Composable
fun ScriptInsights(p: FactoryViewModel.ScriptPreview, vm: FactoryViewModel, busy: Boolean) {
    if (p.provider.isNotBlank() || p.skill.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Text("Guionista: ${p.provider}", fontWeight = FontWeight.Bold)
            p.skill.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (p.claims.isNotEmpty()) Card(Modifier.fillMaxWidth(), colors = if (p.blocked) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer) else CardDefaults.cardColors()) {
        Column(Modifier.padding(10.dp)) {
            Text(if (p.blocked) "⛔ Datos sin respaldo" else "✅ Datos revisados", fontWeight = FontWeight.Bold)
            Text(p.claimsSummary, style = MaterialTheme.typography.bodySmall)
            p.claims.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            if (p.blocked) Text("Corrige esas líneas (editar o regenerar la escena) o apruébalo explícitamente. En los lotes automáticos este guion quedaría en revisión.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (p.humor.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Text("Remates evaluados", fontWeight = FontWeight.Bold)
            p.humor.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            Text("Puntuación orientativa (reglas medibles + nota del modelo si es Gemini); escúchalo para juzgar.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (p.details.isNotEmpty()) OutlinedButton(onClick = vm::compareProviders, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text("Comparar con el otro guionista (misma idea)")
    }
    p.providerComparison?.let { c ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Comparación de guionistas", fontWeight = FontWeight.Bold)
                Text(c.substringBefore("\n\n=== Auditoría").take(6000), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { vm.copyText("Comparación de guionistas", c) }) { Text("Copiar comparación completa") }
            }
        }
    }
}

/** Comparar voces del mismo motor con la misma escena (las narraciones se guardan en caché). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceCompareCard(vm: FactoryViewModel, scenes: Int, busy: Boolean) {
    val voices by vm.engineVoices.collectAsState()
    var scene by remember { mutableStateOf(0) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Comparar voces con el mismo guion", fontWeight = FontWeight.Bold)
            if (voices.isEmpty()) OutlinedButton(onClick = vm::loadEngineVoices) { Text("Cargar voces del motor elegido") }
            else {
                Text("Escena:", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0 until scenes).forEach { i -> FilterChip(scene == i, onClick = { scene = i }, label = { Text("${i + 1}") }) }
                }
                Text("Escuchar con la voz actual (A) y con:", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    voices.take(16).forEach { v -> OutlinedButton(onClick = { vm.compareVoice(scene, v.id) }, enabled = !busy) { Text(v.label.take(28), style = MaterialTheme.typography.bodySmall) } }
                }
                Text("Las narraciones se guardan: repetir una comparación no vuelve a pedirla al servicio.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
