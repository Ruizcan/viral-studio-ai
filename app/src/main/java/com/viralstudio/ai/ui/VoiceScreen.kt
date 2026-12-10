package com.viralstudio.ai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viralstudio.ai.voice.GeminiApi
import com.viralstudio.ai.voice.NarrationDirector
import com.viralstudio.ai.voice.SecretStore
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.ChipRow
import com.viralstudio.ai.ui.design.ControlShape
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.KeyValue
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.Panel
import com.viralstudio.ai.ui.design.ParamSlider
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.Segmented
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.SwitchRow
import com.viralstudio.ai.ui.design.Tabular
import com.viralstudio.ai.ui.design.ThinProgress
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.TransportButton
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsField
import com.viralstudio.ai.ui.design.VsTopBar
import com.viralstudio.ai.ui.design.Waveform

/**
 * Voz: estudio de producción de audio independiente de la generación de videos.
 * Motor → voz → interpretación → texto → toma; las tomas se comparan por su forma de onda real.
 */
@Composable
fun VoiceScreen(vm: VoiceViewModel) {
    val ui by vm.ui.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    val takes by vm.takes.collectAsState()
    val playing by vm.playing.collectAsState()
    @Suppress("UNUSED_VARIABLE") val refresh by vm.refresh.collectAsState() // recompone al cambiar ajustes
    val p = vm.provider()
    val caps = p.capabilities
    val av = p.availability()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importAudio) }

    message?.let { m -> MessageDialog(m, vm::dismissMessage) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        VsTopBar("Voz", subtitle = "Estudio de narración")
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            // ---- Motor
            Column {
                SectionLabel("Motor")
                Column(Modifier.clip(com.viralstudio.ai.ui.design.PanelShape).border(1.dp, Vs.Line, com.viralstudio.ai.ui.design.PanelShape)) {
                    vm.registry.all.forEachIndexed { i, e ->
                        if (i > 0) Hairline()
                        EngineRow(e.title.substringBefore(" ("), e.availability().status, e.availability().ready, ui.engine == e.id, busy == null) { vm.selectEngine(e.id) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(listOfNotNull(
                    if (caps.offline) "Sin Internet" else "En línea",
                    "estilo y emoción".takeIf { caps.styleInstructions }, "expresividad".takeIf { caps.expressiveness }, "ritmo".takeIf { caps.rate },
                    "tono".takeIf { caps.pitch }, "tiempos por palabra".takeIf { caps.wordTimings },
                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                av.action?.let { StatusLine(it, Tone.Warn, Modifier.padding(top = 6.dp)) }
            }

            if (p.id == "gemini") GeminiConfig(vm, open = !av.ready)
            if (p.id == "chatterbox") ChatterboxConfig(vm, busy == null, open = !av.ready)
            if (p.limitations.isNotEmpty() || p.requirements.isNotEmpty()) Column {
                Hairline()
                Expandable("Requisitos y limitaciones del motor") {
                    p.requirements.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
                    p.limitations.forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = Vs.Muted) }
                }
                Hairline()
            }

            if (caps.synthesizes) {
                VoicePicker(vm, busy == null && av.ready)

                // ---- Interpretación (consola)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Interpretación")
                    ChipRow(NarrationDirector.Style.values().map { it.id to it.label }, ui.style, { s -> vm.update { it.copy(style = s) } })
                    Text(NarrationDirector.Style.of(ui.style)?.brief ?: "", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                    if (caps.rate) ParamSlider("Ritmo", "%.2f×".format(ui.rate), ui.rate, { v -> vm.update { it.copy(rate = (v * 20).toInt() / 20f) } }, 0.8f..1.25f)
                    if (caps.pitch) ParamSlider("Tono", "%.2f".format(ui.pitch), ui.pitch, { v -> vm.update { it.copy(pitch = (v * 20).toInt() / 20f) } }, 0.85f..1.15f)
                    if (caps.expressiveness) ParamSlider("Expresividad", "%.2f".format(ui.expressiveness), ui.expressiveness,
                        { v -> vm.update { it.copy(expressiveness = (v * 20).toInt() / 20f) } }, 0f..1f, hint = "0,50 = normal")
                    if (!caps.styleInstructions && !caps.expressiveness) StatusLine("Este motor no acepta indicaciones de emoción: el estilo sólo ajusta ritmo, tono y pausas.", Tone.Neutral)
                }

                // ---- Texto y transporte
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel("Texto") {
                        VsButton("Corto", { vm.update { it.copy(text = VoiceViewModel.SAMPLE_SHORT) } }, kind = ButtonKind.Ghost)
                        VsButton("15 s", { vm.update { it.copy(text = VoiceViewModel.SAMPLE_15S) } }, kind = ButtonKind.Ghost)
                    }
                    VsField(ui.text, { t -> vm.update { it.copy(text = t.take(1500)) } }, "Texto de prueba", minLines = 4)
                    Text("${ui.text.length} / 1500 caracteres", style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TransportButton(if (busy != null) Icons.Outlined.Stop else Icons.Outlined.GraphicEq,
                                if (busy != null) "Cancelar" else "Sintetizar nueva toma", { if (busy != null) vm.cancel() else vm.synthesize() }, size = 60.dp)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (busy != null) "Sintetizando…" else "Nueva toma", style = MaterialTheme.typography.titleMedium)
                                Text(busy ?: "${p.title.substringBefore(" (")} · ${ui.voice ?: "voz predeterminada"} · ${NarrationDirector.Style.of(ui.style)?.label ?: ""}",
                                    style = MaterialTheme.typography.bodySmall, color = Vs.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (busy != null) ThinProgress(null)
                    }
                    VsButton("Usar esta voz para «${NarrationDirector.Style.of(ui.style)?.label}» en Crear", vm::setDefaultForStyle, kind = ButtonKind.Secondary,
                        enabled = busy == null, modifier = Modifier.fillMaxWidth())
                }
            } else busy?.let { b ->
                Panel { Text(b, style = MaterialTheme.typography.bodyMedium); ThinProgress(null); VsButton("Cancelar", vm::cancel, kind = ButtonKind.Secondary) }
            }

            // ---- Tomas
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Tomas · ${takes.size}") {
                    VsButton("Importar", { importer.launch(arrayOf("audio/*")) }, kind = ButtonKind.Ghost, enabled = busy == null, icon = Icons.Outlined.FileUpload)
                }
                if (takes.isEmpty()) Text("Cada toma es audio real: sintetiza varias y compáralas de oído. Se conservan las últimas 8.",
                    style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                takes.forEach { t -> TakeRow(t, playing == t.id, vm) }
            }

            // ---- Voces por estilo
            Column {
                Hairline()
                Expandable("Voces predeterminadas por estilo", subtitle = "Las usa Crear según el estilo de cada video") {
                    NarrationDirector.Style.values().forEach { s -> KeyValue(s.label, vm.prefs.defaultFor(s.id)?.label ?: "La del motor elegido en Crear") }
                }
                Hairline()
            }
            Text("Diagnóstico de voz, prueba por etapas y caché: Inicio › Configuración avanzada.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun EngineRow(title: String, status: String, ready: Boolean, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).background(if (selected) Vs.Surface else Color.Transparent)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(18.dp).clip(CircleShape).border(1.5.dp, if (selected) Vs.Fg else Vs.Muted, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(8.dp).clip(CircleShape).background(Vs.Fg))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal))
            StatusLine(status, if (ready) Tone.Ok else Tone.Warn)
        }
    }
}

@Composable
private fun VoicePicker(vm: VoiceViewModel, enabled: Boolean) {
    val ui by vm.ui.collectAsState()
    val voices by vm.voices.collectAsState()
    val voicesStatus by vm.voicesStatus.collectAsState()
    val p = vm.provider()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Voz") {
            if (ui.voice != null) VsButton("Predeterminada", { vm.update { it.copy(voice = null) } }, kind = ButtonKind.Ghost)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ui.voice ?: "Predeterminada del motor", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            VsButton(if (voices.isEmpty()) "Explorar voces" else "Actualizar", vm::loadVoices, kind = ButtonKind.Secondary, enabled = enabled)
        }
        if (voicesStatus.isNotBlank()) Text(voicesStatus, style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        val favs = vm.prefs.favorites.filter { it.engine == ui.engine }
        if (favs.isNotEmpty()) ChipRow(favs.map { it.voice to it.label.take(28) }, ui.voice ?: "", { v -> vm.update { it.copy(voice = v) } })
        if (voices.isNotEmpty()) Column(Modifier.clip(com.viralstudio.ai.ui.design.PanelShape).border(1.dp, Vs.Line, com.viralstudio.ai.ui.design.PanelShape)) {
            voices.take(80).forEachIndexed { i, v ->
                if (i > 0) Hairline()
                val sel = ui.voice == v.id
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).background(if (sel) Vs.Surface else Color.Transparent)
                        .clickable(role = Role.RadioButton) { vm.update { it.copy(voice = v.id) }; if (p.id == "gemini") vm.setGeminiVoice(v.id) }
                        .padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(v.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal))
                        if (v.description.isNotBlank()) Text(v.description.take(90), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                    }
                    IconButton(onClick = { vm.toggleFavorite(v) }) {
                        Icon(if (vm.isFavorite(v)) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (vm.isFavorite(v)) "Quitar de favoritas" else "Añadir a favoritas", tint = if (vm.isFavorite(v)) Vs.Fg else Vs.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun TakeRow(t: VoiceViewModel.Take, playing: Boolean, vm: VoiceViewModel) {
    Column(
        Modifier.fillMaxWidth().clip(ControlShape).background(Vs.Surface).border(1.dp, if (playing) Vs.Fg else Vs.Line, ControlShape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TransportButton(if (playing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, if (playing) "Detener" else "Escuchar",
                { if (playing) vm.stop() else vm.play(t) }, size = 44.dp, primary = playing)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("%.1f s".format(t.seconds), style = Tabular.copy(fontSize = 12.sp), color = Vs.Muted)
            }
            IconButton(onClick = { vm.saveTake(t) }) { Icon(Icons.Outlined.SaveAlt, contentDescription = "Guardar muestra", tint = Vs.Muted) }
            IconButton(onClick = { vm.removeTake(t) }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Quitar toma", tint = Vs.Muted) }
        }
        Waveform(t.file, active = playing)
        Text(t.metrics, style = Tabular.copy(fontSize = 11.sp), color = Vs.Muted)
    }
}

@Composable
private fun ChatterboxConfig(vm: VoiceViewModel, idle: Boolean, open: Boolean) {
    val cb = vm.chatterbox
    val refresh by vm.refresh.collectAsState()
    val installed = remember(refresh) { cb.packageProblems().isEmpty() }
    val steps = remember(refresh) { cb.flowSteps }
    var confirm by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importChatterbox) }
    if (com.viralstudio.ai.voice.ChatterboxProvider.processFatal != null) {
        Notice("Chatterbox falló al inicializarse", Tone.Error, body = "Android no permite reintentarlo sin reiniciar la app.") {
            VsButton("Reiniciar la app", vm::restartApp)
        }
    }
    Column {
        Hairline()
        Expandable("Paquete Chatterbox LATAM", subtitle = if (installed) "Instalado · calidad ${if (steps == 10) "máxima" else "rápida"}" else "No instalado · ≈ 810 MB", initiallyOpen = open) {
            Text("Descarga «chatterbox-latam-v1.zip» en el teléfono (pasos en docs/VOZ.md) y elígelo aquí. Se verifica el SHA-256 de cada archivo.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VsButton(if (installed) "Reinstalar paquete" else "Importar paquete .zip", { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    kind = if (installed) ButtonKind.Secondary else ButtonKind.Primary, enabled = idle, modifier = Modifier.weight(1f))
                if (installed) VsButton("Borrar", { confirm = true }, kind = ButtonKind.Danger, enabled = idle)
            }
            if (installed) {
                Text("Calidad del decodificador", style = MaterialTheme.typography.bodyMedium)
                Segmented(listOf(10 to "Máxima · 10 pasos", 6 to "Rápida · 6 pasos"), steps, vm::setChatterboxSteps, idle)
                Text("Usa el texto de 15 s para medir carga, velocidad, memoria y temperatura, y escucha el resultado.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            }
        }
        Hairline()
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        confirmButton = { TextButton(onClick = { confirm = false; vm.uninstallChatterbox() }) { Text("Borrar", color = Vs.Error) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        text = { Text("¿Borrar el paquete Chatterbox (≈ 810 MB)? Las narraciones ya guardadas en caché se conservan.") })
}

@Composable
private fun GeminiConfig(vm: VoiceViewModel, open: Boolean) {
    val g = vm.gemini
    var url by rememberSaveable { mutableStateOf(g.proxyUrl) }
    var token by rememberSaveable { mutableStateOf("") }
    var key by rememberSaveable { mutableStateOf("") }
    Column {
        Hairline()
        Expandable("Conexión con Gemini", subtitle = "Gratis, sin facturación · " + if (g.mode == "proxy") "mi servidor" else "clave en el teléfono", initiallyOpen = open) {
            SwitchRow("Autorizo enviar a Google SÓLO el texto de la narración para sintetizar la voz. En el nivel gratuito Google puede usar esos datos para mejorar sus productos.",
                g.consent, vm::setGeminiConsent)
            Text("Modelo", style = MaterialTheme.typography.bodyMedium)
            Segmented(GeminiApi.MODELS.map { it to it.removePrefix("gemini-") }, g.model, vm::setGeminiModel)
            Text("Conexión", style = MaterialTheme.typography.bodyMedium)
            Segmented(listOf("proxy" to "Mi servidor", "clave" to "Clave en el teléfono"), g.mode, vm::setGeminiMode)
            if (g.mode == "proxy") {
                Text("Tu servidor guarda la clave de Gemini; el teléfono sólo guarda un token que puedes cambiar. Instrucciones: docs/VOZ.md.",
                    style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                VsField(url, { url = it }, "Dirección (https://…workers.dev)", singleLine = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
                VsField(token, { token = it }, "Token del servidor " + (vm.secretHint(SecretStore.PROXY_TOKEN)?.let { "(guardado $it)" } ?: ""),
                    singleLine = true, visual = PasswordVisualTransformation())
                VsButton("Guardar servidor", { vm.setGeminiProxy(url, token); token = "" }, modifier = Modifier.fillMaxWidth())
            } else {
                Text("La clave se guarda cifrada con Android Keystore. Eso la protege en reposo, pero no la vuelve completamente segura: la app debe descifrarla para usarla. " +
                    "Usa un proyecto SIN facturación y, si puedes, restringe la clave a esta app en Google Cloud.", style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                VsField(key, { key = it }, "Clave de Gemini " + (vm.secretHint(SecretStore.GEMINI_KEY)?.let { "(guardada $it)" } ?: ""),
                    singleLine = true, visual = PasswordVisualTransformation())
                VsButton("Guardar clave", { vm.setGeminiKey(key); key = "" }, modifier = Modifier.fillMaxWidth())
            }
            VsButton("Borrar clave y token de este teléfono", vm::forgetGeminiSecrets, kind = ButtonKind.Ghost)
            Text("Si se agota la cuota gratuita la app se detiene y avisa: nunca activa pagos ni cambia de motor sin preguntarte.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        }
        Hairline()
    }
}
