package com.viralstudio.ai.engine.gltf

import com.viralstudio.ai.engine.mesh.Mesh
import com.viralstudio.ai.engine.mesh.MeshBuilder
import com.viralstudio.ai.engine.mesh.Shapes
import com.viralstudio.ai.engine.project.M4
import com.viralstudio.ai.engine.project.Quat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class GltfException(message: String) : Exception(message)

/** Nodo glTF con su transformación en reposo (TRS). */
class GltfNode(
    val name: String,
    val children: IntArray,
    val mesh: Int,
    val skin: Int,
    val translation: FloatArray,
    val rotation: FloatArray,
    val scale: FloatArray,
    /** Si el nodo trae "matrix" en vez de TRS, se usa tal cual (no animable). */
    val matrix: FloatArray?,
)

class GltfSkin(val joints: IntArray, val inverseBind: FloatArray, val skeleton: Int)

class GltfChannel(
    val node: Int,
    /** translation | rotation | scale */
    val path: String,
    val times: FloatArray,
    val values: FloatArray,
    val step: Boolean,
)

class GltfAnimation(val name: String, val channels: List<GltfChannel>) {
    val duration: Float = channels.maxOfOrNull { it.times.lastOrNull() ?: 0f } ?: 0f
}

class GltfImage(val bytes: ByteArray, val mimeType: String)

