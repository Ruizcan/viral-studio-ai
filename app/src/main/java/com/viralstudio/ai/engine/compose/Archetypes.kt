package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.BobSpec
import com.viralstudio.ai.engine.project.GeometrySpec
import com.viralstudio.ai.engine.project.InstanceSpec
import com.viralstudio.ai.engine.project.MaterialSpec
import com.viralstudio.ai.engine.project.NodeSpec
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Arquetipos procedurales originales (sin recursos de terceros). Cada uno es un árbol de
 * nodos del motor; las geometrías idénticas se reutilizan porque el motor cachea las mallas
 * por especificación. Medidas aproximadas en metros, frente del objeto hacia +Z.
 */
object Archetypes {

    /** [focus]: altura (m) del punto que debe encuadrar la cámara, sobre el origen del objeto. */
    data class Info(val radius: Float, val description: String, val focus: Float)

    val KINDS: Map<String, Info> = linkedMapOf(
        "auto" to Info(2.4f, "Turismo de 4,4 m: ruedas que giran con la velocidad, pilotos de freno y dirección", 0.8f),
        "compacto" to Info(2.1f, "Coche compacto de 3,8 m (mismas animaciones que auto)", 0.8f),
        "camioneta" to Info(2.6f, "Camioneta alta de 4,9 m (mismas animaciones que auto)", 1.0f),
        "camion" to Info(4f, "Camión de reparto de 7,2 m con seis ruedas", 1.6f),
        "autobus" to Info(5f, "Autobús urbano de 11 m", 1.5f),
        "edificio" to Info(8f, "Edificio con planta baja comercial, ventanas por planta y azotea (size = ancho, alto, fondo; params.tipo = bloque | torre | escalonado | casa)", 12f),
        "pin" to Info(1f, "Marcador de ubicación tipo GPS con onda en el suelo", 2.2f),
        "semaforo" to Info(1.5f, "Semáforo con luz roja, ámbar y verde (color = luz encendida)", 4.3f),
        "farola" to Info(1.5f, "Farola con luz cálida", 5.5f),
        "marcador" to Info(0.6f, "Esfera emisiva para señalar un punto", 0f),
    )

    private fun box(w: Float, h: Float, d: Float, r: Float = 0f) =
        if (r > 0f) GeometrySpec("roundedBox", width = w, height = h, depth = d, cornerRadius = r)
        else GeometrySpec("box", width = w, height = h, depth = d)

    private fun mat(color: String, rough: Float = 0.6f, metal: Float = 0f, emissive: String? = null, ei: Float = 0f) =
        MaterialSpec(color = color, roughness = rough, metallic = metal, emissive = emissive, emissiveIntensity = ei)

    private fun n(id: String, pos: List<Float>, g: GeometrySpec, m: MaterialSpec, rot: List<Float> = listOf(0f, 0f, 0f), shadow: Boolean = true) =
        NodeSpec(id = id, position = pos, rotation = rot, geometry = g, material = m, castShadow = shadow)

