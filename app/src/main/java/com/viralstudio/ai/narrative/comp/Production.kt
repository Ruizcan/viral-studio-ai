package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterSpec
import com.viralstudio.ai.narrative.Face
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Producción audiovisual completa: concepto creativo, guion con actuación, storyboard por planos
 * y composición de cada plano con operaciones gráficas VALIDADAS (nunca código).
 *
 * Una IA (Qwen o Gemini) o un director humano pueden escribir este JSON; la app lo valida
 * contra catálogos cerrados ([CompCatalog]) y lo interpreta con [ProductionRenderer].
 */
@Serializable
data class Production(
    val version: Int = 1,
    val concept: CreativeConcept,
    /** Guion con etiquetas de actuación entre corchetes (ver [ActingScript]). */
    val script: String,
    /** Reparto: id → personaje modular. */
    val cast: Map<String, CharacterSpec>,
    /** Id del protagonista (continuidad entre planos). */
    val protagonist: String? = null,
    val shots: List<Shot>,
    /** Cama musical (ver audio/SoundDesign). */
    val music: String = "documental",
    /** Fracción de la voz a la que vuelve la música tras el silencio previo al remate. */
    val seed: Int = 7,
)

/** Decisiones del director creativo (ver [CreativeDirector]). */
@Serializable
data class CreativeConcept(
    val title: String,
    /** Id de la skill audiovisual (ver [ProductionSkills]). */
    val format: String,
    val genre: String,
    val logline: String = "",
    val humor: String? = null,
    val narrator: String = "",
    val visualStyle: String = "",
    val hook: String = "",
    val closing: String = "",
)

/** Plano del storyboard. Su narración es el fragmento EXACTO del guion desde [anchor] hasta el plano siguiente. */
@Serializable
data class Shot(
    val id: String,
    /** Frase con que empieza el plano en el guion hablado (≥ 2 palabras, o única). */
    val anchor: String,
    /** Si la frase aparece varias veces: cuál (1 = la primera). */
    val occurrence: Int? = null,
    val intent: String,
    val setting: String,
    val characters: List<String> = emptyList(),
    val objects: List<String> = emptyList(),
    val action: String,
    val secondary: List<String> = emptyList(),
    /** Tipo de plano principal (ver [CameraType]). */
    val camera: String,
    val cameraMove: String = "fijo",
    val startState: String = "",
    val endState: String = "",
    val vfx: List<String> = emptyList(),
    /** Texto adicional en pantalla (etiqueta del plano). */
    val label: String? = null,
    val sfx: List<SfxCue> = emptyList(),
    /** Ambiente sonoro del lugar (ver SoundDesign.AMBIENCES). */
    val ambience: String? = null,
    /** Estimación previa; la duración real la decide el audio. */
    val estSeconds: Float? = null,
    /** Composición. Vacía en un borrador: [ShotComposer] la construye con operaciones validadas. */
    val comp: ShotComp = ShotComp(""),
    /** Momento clave dentro del plano (cambio de cámara/acción en una frase concreta). */
    val beat: Beat? = null,
)

/** Momento clave de un plano: en la frase [word] cambia la cámara, la acción o aparece un texto. */
@Serializable
data class Beat(val word: String, val camera: String? = null, val action: String? = null, val text: String? = null)

/** Efecto sonoro anclado a una palabra/frase del plano ([word]) o a una fracción del plano ([at]). */
@Serializable
data class SfxCue(val id: String, val word: String? = null, val at: Float? = null, val gain: Float = 0.5f)

/** Composición de un plano. */
@Serializable
data class ShotComp(
    /** Escenario (ver [Stages]). */
    val stage: String,
    /** dia | tarde | noche */
    val time: String = "dia",
    val mood: String = "neutral",
    val elements: List<Element> = emptyList(),
    /** Cámara: cada clave abre un tramo (corte o transición) con su tipo de plano. */
    val camera: List<CamKey> = listOf(CamKey()),
    val overlays: List<Overlay> = emptyList(),
    /** Cambios de iluminación a lo largo del plano. */
    val light: List<LightKey> = emptyList(),
    /** Velocidad del paisaje / fondo independiente (ventanas del bus, nubes…), unidades/s. */
    val scroll: Float = 0f,
    /** Transición de entrada: corte | fundido | negro | barrido | zoom | destello */
    val transition: String = "corte",
)

