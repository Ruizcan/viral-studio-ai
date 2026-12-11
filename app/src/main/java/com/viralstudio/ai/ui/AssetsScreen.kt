package com.viralstudio.ai.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.data.ProjectStore
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.Expandable
import com.viralstudio.ai.ui.design.Hairline
import com.viralstudio.ai.ui.design.ListRow
import com.viralstudio.ai.ui.design.Notice
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.SectionLabel
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VsButton
import java.util.Locale

/** Biblioteca › Recursos: objetos 3D procedurales/originales y archivos importados del teléfono. */
@Composable
fun AssetsScreen(vm: ProjectsViewModel) {
    val context = LocalContext.current
    val preview by vm.assetPreview.collectAsState()
    val info by vm.assetInfo.collectAsState()
    val imports by vm.imports.collectAsState()
    val state by vm.exportState.collectAsState()
    val message by vm.message.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importAsset(it) } }
    fun copy(text: String) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("id", text))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        message?.let { m -> Notice(m, Tone.Neutral) { VsButton("Cerrar", vm::clearMessage, kind = ButtonKind.Ghost) } }
        if (preview != null || info != null) {
            PreviewPlayer(preview, exporting = state is ExportState.Running, height = 360.dp, caption = info)
        } else {
            Text("Toca «Ver» en un objeto para previsualizarlo en 3D. Usa su ID como \"component\" en el JSON del proyecto.",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
        }

        Column {
            SectionLabel("Mis archivos")
            Text("Modelos .glb / .gltf (autocontenidos, sin Draco) e imágenes .png / .jpg / .webp. En el JSON se usan como \"user:nombre\".",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
            Spacer(Modifier.height(10.dp))
            VsButton("Importar archivo", { pick.launch(arrayOf("*/*")) }, kind = ButtonKind.Secondary, icon = Icons.Outlined.FileUpload, modifier = Modifier.fillMaxWidth())
            imports.forEach { f ->
                ListRow(f.name, String.format(Locale.US, "%s · %.1f MB", f.ref, f.sizeBytes / 1_048_576.0), trailing = {
                    if (f.isModel) VsButton("Ver", { vm.previewImport(f) }, kind = ButtonKind.Ghost)
                    VsButton("Copiar", { copy(f.ref) }, kind = ButtonKind.Ghost)
                    VsButton("Borrar", { vm.deleteImport(f) }, kind = ButtonKind.Ghost)
                })
                Hairline()
            }
            if (imports.isEmpty()) Text("Aún no has importado archivos (máx. ${ProjectStore.MAX_IMPORT / 1024 / 1024} MB cada uno).",
                style = MaterialTheme.typography.bodySmall, color = Vs.Muted, modifier = Modifier.padding(top = 8.dp))
        }

        Column {
            SectionLabel("Catálogo 3D")
            vm.assets.library.categories.forEach { cat ->
                Expandable(cat.label, subtitle = "${cat.items.size} objetos") {
                    cat.items.forEach { item ->
                        ListRow(item.name, item.id + (if (item.params.isNotEmpty()) " · " + item.params.keys.joinToString() else "") + "\n" + item.license, trailing = {
                            VsButton("ID", { copy(item.id) }, kind = ButtonKind.Ghost)
                            VsButton("Ver", { vm.previewItem(item) }, kind = ButtonKind.Secondary)
                        })
                    }
                }
                Hairline()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
