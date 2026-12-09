package com.viralstudio.ai.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: StudioViewModel, projects: ProjectsViewModel, factory: FactoryViewModel, voice: VoiceViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf("Fábrica de videos", "Estudio de voz", "Proyectos 3D", "Estudio (Skills)", "Recursos 3D", "Mis videos")
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(titles[tab], fontWeight = FontWeight.Bold) })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0; factory.refreshModels() },
                    icon = { Icon(Icons.Filled.Factory, contentDescription = null) },
                    label = { Text("Fábrica") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Mic, contentDescription = null) },
                    label = { Text("Voz") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2; projects.refresh() },
                    icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                    label = { Text("Proyectos") },
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Filled.Movie, contentDescription = null) },
                    label = { Text("Estudio") },
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4; projects.refresh() },
                    icon = { Icon(Icons.Filled.ViewInAr, contentDescription = null) },
                    label = { Text("Recursos") },
                )
                NavigationBarItem(
                    selected = tab == 5,
                    onClick = { tab = 5; vm.refreshLibrary() },
                    icon = { Icon(Icons.Filled.VideoLibrary, contentDescription = null) },
                    label = { Text("Videos") },
                )
            }
        },
    ) { padding ->
        when (tab) {
            0 -> FactoryScreen(factory, openVideos = { tab = 5; vm.refreshLibrary() }, modifier = Modifier.padding(padding))
            1 -> VoiceScreen(voice, Modifier.padding(padding))
            2 -> ProjectsScreen(projects, Modifier.padding(padding))
            3 -> StudioScreen(vm, Modifier.padding(padding))
            4 -> AssetsScreen(projects, Modifier.padding(padding))
            else -> LibraryScreen(vm, Modifier.padding(padding))
        }
    }
}