/**
 * Elemento de la composición. kinds: actor | crowd | prop | bubble | text.
 * Las animaciones se escriben como claves ([keys]) en fracción del plano o ancladas a una
 * palabra de la narración (sincronía con la voz real).
 */
@Serializable
data class Element(
    val id: String,
    val kind: String,
    /** actor/crowd: id del reparto o preset; prop: id de objeto. */
    val ref: String? = null,
    val x: Float = 0f,
    val y: Float = 0f,
    /** Profundidad para paralaje (1 = plano del actor; < 1 fondo; > 1 primer término). */
    val z: Float = 1f,
    val scale: Float = 1f,
    val rot: Float = 0f,
    val alpha: Float = 1f,
    /** derecha | izquierda | camara (personaje de frente) */
    val facing: String = "derecha",
    /** Acción animada del catálogo de acciones. */
    val action: String? = null,
    /** Pose estática del catálogo [Poses]. */
    val pose: String? = null,
    val expression: String? = null,
    /** Objeto en la mano. */
    val hold: String? = null,
    /** Objetos llevados puestos (reloj_pulsera). */
    val wear: List<String> = emptyList(),
    /** Altura de la superficie donde se sienta (0 = de pie en el suelo). */
    val seat: Float = 0f,
    /** Luz de pantalla en la cara (0–1). */
    val glow: Float = 0f,
    /** crowd: número de personas, separación y presets a alternar. */
    val count: Int = 1,
    val spacing: Float = 240f,
    val variety: List<String> = emptyList(),
    /** bubble/text: elemento al que se ancla (su cabeza). */
    val parent: String? = null,
    val text: String? = null,
    /** prop: valor auxiliar (hora del reloj, número de caja…) y encendido. */
    val value: Float = 1f,
    val on: Boolean = true,
    /** Aparece y desaparece (fracción del plano o palabra). */
    val appear: Float = 0f,
    val appearWord: String? = null,
    val vanish: Float = 1f,
    val keys: List<Key> = emptyList(),
)

/** Clave de animación: sólo propiedades conocidas ([CompCatalog.JOINTS], [CompCatalog.FACE]). */
@Serializable
data class Key(
    val at: Float = 0f,
    /** Alternativa a [at]: palabra/frase de la narración del plano. */
    val word: String? = null,
    /** Desfase en segundos respecto de [at]/[word]. */
    val delay: Float = 0f,
    /** lineal | suave | entrada | salida | rebote */
    val ease: String = "suave",
    /** Duración de la transición hacia esta clave (s). */
    val blend: Float = 0.35f,
    val x: Float? = null,
    val y: Float? = null,
    val scale: Float? = null,
    val rot: Float? = null,
    val alpha: Float? = null,
    val action: String? = null,
    val pose: String? = null,
    val expression: String? = null,
    val facing: String? = null,
    val hold: String? = null,
    val glow: Float? = null,
    /** Articulaciones (grados) y mirada: ver [CompCatalog.JOINTS]. */
    val joints: Map<String, Float> = emptyMap(),
    /** Rasgos faciales: ver [CompCatalog.FACE]. */
    val face: Map<String, Float> = emptyMap(),
)

/** Clave de cámara. */
@Serializable
data class CamKey(
    val at: Float = 0f,
    val word: String? = null,
    val delay: Float = 0f,
    /** Tipo de plano (ver [CameraType]). */
    val type: String = "general",
    /** Elemento al que se encuadra (id) o null = centro del escenario. */
    val target: String? = null,
    /** Punto del elemento: cabeza | cuerpo | mano | pies */
    val part: String = "cabeza",
    /** fijo | acercar | alejar | paneo_izq | paneo_der | subir | bajar | seguir */
    val move: String = "fijo",
    /** Zoom explícito (si no, el del tipo de plano). */
    val zoom: Float? = null,
    val dx: Float = 0f,
    val dy: Float = 0f,
    /** false = la cámara viaja desde el encuadre anterior en lugar de cortar. */
    val cut: Boolean = true,
    /** Duración del viaje cuando cut = false (s). */
    val travel: Float = 1.2f,
    /** Cámara lenta del tramo (0.2–1): ralentiza la animación, nunca la voz. */
    val slow: Float = 1f,
)

