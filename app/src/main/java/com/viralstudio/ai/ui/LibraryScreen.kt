package com.viralstudio.ai.ui

import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.data.LibraryVideo
import com.viralstudio.ai.data.VideoLibrary
import com.viralstudio.ai.ui.design.ButtonKind
import com.viralstudio.ai.ui.design.EmptyState
import com.viralstudio.ai.ui.design.KeyValue
import com.viralstudio.ai.ui.design.ScreenPadding
import com.viralstudio.ai.ui.design.Segmented
import com.viralstudio.ai.ui.design.StatusLine
import com.viralstudio.ai.ui.design.ThumbBadge
import com.viralstudio.ai.ui.design.Tone
import com.viralstudio.ai.ui.design.VideoThumb
import com.viralstudio.ai.ui.design.VsButton
import com.viralstudio.ai.ui.design.VsTopBar
import com.viralstudio.ai.ui.design.duration
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Biblioteca: videos (miniaturas verticales reales), proyectos 3D y recursos. */
@Composable
fun LibraryScreen(vm: StudioViewModel, projects: ProjectsViewModel, section: Int, onSection: (Int) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        VsTopBar("Biblioteca")
        Segmented(listOf(LibrarySection.VIDEOS to "Videos", LibrarySection.PROJECTS to "Proyectos", LibrarySection.ASSETS to "Recursos"),
            section, onSection, modifier = Modifier.padding(horizontal = ScreenPadding))
        Spacer(Modifier.height(16.dp))
        when (section) {
            LibrarySection.VIDEOS -> VideoGrid(vm)
            LibrarySection.PROJECTS -> ProjectsHome(projects)
            else -> AssetsScreen(projects)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoGrid(vm: StudioViewModel) {
    val videos by vm.library.collectAsState()
    val context = LocalContext.current
    var open by remember { mutableStateOf<LibraryVideo?>(null) }
    var toDelete by remember { mutableStateOf<LibraryVideo?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.refreshLibrary() }

    if (videos.isEmpty()) {
        EmptyState("Todavía no hay videos", "Los videos que generes se guardan en Películas/ViralStudio y aparecen aquí con su miniatura.",
            Modifier.padding(horizontal = ScreenPadding))
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(104.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("${videos.size} video${if (videos.size != 1) "s" else ""} · " +
                    String.format(Locale.US, "%.0f MB", videos.sumOf { it.sizeBytes } / 1_048_576.0), style = MaterialTheme.typography.bodySmall, color = Vs.Muted)
                message?.let { StatusLine(it, Tone.Error) }
            }
        }
        items(videos, key = { it.uri.toString() }) { v ->
            VideoThumb(v.uri, Modifier.fillMaxWidth().clickable(role = Role.Button) { open = v }.semantics { contentDescription = v.name }, corner = 8.dp) {
                ThumbBadge(duration(v.durationMs))
            }
        }
    }

    open?.let { v ->
        ModalBottomSheet(onDismissRequest = { open = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Vs.Surface) {
            Column(Modifier.padding(horizontal = ScreenPadding).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    VideoThumb(v.uri, Modifier.width(120.dp), corner = 10.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(v.name.substringBeforeLast('.'), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        KeyValue("Duración", duration(v.durationMs))
                        KeyValue("Formato", "${v.width}×${v.height}")
                        KeyValue("Tamaño", String.format(Locale.US, "%.1f MB", v.sizeBytes / 1_048_576.0))
                        KeyValue("Creado", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(v.dateAddedSec * 1000)))
                    }
                }
                VsButton("Reproducir", { openVideo(context, v.uri) }, icon = Icons.Outlined.PlayArrow, large = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VsButton("Compartir", { shareVideo(context, v.uri) }, kind = ButtonKind.Secondary, icon = Icons.Outlined.Share, modifier = Modifier.weight(1f))
                    VsButton("Eliminar", { open = null; toDelete = v }, kind = ButtonKind.Danger, icon = Icons.Outlined.DeleteOutline, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    toDelete?.let { v ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Eliminar video") },
            text = { Text("¿Eliminar «${v.name}» del dispositivo? No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    if (Build.VERSION.SDK_INT >= 30) {
                        val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(v.uri))
                        deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    } else {
                        val ok = runCatching { VideoLibrary.delete(context, v.uri) }.getOrDefault(false)
                        if (!ok) message = "No se pudo eliminar el video"
                        vm.refreshLibrary()
                    }
                }) { Text("Eliminar", color = Vs.Error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}
