package com.viralstudio.ai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.voice.GeminiApi
import com.viralstudio.ai.voice.NarrationDirector
import com.viralstudio.ai.voice.SecretStore

/** Pestaña «Voz»: estudio de voz independiente de la generación de videos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceScreen(vm: VoiceViewModel, modifier: Modifier = Modifier) {
    val ui by vm.ui.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    val takes by vm.takes.collectAsState()
    val playing by vm.playing.collectAsState()
    val voices by vm.voices.collectAsState()
    val voicesStatus by vm.voicesStatus.collectAsState()
    @Suppress("UNUSED_VARIABLE") val refresh by vm.refresh.collectAsState() // recompone al cambiar ajustes
    val p = vm.provider()
    val caps = p.capabilities
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importAudio) }

    message?.let { m -> AlertDialog(onDismissRequest = vm::dismissMessage, confirmButton = { TextButton(onClick = vm::dismissMessage) { Text("Entendido") } }, text = { Text(m) }) }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Motor de voz", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            vm.registry.all.forEach { e ->
                FilterChip(selected = ui.engine == e.id, onClick = { vm.selectEngine(e.id) }, enabled = busy == null,
                    label = { Text(e.title.substringBefore(" (")) })
            }
        }
        EngineCard(vm)

        if (p.id == "gemini") GeminiConfig(vm)
        if (p.id == "chatterbox") ChatterboxConfig(vm, busy == null)

        if (caps.synthesizes) {
            HorizontalDivider()
            Text("Voz", fontWeight = FontWeight.Bold)
            Text("Elegida: ${ui.voice ?: "predeterminada"}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::loadVoices, enabled = busy == null && p.availability().ready) { Text("Ver voces") }
                if (ui.voice != null) TextButton(onClick = { vm.update { it.copy(voice = null) } }) { Text("Usar predeterminada") }
            }
            if (voicesStatus.isNotBlank()) Text(voicesStatus, style = MaterialTheme.typography.bodySmall)
            val favs = vm.prefs.favorites.filter { it.engine == ui.engine }
            if (favs.isNotEmpty()) {
                Text("Favoritas", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    favs.forEach { f -> FilterChip(selected = ui.voice == f.voice, onClick = { vm.update { it.copy(voice = f.voice) } }, label = { Text(f.label.take(28)) }) }
                }
            }
            voices.take(80).forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(v.label, style = MaterialTheme.typography.bodySmall, fontWeight = if (ui.voice == v.id) FontWeight.Bold else FontWeight.Normal)
                        if (v.description.isNotBlank()) Text(v.description.take(90), style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { vm.update { it.copy(voice = v.id) }; if (p.id == "gemini") vm.setGeminiVoice(v.id) }) { Text(if (ui.voice == v.id) "✓" else "Usar") }
                    TextButton(onClick = { vm.toggleFavorite(v) }) { Text(if (vm.isFavorite(v)) "★" else "☆") }
                }
            }

            HorizontalDivider()
            Text("Interpretación", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NarrationDirector.Style.values().forEach { s ->
                    FilterChip(selected = ui.style == s.id, onClick = { vm.update { it.copy(style = s.id) } }, label = { Text(s.label) })
                }
            }
            Text(NarrationDirector.Style.of(ui.style)?.brief ?: "", style = MaterialTheme.typography.bodySmall)
            if (caps.rate) {
                Text("Ritmo: %.2f×".format(ui.rate), style = MaterialTheme.typography.bodySmall)
                Slider(ui.rate, { v -> vm.update { it.copy(rate = (v * 20).toInt() / 20f) } }, valueRange = 0.8f..1.25f)
            }
            if (caps.pitch) {
                Text("Tono: %.2f".format(ui.pitch), style = MaterialTheme.typography.bodySmall)
                Slider(ui.pitch, { v -> vm.update { it.copy(pitch = (v * 20).toInt() / 20f) } }, valueRange = 0.85f..1.15f)
            }
            if (caps.expressiveness) {
                Text("Expresividad: %.2f (0,5 = normal)".format(ui.expressiveness), style = MaterialTheme.typography.bodySmall)
                Slider(ui.expressiveness, { v -> vm.update { it.copy(expressiveness = (v * 20).toInt() / 20f) } }, valueRange = 0f..1f)
            }
            if (!caps.styleInstructions && !caps.expressiveness) Text("Este motor no acepta indicaciones de emoción: el estilo sólo ajusta ritmo, tono y pausas.", style = MaterialTheme.typography.bodySmall)

            OutlinedTextField(ui.text, { t -> vm.update { it.copy(text = t.take(1500)) } }, label = { Text("Texto de prueba") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { vm.update { it.copy(text = VoiceViewModel.SAMPLE_SHORT) } }) { Text("Texto corto") }
                TextButton(onClick = { vm.update { it.copy(text = VoiceViewModel.SAMPLE_15S) } }) { Text("Prueba de 15 s") }
            }
            Button(onClick = vm::synthesize, enabled = busy == null, modifier = Modifier.fillMaxWidth()) { Text("Sintetizar y escuchar (nueva toma)") }
            OutlinedButton(onClick = vm::setDefaultForStyle, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text("Usar esta voz para «${NarrationDirector.Style.of(ui.style)?.label}» en la Fábrica")
            }
        }
        busy?.let { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth()); TextButton(onClick = vm::cancel) { Text("Cancelar") } }

        HorizontalDivider()
        Text("Tomas para comparar (${takes.size})", fontWeight = FontWeight.Bold)
        Text("Cada toma es audio real; escúchalas y juzga la naturalidad tú mismo. Se conservan las últimas 8.", style = MaterialTheme.typography.bodySmall)
        takes.forEach { t ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(t.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                    Text(t.metrics, style = MaterialTheme.typography.labelSmall)
                    Row {
                        TextButton(onClick = { if (playing == t.id) vm.stop() else vm.play(t) }) { Text(if (playing == t.id) "Detener" else "Escuchar") }
                        TextButton(onClick = { vm.saveTake(t) }) { Text("Guardar muestra") }
                        TextButton(onClick = { vm.removeTake(t) }) { Text("Quitar") }
                    }
                }
            }
        }
        OutlinedButton(onClick = { importer.launch(arrayOf("audio/*")) }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) { Text("Importar narración externa (WAV, MP3, M4A)") }

        HorizontalDivider()
        Text("Voces predeterminadas por estilo (Fábrica)", fontWeight = FontWeight.Bold)
        NarrationDirector.Style.values().forEach { s ->
            Text("${s.label}: " + (vm.prefs.defaultFor(s.id)?.label ?: "la del motor elegido en la Fábrica"), style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::copyDiagnostics) { Text("Copiar diagnóstico de voz") }
            OutlinedButton(onClick = vm::clearCache) { Text("Vaciar caché") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EngineCard(vm: VoiceViewModel) {
    val p = vm.provider()
    val av = p.availability()
    val c = p.capabilities
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (av.ready) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(p.title, fontWeight = FontWeight.Bold)
            Text((if (av.ready) "✅ " else "⛔ ") + av.status + (av.action?.let { " $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
            Text("Capacidades: " + listOfNotNull(
                if (c.offline) "sin Internet" else "en línea",
                "estilo/emoción".takeIf { c.styleInstructions }, "expresividad".takeIf { c.expressiveness }, "ritmo".takeIf { c.rate },
                "tono".takeIf { c.pitch }, "tiempos por palabra".takeIf { c.wordTimings },
            ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            p.requirements.forEach { Text("Requisito: $it", style = MaterialTheme.typography.labelSmall) }
            p.limitations.forEach { Text("Limitación: $it", style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun ChatterboxConfig(vm: VoiceViewModel, idle: Boolean) {
    val cb = vm.chatterbox
    val refresh by vm.refresh.collectAsState()
    val installed = remember(refresh) { cb.packageProblems().isEmpty() }
    val steps = remember(refresh) { cb.flowSteps }
    var confirm by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importChatterbox) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Paquete Chatterbox LATAM", fontWeight = FontWeight.Bold)
            Text("Descarga «chatterbox-latam-v1.zip» en el teléfono (pasos en docs/VOZ.md) y elígelo aquí. Se verifica el SHA-256 de cada archivo; ocupa ≈ 810 MB.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, enabled = idle) {
                    Text(if (installed) "Reinstalar paquete" else "Importar paquete .zip")
                }
                if (installed) OutlinedButton(onClick = { confirm = true }, enabled = idle) { Text("Borrar") }
            }
            if (installed) {
                Text("Calidad del decodificador", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = steps == 10, onClick = { vm.setChatterboxSteps(10) }, enabled = idle, label = { Text("Máxima (10 pasos)") })
                    FilterChip(selected = steps == 6, onClick = { vm.setChatterboxSteps(6) }, enabled = idle, label = { Text("Rápida (6 pasos)") })
                }
                Text("Usa «Prueba de 15 s» para medir en tu teléfono carga, velocidad, memoria y temperatura, y escucha el resultado.",
                    style = MaterialTheme.typography.labelSmall)
            }
            if (installed || cb.manifestPresent()) {
                Text("Prueba por etapas (sin Internet)", style = MaterialTheme.typography.labelMedium)
                Text("Comprueba una a una: bibliotecas nativas, runtime, manifiesto y SHA-256, tokenizador, modelos, voz, síntesis, WAV y reproducción. Anota tiempo y memoria de cada etapa y guarda el error completo si algo falla.",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::runChatterboxStages, enabled = idle) { Text("Prueba por etapas") }
                    OutlinedButton(onClick = vm::showStageReport) { Text("Ver último informe") }
                }
                remember(refresh) { vm.interruptedReport() }?.let {
                    Text("La última prueba por etapas se interrumpió (la app se cerró durante una etapa). Pulsa «Ver último informe» para ver en cuál.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (com.viralstudio.ai.voice.ChatterboxProvider.processFatal != null) {
                Text("Chatterbox falló al inicializarse en este proceso y Android no permite reintentarlo sin reiniciar la app.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Button(onClick = vm::restartApp) { Text("Reiniciar la app") }
            }
        }
    }
    val report by vm.cbReport.collectAsState()
    report?.let { r ->
        AlertDialog(onDismissRequest = vm::closeStageReport,
            confirmButton = { TextButton(onClick = vm::copyStageReport) { Text("Copiar informe") } },
            dismissButton = { TextButton(onClick = vm::closeStageReport) { Text("Cerrar") } },
            title = { Text("Prueba por etapas · Chatterbox") },
            text = {
                Text(r, Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            })
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        confirmButton = { TextButton(onClick = { confirm = false; vm.uninstallChatterbox() }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        text = { Text("¿Borrar el paquete Chatterbox (≈ 810 MB)? Las narraciones ya guardadas en caché se conservan.") })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeminiConfig(vm: VoiceViewModel) {
    val g = vm.gemini
    var url by rememberSaveable { mutableStateOf(g.proxyUrl) }
    var token by rememberSaveable { mutableStateOf("") }
    var key by rememberSaveable { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Configurar Gemini (gratis, sin facturación)", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Autorizo enviar a Google SÓLO el texto de la narración para sintetizar la voz. En el nivel gratuito Google puede usar esos datos para mejorar sus productos.",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(g.consent, vm::setGeminiConsent)
            }
            Text("Modelo", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GeminiApi.MODELS.forEach { m -> FilterChip(selected = g.model == m, onClick = { vm.setGeminiModel(m) }, label = { Text(m.removePrefix("gemini-")) }) }
            }
            Text("Conexión", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = g.mode == "proxy", onClick = { vm.setGeminiMode("proxy") }, label = { Text("Mi servidor (recomendado)") })
                FilterChip(selected = g.mode == "clave", onClick = { vm.setGeminiMode("clave") }, label = { Text("Clave en este teléfono") })
            }
            if (g.mode == "proxy") {
                Text("Tu servidor guarda la clave de Gemini; el teléfono sólo guarda un token que puedes cambiar cuando quieras. Instrucciones: docs/VOZ.md.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(url, { url = it }, label = { Text("Dirección (https://…workers.dev)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(token, { token = it }, label = { Text("Token del servidor " + (vm.secretHint(SecretStore.PROXY_TOKEN)?.let { "(guardado $it)" } ?: "")) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(onClick = { vm.setGeminiProxy(url, token); token = "" }) { Text("Guardar servidor") }
            } else {
                Text("La clave se guarda cifrada con Android Keystore. Eso la protege en reposo, pero NO la vuelve completamente segura: la app debe descifrarla para usarla. Usa un proyecto SIN facturación y, si puedes, restringe la clave a esta app en Google Cloud.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(key, { key = it }, label = { Text("Clave de Gemini " + (vm.secretHint(SecretStore.GEMINI_KEY)?.let { "(guardada $it)" } ?: "")) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(onClick = { vm.setGeminiKey(key); key = "" }) { Text("Guardar clave") }
            }
            TextButton(onClick = vm::forgetGeminiSecrets) { Text("Borrar clave y token de este teléfono") }
            Text("Si se agota la cuota gratuita la app se detiene y avisa: nunca activa pagos ni cambia de motor sin preguntarte.", style = MaterialTheme.typography.labelSmall)
        }
    }
}
