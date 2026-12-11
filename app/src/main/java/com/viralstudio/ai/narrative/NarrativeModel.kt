package com.viralstudio.ai.narrative

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Proyecto de animación narrativa 2D/2.5D. Es el formato que produce el compilador del
 * lenguaje intermedio (IA local o plantillas) y que la app renderiza sin editar código.
 */
@Serializable
data class NarrativeProject(
    val format: String = "narrativo",
    val id: String,
    val title: String,
    /** curiosidad | historia | hipotetico | terror | humor | educativo */
    val genre: String = "curiosidad",
    val seed: Int = 1,
    val fps: Int = 30,
    val cast: Map<String, CharacterSpec> = emptyMap(),
    val scenes: List<NScene>,
    val subtitles: SubtitleSpec = SubtitleSpec(),
    val voice: VoiceSpec = VoiceSpec(),
    val meta: ProjectMeta = ProjectMeta(),
    /** Plan narrativo con que se escribió (formato, gancho…); null en proyectos antiguos. */
    val story: StorySpec? = null,
    /** Producción por planos (storyboard + composición): si existe, manda en la imagen. */
    val production: com.viralstudio.ai.narrative.comp.Production? = null,
)

/** Decisiones del director narrativo, guardadas para la prueba del guion y el diagnóstico. */
@Serializable
data class StorySpec(
    /** Id de [com.viralstudio.ai.narrative.story.StoryFormat]. */
    val format: String,
    /** Id de [com.viralstudio.ai.narrative.story.HookType]. */
    val hook: String,
    /** Ficción (hipótesis, humor, terror, historia) frente a divulgación. */
    val fiction: Boolean = true,
    val reason: String = "",
)

/**
 * Interpretación de un fragmento narrado. Sólo se aplica al audio lo que el motor elegido
 * admite (ver voice/NarrationDirector.kt); el resto se informa como no disponible.
 */
@Serializable
data class VoiceCueSpec(
    /** Id de [com.viralstudio.ai.narrative.story.VoiceIntent]. */
    val intent: String,
    /** 0–1. */
    val intensity: Float = 0.5f,
    /** lento | normal | rapido */
    val pace: String = "normal",
    /** Silencio antes y después del fragmento (s). */
    val pauseBefore: Float = 0f,
    val pauseAfter: Float = 0.15f,
    /** Palabras que llevan el énfasis (tal como aparecen en la narración). */
    val emphasis: List<String> = emptyList(),
    /** Etiquetas de actuación del guion (ver comp/Acting.kt); nunca se pronuncian. */
    val acting: List<String> = emptyList(),
)

@Serializable
data class NScene(
    val id: String,
    /** Texto que se narra; determina la duración cuando hay voz. */
    val narration: String = "",
    /** Duración fija en segundos (si no, la marca la narración). */
    val duration: Float? = null,
    val set: String,
    /** dia | tarde | noche */
    val time: String = "dia",
    /** neutral | calido | misterio | terror | humor | triste */
    val mood: String = "neutral",
    val actors: List<ActorSpec> = emptyList(),
    val props: List<PropSpec> = emptyList(),
    val camera: CameraSpec = CameraSpec(),
    val fx: List<String> = emptyList(),
    val caption: CaptionSpec? = null,
    /** Transición de entrada: corte | fundido | negro | barrido | zoom | destello */
    val transition: String = "corte",
    /** Papel narrativo (gancho, giro, remate…; ver story/NarrativeDirector.kt). */
    val role: String? = null,
    /** Interpretación de la voz para esta escena (null = la deduce el director de voz). */
    val voice: VoiceCueSpec? = null,
)

@Serializable
data class ActorSpec(
    /** Clave en [NarrativeProject.cast]. */
    val id: String,
    /** Lugar con nombre del decorado (cama, sofa, centro…) o null para usar [x]. */
    val at: String? = null,
    val x: Float? = null,
    /** derecha | izquierda */
    val facing: String = "derecha",
    val action: String = "quieto",
    val expression: String? = null,
    /** Destino x para caminar/correr. */
    val to: Float? = null,
    /** Objeto en la mano (id de [Props]). */
    val hold: String? = null,
    val scale: Float = 1f,
    /** Boca sincronizada con la narración de la escena. */
    val speaking: Boolean = false,
    /** Cambios a lo largo de la escena (at = fracción 0–1 de la escena). */
    val beats: List<Beat> = emptyList(),
)

@Serializable
data class Beat(
    val at: Float,
    val action: String? = null,
    val expression: String? = null,
    val to: Float? = null,
    val facing: String? = null,
    val hold: String? = null,
)

@Serializable
data class PropSpec(
    val id: String,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    /** suelo | pared | frente | pantalla (icono grande en primer plano) */
    val layer: String = "suelo",
    val on: Boolean = true,
    val value: Float = 1f,
    /** aparecer | flotar | latir | girar | caer | null */
    val anim: String? = null,
    /** Momento (fracción de la escena) en que aparece. */
    val appear: Float = 0f,
)

