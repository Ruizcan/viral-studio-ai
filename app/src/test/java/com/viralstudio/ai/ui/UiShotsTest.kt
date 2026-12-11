package com.viralstudio.ai.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Capturas de las pantallas principales renderizadas en JVM (Robolectric, gráficos nativos) para
 * revisar el diseño sin emulador. Sólo se ejecuta con -Pui.shots=true; escribe en build/ui-shots.
 * No sustituye la prueba en un teléfono real.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class UiShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun screens() {
        assumeTrue(System.getProperty("ui.shots") == "true")
        val vp = ViewModelProvider(rule.activity)
        val studio = vp[StudioViewModel::class.java]
        val projects = vp[ProjectsViewModel::class.java]
        val factory = vp[FactoryViewModel::class.java]
        val voice = vp[VoiceViewModel::class.java]
        var screen by mutableStateOf(0 to (null as String?))
        rule.setContent {
            ViralStudioTheme { key(screen) { AppRoot(studio, projects, factory, voice, screen.first, screen.second) } }
        }
        val out = File("build/ui-shots").apply { mkdirs() }
        listOf("1-inicio" to (0 to null), "2-crear" to (1 to null), "3-voz" to (2 to null), "4-biblioteca" to (3 to null),
            "5-ajustes" to (0 to Routes.SETTINGS), "6-escenas" to (0 to Routes.SCENES), "7-pruebas" to (0 to Routes.TESTS)).forEach { (name, s) ->
            screen = s
            rule.waitForIdle()
            val v = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Crear completa (pantalla alta): selectores de modelo de guion y de voz, cuotas y registro. */
    @Test @Config(sdk = [35], qualifiers = "w393dp-h2400dp-xxhdpi") fun createFull() {
        assumeTrue(System.getProperty("ui.shots") == "true")
        val vp = ViewModelProvider(rule.activity)
        rule.setContent {
            ViralStudioTheme { AppRoot(vp[StudioViewModel::class.java], vp[ProjectsViewModel::class.java], vp[FactoryViewModel::class.java], vp[VoiceViewModel::class.java], 1, null) }
        }
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File(File("build/ui-shots").apply { mkdirs() }, "2-crear-completa.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
