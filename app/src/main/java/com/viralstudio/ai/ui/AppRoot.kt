package com.viralstudio.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.ui.design.Hairline

/** Pantallas secundarias (sin barra inferior: dejan todo el espacio a su contenido). */
object Routes {
    const val SETTINGS = "ajustes"
    const val MODEL = "modelo"
    const val SCENES = "escenas"
    const val TESTS = "pruebas"
}

/** Secciones de la Biblioteca. */
object LibrarySection {
    const val VIDEOS = 0
    const val PROJECTS = 1
    const val ASSETS = 2
}

@Composable
fun AppRoot(vm: StudioViewModel, projects: ProjectsViewModel, factory: FactoryViewModel, voice: VoiceViewModel, initialTab: Int = 0, initialRoute: String? = null) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var route by rememberSaveable { mutableStateOf(initialRoute) }
    var librarySection by rememberSaveable { mutableIntStateOf(LibrarySection.VIDEOS) }
    val draft by projects.draft.collectAsState()

    fun go(t: Int) {
        tab = t
        when (t) {
            0 -> { vm.refreshLibrary(); factory.refreshModels() }
            1 -> factory.refreshModels()
            3 -> { vm.refreshLibrary(); projects.refresh() }
        }
    }
    fun openLibrary(section: Int) { librarySection = section; go(3) }

    BackHandler(enabled = route != null && draft == null) {
        route = if (route == Routes.MODEL) Routes.SETTINGS.takeIf { tab == 0 } else null
    }

    val fullScreen = route != null || draft != null
    Scaffold(
        containerColor = Vs.Bg,
        contentColor = Vs.Fg,
        bottomBar = { if (!fullScreen) NavBar(tab, ::go) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                draft != null -> ProjectEditor(projects)
                route == Routes.SETTINGS -> SettingsScreen(vm, factory, voice, back = { route = null }, openModel = { route = Routes.MODEL }, openTests = { route = Routes.TESTS })
                route == Routes.MODEL -> ModelScreen(factory, back = { route = if (tab == 0) Routes.SETTINGS else null; factory.refreshModels() })
                route == Routes.SCENES -> SceneStudioScreen(vm, back = { route = null })
                route == Routes.TESTS -> TestBenchScreen(androidx.lifecycle.viewmodel.compose.viewModel(), back = { route = null })
                tab == 0 -> HomeScreen(
                    vm, factory,
                    create = { go(1) },
                    openLibrary = ::openLibrary,
                    openVoice = { go(2) },
                    openSettings = { route = Routes.SETTINGS },
                    openModel = { route = Routes.MODEL },
                    openScenes = { route = Routes.SCENES },
                    openTests = { route = Routes.TESTS },
                )
                tab == 1 -> FactoryScreen(factory, openVideos = { openLibrary(LibrarySection.VIDEOS) }, openModel = { route = Routes.MODEL })
                tab == 2 -> VoiceScreen(voice)
                else -> LibraryScreen(vm, projects, librarySection, onSection = { librarySection = it })
            }
        }
    }
}

private data class NavItem(val label: String, val icon: ImageVector)

private val NAV = listOf(
    NavItem("Inicio", Icons.Outlined.Home),
    NavItem("Crear", Icons.Outlined.AddCircleOutline),
    NavItem("Voz", Icons.Outlined.GraphicEq),
    NavItem("Biblioteca", Icons.Outlined.VideoLibrary),
)

/** Barra inferior propia: sin píldora de color; la sección activa va en blanco con una marca fina. */
@Composable
private fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Vs.Bg).windowInsetsPadding(WindowInsets.navigationBars)) {
        Hairline()
        Row(Modifier.fillMaxWidth().height(64.dp)) {
            NAV.forEachIndexed { i, item ->
                val sel = i == selected
                val tint = if (sel) Vs.Fg else Color(0xFF8C8C8C)
                Column(
                    Modifier.weight(1f).heightIn(min = 64.dp).selectable(sel, role = Role.Tab) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.width(20.dp).height(2.dp).background(if (sel) Vs.Fg else Color.Transparent))
                    Spacer(Modifier.height(10.dp))
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(item.label, style = MaterialTheme.typography.labelMedium, color = tint)
                }
            }
        }
    }
}
