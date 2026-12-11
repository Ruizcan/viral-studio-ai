package com.viralstudio.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.viralstudio.ai.ui.AppRoot
import com.viralstudio.ai.ui.FactoryViewModel
import com.viralstudio.ai.ui.VoiceViewModel
import com.viralstudio.ai.ui.ProjectsViewModel
import com.viralstudio.ai.ui.StudioViewModel
import com.viralstudio.ai.ui.ViralStudioTheme

class MainActivity : ComponentActivity() {
    private val viewModel: StudioViewModel by viewModels()
    private val projects: ProjectsViewModel by viewModels()
    private val factory: FactoryViewModel by viewModels()
    private val voice: VoiceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Interfaz siempre oscura: iconos claros en las barras del sistema.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            ViralStudioTheme {
                AppRoot(viewModel, projects, factory, voice)
            }
        }
    }
}
