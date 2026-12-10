package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.Actions
import java.text.Normalizer

/**
 * Convierte un storyboard (lo que la IA sabe escribir: lugar, personajes, objetos, acción,
 * tipo de plano, momento clave) en una composición concreta, combinando SÓLO operaciones
 * validadas del motor: escenarios de [Stages], acciones de [Actions], objetos de [CompProps],
 * cámaras de [CameraType] y capas de [CompCatalog.OVERLAYS]. Nunca ejecuta código de la IA.
 *
 * Lo que no puede representar NO se inventa: se anota en [Composed.notes] y el
 * [CreativeCritic] lo trata como un fallo del proyecto.
 */
object ShotComposer {
    class Composed(val production: Production, val notes: List<String>)

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    /** Palabras de un lugar → escenario (la primera coincidencia gana; lo más específico primero). */
    private val STAGE_WORDS = listOf(
        "autobus" to "bus_interior", "bus" to "bus_interior", "metro" to "bus_interior", "tren" to "bus_interior", "camion" to "bus_interior",
        "fila" to "banco_fila", "cola del" to "banco_fila", "ventanilla" to "banco_fila", "caja del banco" to "banco_fila", "banco (entidad)" to "banco_fila",
        "techo" to "dormitorio_cenital", "desde arriba" to "dormitorio_cenital",
        "arbusto" to "parque_arbustos", "escondid" to "parque_arbustos",
        "dormitorio" to "dormitorio", "habitacion" to "dormitorio", "cuarto" to "dormitorio", "cama" to "dormitorio",
        "cocina" to "cocina", "sala" to "sala", "salon" to "sala", "sofa" to "sala", "living" to "sala", "oficina" to "sala",
        "hospital" to "hospital", "clinica" to "hospital", "consultorio" to "hospital",
        "laboratorio" to "estudio", "estudio" to "estudio", "plato" to "estudio",
        "aula" to "aula", "escuela" to "aula", "colegio" to "aula", "clase" to "aula", "universidad" to "aula",
        "pasillo" to "pasillo", "corredor" to "pasillo",
        "bosque" to "bosque", "selva" to "bosque", "montana" to "bosque", "campamento" to "bosque",
        "parque" to "parque", "jardin" to "parque", "plaza" to "parque",
        "fachada" to "casa_exterior", "casa" to "casa_exterior", "puerta" to "casa_exterior",
        "ciudad" to "ciudad", "edificio" to "ciudad", "rascacielos" to "ciudad",
        "calle" to "calle", "acera" to "calle", "esquina" to "calle", "avenida" to "calle",
        "espacio" to "espacio", "planeta" to "espacio", "luna" to "espacio", "orbita" to "espacio",
    )

    fun stageFor(setting: String): String? {
        val raw = setting.trim()
        if (Stages.of(raw) != null) return raw
        val n = norm(raw).replace('_', ' ')
        return STAGE_WORDS.firstOrNull { (w, _) -> w in n }?.second
    }

    private val ACTION_WORDS = listOf(
        "telefono" to "usar_telefono", "celular" to "usar_telefono", "movil" to "usar_telefono", "pantalla" to "usar_telefono",
        "duerme" to "dormir", "dormid" to "dormir", "ronca" to "dormir", "despierta" to "despertar",
        "bosteza" to "bostezar", "agotad" to "agotado", "cansad" to "agotado",
        "acostad" to "acostarse", "tumbad" to "acostarse", "acuesta" to "acostarse",
        "sentad" to "sentarse", "se sienta" to "sentarse",
        "corre" to "correr", "huye" to "correr", "camina" to "caminar", "avanza" to "caminar", "pasea" to "caminar",
        "llora" to "llorar", "asust" to "miedo", "miedo" to "miedo", "tiembla" to "miedo", "aterr" to "miedo",
        "sorprend" to "sorpresa", "asombr" to "sorpresa", "boquiabiert" to "sorpresa",
        "sonrie" to "feliz", "feliz" to "feliz", "celebra" to "feliz", "rie" to "feliz",
        "piensa" to "pensar", "pensand" to "pensar", "duda" to "pensar",
        "saluda" to "saludar", "señala" to "senalar", "senala" to "senalar", "apunta" to "senalar",
        "escribe" to "escribir", "anota" to "escribir", "bebe" to "beber", "toma cafe" to "beber",
        "sostiene" to "sostener", "levanta" to "sostener", "muestra" to "sostener", "enciende" to "sostener", "agarra" to "sostener", "toma " to "sostener", "abre " to "sostener",
        "habla" to "hablar", "pregunta" to "hablar", "dice" to "hablar", "explica" to "hablar", "grita" to "hablar",
        "mira" to "mirar", "observa" to "mirar", "contempla" to "mirar",
        "quiet" to "quieto", "espera" to "quieto", "nada" to "quieto",
    )

