package com.viralstudio.ai.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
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
fun AppRoot(vm: StudioViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Text(if (tab == 0) "Viral Studio AI" else "Biblioteca", fontWeight = FontWeight.Bold)
            })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Movie, contentDescription = null) },
                    label = { Text("Estudio") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1; vm.refreshLibrary() },
                    icon = { Icon(Icons.Filled.VideoLibrary, contentDescription = null) },
                    label = { Text("Biblioteca") },
                )
            }
        },
    ) { padding ->
        when (tab) {
            0 -> StudioScreen(vm, Modifier.padding(padding))
            else -> LibraryScreen(vm, Modifier.padding(padding))
        }
    }
}
