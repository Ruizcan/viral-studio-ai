package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.CameraKey
import com.viralstudio.ai.engine.project.CameraSpec
import com.viralstudio.ai.engine.project.DofSpec
import com.viralstudio.ai.engine.project.EnvironmentSpec
import com.viralstudio.ai.engine.project.LibraryItem
import com.viralstudio.ai.engine.project.LightSpec
import com.viralstudio.ai.engine.project.NodeSpec
import com.viralstudio.ai.engine.project.ParticleSpec
import com.viralstudio.ai.engine.project.SceneSpec
import com.viralstudio.ai.engine.project.TextSpec
import com.viralstudio.ai.engine.project.TransitionSpec
import com.viralstudio.ai.engine.project.VideoProject
import java.text.Normalizer

/**
 * Borrador por PLANTILLA (no es IA): estructura fija de 4 escenas (gancho, dos datos y cierre).
 * Lo único que "lee" de la idea son palabras clave que coinciden con etiquetas de la biblioteca
 * para elegir objetos 3D; los textos de los datos son marcadores que el usuario debe editar.
 */
object TemplateGenerator : ProjectGenerator {
    override val id = "plantilla"
    override val label = "Borrador por plantilla (sin IA)"
    override val usesLanguageModel = false

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** Objetos de la biblioteca cuyas etiquetas o nombre aparecen en la idea, por relevancia. */
    fun match(idea: String, library: AssetLibrary): List<LibraryItem> {
        val words = norm(idea).split(Regex("[^a-z0-9ñ]+")).filter { it.length >= 3 }.toSet()
        if (words.isEmpty()) return emptyList()
        fun stemEq(a: String, b: String) = a == b || (a.length >= 4 && b.length >= 4 && (a.startsWith(b.take(4)) && b.startsWith(a.take(4))))
        return library.items.map { item ->
            val keys = (item.tags + item.name.split(' ') + item.id.substringAfter('.')).map(::norm)
            item to keys.count { k -> words.any { w -> stemEq(w, k) } }
        }.filter { it.second > 0 }.sortedWith(compareByDescending<Pair<LibraryItem, Int>> { it.second }.thenBy { it.first.id }).map { it.first }
    }

    override fun generate(request: GenerationRequest, library: AssetLibrary): GenerationResult {
        val idea = request.idea.trim().ifEmpty { "Mi idea" }
        val found = match(idea, library)
        val fallback = listOfNotNull(library.item("planetas.tierra"), library.item("espacio.asteroide"), library.item("planetas.luna"))
        val picks = (found + fallback).distinctBy { it.id }
        val notes = mutableListOf(
            "Borrador generado con una plantilla fija: NO es inteligencia artificial y no interpreta tu idea.",
            "Edita los textos marcados con ✏️ antes de exportar.",
        )
        notes += if (found.isEmpty()) "Ninguna palabra coincide con la biblioteca: se usan objetos de ejemplo."
        else "Objetos elegidos por palabras clave: " + found.take(3).joinToString { it.name } + "."

        fun subject(item: LibraryItem, big: Boolean): NodeSpec =
            NodeSpec(id = "sujeto", component = item.id, spin = listOf(0f, 12f, 0f), scale = List(3) { if (big) 1.2f else 1f })

        fun orbitCam(item: LibraryItem, from: Float, to: Float, t: Float): CameraSpec {
            val d = item.previewDistance * 1.25f
            val h = item.previewHeight
            return CameraSpec(
                fov = 40f,
                keyframes = listOf(
                    CameraKey(0f, listOf(d * from, h + d * 0.25f, d), listOf(0f, h + d * 0.08f, 0f), easing = "inOutSine"),
                    CameraKey(t, listOf(d * to, h + d * 0.15f, d * 0.85f), listOf(0f, h + d * 0.08f, 0f)),
                ),
                dof = DofSpec(aperture = 0.2f),
            )
        }
        val space = EnvironmentSpec(type = "space", stars = 0.6f, nebula = 0.35f, nebulaColor = "#5a3d9a")
        val studio = EnvironmentSpec(type = "studio")
        fun env(item: LibraryItem) = if (item.id.startsWith("planetas.") || item.id.startsWith("espacio.")) space else studio
        val lights = listOf(
            LightSpec("directional", "#fff1dc", 2.4f, listOf(-0.6f, -0.5f, -0.6f), castShadow = true),
            LightSpec("hemisphere", skyColor = "#9cb4ff", groundColor = "#1a1420", intensity = 0.6f),
        )
        val sparks = NodeSpec(id = "chispas", particles = ParticleSpec(count = 300, emitter = "sphere", radius = 3f, size = 0.04f,
            color = "#ffd27a", color2 = "#ffffff", lifetime = 3f, speed = 0.2f, opacity = 0.7f, seed = 5))

        val scenes = listOf(
            SceneSpec(
                id = "gancho", name = "Gancho", durationSeconds = 6f, environment = env(picks[0]), camera = orbitCam(picks[0], -0.4f, 0.3f, 6f),
                lights = lights, nodes = listOf(subject(picks[0], true), sparks),
                texts = listOf(TextSpec(idea, style = "title", y = 0.16f), TextSpec("✏️ Escribe aquí la pregunta que engancha", style = "caption", y = 0.84f, box = "#00000088")),
                transition = TransitionSpec("fade", 0.6f, color = "#000000"),
            ),
            SceneSpec(
                id = "dato-1", name = "Dato 1", durationSeconds = 7f, environment = env(picks[1]), camera = orbitCam(picks[1], 0.5f, -0.3f, 7f),
                lights = lights, nodes = listOf(subject(picks[1], false)),
                texts = listOf(TextSpec("✏️ Dato 1", style = "title", y = 0.17f), TextSpec("✏️ Explica el dato en una frase corta", style = "caption", y = 0.84f, box = "#00000088")),
                transition = TransitionSpec("zoom", 0.6f),
            ),
            SceneSpec(
                id = "dato-2", name = "Dato 2", durationSeconds = 7f, environment = env(picks[2]), camera = orbitCam(picks[2], -0.5f, 0.4f, 7f),
                lights = lights, nodes = listOf(subject(picks[2], false)),
                texts = listOf(TextSpec("✏️ Dato 2", style = "title", y = 0.17f), TextSpec("✏️ Añade una cifra: {n}", style = "number", y = 0.26f, countFrom = 0f, countTo = 100f),
                    TextSpec("✏️ Contexto del dato", style = "caption", y = 0.84f, box = "#00000088")),
                transition = TransitionSpec("slide", 0.6f, direction = "left"),
            ),
            SceneSpec(
                id = "cierre", name = "Cierre", durationSeconds = 6f, environment = env(picks[0]), camera = orbitCam(picks[0], 0.2f, -0.2f, 6f),
                lights = lights, nodes = listOf(subject(picks[0], false), sparks),
                texts = listOf(TextSpec("✏️ Conclusión", style = "title", y = 0.17f), TextSpec("Sígueme para más", style = "label", y = 0.9f)),
                transition = TransitionSpec("crossfade", 0.6f),
            ),
        )
        val project = VideoProject(
            id = "borrador-" + norm(idea).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30).ifEmpty { "idea" },
            title = idea.take(80),
            description = "Borrador por plantilla a partir de: $idea",
            script = listOf(idea),
            style = request.style,
            targetDurationSeconds = request.durationSeconds.toFloat(),
            scenes = scenes,
            meta = mapOf("generator" to "plantilla", "aviso" to "Plantilla fija: no es IA. Textos de relleno marcados con ✏️."),
        )
        return GenerationResult(project, notes)
    }
}