    fun actionFor(text: String?): String {
        val t = text?.trim().orEmpty()
        if (t in Actions.ALL) return t
        val n = " " + norm(t).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ") + " "
        return ACTION_WORDS.firstOrNull { (w, _) -> Regex("\\b" + Regex.escape(w)).findAll(n).any { m -> !negatedAt(n, m.range.first) } }?.second ?: "quieto"
    }

    private val PROP_WORDS = listOf(
        "reloj analogico" to "reloj_analogico", "reloj de pared" to "reloj_analogico", "reloj" to "reloj_pulsera",
        "lupa" to "lupa_mano", "binocular" to "binoculares", "prismatic" to "binoculares", "portapapeles" to "portapapeles", "carpeta" to "portapapeles",
        "telefono" to "telefono", "celular" to "telefono", "movil" to "telefono",
        "laptop" to "laptop", "computadora" to "laptop", "ordenador" to "laptop", "portatil" to "laptop",
        "cafe" to "cafe", "taza" to "cafe", "vela" to "vela", "caja" to "caja", "paquete" to "caja",
        "auto" to "auto", "carro" to "auto", "coche" to "auto", "ambulancia" to "ambulancia",
        "arbusto" to "arbusto_grande", "arbol" to "arbol", "roca" to "roca", "piedra" to "roca", "luna" to "luna",
        "paloma" to "paloma", "pajaro" to "pajaro", "ave" to "pajaro", "maceta" to "maceta_alta", "planta" to "maceta_alta",
        "huella" to "huella", "calendario" to "calendario", "cama" to "cama", "mesa" to "mesa", "lampara" to "lampara",
        "banco" to "banco", "suero" to "suero", "cerebro" to "icono_cerebro", "interrogacion" to "interrogacion",
    )

    fun propFor(name: String): String? {
        val t = name.trim()
        if (CompCatalog.propExists(t)) return t
        val n = norm(t)
        return PROP_WORDS.firstOrNull { (w, _) -> w in n }?.second?.takeIf { CompCatalog.propExists(it) }
    }

    /** Lo que cada escenario ya dibuja (un objeto pedido que forma parte del decorado existe). */
    private val STAGE_CONTENTS = mapOf(
        "bus_interior" to listOf("asiento", "barra", "ventana", "paisaje", "pasajero", "agarradera", "pasamanos"),
        "banco_fila" to listOf("poste", "cinta", "ventanilla", "pantalla", "turno", "caja", "cartel", "planta", "fila"),
        "dormitorio_cenital" to listOf("cama", "almohada", "manta", "cobija", "mesita", "mesa de noche", "zapatilla", "pantufla", "alfombra", "techo", "telefono"),
        "dormitorio" to listOf("cama", "almohada", "lampara", "ventana", "mesita"),
        "parque" to listOf("banco", "arbol", "camino", "sendero", "nube", "sol", "flor", "cesped", "pasto"),
        "parque_arbustos" to listOf("banco", "arbol", "arbusto", "camino", "sendero", "nube", "sol", "flor", "cesped", "pasto"),
        "cocina" to listOf("mesa", "nevera", "refrigerador", "estufa", "olla", "ventana"),
        "sala" to listOf("sofa", "lampara", "ventana", "cuadro", "televisor", "mesa"),
        "hospital" to listOf("cama", "suero", "monitor", "camilla"),
        "aula" to listOf("pizarra", "pupitre", "mesa", "escritorio"),
        "calle" to listOf("farola", "acera", "edificio", "semaforo"),
        "ciudad" to listOf("edificio", "farola", "ventana"),
        "bosque" to listOf("arbol", "roca", "camino", "hoja"),
        "espacio" to listOf("estrella", "planeta", "luna"),
    )