@Serializable
data class Overlay(
    /** label | rec | timer | letterbox | glint | notif | lens | flash | vignette | title | card */
    val kind: String,
    val text: String? = null,
    val at: Float = 0f,
    val word: String? = null,
    val until: Float = 1f,
    val target: String? = null,
    val part: String = "cabeza",
    /** lens: elemento que se ve ampliado dentro de la lupa. */
    val focus: String? = null,
    /** Posición en pantalla (fracciones) cuando no hay target. */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val value: Float = 0f,
    val to: Float? = null,
    val size: Float = 1f,
)

@Serializable
data class LightKey(val at: Float = 0f, val word: String? = null, val tint: String = "#ffffff", val exposure: Float = 1f)

/** Tipos de plano con intención narrativa (no un simple zoom sobre la misma imagen). */
enum class CameraType(val id: String, val label: String, val zoom: Float, val purpose: String) {
    GENERAL("general", "plano general", 1f, "situar: dónde estamos y quién está"),
    MEDIO("medio", "plano medio", 1.8f, "acción y gesto del personaje"),
    PRIMER_PLANO("primer_plano", "primer plano", 2.8f, "emoción: la cara cuenta el chiste"),
    DETALLE("detalle", "plano detalle", 5f, "el objeto que importa"),
    SUBJETIVA("subjetiva", "cámara subjetiva", 1.5f, "ver lo que ve el personaje"),
    ESCONDIDA("escondida", "cámara escondida", 1.25f, "observar sin ser visto: follaje en primer término y cámara en mano"),
    CENITAL("cenital", "vista cenital", 1f, "desde arriba: aislamiento, rutina"),
    LENTA("lenta", "cámara lenta", 1.9f, "solemnidad exagerada de un gesto"),
    SEGUIMIENTO("seguimiento", "seguimiento", 1.6f, "acompañar el recorrido de la mirada o del personaje"),
    REVELACION("revelacion", "revelación progresiva", 2.4f, "empezar cerca y abrir para revelar el contexto"),
    COMPARACION("comparacion", "comparación visual", 1.15f, "dos cosas en el mismo cuadro para contrastarlas"),
    ;
    companion object {
        fun of(id: String?) = values().firstOrNull { it.id == id }
        val IDS = values().map { it.id }
    }
}

/** Poses estáticas reutilizables (articulaciones en grados; ver Pose). */
object Poses {
    val ALL: Map<String, Map<String, Float>> = linkedMapOf(
        "de_pie" to mapOf(),
        "brazos_cruzados" to mapOf("shoulderF" to 40f, "elbowF" to 120f, "shoulderB" to 35f, "elbowB" to 125f),
        "manos_atras" to mapOf("shoulderF" to -22f, "elbowF" to -30f, "shoulderB" to -24f, "elbowB" to -28f),
        "mirar_reloj" to mapOf("shoulderF" to 78f, "elbowF" to 92f, "headTilt" to 10f, "gazeY" to 0.35f, "gazeX" to 0.75f),
        "levantar_brazo" to mapOf("shoulderF" to 150f, "elbowF" to 10f),
        "mirar_arriba" to mapOf("headTilt" to -16f, "gazeY" to -0.9f),
        "mirar_abajo" to mapOf("headTilt" to 18f, "gazeY" to 0.9f),
        "agacharse" to mapOf("lean" to 22f, "hipF" to 40f, "kneeF" to -70f, "hipB" to 30f, "kneeB" to -60f, "rootY" to 80f),
        "observar_lupa" to mapOf("lean" to 14f, "shoulderF" to 72f, "elbowF" to 40f, "headTilt" to 8f, "gazeX" to 0.9f),
        "senalar" to mapOf("shoulderF" to 88f, "elbowF" to 4f),
        "manos_bolsillos" to mapOf("shoulderF" to -6f, "elbowF" to -18f, "shoulderB" to -6f, "elbowB" to -18f),
    )
}

