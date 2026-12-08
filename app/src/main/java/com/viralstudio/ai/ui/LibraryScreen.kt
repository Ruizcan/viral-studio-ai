package com.viralstudio.ai.ui

import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.data.LibraryVideo
import com.viralstudio.ai.data.VideoLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(vm: StudioViewModel, modifier: Modifier = Modifier) {
    val videos by vm.library.collectAsState()
    val context = LocalContext.current
    var toDelete by remember { mutableStateOf<LibraryVideo?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.refreshLibrary()
    }

    if (videos.isEmpty()) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Aún no hay videos. Genera uno desde la pestaña Estudio; se guardan en Películas/ViralStudio.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        LazyColumn(
            modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.error) } }
            items(videos, key = { it.uri.toString() }) { v ->
                VideoRow(v, onDelete = { toDelete = v })
            }
        }
    }

    toDelete?.let { v ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Eliminar video") },
            text = { Text("¿Eliminar «${v.name}» del dispositivo?") },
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
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun VideoRow(v: LibraryVideo, onDelete: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(v.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(v.uri) {
        thumb = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(v.uri, Size(270, 480), null) }.getOrNull()
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.width(72.dp).height(128.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black),
            ) {
                thumb?.let {
                    Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(v.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    String.format(Locale.US, "%d×%d · %.1f s · %.1f MB", v.width, v.height, v.durationMs / 1000.0, v.sizeBytes / 1_048_576.0),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(v.dateAddedSec * 1000)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { openVideo(context, v.uri) }) { Text("Ver") }
                    FilledTonalButton(onClick = { shareVideo(context, v.uri) }) { Text("Compartir") }
                }
                TextButton(onClick = onDelete) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