    fun stageHas(stage: String, obj: String): Boolean {
        val n = norm(obj)
        return STAGE_CONTENTS[stage].orEmpty().any { it in n } || norm(Stages.label(stage)).let { l -> n.split(' ').any { w -> w.length > 3 && w in l } }
    }

    /** Cosas que el motor NO sabe dibujar todavía: si la narración las necesita, se informa. */
    val UNDRAWABLE = listOf("gato", "gata", "perro", "perra", "mascota", "caballo", "vaca", "cerdo", "dragon", "dinosaurio", "tiburon", "pez ", "peces",
        "hormiga", "mosquito", "insecto", "abeja", "arana", "serpiente", "raton", "avion", "barco", "cohete", "robot", "extraterrestre", "alien", "monstruo",
        "fantasma", "zombi", "sombra", "espejo", "bicicleta", "moto ", "pizza", "hamburguesa", "television", "televisor", "refrigerador", "nevera", "microondas")

    /** ¿La palabra en [i] va negada («sin X», «ni X», «no … X» cercano)? */
    fun negatedAt(n: String, i: Int): Boolean {
        val before = n.substring(maxOf(0, i - 14), i)
        return before.endsWith("sin ") || before.endsWith("ni ") || Regex("\\bno (\\w+ ){0,1}$").containsMatchIn(before)
    }

    /** Objetos que la narración NIEGA («sin teléfono»): mostrarlos en el protagonista contradice el guion. */
    fun negatedProps(narration: String): List<String> {
        val n = " " + norm(narration).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ") + " "
        return PROP_WORDS.filter { (w, _) -> Regex("\\b" + Regex.escape(w)).findAll(n).any { negatedAt(n, it.range.first) } }.map { it.second }.distinct()
    }

    /** Personas que la narración nombra → preset con el que se dibujan. */
    val ROLE_WORDS = listOf("cientific" to "doctora", "investigador" to "doctor", "medic" to "doctor", "doctor" to "doctor", "enfermer" to "doctora",
        "abuela" to "abuela", "abuelo" to "abuelo", "nino" to "nino", "nina" to "nina", "paciente" to "paciente")

    fun roles(narration: String): List<Pair<String, String>> {
        val n = " " + norm(narration) + " "
        return ROLE_WORDS.filter { (w, _) -> " $w" in n }.distinctBy { it.second }
    }

    /** Entidades que la narración menciona (sin contar «sin X» / «no … X»): drawable → id, o null si no se puede dibujar. */
    fun mentions(narration: String): List<Pair<String, String?>> {
        val n = " " + norm(narration).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ") + " "
        val out = ArrayList<Pair<String, String?>>()
        fun negated(i: Int) = n.substring(maxOf(0, i - 5), i).let { it.endsWith("sin ") || it.endsWith("ni ") }
        for (w in UNDRAWABLE) { val i = n.indexOf(" " + w.trim()); if (i >= 0 && !negated(i + 1)) out += w.trim() to null }
        for ((w, id) in PROP_WORDS) {
            if (w in setOf("banco", "ave", "caja", "luna", "planta", "cama", "mesa", "puerta")) continue
            val i = n.indexOf(" $w"); if (i >= 0 && !negated(i + 1) && out.none { it.second == id }) out += w to id
        }
        if (" planta " in n || " plantas " in n) out += "planta" to "maceta_alta"
        return out
    }

    private val HOLDABLE = setOf("telefono", "cafe", "lupa_mano", "portapapeles", "binoculares", "laptop", "vela", "caja")