@Serializable
data class CameraSpec(
    /** general | medio | primer_plano | detalle */
    val shot: String = "general",
    /** Actor (id) u objeto ("prop:N") al que mira la cámara. */
    val focus: String? = null,
    /** fijo | acercar | alejar | paneo_izq | paneo_der | subir | bajar | temblor */
    val move: String = "acercar",
    /** Cortes automáticos de plano en escenas largas (ritmo para retención). */
    val auto: Boolean = true,
)

@Serializable
data class CaptionSpec(
    val text: String,
    /** titulo | etiqueta | contador | gancho */
    val style: String = "etiqueta",
    val y: Float = 0.2f,
)

@Serializable
data class SubtitleSpec(
    /** narrativo | medico | ninguno */
    val style: String = "narrativo",
    /** Posición vertical del centro del bloque (fracción de la altura). */
    val y: Float = 0.7f,
)

@Serializable
data class VoiceSpec(
    /** Voz del motor elegido (null = la predeterminada de ese motor y estilo). */
    val name: String? = null,
    val locale: String = "es-US",
    val pitch: Float = 1f,
    val rate: Float = 1f,
    /** Motor: android | gemini | chatterbox | importado. */
    val engine: String = "android",
    /** Estilo de narración (curiosidad, medico, terror, historia, humor); null = automático. */
    val style: String? = null,
    /** Expresividad 0–1 (0,5 = normal); sólo en motores que la admiten. */
    val expressiveness: Float = 0.5f,
)

@Serializable
data class ProjectMeta(
    val generator: String = "manual",
    val notes: List<String> = emptyList(),
    /** Fuentes consultadas (contenido educativo / médico). */
    val sources: List<String> = emptyList(),
    /** Limitaciones informadas por el compilador (recursos sustituidos, etc.). */
    val warnings: List<String> = emptyList(),
)

object NarrativeCatalog {
    val GENRES = listOf("curiosidad", "historia", "hipotetico", "terror", "humor", "educativo")
    val TIMES = listOf("dia", "tarde", "noche")
    val MOODS = listOf("neutral", "calido", "misterio", "terror", "humor", "triste")
    val SHOTS = listOf("general", "medio", "primer_plano", "detalle")
    val MOVES = listOf("fijo", "acercar", "alejar", "paneo_izq", "paneo_der", "subir", "bajar", "temblor")
    val TRANSITIONS = listOf("corte", "fundido", "negro", "barrido", "zoom", "destello")
    val PROP_LAYERS = listOf("suelo", "pared", "frente", "pantalla")
    val PROP_ANIMS = listOf("aparecer", "flotar", "latir", "girar", "caer")
    val CAPTION_STYLES = listOf("titulo", "etiqueta", "contador", "gancho")
    val SUBTITLE_STYLES = listOf("narrativo", "medico", "ninguno")
    val FACING = listOf("derecha", "izquierda")
    val PACES = listOf("lento", "normal", "rapido")

    val json = Json { ignoreUnknownKeys = false; encodeDefaults = false; prettyPrint = true; explicitNulls = false }

    fun parse(text: String): NarrativeProject = json.decodeFromString(NarrativeProject.serializer(), text)
    fun encode(p: NarrativeProject): String = json.encodeToString(NarrativeProject.serializer(), p)