object CompCatalog {
    val KINDS = listOf("actor", "crowd", "prop", "bubble", "text")
    val FACING = listOf("derecha", "izquierda", "camara")
    val EASES = listOf("lineal", "suave", "entrada", "salida", "rebote")
    val MOVES = listOf("fijo", "acercar", "alejar", "paneo_izq", "paneo_der", "subir", "bajar", "seguir")
    val PARTS = listOf("cabeza", "cuerpo", "mano", "pies")
    val OVERLAYS = listOf("label", "rec", "timer", "letterbox", "glint", "notif", "lens", "flash", "vignette", "title", "card")
    val TRANSITIONS = listOf("corte", "fundido", "negro", "barrido", "zoom", "destello")
    val JOINTS = listOf("rootX", "rootY", "bodyRot", "lean", "headTilt", "headTurn", "shoulderB", "elbowB", "shoulderF", "elbowF",
        "hipB", "kneeB", "hipF", "kneeF", "gazeX", "gazeY")
    val FACE = listOf("gazeX", "gazeY", "eyeOpen", "pupil", "browAngle", "browRaise", "smile", "mouthOpen", "mouthWide", "blush", "sweat")
    val WEAR = listOf("reloj_pulsera")

    val json = Json { ignoreUnknownKeys = false; encodeDefaults = false; prettyPrint = true; explicitNulls = false }
    fun parse(text: String): Production = json.decodeFromString(Production.serializer(), text)
    fun encode(p: Production): String = json.encodeToString(Production.serializer(), p)

    fun propExists(id: String) = id in CompProps.ALL || id in com.viralstudio.ai.narrative.Props.ALL

    /** Validación estructural con rutas JSON (la evaluación CREATIVA está en [CreativeCritic]). */
    fun validate(p: Production): List<String> {
        val e = ArrayList<String>()
        val script = ActingScript.parse(p.script)
        if (script.lines.isEmpty()) e += "script: el guion no tiene texto que narrar"
        script.unknownTags.forEach { e += "script: etiqueta de actuación desconocida «$it» (${ActingTag.IDS.joinToString()})" }
        if (ProductionSkills.of(p.concept.format) == null) e += "concept.format: '${p.concept.format}' no existe (${ProductionSkills.ALL.joinToString { it.id }})"
        p.cast.forEach { (k, v) -> e += com.viralstudio.ai.narrative.CharacterPresets.validate(v, "cast.$k") }
        p.protagonist?.let { if (it !in p.cast) e += "protagonist: '$it' no está en cast" }
        if (p.shots.isEmpty()) e += "shots: hace falta al menos un plano"
        e += Anchors.resolveErrors(p, script)
        val ids = HashSet<String>()
        p.shots.forEachIndexed { i, s ->
            val at = "shots[$i]"
            if (!ids.add(s.id)) e += "$at.id: '${s.id}' repetido"
            if (CameraType.of(s.camera) == null) e += "$at.camera: '${s.camera}' no existe (${CameraType.IDS.joinToString()})"
            s.ambience?.let { if (it !in SoundCatalog.AMBIENCES) e += "$at.ambience: '$it' no existe (${SoundCatalog.AMBIENCES.joinToString()})" }
            s.sfx.forEachIndexed { k, c -> if (c.id !in SoundCatalog.SFX) e += "$at.sfx[$k].id: '${c.id}' no existe (${SoundCatalog.SFX.joinToString()})" }
            e += validateComp(s.comp, "$at.comp", p)
        }
        if (p.music !in SoundCatalog.MUSIC) e += "music: '${p.music}' no existe (${SoundCatalog.MUSIC.joinToString()})"
        return e
    }