/** Modelo glTF 2.0 ya convertido al formato de malla del motor. */
class GltfModel(
    val nodes: List<GltfNode>,
    /** meshes[i] = primitivas de la malla i. */
    val meshes: List<List<Mesh>>,
    val skins: List<GltfSkin>,
    val animations: List<GltfAnimation>,
    val images: List<GltfImage>,
    val roots: IntArray,
) {
    fun clip(name: String?): GltfAnimation? =
        if (name == null) animations.firstOrNull() else animations.firstOrNull { it.name.equals(name, ignoreCase = true) }

    val clipNames: List<String> get() = animations.map { it.name }

    /** Radio envolvente aproximado en la pose de reposo. */
    val boundsRadius: Float by lazy {
        val globals = GltfPose.globals(this, GltfPose.restLocals(this))
        var r = 0f
        nodes.forEachIndexed { i, n ->
            if (n.mesh < 0) return@forEachIndexed
            val g = globals[i]
            val c = M4.transformPoint(g, 0f, 0f, 0f)
            val s = M4.maxScale(g)
            meshes[n.mesh].forEach { m -> r = maxOf(r, kotlin.math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]) + m.boundsRadius * s) }
        }
        r
    }

    companion object {
        const val MAX_JOINTS = 40
        private const val GLB_MAGIC = 0x46546C67
        private const val CHUNK_JSON = 0x4E4F534A
        private const val CHUNK_BIN = 0x004E4942

        /** Carga un archivo .glb o un .gltf autocontenido (buffers en data URI). */
        fun parse(bytes: ByteArray): GltfModel {
            if (bytes.size >= 12 && ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int == GLB_MAGIC) {
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                bb.int
                val version = bb.int
                if (version != 2) throw GltfException("Versión GLB no soportada: $version (sólo glTF 2.0)")
                val length = bb.int
                if (length > bytes.size) throw GltfException("GLB truncado")
                var json: String? = null
                var bin: ByteArray? = null
                while (bb.position() + 8 <= length) {
                    val len = bb.int
                    val type = bb.int
                    if (len < 0 || bb.position() + len > length) throw GltfException("Chunk GLB inválido")
                    val chunk = ByteArray(len)
                    bb.get(chunk)
                    when (type) {
                        CHUNK_JSON -> json = String(chunk, Charsets.UTF_8)
                        CHUNK_BIN -> if (bin == null) bin = chunk
                    }
                }
                return Parser(json ?: throw GltfException("GLB sin JSON"), bin).parse()
            }
            val text = String(bytes, Charsets.UTF_8).trimStart()
            if (!text.startsWith("{")) throw GltfException("No es un archivo glTF/GLB")
            return Parser(text, null).parse()
        }
    }

    private class Parser(jsonText: String, private val glbBin: ByteArray?) {
        private val root: JsonObject = try {
            Json.parseToJsonElement(jsonText).jsonObject
        } catch (e: Exception) {
            throw GltfException("JSON glTF inválido: ${e.message}")
        }
        private val buffers: List<ByteArray> = (root["buffers"] as? JsonArray ?: JsonArray(emptyList())).mapIndexed { i, b ->
            val uri = b.jsonObject["uri"]?.jsonPrimitive?.content
            when {
                uri == null -> glbBin ?: throw GltfException("buffer $i sin datos")
                uri.startsWith("data:") -> Base64.getDecoder().decode(uri.substringAfter(","))
                else -> throw GltfException("Buffers externos ('$uri') no soportados: usa .glb o .gltf autocontenido")
            }
        }

        fun arr(name: String): List<JsonObject> = (root[name] as? JsonArray)?.map { it.jsonObject } ?: emptyList()

        fun parse(): GltfModel {
            val asset = root["asset"]?.jsonObject
            val ver = asset?.get("version")?.jsonPrimitive?.content ?: ""
            if (!ver.startsWith("2")) throw GltfException("Sólo se admite glTF 2.0 (versión: '$ver')")
            val required = (root["extensionsRequired"] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()
            if (required.isNotEmpty()) throw GltfException("Extensiones requeridas no soportadas: ${required.joinToString()}")

            val nodes = arr("nodes").map { n ->
                val m = (n["matrix"] as? JsonArray)?.let { a -> FloatArray(16) { a[it].jsonPrimitive.float } }
                GltfNode(
                    name = n["name"]?.jsonPrimitive?.content ?: "",
                    children = (n["children"] as? JsonArray)?.map { it.jsonPrimitive.int }?.toIntArray() ?: IntArray(0),
                    mesh = n["mesh"]?.jsonPrimitive?.int ?: -1,
                    skin = n["skin"]?.jsonPrimitive?.int ?: -1,
                    translation = floats(n["translation"] as? JsonArray, floatArrayOf(0f, 0f, 0f)),
                    rotation = floats(n["rotation"] as? JsonArray, floatArrayOf(0f, 0f, 0f, 1f)),
                    scale = floats(n["scale"] as? JsonArray, floatArrayOf(1f, 1f, 1f)),
                    matrix = m,
                )
            }
            val materials = arr("materials")
            val textures = arr("textures")
            val meshes = arr("meshes").map { m ->
                m["primitives"]!!.jsonArray.map { p -> primitive(p.jsonObject, materials, textures) }
            }
            val skins = arr("skins").map { s ->
                val joints = s["joints"]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
                if (joints.size > MAX_JOINTS) throw GltfException("El esqueleto tiene ${joints.size} huesos; el máximo es $MAX_JOINTS")
                val ibm = s["inverseBindMatrices"]?.jsonPrimitive?.int?.let { readFloats(it) }
                    ?: FloatArray(16 * joints.size).also { a -> for (j in joints.indices) M4.identity().copyInto(a, j * 16) }
                GltfSkin(joints, ibm, s["skeleton"]?.jsonPrimitive?.int ?: -1)
            }
            val samplersOf = { a: JsonObject -> a["samplers"]!!.jsonArray.map { it.jsonObject } }
            val animations = arr("animations").mapIndexed { ai, a ->
                val samplers = samplersOf(a)
                val channels = a["channels"]!!.jsonArray.mapNotNull { c ->
                    val co = c.jsonObject
                    val target = co["target"]!!.jsonObject
                    val node = target["node"]?.jsonPrimitive?.int ?: return@mapNotNull null
                    val path = target["path"]!!.jsonPrimitive.content
                    if (path !in setOf("translation", "rotation", "scale")) return@mapNotNull null // pesos de morph: no soportado
                    val s = samplers[co["sampler"]!!.jsonPrimitive.int]
                    val interp = s["interpolation"]?.jsonPrimitive?.content ?: "LINEAR"
                    val times = readFloats(s["input"]!!.jsonPrimitive.int)
                    var values = readFloats(s["output"]!!.jsonPrimitive.int)
                    val comps = if (path == "rotation") 4 else 3
                    if (interp == "CUBICSPLINE") {
                        // Se usa sólo el valor de cada keyframe (se ignoran tangentes): aproximación lineal.
                        values = FloatArray(times.size * comps) { i -> values[(i / comps) * comps * 3 + comps + i % comps] }
                    }
                    GltfChannel(node, path, times, values, interp == "STEP")
                }
                GltfAnimation(a["name"]?.jsonPrimitive?.content ?: "clip$ai", channels)
            }
            val images = arr("images").map { im ->
                val mime = im["mimeType"]?.jsonPrimitive?.content ?: "image/png"
                val bv = im["bufferView"]?.jsonPrimitive?.intOrNull
                val uri = im["uri"]?.jsonPrimitive?.content
                val bytes = when {
                    bv != null -> bufferViewBytes(bv)
                    uri != null && uri.startsWith("data:") -> Base64.getDecoder().decode(uri.substringAfter(","))
                    else -> throw GltfException("Imagen externa no soportada: $uri")
                }
                GltfImage(bytes, mime)
            }
            val sceneIdx = root["scene"]?.jsonPrimitive?.int ?: 0
            val roots = arr("scenes").getOrNull(sceneIdx)?.get("nodes")?.jsonArray?.map { it.jsonPrimitive.int }?.toIntArray()
                ?: run {
                    val childSet = nodes.flatMap { it.children.toList() }.toSet()
                    nodes.indices.filter { it !in childSet }.toIntArray()
                }
            if (meshes.isEmpty()) throw GltfException("El modelo no contiene mallas")
            return GltfModel(nodes, meshes, skins, animations, images, roots)
        }

        private fun floats(a: JsonArray?, def: FloatArray) = a?.let { x -> FloatArray(x.size) { x[it].jsonPrimitive.float } } ?: def

        private fun bufferViewBytes(index: Int): ByteArray {
            val bv = arr("bufferViews")[index]
            val buf = buffers[bv["buffer"]!!.jsonPrimitive.int]
            val off = bv["byteOffset"]?.jsonPrimitive?.int ?: 0
            val len = bv["byteLength"]!!.jsonPrimitive.int
            if (off + len > buf.size) throw GltfException("bufferView $index fuera de rango")
            return buf.copyOfRange(off, off + len)
        }

        /** Lee un accessor como floats (normalizando enteros si procede). */
        fun readFloats(index: Int): FloatArray {
            val acc = arr("accessors").getOrNull(index) ?: throw GltfException("accessor $index no existe")
            val count = acc["count"]!!.jsonPrimitive.int
            val comps = when (val t = acc["type"]!!.jsonPrimitive.content) {
                "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; "MAT4" -> 16
                else -> throw GltfException("Tipo de accessor no soportado: $t")
            }
            val ct = acc["componentType"]!!.jsonPrimitive.int
            val normalized = acc["normalized"]?.jsonPrimitive?.booleanOrNull ?: false
            val out = FloatArray(count * comps)
            val bvIdx = acc["bufferView"]?.jsonPrimitive?.intOrNull ?: return out // accessor disperso sin datos: ceros
            if (acc["sparse"] != null) throw GltfException("Accessors 'sparse' no soportados")
            val bv = arr("bufferViews")[bvIdx]
            val buf = buffers[bv["buffer"]!!.jsonPrimitive.int]
            val base = (bv["byteOffset"]?.jsonPrimitive?.int ?: 0) + (acc["byteOffset"]?.jsonPrimitive?.int ?: 0)
            val csize = when (ct) { 5126, 5125 -> 4; 5123, 5122 -> 2; 5121, 5120 -> 1; else -> throw GltfException("componentType $ct no soportado") }
            val stride = bv["byteStride"]?.jsonPrimitive?.int ?: (csize * comps)
            val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
            if (count > 0 && base + stride * (count - 1) + csize * comps > buf.size) throw GltfException("accessor $index fuera de rango")
            for (i in 0 until count) for (c in 0 until comps) {
                val p = base + i * stride + c * csize
                out[i * comps + c] = when (ct) {
                    5126 -> bb.getFloat(p)
                    5125 -> (bb.getInt(p).toLong() and 0xFFFFFFFFL).toFloat()
                    5123 -> (bb.getShort(p).toInt() and 0xFFFF).let { if (normalized) it / 65535f else it.toFloat() }
                    5122 -> bb.getShort(p).toFloat().let { if (normalized) maxOf(it / 32767f, -1f) else it }
                    5121 -> (bb.get(p).toInt() and 0xFF).let { if (normalized) it / 255f else it.toFloat() }
                    else -> bb.get(p).toFloat().let { if (normalized) maxOf(it / 127f, -1f) else it }
                }
            }
            return out
        }

        private fun primitive(p: JsonObject, materials: List<JsonObject>, textures: List<JsonObject>): Mesh {
            val mode = p["mode"]?.jsonPrimitive?.int ?: 4
            if (mode != 4) throw GltfException("Sólo se admiten triángulos (mode 4), encontrado mode $mode")
            if (p["extensions"]?.jsonObject?.containsKey("KHR_draco_mesh_compression") == true) {
                throw GltfException("Mallas comprimidas con Draco no soportadas")
            }
            val attrs = p["attributes"]!!.jsonObject
            val pos = readFloats(attrs["POSITION"]?.jsonPrimitive?.int ?: throw GltfException("Primitiva sin POSITION"))
            val n = pos.size / 3
            val nor = attrs["NORMAL"]?.jsonPrimitive?.int?.let { readFloats(it) }
            val uv = attrs["TEXCOORD_0"]?.jsonPrimitive?.int?.let { readFloats(it) }
            val joints = attrs["JOINTS_0"]?.jsonPrimitive?.int?.let { readFloats(it) }
            val weights = attrs["WEIGHTS_0"]?.jsonPrimitive?.int?.let { readFloats(it) }
            val skinned = joints != null && weights != null
            val idx = p["indices"]?.jsonPrimitive?.int?.let { i -> readFloats(i).let { f -> IntArray(f.size) { f[it].toInt() } } }
                ?: IntArray(n) { it }
            if (idx.any { it !in 0 until n }) throw GltfException("Índices fuera de rango")
            val b = MeshBuilder(skinned)
            for (i in 0 until n) {
                b.vertex(
                    pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2],
                    nor?.get(i * 3) ?: 0f, nor?.get(i * 3 + 1) ?: 1f, nor?.get(i * 3 + 2) ?: 0f,
                    uv?.get(i * 2) ?: 0f, uv?.get(i * 2 + 1) ?: 0f,
                )
                if (skinned) {
                    val w = FloatArray(4) { weights!![i * 4 + it] }
                    val s = w.sum().takeIf { it > 1e-6f } ?: 1f
                    b.skin(i, IntArray(4) { joints!![i * 4 + it].toInt() }, FloatArray(4) { w[it] / s })
                }
            }
            for (i in idx.indices step 3) b.tri(idx[i], idx[i + 1], idx[i + 2])
            var mesh = b.build()
            if (nor == null && !skinned) mesh = Shapes.flatten(mesh)
            val mat = p["material"]?.jsonPrimitive?.int?.let { materials.getOrNull(it) }
            val pbr = mat?.get("pbrMetallicRoughness")?.jsonObject
            val color = (pbr?.get("baseColorFactor") as? JsonArray)?.let { a -> FloatArray(4) { a[it].jsonPrimitive.float } }
            val texIndex = pbr?.get("baseColorTexture")?.jsonObject?.get("index")?.jsonPrimitive?.int
            val imageIndex = texIndex?.let { textures.getOrNull(it)?.get("source")?.jsonPrimitive?.intOrNull } ?: -1
            return Mesh(
                mesh.vertices, mesh.indices, skinned,
                baseColor = color ?: floatArrayOf(1f, 1f, 1f, 1f),
                baseColorTexture = imageIndex,
                metallic = pbr?.get("metallicFactor")?.jsonPrimitive?.float ?: 1f,
                roughness = pbr?.get("roughnessFactor")?.jsonPrimitive?.float ?: 1f,
            )
        }
    }
}

