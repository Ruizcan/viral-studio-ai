package com.viralstudio.ai.engine.gltf

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Escritor GLB (glTF 2.0 binario) mínimo para los modelos originales que genera el propio
 * proyecto (personajes procedurales con esqueleto y animaciones). Kotlin puro.
 */
class GlbWriter {
    class Prim(
        val positions: FloatArray, val normals: FloatArray, val uvs: FloatArray, val indices: IntArray,
        val joints: IntArray?, val weights: FloatArray?, val color: FloatArray, val metallic: Float, val roughness: Float,
        val name: String,
    )
    class Node(
        val name: String, val translation: FloatArray = floatArrayOf(0f, 0f, 0f),
        val rotation: FloatArray = floatArrayOf(0f, 0f, 0f, 1f), val children: List<Int> = emptyList(),
        val mesh: Int = -1, val skin: Int = -1,
    )
    class Channel(val node: Int, val path: String, val times: FloatArray, val values: FloatArray)
    class Anim(val name: String, val channels: List<Channel>)

    private val bin = ByteArrayOutputStream()
    private val bufferViews = ArrayList<JsonObject>()
    private val accessors = ArrayList<JsonObject>()

    private fun align() { while (bin.size() % 4 != 0) bin.write(0) }

    private fun view(bytes: ByteArray, target: Int?): Int {
        align()
        val off = bin.size()
        bin.write(bytes)
        bufferViews += buildJsonObject {
            put("buffer", 0); put("byteOffset", off); put("byteLength", bytes.size)
            if (target != null) put("target", target)
        }
        return bufferViews.size - 1
    }

    private fun floatAccessor(data: FloatArray, type: String, comps: Int, target: Int?, minMax: Boolean = false): Int {
        val bb = ByteBuffer.allocate(data.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        data.forEach { bb.putFloat(it) }
        val v = view(bb.array(), target)
        val count = data.size / comps
        accessors += buildJsonObject {
            put("bufferView", v); put("componentType", 5126); put("count", count); put("type", type)
            if (minMax) {
                put("min", JsonArray((0 until comps).map { c -> JsonPrimitive((0 until count).minOf { data[it * comps + c] }) }))
                put("max", JsonArray((0 until comps).map { c -> JsonPrimitive((0 until count).maxOf { data[it * comps + c] }) }))
            }
        }
        return accessors.size - 1
    }

    private fun intAccessor(data: IntArray, componentType: Int, type: String, comps: Int, target: Int?): Int {
        val size = if (componentType == 5125) 4 else 2
        val bb = ByteBuffer.allocate(data.size * size).order(ByteOrder.LITTLE_ENDIAN)
        data.forEach { if (size == 4) bb.putInt(it) else bb.putShort(it.toShort()) }
        val v = view(bb.array(), target)
        accessors += buildJsonObject {
            put("bufferView", v); put("componentType", componentType); put("count", data.size / comps); put("type", type)
        }
        return accessors.size - 1
    }

    fun write(
        nodes: List<Node>, meshes: List<List<Prim>>, skinJoints: List<Int>?, inverseBind: FloatArray?,
        anims: List<Anim>, roots: List<Int>, generator: String,
    ): ByteArray {
        val materials = ArrayList<JsonObject>()
        val meshJson = meshes.mapIndexed { mi, prims ->
            buildJsonObject {
                put("name", "mesh$mi")
                put("primitives", buildJsonArray {
                    prims.forEach { p ->
                        val attrs = buildJsonObject {
                            put("POSITION", floatAccessor(p.positions, "VEC3", 3, 34962, minMax = true))
                            put("NORMAL", floatAccessor(p.normals, "VEC3", 3, 34962))
                            put("TEXCOORD_0", floatAccessor(p.uvs, "VEC2", 2, 34962))
                            if (p.joints != null && p.weights != null) {
                                put("JOINTS_0", intAccessor(p.joints, 5123, "VEC4", 4, 34962))
                                put("WEIGHTS_0", floatAccessor(p.weights, "VEC4", 4, 34962))
                            }
                        }
                        val idx = intAccessor(p.indices, 5125, "SCALAR", 1, 34963)
                        materials += buildJsonObject {
                            put("name", p.name)
                            put("pbrMetallicRoughness", buildJsonObject {
                                put("baseColorFactor", JsonArray(p.color.map { JsonPrimitive(it) }))
                                put("metallicFactor", p.metallic); put("roughnessFactor", p.roughness)
                            })
                        }
                        add(buildJsonObject { put("attributes", attrs); put("indices", idx); put("material", materials.size - 1) })
                    }
                })
            }
        }
        val skins = if (skinJoints != null && inverseBind != null) listOf(buildJsonObject {
            put("joints", JsonArray(skinJoints.map { JsonPrimitive(it) }))
            put("inverseBindMatrices", floatAccessor(inverseBind, "MAT4", 16, null))
            put("skeleton", skinJoints.first())
        }) else emptyList()
        val animJson = anims.map { a ->
            val samplers = ArrayList<JsonObject>()
            val channels = a.channels.map { c ->
                val input = floatAccessor(c.times, "SCALAR", 1, null, minMax = true)
                val output = floatAccessor(c.values, if (c.path == "rotation") "VEC4" else "VEC3", if (c.path == "rotation") 4 else 3, null)
                samplers += buildJsonObject { put("input", input); put("output", output); put("interpolation", "LINEAR") }
                buildJsonObject {
                    put("sampler", samplers.size - 1)
                    put("target", buildJsonObject { put("node", c.node); put("path", c.path) })
                }
            }
            buildJsonObject { put("name", a.name); put("samplers", JsonArray(samplers)); put("channels", JsonArray(channels)) }
        }
        align()
        val binBytes = bin.toByteArray()
        val json = buildJsonObject {
            put("asset", buildJsonObject { put("version", "2.0"); put("generator", generator) })
            put("scene", 0)
            put("scenes", buildJsonArray { add(buildJsonObject { put("nodes", JsonArray(roots.map { JsonPrimitive(it) })) }) })
            put("nodes", JsonArray(nodes.map { n ->
                buildJsonObject {
                    put("name", n.name)
                    put("translation", JsonArray(n.translation.map { JsonPrimitive(it) }))
                    put("rotation", JsonArray(n.rotation.map { JsonPrimitive(it) }))
                    if (n.children.isNotEmpty()) put("children", JsonArray(n.children.map { JsonPrimitive(it) }))
                    if (n.mesh >= 0) put("mesh", n.mesh)
                    if (n.skin >= 0) put("skin", n.skin)
                }
            }))
            put("meshes", JsonArray(meshJson))
            put("materials", JsonArray(materials))
            if (skins.isNotEmpty()) put("skins", JsonArray(skins))
            if (animJson.isNotEmpty()) put("animations", JsonArray(animJson))
            put("buffers", buildJsonArray { add(buildJsonObject { put("byteLength", binBytes.size) }) })
            put("bufferViews", JsonArray(bufferViews))
            put("accessors", JsonArray(accessors))
        }
        var jsonBytes = json.toString().toByteArray(Charsets.UTF_8)
        val pad = (4 - jsonBytes.size % 4) % 4
        jsonBytes += ByteArray(pad) { 0x20 }
        val total = 12 + 8 + jsonBytes.size + 8 + binBytes.size
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67); out.putInt(2); out.putInt(total)
        out.putInt(jsonBytes.size); out.putInt(0x4E4F534A); out.put(jsonBytes)
        out.putInt(binBytes.size); out.putInt(0x004E4942); out.put(binBytes)
        return out.array()
    }
}