    private fun validateComp(c: ShotComp, at: String, p: Production): List<String> {
        val e = ArrayList<String>()
        if (Stages.of(c.stage) == null) e += "$at.stage: '${c.stage}' no existe (${Stages.IDS.joinToString()})"
        if (c.time !in listOf("dia", "tarde", "noche")) e += "$at.time: '${c.time}' no existe"
        if (c.transition !in TRANSITIONS) e += "$at.transition: '${c.transition}' no existe"
        val names = HashSet<String>()
        c.elements.forEachIndexed { j, el ->
            val ep = "$at.elements[$j]"
            if (!names.add(el.id)) e += "$ep.id: '${el.id}' repetido"
            if (el.kind !in KINDS) e += "$ep.kind: '${el.kind}' no existe (${KINDS.joinToString()})"
            if (el.facing !in FACING) e += "$ep.facing: '${el.facing}' no existe"
            when (el.kind) {
                "actor" -> if (el.ref == null || (el.ref !in p.cast && el.ref !in com.viralstudio.ai.narrative.CharacterPresets.ALL)) e += "$ep.ref: '${el.ref}' no es del reparto ni un preset"
                "crowd" -> {
                    if (el.count !in 1..14) e += "$ep.count: entre 1 y 14"
                    (el.variety + listOfNotNull(el.ref)).forEach { v -> if (v !in p.cast && v !in com.viralstudio.ai.narrative.CharacterPresets.ALL) e += "$ep.variety: '$v' no es del reparto ni un preset" }
                }
                "prop" -> if (el.ref == null || !propExists(el.ref)) e += "$ep.ref: objeto '${el.ref}' no existe"
                "bubble", "text" -> if (el.parent != null && c.elements.none { it.id == el.parent }) e += "$ep.parent: '${el.parent}' no está en el plano"
            }
            el.action?.let { if (it !in Actions.ALL) e += "$ep.action: '$it' no existe (${Actions.ALL.keys.joinToString()})" }
            el.pose?.let { if (it !in Poses.ALL) e += "$ep.pose: '$it' no existe (${Poses.ALL.keys.joinToString()})" }
            el.expression?.let { if (it !in Face.EXPRESSIONS) e += "$ep.expression: '$it' no existe" }
            el.hold?.let { if (!propExists(it)) e += "$ep.hold: '$it' no existe" }
            el.wear.forEach { if (it !in WEAR) e += "$ep.wear: '$it' no existe (${WEAR.joinToString()})" }
            if (el.scale !in 0.1f..8f) e += "$ep.scale: entre 0.1 y 8"
            if (el.z !in 0.05f..3f) e += "$ep.z: entre 0.05 y 3"
            el.keys.forEachIndexed { k, key ->
                val kp = "$ep.keys[$k]"
                if (key.at !in 0f..1f) e += "$kp.at: fracción entre 0 y 1"
                if (key.ease !in EASES) e += "$kp.ease: '${key.ease}' no existe"
                key.action?.let { if (it !in Actions.ALL) e += "$kp.action: '$it' no existe" }
                key.pose?.let { if (it !in Poses.ALL) e += "$kp.pose: '$it' no existe" }
                key.expression?.let { if (it !in Face.EXPRESSIONS) e += "$kp.expression: '$it' no existe" }
                key.facing?.let { if (it !in FACING) e += "$kp.facing: '$it' no existe" }
                key.hold?.let { if (it != "nada" && !propExists(it)) e += "$kp.hold: '$it' no existe" }
                key.joints.keys.forEach { if (it !in JOINTS) e += "$kp.joints: '$it' no existe (${JOINTS.joinToString()})" }
                key.face.keys.forEach { if (it !in FACE) e += "$kp.face: '$it' no existe (${FACE.joinToString()})" }
            }
        }
        c.camera.forEachIndexed { k, ck ->
            val cp = "$at.camera[$k]"
            if (CameraType.of(ck.type) == null) e += "$cp.type: '${ck.type}' no existe"
            if (ck.move !in MOVES) e += "$cp.move: '${ck.move}' no existe"
            if (ck.part !in PARTS) e += "$cp.part: '${ck.part}' no existe"
            if (ck.at !in 0f..1f) e += "$cp.at: fracción entre 0 y 1"
            if (ck.slow !in 0.15f..1f) e += "$cp.slow: entre 0.15 y 1"
            ck.target?.let { t -> if (c.elements.none { it.id == t }) e += "$cp.target: '$t' no está en el plano" }
        }
        c.overlays.forEachIndexed { k, o ->
            val op = "$at.overlays[$k]"
            if (o.kind !in OVERLAYS) e += "$op.kind: '${o.kind}' no existe (${OVERLAYS.joinToString()})"
            o.target?.let { t -> if (c.elements.none { it.id == t }) e += "$op.target: '$t' no está en el plano" }
            o.focus?.let { t -> if (c.elements.none { it.id == t }) e += "$op.focus: '$t' no está en el plano" }
        }
        return e
    }
}