    /** Validación completa con rutas JSON: nada que no exista en el catálogo. */
    fun validate(p: NarrativeProject): List<String> {
        val e = mutableListOf<String>()
        if (p.format != "narrativo") e += "format: debe ser 'narrativo'"
        if (p.genre !in GENRES) e += "genre: '${p.genre}' no existe (${GENRES.joinToString()})"
        if (p.fps !in listOf(24, 25, 30, 60)) e += "fps: ${p.fps} no admitido"
        if (p.scenes.isEmpty()) e += "scenes: el proyecto necesita al menos una escena"
        if (p.subtitles.style !in SUBTITLE_STYLES) e += "subtitles.style: '${p.subtitles.style}' no existe"
        if (p.subtitles.y !in 0.1f..0.9f) e += "subtitles.y: debe estar entre 0.1 y 0.9"
        if (p.voice.rate !in 0.5f..2f) e += "voice.rate: entre 0.5 y 2"
        if (p.voice.pitch !in 0.5f..2f) e += "voice.pitch: entre 0.5 y 2"
        p.story?.let { st ->
            if (com.viralstudio.ai.narrative.story.StoryFormat.of(st.format) == null) e += "story.format: '${st.format}' no existe"
            if (com.viralstudio.ai.narrative.story.HookType.of(st.hook) == null) e += "story.hook: '${st.hook}' no existe"
        }
        p.cast.forEach { (k, v) -> e += CharacterPresets.validate(v, "cast.$k") }
        p.production?.let { e += com.viralstudio.ai.narrative.comp.CompCatalog.validate(it).map { m -> "production.$m" } }
        val ids = HashSet<String>()
        p.scenes.forEachIndexed { i, s ->
            val at = "scenes[$i]"
            if (!ids.add(s.id)) e += "$at.id: '${s.id}' repetido"
            val set = Sets.ALL[s.set]
            if (set == null) e += "$at.set: '${s.set}' no existe (${Sets.ALL.keys.joinToString()})"
            if (s.time !in TIMES) e += "$at.time: '${s.time}' no existe"
            if (s.mood !in MOODS) e += "$at.mood: '${s.mood}' no existe"
            if (s.transition !in TRANSITIONS) e += "$at.transition: '${s.transition}' no existe"
            if (s.duration != null && s.duration !in 0.8f..30f) e += "$at.duration: entre 0.8 y 30 s"
            if (s.narration.isBlank() && s.duration == null) e += "$at: sin narración necesita 'duration'"
            s.role?.let { if (it !in com.viralstudio.ai.narrative.story.Roles.ALL) e += "$at.role: '$it' no existe" }
            s.voice?.let { v ->
                if (v.intent !in com.viralstudio.ai.narrative.story.VoiceIntent.IDS) e += "$at.voice.intent: '${v.intent}' no existe (${com.viralstudio.ai.narrative.story.VoiceIntent.IDS.joinToString()})"
                if (v.intensity !in 0f..1f) e += "$at.voice.intensity: entre 0 y 1"
                if (v.pace !in PACES) e += "$at.voice.pace: '${v.pace}' no existe (${PACES.joinToString()})"
                if (v.pauseBefore !in 0f..3f || v.pauseAfter !in 0f..3f) e += "$at.voice: pausas entre 0 y 3 s"
            }
            if (s.camera.shot !in SHOTS) e += "$at.camera.shot: '${s.camera.shot}' no existe"
            if (s.camera.move !in MOVES) e += "$at.camera.move: '${s.camera.move}' no existe"
            s.camera.focus?.let { f ->
                val ok = s.actors.any { it.id == f } || (f.startsWith("prop:") && f.removePrefix("prop:").toIntOrNull()?.let { it in s.props.indices } == true)
                if (!ok) e += "$at.camera.focus: '$f' no es un actor ni un objeto de la escena"
            }
            s.fx.forEach { if (it !in Fx.ALL) e += "$at.fx: '$it' no existe (${Fx.ALL.keys.joinToString()})" }
            s.caption?.let { if (it.style !in CAPTION_STYLES) e += "$at.caption.style: '${it.style}' no existe" }
            s.actors.forEachIndexed { j, a ->
                val ap = "$at.actors[$j]"
                if (a.id !in p.cast) e += "$ap.id: '${a.id}' no está en cast"
                if (a.at != null && set != null && a.at !in set.spots) e += "$ap.at: '${a.at}' no existe en '${s.set}' (${set.spots.keys.joinToString()})"
                if (a.at == null && a.x == null) e += "$ap: indica 'at' o 'x'"
                if (a.facing !in FACING) e += "$ap.facing: '${a.facing}' no existe"
                if (a.action !in Actions.ALL) e += "$ap.action: '${a.action}' no existe (${Actions.ALL.keys.joinToString()})"
                a.expression?.let { if (it !in Face.EXPRESSIONS) e += "$ap.expression: '$it' no existe (${Face.EXPRESSIONS.keys.joinToString()})" }
                a.hold?.let { if (it !in Props.ALL) e += "$ap.hold: '$it' no existe" }
                if (a.scale !in 0.3f..3f) e += "$ap.scale: entre 0.3 y 3"
                a.beats.forEachIndexed { k, b ->
                    val bp = "$ap.beats[$k]"
                    if (b.at !in 0f..1f) e += "$bp.at: fracción entre 0 y 1"
                    b.action?.let { if (it !in Actions.ALL) e += "$bp.action: '$it' no existe" }
                    b.expression?.let { if (it !in Face.EXPRESSIONS) e += "$bp.expression: '$it' no existe" }
                    b.facing?.let { if (it !in FACING) e += "$bp.facing: '$it' no existe" }
                    b.hold?.let { if (it !in Props.ALL && it != "nada") e += "$bp.hold: '$it' no existe" }
                }
            }
            s.props.forEachIndexed { j, pr ->
                val pp = "$at.props[$j]"
                if (pr.id !in Props.ALL) e += "$pp.id: '${pr.id}' no existe"
                if (pr.layer !in PROP_LAYERS) e += "$pp.layer: '${pr.layer}' no existe"
                pr.anim?.let { if (it !in PROP_ANIMS) e += "$pp.anim: '$it' no existe" }
                if (pr.appear !in 0f..1f) e += "$pp.appear: fracción entre 0 y 1"
            }
        }
        return e
    }
}
