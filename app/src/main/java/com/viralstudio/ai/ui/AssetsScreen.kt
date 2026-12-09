package com.viralstudio.ai.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.data.ProjectStore
import com.viralstudio.ai.export.ExportState
import java.util.Locale

/** Biblioteca de recursos 3D (procedurales/originales) + archivos importados del teléfono. */
@Composable
fun AssetsScreen(vm: ProjectsViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preview by vm.assetPreview.collectAsState()
    val info by vm.assetInfo.collectAsState()
    val imports by vm.imports.collectAsState()
    val state by vm.exportState.collectAsState()
    val message by vm.message.collectAsState()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importAsset(it) } }
    fun copy(text: String) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("id", text))

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        message?.let { m -> SectionCard("Aviso") { Text(m); TextButton(onClick = { vm.clearMessage() }) { Text("Cerrar") } } }
        if (preview != null || info != null) {
            FramePreviewCard(preview, exporting = state is ExportState.Running, title = info ?: "Vista previa")
        } else {
            SectionCard("Recursos 3D") {
                Text("Toca «Ver» en cualquier objeto para previsualizarlo en 3D. Usa su ID como \"component\" en el JSON del proyecto.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionCard("Mis archivos importados") {
            Text("Modelos .glb / .gltf (autocontenidos, sin Draco) e imágenes .png / .jpg / .webp. Se copian a la app; en el JSON se usan como \"user:nombre\".",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Importar archivo del teléfono") }
            imports.forEach { f ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, fontWeight = FontWeight.Medium)
                        Text(String.format(Locale.US, "%s · %.1f MB", f.ref, f.sizeBytes / 1_048_576.0), style = MaterialTheme.typography.bodySmall)
                    }
                    if (f.isModel) TextButton(onClick = { vm.previewImport(f) }) { Text("Ver") }
                    TextButton(onClick = { copy(f.ref) }) { Text("Copiar") }
                    TextButton(onClick = { vm.deleteImport(f) }) { Text("Eliminar") }
                }
            }
            if (imports.isEmpty()) Text("Aún no has importado archivos (máx. ${ProjectStore.MAX_IMPORT / 1024 / 1024} MB cada uno).", style = MaterialTheme.typography.bodySmall)
        }

        vm.assets.library.categories.forEach { cat ->
            SectionCard("${cat.label} (${cat.items.size})") {
                if (open != cat.category) {
                    Text(cat.items.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { open = cat.category }) { Text("Mostrar objetos") }
                } else {
                    cat.items.forEach { item ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, fontWeight = FontWeight.Medium)
                                Text(item.id + if (item.params.isNotEmpty()) " · params: " + item.params.keys.joinToString() else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(item.license, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { copy(item.id) }) { Text("ID") }
                            FilledTonalButton(onClick = { vm.previewItem(item) }) { Text("Ver") }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