    fun ambienceFor(stage: String, time: String): String? = when {
        time == "noche" && stage !in setOf("bus_interior", "banco_fila") && stage !in INTERIORS -> "noche"
        stage == "bus_interior" -> "bus"
        stage == "banco_fila" -> "banco"
        stage.startsWith("parque") -> "parque"
        stage.startsWith("dormitorio") -> "dormitorio"
        stage == "bosque" -> "bosque"
        stage in setOf("calle", "ciudad", "casa_exterior") -> "ciudad"
        stage == "estudio" -> "laboratorio"
        stage in INTERIORS -> "interior"
        else -> null
    }
    private val INTERIORS = setOf("sala", "cocina", "hospital", "aula", "pasillo", "dormitorio", "dormitorio_cenital", "estudio")

    fun compose(p: Production): Composed {
        val notes = ArrayList<String>()
        var prevStage: String? = null
        val shots = p.shots.mapIndexed { i, s ->
            val done = s.comp.stage.isNotEmpty() && s.comp.elements.isNotEmpty()
            val shot = if (done) s else s.copy(comp = build(p, i, s, prevStage, notes), ambience = s.ambience)
            val withAmb = if (shot.ambience == null) shot.copy(ambience = ambienceFor(shot.comp.stage, shot.comp.time)) else shot
            prevStage = withAmb.comp.stage
            withAmb
        }
        return Composed(p.copy(shots = shots), notes)
    }