/** Muestreo de clips y cálculo de matrices de nodos y huesos. */
object GltfPose {

    /** Matrices locales en reposo. */
    fun restLocals(model: GltfModel): Array<FloatArray> = Array(model.nodes.size) { i ->
        val n = model.nodes[i]
        n.matrix?.copyOf() ?: M4.trs(n.translation, n.rotation, n.scale)
    }

    /** Matrices locales con el clip muestreado en [time] (segundos). */
    fun sampleLocals(model: GltfModel, clip: GltfAnimation?, time: Float, loop: Boolean): Array<FloatArray> {
        if (clip == null || clip.channels.isEmpty()) return restLocals(model)
        val t = if (loop && clip.duration > 0f) ((time % clip.duration) + clip.duration) % clip.duration else time.coerceIn(0f, clip.duration)
        val tr = Array(model.nodes.size) { model.nodes[it].translation.copyOf() }
        val rot = Array(model.nodes.size) { model.nodes[it].rotation.copyOf() }
        val sc = Array(model.nodes.size) { model.nodes[it].scale.copyOf() }
        for (ch in clip.channels) {
            if (ch.node !in model.nodes.indices || ch.times.isEmpty()) continue
            val comps = if (ch.path == "rotation") 4 else 3
            val k = ch.times
            var i = 0
            while (i < k.size - 2 && t > k[i + 1]) i++
            val v: FloatArray = if (k.size == 1 || t <= k[0]) {
                ch.values.copyOfRange(0, comps)
            } else if (t >= k.last()) {
                ch.values.copyOfRange((k.size - 1) * comps, k.size * comps)
            } else {
                val u = if (ch.step) 0f else ((t - k[i]) / (k[i + 1] - k[i]).coerceAtLeast(1e-6f))
                val a = ch.values.copyOfRange(i * comps, i * comps + comps)
                val b = ch.values.copyOfRange((i + 1) * comps, (i + 2) * comps)
                if (comps == 4) Quat.slerp(a, b, u) else FloatArray(3) { a[it] + (b[it] - a[it]) * u }
            }
            when (ch.path) {
                "translation" -> tr[ch.node] = v
                "rotation" -> rot[ch.node] = v
                "scale" -> sc[ch.node] = v
            }
        }
        return Array(model.nodes.size) { i ->
            model.nodes[i].matrix?.copyOf() ?: M4.trs(tr[i], rot[i], sc[i])
        }
    }

    /** Matrices globales (relativas a la raíz del modelo). */
    fun globals(model: GltfModel, locals: Array<FloatArray>): Array<FloatArray> {
        val out = arrayOfNulls<FloatArray>(model.nodes.size)
        fun visit(i: Int, parent: FloatArray, depth: Int) {
            if (depth > 64) throw GltfException("Jerarquía de nodos demasiado profunda o cíclica")
            val g = M4.mul(parent, locals[i])
            out[i] = g
            for (c in model.nodes[i].children) visit(c, g, depth + 1)
        }
        for (r in model.roots) visit(r, M4.identity(), 0)
        return Array(model.nodes.size) { out[it] ?: locals[it] }
    }

    /** Matrices de hueso (global · inversa de bind) concatenadas, 16 floats por hueso. */
    fun jointMatrices(model: GltfModel, skin: GltfSkin, globals: Array<FloatArray>): FloatArray {
        val out = FloatArray(skin.joints.size * 16)
        val ibm = FloatArray(16)
        for (j in skin.joints.indices) {
            skin.inverseBind.copyInto(ibm, 0, j * 16, j * 16 + 16)
            M4.mul(globals[skin.joints[j]], ibm).copyInto(out, j * 16)
        }
        return out
    }
}