    fun build(kind: String, id: String, e: EntitySpec): List<NodeSpec> = when (kind) {
        "auto", "compacto", "camioneta" -> car(id, kind, e.color ?: paletteColor(id))
        "camion" -> truck(id, e.color ?: "#e4e0d6")
        "autobus" -> bus(id, e.color ?: "#2f6bb8")
        "edificio" -> building(id, e.size ?: listOf(10f, 24f, 10f), e.color ?: "#8d939b", e.emissive ?: "#ffd58a",
            (e.params["tipo"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "bloque", Math.floorMod(id.hashCode(), 100) / 100f)
        "pin" -> pin(id, e.color ?: "#e8453c")
        "semaforo" -> trafficLight(id, e.color ?: "#2fd06a")
        "farola" -> streetLamp(id)
        "marcador" -> listOf(n("$id-m", listOf(0f, 0f, 0f), GeometrySpec("sphere", radius = 0.3f), mat(e.color ?: "#ffffff", emissive = e.color ?: "#ffffff", ei = 2f)))
        else -> error("Arquetipo desconocido: $kind")
    }

    /** Paleta de carrocerías (estilizada, coherente entre sí) para coches sin color propio. */
    val CAR_COLORS = listOf("#c8463b", "#e9e4da", "#2f5f8f", "#3f4650", "#d8a23a", "#7a8c8e", "#9b3a4d", "#f2f2ef", "#4f7a5a", "#1f2328")

    /** Color determinista por id (sin aleatoriedad global). */
    fun paletteColor(id: String): String = CAR_COLORS[Math.floorMod(id.hashCode(), CAR_COLORS.size)]

    /** Geometría de un vehículo: medidas para la sombra y la animación de ruedas. */
    data class VehicleDims(val length: Float, val width: Float, val wheelR: Float, val wheelbase: Float)

    val VEHICLES: Map<String, VehicleDims> = mapOf(
        "auto" to VehicleDims(4.4f, 1.82f, 0.34f, 2.7f),
        "compacto" to VehicleDims(3.8f, 1.72f, 0.32f, 2.45f),
        "camioneta" to VehicleDims(4.9f, 1.96f, 0.38f, 3.0f),
        "autobus" to VehicleDims(11f, 2.5f, 0.5f, 6f),
        "camion" to VehicleDims(7.2f, 2.4f, 0.48f, 4.2f),
    )

    private val GLASS = mat("#26303b", rough = 0.12f, metal = 0.7f)
    private val TRIM = mat("#2a2d31", rough = 0.6f)
    private val TIRE = mat("#17181a", rough = 0.92f)
    private val RIM = mat("#b9bec4", rough = 0.3f, metal = 0.8f)
    private val HEAD = mat("#fff6dc", emissive = "#fff1c4", ei = 2.2f)
    private val TAIL = mat("#6e0d0d", emissive = "#ff2a1a", ei = 1.2f)

    /**
     * Rueda articulada: "-rN" (dirección, rotation.y) → "-rN-giro" (rodadura, rotation.x) →
     * neumático, llanta y un radio visible para que el giro se perciba.
     */
    private fun wheel(id: String, k: Int, x: Float, z: Float, r: Float, w: Float): NodeSpec {
        val side = if (x < 0f) -1f else 1f
        val cyl = { rad: Float, h: Float -> GeometrySpec("cylinder", radius = rad, height = h, segments = 18) }
        return NodeSpec(
            id = "$id-r$k", position = listOf(x, r, z),
            children = listOf(
                NodeSpec(
                    id = "$id-r$k-giro",
                    children = listOf(
                        n("$id-r$k-n", listOf(0f, 0f, 0f), cyl(r, w), TIRE, rot = listOf(0f, 0f, 90f)),
                        n("$id-r$k-l", listOf(side * 0.012f, 0f, 0f), cyl(r * 0.6f, w + 0.01f), RIM, rot = listOf(0f, 0f, 90f), shadow = false),
                        n("$id-r$k-radio", listOf(side * (w / 2f + 0.012f), 0f, 0f), box(0.02f, r * 1.15f, r * 0.2f), TRIM, shadow = false),
                    ),
                ),
            ),
        )
    }

    /** Sombra de contacto suave (un disco con opacidad radial) bajo un objeto de [w]×[l]. */
    fun contactShadow(id: String, w: Float, l: Float, strength: Float = 0.62f) = NodeSpec(
        id = "$id-sombra", position = listOf(0f, 0.035f, 0f), scale = listOf(w * 0.72f, 1f, l * 0.62f),
        geometry = GeometrySpec("disk", radius = 1f, segments = 28),
        material = MaterialSpec(color = "#000000", texture = "sombra", opacity = strength, unlit = true), castShadow = false,
    )

    private fun lights(id: String, w: Float, l: Float, y: Float, headW: Float = 0.34f, tailW: Float = 0.38f): List<NodeSpec> =
        listOf(-1f, 1f).flatMap { s ->
            val tag = if (s < 0) "I" else "D"
            listOf(
                n("$id-faro$tag", listOf(s * w * 0.33f, y, l / 2f + 0.012f), box(headW, 0.12f, 0.04f, 0.02f), HEAD, shadow = false),
                n("$id-piloto$tag", listOf(s * w * 0.34f, y + 0.04f, -l / 2f - 0.012f), box(tailW, 0.13f, 0.04f, 0.02f), TAIL, shadow = false),
            )
        }

    /** Turismo, compacto o camioneta: carrocería, habitáculo acristalado, techo, paragolpes. */
    private fun car(id: String, kind: String, color: String): List<NodeSpec> {
        val d = VEHICLES.getValue(kind)
        val (l, w, r) = Triple(d.length, d.width, d.wheelR)
        val body = mat(color, rough = 0.32f, metal = 0.35f)
        val clear = 0.2f
        val bodyH = when (kind) { "camioneta" -> 0.95f; "compacto" -> 0.74f; else -> 0.72f }
        val cabH = when (kind) { "camioneta" -> 0.62f; "compacto" -> 0.54f; else -> 0.5f }
        val cabL = when (kind) { "camioneta" -> l * 0.62f; "compacto" -> l * 0.56f; else -> l * 0.48f }
        val cabZ = when (kind) { "camioneta" -> -l * 0.08f; "compacto" -> -l * 0.1f; else -> -l * 0.05f }
        val bodyY = clear + bodyH / 2f
        val top = bodyY + bodyH / 2f
        val out = ArrayList<NodeSpec>()
        out += n("$id-carroceria", listOf(0f, bodyY, 0f), box(w, bodyH, l, 0.16f), body)
        out += n("$id-cabina", listOf(0f, top + cabH / 2f - 0.03f, cabZ), box(w * 0.86f, cabH, cabL, 0.18f), GLASS)
        out += n("$id-techo", listOf(0f, top + cabH - 0.02f, cabZ), box(w * 0.8f, 0.07f, cabL * 0.86f, 0.03f), body)
        out += n("$id-paragolpesD", listOf(0f, clear + 0.14f, l / 2f - 0.02f), box(w * 1.01f, 0.2f, 0.22f, 0.06f), TRIM, shadow = false)
        out += n("$id-paragolpesT", listOf(0f, clear + 0.14f, -l / 2f + 0.02f), box(w * 1.01f, 0.2f, 0.22f, 0.06f), TRIM, shadow = false)
        out += lights(id, w, l, bodyY + bodyH * 0.2f)
        val wx = w / 2f - 0.08f
        listOf(-1f to 1f, 1f to 1f, -1f to -1f, 1f to -1f).forEachIndexed { k, (sx, sz) ->
            out += wheel(id, k, sx * wx, sz * d.wheelbase / 2f, r, 0.24f)
        }
        out += contactShadow(id, w, l)
        return out
    }

    private fun bus(id: String, color: String): List<NodeSpec> {
        val d = VEHICLES.getValue("autobus")
        val (l, w, r) = Triple(d.length, d.width, d.wheelR)
        val out = ArrayList<NodeSpec>()
        val bodyY = 0.35f + 1.3f
        out += n("$id-carroceria", listOf(0f, bodyY, 0f), box(w, 2.6f, l, 0.22f), mat(color, rough = 0.4f, metal = 0.2f))
        out += n("$id-techo", listOf(0f, bodyY + 1.32f, 0f), box(w * 0.92f, 0.12f, l * 0.9f, 0.05f), mat("#eceae4", rough = 0.6f))
        out += n("$id-ventanas", listOf(0f, bodyY + 0.42f, -0.3f), box(w + 0.02f, 0.95f, l * 0.82f, 0.04f), GLASS, shadow = false)
        out += n("$id-parabrisas", listOf(0f, bodyY + 0.3f, l / 2f + 0.005f), box(w * 0.9f, 1.35f, 0.04f, 0.04f), GLASS, shadow = false)
        out += n("$id-rotulo", listOf(0f, bodyY + 1.1f, l / 2f + 0.02f), box(w * 0.7f, 0.22f, 0.03f), mat("#1b1b1b", emissive = "#ffb84a", ei = 1.4f), shadow = false)
        out += n("$id-franja", listOf(0f, bodyY - 0.55f, 0f), box(w + 0.015f, 0.18f, l * 0.98f), mat("#f2f2ef", rough = 0.5f), shadow = false)
        out += lights(id, w, l, 0.95f, headW = 0.4f, tailW = 0.3f)
        val wx = w / 2f - 0.15f
        listOf(-1f to 1f, 1f to 1f, -1f to -1f, 1f to -1f).forEachIndexed { k, (sx, sz) ->
            out += wheel(id, k, sx * wx, sz * d.wheelbase / 2f, r, 0.32f)
        }
        out += contactShadow(id, w, l)
        return out
    }

    private fun truck(id: String, color: String): List<NodeSpec> {
        val d = VEHICLES.getValue("camion")
        val (l, w, r) = Triple(d.length, d.width, d.wheelR)
        val out = ArrayList<NodeSpec>()
        val cabZ = l / 2f - 1.05f
        out += n("$id-cabina", listOf(0f, 1.55f, cabZ), box(w, 2.0f, 2.1f, 0.18f), mat("#c9442f", rough = 0.4f, metal = 0.2f))
        out += n("$id-parabrisas", listOf(0f, 2.0f, cabZ + 1.06f), box(w * 0.86f, 0.75f, 0.04f, 0.04f), GLASS, shadow = false)
        out += n("$id-chasis", listOf(0f, 0.75f, -0.4f), box(w * 0.7f, 0.3f, l * 0.92f), TRIM)
        out += n("$id-caja", listOf(0f, 2.05f, -1.15f), box(w * 1.02f, 2.7f, l - 2.4f, 0.06f), mat(color, rough = 0.7f))
        out += lights(id, w, l, 0.9f)
        val wx = w / 2f - 0.15f
        listOf(-1f to cabZ - 0.2f, 1f to cabZ - 0.2f, -1f to -l / 2f + 1.1f, 1f to -l / 2f + 1.1f, -1f to -l / 2f + 2.2f, 1f to -l / 2f + 2.2f).forEachIndexed { k, (sx, z) ->
            out += wheel(id, k, sx * wx, z, r, 0.34f)
        }
        out += contactShadow(id, w, l)
        return out
    }

    private fun building(id: String, size: List<Float>, color: String, windows: String, type: String = "bloque", variant: Float = 0.5f): List<NodeSpec> {
        val (w, h, d) = Triple(size[0], size[1], size.getOrElse(2) { size[0] })
        return cityBuilding(id, type, w, h, d, color, "#c8463b", windows, 0.35f, variant)
    }

    /** Fachada con bandas de ventanas por planta: UN nodo instanciado por cara. */
    private fun windowStacks(id: String, w: Float, d: Float, y0: Float, floors: Int, glass: MaterialSpec, faces: String = "NSEO", bandH: Float = 1.35f): List<NodeSpec> {
        if (floors <= 0) return emptyList()
        val stack = InstanceSpec(count = floors, distribution = "pila", size = listOf(0f, 3.2f, 0f))
        val out = ArrayList<NodeSpec>()
        if ('N' in faces) out += n("$id-vN", listOf(0f, y0, d / 2f + 0.03f), box(w * 0.84f, bandH, 0.05f), glass, shadow = false).copy(instances = stack)
        if ('S' in faces) out += n("$id-vS", listOf(0f, y0, -d / 2f - 0.03f), box(w * 0.84f, bandH, 0.05f), glass, shadow = false).copy(instances = stack)
        if ('E' in faces) out += n("$id-vE", listOf(w / 2f + 0.03f, y0, 0f), box(0.05f, bandH, d * 0.84f), glass, shadow = false).copy(instances = stack)
        if ('O' in faces) out += n("$id-vO", listOf(-w / 2f - 0.03f, y0, 0f), box(0.05f, bandH, d * 0.84f), glass, shadow = false).copy(instances = stack)
        return out
    }

    /**
     * Edificio urbano estilizado (frente hacia +Z): bloque | torre | escalonado | casa.
     * Planta baja comercial con escaparate y toldo, plantas con ventanas, cornisa y
     * detalles de azotea. [variant] (0..1) elige detalles de forma determinista.
     */
    fun cityBuilding(id: String, type: String, w: Float, h: Float, d: Float, facade: String, awning: String, windows: String, glow: Float, variant: Float): List<NodeSpec> {
        val out = ArrayList<NodeSpec>()
        val wall = mat(facade, rough = 0.85f)
        val dark = mat("#4a4d52", rough = 0.8f)
        val glass = mat("#2b3540", rough = 0.18f, metal = 0.5f, emissive = windows, ei = glow)
        val shop = mat("#1f2730", rough = 0.12f, metal = 0.4f, emissive = windows, ei = glow * 2.2f + 0.25f)
        fun ground(base: Float) {
            out += n("$id-pb", listOf(0f, base / 2f, 0f), box(w, base, d), if (type == "torre") dark else mat(facade, rough = 0.9f).copy(color = shade(facade, 0.82f)))
            out += n("$id-escaparate", listOf(0f, base * 0.42f, d / 2f + 0.03f), box(w * 0.84f, base * 0.6f, 0.06f), shop, shadow = false)
            if (type != "torre") out += n("$id-toldo", listOf(0f, base * 0.82f, d / 2f + 0.65f), box(w * 0.86f, 0.1f, 1.3f), mat(awning, rough = 0.7f), rot = listOf(14f, 0f, 0f))
        }
        when (type) {
            "casa" -> {
                val bw = w * 0.8f; val bd = d * 0.62f; val bh = h * 0.62f
                out += n("$id-cuerpo", listOf(0f, bh / 2f, 0f), box(bw, bh, bd), wall)
                for (sg in listOf(-1f, 1f)) out += n("$id-tejado${if (sg < 0) "a" else "b"}", listOf(0f, bh + bd * 0.17f, sg * bd * 0.24f), box(bw * 1.06f, 0.18f, bd * 0.6f), mat(if (variant < 0.5f) "#8f4a3a" else "#5a5f66", rough = 0.8f), rot = listOf(sg * 32f, 0f, 0f))
                out += n("$id-puerta", listOf(-bw * 0.2f, 1.05f, bd / 2f + 0.03f), box(0.95f, 2.1f, 0.06f), mat("#5b4030", rough = 0.7f), shadow = false)
                out += n("$id-ventana", listOf(bw * 0.18f, bh * 0.55f, bd / 2f + 0.03f), box(1.4f, 1.1f, 0.06f), glass, shadow = false)
                out += n("$id-valla", listOf(0f, 0.45f, d / 2f - 0.2f), box(w * 0.92f, 0.9f, 0.08f), mat("#e9e6df", rough = 0.8f))
            }
            "torre" -> {
                val base = 5f
                ground(base)
                val glassBody = mat("#5d7488", rough = 0.14f, metal = 0.65f, emissive = windows, ei = glow * 0.5f)
                out += n("$id-cuerpo", listOf(0f, base + (h - base) / 2f, 0f), box(w * 0.96f, h - base, d * 0.96f), glassBody)
                val floors = ((h - base - 2f) / 3.2f).toInt().coerceIn(1, 40)
                // Forjados (bandas horizontales del color de la fachada) sobre el muro cortina.
                val bands = InstanceSpec(count = floors, distribution = "pila", size = listOf(0f, 3.2f, 0f))
                out += n("$id-forjado", listOf(0f, base + 3.2f, 0f), box(w * 0.98f, 0.35f, d * 0.98f), wall, shadow = false).copy(instances = bands)
                out += n("$id-coronacion", listOf(0f, h + 0.8f, 0f), box(w * 0.7f, 1.6f, d * 0.7f), dark)
            }
            "escalonado" -> {
                val base = 4.2f
                ground(base)
                val h1 = base + (h - base) * 0.62f
                out += n("$id-cuerpo", listOf(0f, (base + h1) / 2f, 0f), box(w, h1 - base, d), wall)
                out += windowStacks(id, w, d, base + 1.6f, ((h1 - base - 1.5f) / 3.2f).toInt(), glass)
                out += n("$id-terraza", listOf(0f, h1 + 0.2f, 0f), box(w * 1.02f, 0.4f, d * 1.02f), dark)
                val w2 = w * 0.7f; val d2 = d * 0.66f
                out += n("$id-alto", listOf(0f, (h1 + h) / 2f, -d * 0.1f), box(w2, h - h1, d2), mat(shade(facade, 1.08f), rough = 0.85f))
                out += windowStacks("$id-a", w2, d2, h1 + 1.6f, ((h - h1 - 1.5f) / 3.2f).toInt(), glass, "NEO").map { it.copy(position = listOf(it.position[0], it.position[1], it.position[2] - d * 0.1f)) }
            }
            else -> { // bloque
                val base = 4.2f
                ground(base)
                out += n("$id-cuerpo", listOf(0f, (base + h) / 2f, 0f), box(w, h - base, d), wall)
                out += windowStacks(id, w, d, base + 1.6f, ((h - base - 1.5f) / 3.2f).toInt(), glass)
                out += n("$id-cornisa", listOf(0f, h + 0.2f, 0f), box(w + 0.35f, 0.4f, d + 0.35f), mat(shade(facade, 0.75f), rough = 0.8f))
            }
        }
        if (type != "casa") {
            // Detalles de azotea: máquinas de clima y depósito (siluetas más ricas desde arriba).
            out += n("$id-clima", listOf(w * (variant - 0.5f) * 0.5f, h + 0.9f, -d * 0.15f), box(2.2f, 1.1f, 1.5f, 0.05f), mat("#9aa0a6", rough = 0.5f, metal = 0.4f))
            if (variant > 0.45f) out += n("$id-deposito", listOf(-w * 0.25f, h + 1.4f, d * 0.2f), GeometrySpec("cylinder", radius = 0.9f, height = 2.2f, segments = 12), mat("#7d6a58", rough = 0.8f))
        }
        out += contactShadow(id, w + 2.5f, d + 2.5f, strength = 0.38f).copy(position = listOf(0f, 0.16f, 0f))
        return out
    }

    /** Aclara (>1) u oscurece (<1) un color #rrggbb. */
    fun shade(hex: String, k: Float): String {
        val v = hex.removePrefix("#").toLong(16)
        fun ch(sh: Int) = (((v shr sh) and 0xff) * k).toInt().coerceIn(0, 255)
        return "#%02x%02x%02x".format(ch(16), ch(8), ch(0))
    }

    private fun pin(id: String, color: String): List<NodeSpec> = listOf(
        NodeSpec(
            id = "$id-cabeza", position = listOf(0f, 2.2f, 0f), bob = BobSpec(0.12f, 1.6f),
            children = listOf(
                n("$id-bola", listOf(0f, 0f, 0f), GeometrySpec("sphere", radius = 0.55f), mat(color, rough = 0.3f, emissive = color, ei = 0.6f)),
                n("$id-punta", listOf(0f, -0.62f, 0f), GeometrySpec("cone", radius = 0.42f, height = 0.9f), mat(color, rough = 0.3f, emissive = color, ei = 0.6f), rot = listOf(180f, 0f, 0f)),
                n("$id-centro", listOf(0f, 0f, 0.5f), GeometrySpec("sphere", radius = 0.2f), mat("#ffffff", emissive = "#ffffff", ei = 0.8f), shadow = false),
            ),
        ),
        // Hilo hasta el objeto que lo lleva: deja claro a qué vehículo pertenece.
        n("$id-hilo", listOf(0f, 0.85f, 0f), GeometrySpec("cylinder", radius = 0.035f, height = 1.7f, segments = 8),
            MaterialSpec(color = color, emissive = color, emissiveIntensity = 0.9f, opacity = 0.75f, unlit = true), shadow = false),
        NodeSpec(
            id = "$id-onda", position = listOf(0f, 0.06f, 0f), pulse = BobSpec(0.35f, 1.6f),
            geometry = GeometrySpec("ring", radius = 1.4f, innerRadius = 1.1f, segments = 40),
            material = MaterialSpec(color = color, emissive = color, emissiveIntensity = 1.2f, opacity = 0.7f, unlit = true, doubleSided = true), castShadow = false,
        ),
    )

    private fun trafficLight(id: String, on: String): List<NodeSpec> {
        val pole = n("$id-poste", listOf(0f, 2f, 0f), GeometrySpec("cylinder", radius = 0.09f, height = 4f, segments = 12), mat("#2c2f33", metal = 0.5f, rough = 0.5f))
        val head = n("$id-caja", listOf(0f, 4.3f, 0f), box(0.5f, 1.4f, 0.4f, 0.06f), mat("#1d1f22", rough = 0.6f))
        val lamps = listOf("#e8453c" to 4.75f, "#f2b134" to 4.3f, "#2fd06a" to 3.85f).mapIndexed { k, (c, y) ->
            val lit = c.equals(on, ignoreCase = true)
            n("$id-luz$k", listOf(0f, y, 0.21f), GeometrySpec("sphere", radius = 0.15f), mat(if (lit) c else "#2a2a2a", emissive = if (lit) c else null, ei = if (lit) 3f else 0f), shadow = false)
        }
        return listOf(pole, head) + lamps
    }

    private fun streetLamp(id: String) = listOf(
        n("$id-poste", listOf(0f, 3f, 0f), GeometrySpec("cylinder", radius = 0.08f, height = 6f, segments = 12), mat("#33363b", metal = 0.5f, rough = 0.5f)),
        n("$id-brazo", listOf(0f, 6f, 0.6f), box(0.12f, 0.12f, 1.3f), mat("#33363b", metal = 0.5f, rough = 0.5f)),
        n("$id-lampara", listOf(0f, 5.9f, 1.2f), box(0.5f, 0.12f, 0.3f), mat("#fff1c4", emissive = "#ffd890", ei = 2.5f), shadow = false),
    )

    /**
     * Carretera a lo largo de [points]: un tramo de asfalto por segmento y marcas viales
     * discontinuas entre carriles (determinista; sin aleatoriedad).
     */
    fun road(index: Int, r: RoadSpec, points: List<List<Float>>, closed: Boolean): List<NodeSpec> {
        val pts = if (closed) points + listOf(points.first()) else points
        val out = ArrayList<NodeSpec>()
        val asphalt = MaterialSpec(color = r.color, roughness = 0.92f)
        val paint = MaterialSpec(color = r.marking, roughness = 0.7f, emissive = r.marking, emissiveIntensity = 0.08f)
        val laneW = r.width / r.lanes
        for (s in 0 until pts.size - 1) {
            val a = pts[s]; val b = pts[s + 1]
            val dx = b[0] - a[0]; val dz = b[2] - a[2]
            val len = hypot(dx, dz)
            if (len < 1e-3f) continue
            val yaw = Math.toDegrees(atan2(dx, dz).toDouble()).toFloat()
            val cx = (a[0] + b[0]) / 2f; val cz = (a[2] + b[2]) / 2f
            out += NodeSpec(
                id = "via$index-t$s", position = listOf(cx, 0.01f, cz), rotation = listOf(0f, yaw, 0f),
                geometry = GeometrySpec("box", width = r.width, height = 0.02f, depth = len + r.width * 0.5f),
                material = asphalt, castShadow = false,
            )
            // Bordes continuos.
            for (side in listOf(-1f, 1f)) {
                out += NodeSpec(
                    id = "via$index-b$s${if (side < 0) "i" else "d"}",
                    position = listOf(cx + side * (r.width / 2f - 0.25f) * (dz / len), 0.025f, cz - side * (r.width / 2f - 0.25f) * (dx / len)),
                    rotation = listOf(0f, yaw, 0f),
                    geometry = GeometrySpec("box", width = 0.14f, height = 0.01f, depth = len), material = paint, castShadow = false,
                )
            }
            // Líneas discontinuas entre carriles: 3 m de marca, 3 m de hueco.
            for (lane in 1 until r.lanes) {
                val off = -r.width / 2f + lane * laneW
                val dashes = floor(len / 6f).toInt()
                if (dashes == 0) continue
                // Todas las marcas del tramo en UN draw call: la primera marca + copias cada 6 m
                // en la dirección de la vía (eje Z local tras girar el nodo).
                val d = 0.5f * 6f - len / 2f + (len - dashes * 6f) / 2f
                val px = cx + (dx / len) * d + off * (dz / len)
                val pz = cz + (dz / len) * d - off * (dx / len)
                out += NodeSpec(
                    id = "via$index-m$s-$lane", position = listOf(px, 0.025f, pz), rotation = listOf(0f, yaw, 0f),
                    geometry = GeometrySpec("box", width = 0.14f, height = 0.01f, depth = 3f), material = paint, castShadow = false,
                    instances = InstanceSpec(count = dashes.coerceAtMost(2000), distribution = "pila", size = listOf(0f, 0f, 6f)),
                )
            }
        }
        return out
    }
}