    private fun build(p: Production, i: Int, s: Shot, prevStage: String?, notes: MutableList<String>): ShotComp {
        val stage0 = s.comp.stage.takeIf { Stages.of(it) != null } ?: stageFor(s.setting) ?: run {
            notes += "Plano «${s.id}»: no hay escenario para «${s.setting}»; se usa el estudio neutro."
            "estudio"
        }
        // dormir exige una cama: fuera del dormitorio/hospital el personaje flotaría en el suelo
        val stage = if (actionFor(s.action) in setOf("dormir", "acostarse") && stage0 !in setOf("dormitorio", "dormitorio_cenital", "hospital")) "dormitorio" else stage0
        val def = Stages.of(stage)!!
        val time = norm(s.setting + " " + s.startState).let { n -> when { "noche" in n || "madrugada" in n -> "noche"; "atardecer" in n || "tarde" in n -> "tarde"; else -> "dia" } }
        val hero: String = p.protagonist ?: s.characters.firstOrNull() ?: ""
        val people = (listOf(hero).filter { it in s.characters || s.characters.isEmpty() } + s.characters.filter { it != hero }).distinct()
        s.characters.filter { it !in p.cast }.forEach { notes += "Plano «${s.id}»: el personaje «$it» no está en el reparto." }
        val action = actionFor(s.action)
        val secondaryText = norm(s.secondary.joinToString(" "))
        val othersOnPhone = listOf("telefono", "celular", "movil", "pantalla").any { it in secondaryText }
        // objetos: puestos, sostenidos o en escena; los que no existen se informan
        val props = s.objects.mapNotNull { o -> propFor(o).also { if (it == null && !stageHas(stage, o)) notes += "Plano «${s.id}»: el objeto «$o» no existe en el catálogo." } }.distinct()
        val wear = if ("reloj_pulsera" in props) listOf("reloj_pulsera") else emptyList()
        // sólo se sostiene lo que la acción pide sostener («te espera un café» lo deja sobre la mesa)
        val holding = action in setOf("sostener", "usar_telefono", "beber", "escribir")
        val hold = props.firstOrNull { it in HOLDABLE && holding && (it != "telefono" || action == "usar_telefono") }
            ?: if (action == "usar_telefono") "telefono" else null
        val placed = props.filter { it != hold && it != "reloj_pulsera" && !(it == "telefono" && othersOnPhone) && !(it == "banco" && stage.startsWith("parque")) && !(it == "cama" && stage.startsWith("dormitorio")) }
        val seatSpot = def.spots.entries.firstOrNull { (k, _) -> listOf("banco", "asiento", "silla", "sofa", "cama").any { k.startsWith(it) } }
        val sits = action == "sentarse" || "sentad" in norm(s.action) || stage == "bus_interior"
        val els = ArrayList<Element>()
        people.forEachIndexed { k, id ->
            if (id !in p.cast) return@forEachIndexed
            if (k == 0 && id == hero) {
                val seat = if (sits) (seatSpot?.value?.second ?: if (stage == "bus_interior") 190f else 0f) else 0f
                val x = if (sits && seatSpot != null) seatSpot.value.first else 0f
                els += Element(id = id, kind = "actor", ref = id, x = x, z = 1f, action = if (sits || action == "sentarse") "quieto" else action,
                    hold = hold, wear = wear, seat = seat, glow = if (hold == "telefono") 0.6f else 0f,
                    facing = if (s.camera in setOf("primer_plano", "subjetiva") || "camara" in norm(s.action)) "camara" else "derecha",
                    keys = s.beat?.action?.let { a -> listOf(Key(word = s.beat.word, action = actionFor(a), blend = 0.4f)) } ?: emptyList())
            } else {
                val slot = k - (if (people.first() == hero) 1 else 0)
                val near = s.camera in setOf("medio", "lenta", "primer_plano", "detalle", "comparacion")
                val x = (if (near) listOf(330f, -330f, 600f, -600f) else listOf(-380f, 380f, -720f, 720f, -1000f, 1000f)).getOrElse(slot) { 0f }
                els += Element(id = id, kind = "actor", ref = id, x = x, z = 0.95f - slot * 0.02f, scale = 1f,
                    facing = if (x < 0) "derecha" else "izquierda",
                    action = if (othersOnPhone) "usar_telefono" else "mirar", hold = if (othersOnPhone) "telefono" else null, glow = if (othersOnPhone) 0.6f else 0f)
            }
        }
        placed.forEachIndexed { k, id ->
            val side = if (k % 2 == 0) 1 else -1
            val sky = id in setOf("pajaro", "luna")
            els += Element(id = "obj_$id", kind = "prop", ref = id, x = side * (250f + 230f * (k / 2)), y = if (sky) -1100f else 0f, z = if (sky) 0.5f else 1.02f)
        }
        val type = (CameraType.of(s.camera)?.id ?: run { notes += "Plano «${s.id}»: tipo de plano «${s.camera}» desconocido; se usa plano medio."; "medio" })
            .let { t -> if (t == "detalle" && wear.isEmpty() && hold == null && placed.isEmpty()) "primer_plano" else t }
        fun part(t: String) = when (t) { "detalle" -> if (wear.isNotEmpty() || hold != null) "mano" else "cabeza"; "primer_plano", "revelacion" -> "cabeza"; else -> "cuerpo" }
        val cams = ArrayList<CamKey>()
        cams += CamKey(type = type, target = hero.takeIf { it in people }, part = part(type),
            move = s.cameraMove.takeIf { it in CompCatalog.MOVES } ?: "fijo", slow = if (type == "lenta") 0.45f else 1f)
        s.beat?.camera?.let { c -> CameraType.of(c)?.id }?.let { t ->
            cams += CamKey(word = s.beat.word, type = t, target = hero.takeIf { it in people }, part = part(t), slow = if (t == "lenta") 0.45f else 1f)
        }
        val ov = ArrayList<Overlay>()
        if (type == "escondida") ov += Overlay("rec")
        if (type == "lenta" || s.beat?.camera == "lenta") ov += Overlay("letterbox", word = if (type == "lenta") null else s.beat?.word)
        s.label?.takeIf { it.isNotBlank() }?.let { ov += Overlay("label", text = it, at = 0.15f, y = 0.16f) }
        s.beat?.text?.takeIf { it.isNotBlank() }?.let { ov += Overlay("title", text = it, word = s.beat.word, y = 0.3f) }
        if (hold == "telefono" && "notif" in norm(s.vfx.joinToString(" "))) ov += Overlay("notif", text = "1 notificación", at = 0.3f, x = 0.5f, y = 0.25f)
        val transition = when {
            i == 0 -> "corte"
            prevStage != stage -> if (time == "noche") "negro" else "fundido"
            else -> "corte"
        }
        return ShotComp(stage = stage, time = time, elements = els, camera = cams, overlays = ov,
            scroll = if (stage == "bus_interior") 260f else 0f, transition = transition)
    }
}
