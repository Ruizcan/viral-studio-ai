package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.EasingNames
import com.viralstudio.ai.engine.project.ProceduralTextures
import com.viralstudio.ai.engine.project.ProjectValidator
import com.viralstudio.ai.engine.project.Styles

/**
 * "Paquete para agente externo": texto que el usuario copia en el asistente que prefiera
 * (Claude u otro, con o sin suscripción) para que escriba el JSON del proyecto. La app no se
 * conecta a ningún servicio: el usuario pega la respuesta en «Importar JSON» y la app la valida.
 */
object AgentPrompt {
    fun build(request: GenerationRequest, library: AssetLibrary): String = buildString {
        appendLine("Eres un director de videos 3D para TikTok. Escribe UN proyecto JSON para la app Viral Studio AI")
        appendLine("(Skill «viral-studio-3d», esquema v2). Responde SOLO con el JSON, sin explicaciones.")
        appendLine()
        appendLine("IDEA: ${request.idea.trim()}")
        appendLine("ESTILO: ${request.style} · DURACIÓN: ${request.durationSeconds} s (usa \"targetDurationSeconds\": ${request.durationSeconds})")
        appendLine("Formato 1080×1920 vertical, 30 FPS, textos en español, datos verificables y redondeados con honestidad.")
        appendLine()
        appendLine("REGLAS DEL ESQUEMA (campos desconocidos = error):")
        appendLine("- Raíz: schemaVersion 2, id (minúsculas-guiones), title, style (${Styles.NAMES.joinToString("|")}), quality (bajo|medio|alto), targetDurationSeconds, seed, components (opcional), scenes[4-9].")
        appendLine("- Escena: id, durationSeconds, environment{type ${ProjectValidator.ENV_TYPES.joinToString("|")}, top/bottom/horizon \"#rrggbb\", stars 0..1, nebula 0..1, fogColor, fogDensity, ground{color,texture}}, camera{fov, keyframes[{t, position[x,y,z], target[x,y,z], easing}], shake, dof{aperture}}, lights[{type ${ProjectValidator.LIGHT_TYPES.joinToString("|")}, color, intensity 1..3, direction, castShadow}], nodes[], texts[], transition{type ${ProjectValidator.TRANSITIONS.joinToString("|")}, duration}.")
        appendLine("- Nodo: id, position, rotation (grados), scale, component \"categoria.objeto\" + params, geometry{type,...}, material{color, metallic, roughness, emissive, texture, opacity}, children, animations[{property, keyframes[{t, v, easing}]}], spin[x,y,z] (°/s), orbit{radius, speed, phase, tilt, faceForward}, bob/pulse{amplitude, period}, from/to (s), instances{count, distribution}, particles{count, emitter, radius, size, color, lifetime, speed}.")
        appendLine("- Propiedades animables: ${ProjectValidator.ANIM_PROPS.keys.joinToString(", ")}. Easing: ${EasingNames.all.keys.joinToString(", ")}.")
        appendLine("- Texto: text, style (${ProjectValidator.TEXT_STYLES.joinToString("|")}), x/y (0..1, arriba-izquierda), from/to (s), enter (${ProjectValidator.ENTERS.joinToString("|")}), exit, box \"#00000088\", follow (id de nodo), countFrom/countTo con \"{n}\" en el texto.")
        appendLine("- Texturas procedurales: ${ProceduralTextures.NAMES.joinToString(", ")}.")
        appendLine("- Composición vertical: título arriba (y≈0.15), objeto en el centro, subtítulo abajo (y≈0.84). Cámara a 2–3 veces el radio del objeto; mueve SIEMPRE la cámara.")
        appendLine("- Nada de texto sobre fondos estáticos: cada escena debe tener objetos 3D animados.")
        appendLine()
        appendLine("OBJETOS DE LA BIBLIOTECA (usa \"component\"; parámetros entre paréntesis):")
        for (cat in library.categories) {
            appendLine("· ${cat.label}: " + cat.items.joinToString("; ") { item ->
                val ps = item.params.keys.takeIf { it.isNotEmpty() }?.joinToString(",", " (", ")") ?: ""
                val clips = if (item.clips.isNotEmpty()) " clips ${item.clips.joinToString("/")}" else ""
                "${item.id}$ps$clips"
            })
        }
    }
}
