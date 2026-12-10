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
        "auto" to Info(2.3f, "Turismo de 4,2 m con faros y pilotos", 0.8f),
        "camion" to Info(4f, "Camión de reparto de 7 m", 1.6f),
        "autobus" to Info(5f, "Autobús urbano de 11 m", 1.5f),
        "edificio" to Info(8f, "Bloque de edificio con plantas iluminadas (size = ancho, alto, fondo)", 12f),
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
        "auto" -> vehicle(id, e.color ?: "#b8372f", length = 4.2f, width = 1.8f, height = 0.72f, cabin = 0.55f)
        "camion" -> truck(id, e.color ?: "#d9d4c7")
        "autobus" -> vehicle(id, e.color ?: "#2f6bb8", length = 11f, width = 2.5f, height = 2.6f, cabin = 0f)
        "edificio" -> building(id, e.size ?: listOf(10f, 24f, 10f), e.color ?: "#8d939b", e.emissive ?: "#ffd58a")
        "pin" -> pin(id, e.color ?: "#e8453c")
        "semaforo" -> trafficLight(id, e.color ?: "#2fd06a")
        "farola" -> streetLamp(id)
        "marcador" -> listOf(n("$id-m", listOf(0f, 0f, 0f), GeometrySpec("sphere", radius = 0.3f), mat(e.color ?: "#ffffff", emissive = e.color ?: "#ffffff", ei = 2f)))
        else -> error("Arquetipo desconocido: $kind")
    }

    private fun vehicle(id: String, color: String, length: Float, width: Float, height: Float, cabin: Float): List<NodeSpec> {
        val wheelR = if (length > 8f) 0.52f else 0.36f
        val body = mat(color, rough = 0.35f, metal = 0.25f)
        val glass = mat("#1b222b", rough = 0.15f, metal = 0.6f)
        val tire = mat("#151515", rough = 0.9f)
        val out = ArrayList<NodeSpec>()
        val bodyY = wheelR + height / 2f
        out += n("$id-carroceria", listOf(0f, bodyY, 0f), box(width, height, length, 0.18f), body)
        if (cabin > 0f) {
            out += n("$id-cabina", listOf(0f, wheelR + height + cabin / 2f - 0.04f, -length * 0.06f), box(width * 0.84f, cabin, length * 0.52f, 0.16f), glass)
        } else {
            // autobús: franja de ventanas a lo largo
            out += n("$id-ventanas", listOf(0f, bodyY + height * 0.18f, 0f), box(width + 0.02f, height * 0.34f, length * 0.9f), glass, shadow = false)
        }
        val wx = width / 2f - 0.05f; val wz = length / 2f - wheelR * 1.6f
        for ((k, p) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f).withIndex()) {
            out += n("$id-rueda$k", listOf(p.first * wx, wheelR, p.second * wz), GeometrySpec("cylinder", radius = wheelR, height = 0.3f, segments = 18), tire, rot = listOf(0f, 0f, 90f))
        }
        val lightY = bodyY + height * 0.1f
        for (s in listOf(-1f, 1f)) {
            out += n("$id-faro${if (s < 0) "I" else "D"}", listOf(s * width * 0.32f, lightY, length / 2f + 0.01f), box(0.36f, 0.14f, 0.05f), mat("#fff6dc", emissive = "#fff1c4", ei = 2.2f), shadow = false)
            out += n("$id-piloto${if (s < 0) "I" else "D"}", listOf(s * width * 0.34f, lightY, -length / 2f - 0.01f), box(0.34f, 0.14f, 0.05f), mat("#7a0c0c", emissive = "#ff2a1a", ei = 1.6f), shadow = false)
        }
        return out
    }

    private fun truck(id: String, color: String): List<NodeSpec> {
        val cab = vehicle("$id-c", "#c9442f", 2.6f, 2.3f, 1.5f, 0f).map {
            it.copy(position = listOf(it.position[0], it.position[1], it.position[2] + 2.2f))
        }
        val cargo = n("$id-caja", listOf(0f, 2.1f, -1.1f), box(2.4f, 2.8f, 4.8f, 0.08f), mat(color, rough = 0.7f))
        val wheels = listOf(-1f, 1f).map { s ->
            n("$id-ruedaT${if (s < 0) "I" else "D"}", listOf(s * 1.1f, 0.45f, -2.4f), GeometrySpec("cylinder", radius = 0.45f, height = 0.34f, segments = 18), mat("#151515", rough = 0.9f), rot = listOf(0f, 0f, 90f))
        }
        return cab + cargo + wheels
    }

    private fun building(id: String, size: List<Float>, color: String, windows: String): List<NodeSpec> {
        val (w, h, d) = Triple(size[0], size[1], size.getOrElse(2) { size[0] })
        val out = ArrayList<NodeSpec>()
        out += n("$id-cuerpo", listOf(0f, h / 2f, 0f), box(w, h, d), mat(color, rough = 0.8f))
        out += n("$id-azotea", listOf(0f, h + 0.25f, 0f), box(w * 0.96f, 0.5f, d * 0.96f), mat("#5a5f66", rough = 0.9f))
        // Bandas de ventanas por planta en las cuatro fachadas (una malla compartida por tamaño).
        val floors = floor((h - 3f) / 3.2f).toInt().coerceIn(1, 40)
        val glass = mat("#20262e", rough = 0.2f, metal = 0.4f, emissive = windows, ei = 0.35f)
        // Una fachada = UN draw call instanciado con una banda por planta (antes, una por planta).
        val stack = InstanceSpec(count = floors, distribution = "pila", size = listOf(0f, 3.2f, 0f))
        out += n("$id-vN", listOf(0f, 2.6f, d / 2f + 0.03f), box(w * 0.86f, 1.3f, 0.05f), glass, shadow = false).copy(instances = stack)
        out += n("$id-vS", listOf(0f, 2.6f, -d / 2f - 0.03f), box(w * 0.86f, 1.3f, 0.05f), glass, shadow = false).copy(instances = stack)
        out += n("$id-vE", listOf(w / 2f + 0.03f, 2.6f, 0f), box(0.05f, 1.3f, d * 0.86f), glass, shadow = false).copy(instances = stack)
        out += n("$id-vO", listOf(-w / 2f - 0.03f, 2.6f, 0f), box(0.05f, 1.3f, d * 0.86f), glass, shadow = false).copy(instances = stack)
        return out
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
