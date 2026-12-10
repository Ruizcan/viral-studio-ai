package com.viralstudio.ai.tools

import com.viralstudio.ai.engine.mesh.Shapes
import com.viralstudio.ai.engine.project.EasingNames
import com.viralstudio.ai.engine.project.MotionGraphics
import com.viralstudio.ai.engine.project.PROJECT_SCHEMA_VERSION
import com.viralstudio.ai.engine.project.ProceduralTextures
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.ProjectValidator
import com.viralstudio.ai.engine.project.Styles
import com.viralstudio.ai.engine.project.VideoProject
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Genera el JSON Schema (draft 2020-12) del proyecto v2 A PARTIR DEL MODELO Kotlin, de modo
 * que el esquema documentado nunca se desincroniza del motor. La prueba falla si el archivo de
 * la Skill difiere; regenerar con REGENERATE_SCHEMA=1.
 */
@OptIn(ExperimentalSerializationApi::class)
class SchemaExportTest {
    private fun strings(l: Collection<String>) = JsonArray(l.map { JsonPrimitive(it) })

    /** Valores permitidos por clase.campo (los mismos que comprueba ProjectValidator). */
    private val enums: Map<String, List<String>> = mapOf(
        "VideoProject.style" to Styles.NAMES,
        "VideoProject.quality" to ProjectValidator.QUALITIES,
        "EnvironmentSpec.type" to ProjectValidator.ENV_TYPES,
        "LightSpec.type" to ProjectValidator.LIGHT_TYPES,
        "TransitionSpec.type" to ProjectValidator.TRANSITIONS,
        "TransitionSpec.direction" to ProjectValidator.DIRECTIONS,
        "TextSpec.style" to ProjectValidator.TEXT_STYLES,
        "TextSpec.enter" to ProjectValidator.ENTERS,
        "TextSpec.exit" to ProjectValidator.EXITS,
        "TextSpec.align" to listOf("center", "left", "right"),
        "InstanceSpec.distribution" to ProjectValidator.DISTRIBUTIONS,
        "ParticleSpec.emitter" to ProjectValidator.EMITTERS,
        "GeometrySpec.type" to Shapes.TYPES.sorted(),
        // En nodos: ANIM_PROPS; en luces: "intensity" y "position".
        "AnimationSpec.property" to ProjectValidator.ANIM_PROPS.keys.toList() + "intensity",
        "CameraKey.easing" to EasingNames.all.keys.sorted(),
        "KeyframeSpec.easing" to EasingNames.all.keys.sorted(),
        "MaterialSpec.texture" to ProceduralTextures.NAMES,
        "GroundSpec.texture" to ProceduralTextures.NAMES,
        "GraphicSpec.type" to MotionGraphics.TYPES,
        "GraphicSpec.enter" to MotionGraphics.ENTERS,
        "GraphicSpec.exit" to MotionGraphics.EXITS,
    )

    private val docs = mapOf(
        "VideoProject" to "Proyecto de video v2: escenas 3D declarativas evaluadas por frame.",
        "SceneSpec" to "Escena con duración propia; su transición es la de ENTRADA y se superpone con la escena anterior.",
        "NodeSpec" to "Nodo de la jerarquía: transformaciones, geometría/modelo/componente, hijos, animaciones y secuencias (from/to).",
        "TextSpec" to "Capa de texto animada. x/y en 0..1 desde arriba-izquierda. \"{n}\" + countFrom/countTo = contador.",
        "ComponentSpec" to "Componente reutilizable: nodos con parámetros \"\$nombre\".",
        "CameraSpec" to "Cámara animada por keyframes (Catmull-Rom), con temblor y profundidad de campo.",
        "KeyframeSpec" to "Keyframe: t en segundos de escena; v número o array; easing del tramo que empieza aquí.",
    )

    private val defs = LinkedHashMap<String, JsonElement>()

    private fun simple(d: SerialDescriptor) = d.serialName.substringAfterLast('.').removeSuffix("?")

    private fun schemaOf(d: SerialDescriptor, owner: String?, field: String?): JsonElement {
        enums["$owner.$field"]?.let { values -> return buildJsonObject { put("type", "string"); put("enum", strings(values)) } }
        if (owner == "NodeSpec" && field == "scale") {
            return buildJsonObject {
                put("description", "Número (escala uniforme) o [x, y, z].")
                put("oneOf", buildJsonArray {
                    add(buildJsonObject { put("type", "number") })
                    add(buildJsonObject { put("type", "array"); put("items", buildJsonObject { put("type", "number") }); put("minItems", 3); put("maxItems", 3) })
                })
            }
        }
        if (d.serialName.startsWith("kotlinx.serialization.json.JsonElement")) return buildJsonObject { put("description", "Cualquier valor JSON.") }
        return when (d.kind) {
            PrimitiveKind.STRING -> buildJsonObject { put("type", "string") }
            PrimitiveKind.BOOLEAN -> buildJsonObject { put("type", "boolean") }
            PrimitiveKind.INT, PrimitiveKind.LONG, PrimitiveKind.SHORT, PrimitiveKind.BYTE -> buildJsonObject { put("type", "integer") }
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> buildJsonObject { put("type", "number") }
            StructureKind.LIST -> buildJsonObject { put("type", "array"); put("items", schemaOf(d.getElementDescriptor(0), null, null)) }
            StructureKind.MAP -> buildJsonObject { put("type", "object"); put("additionalProperties", schemaOf(d.getElementDescriptor(1), null, null)) }
            StructureKind.CLASS -> {
                val name = simple(d)
                if (name !in defs) {
                    defs[name] = JsonPrimitive("pendiente")
                    defs[name] = buildJsonObject {
                        put("type", "object")
                        docs[name]?.let { put("description", it) }
                        put("additionalProperties", false)
                        put("properties", buildJsonObject {
                            for (i in 0 until d.elementsCount) put(d.getElementName(i), schemaOf(d.getElementDescriptor(i), name, d.getElementName(i)))
                        })
                        val req = (0 until d.elementsCount).filter { !d.isElementOptional(it) }.map { d.getElementName(it) }
                        if (req.isNotEmpty()) put("required", strings(req))
                    }
                }
                buildJsonObject { put("\$ref", "#/\$defs/$name") }
            }
            is PolymorphicKind, StructureKind.OBJECT -> buildJsonObject { }
            else -> buildJsonObject { }
        }
    }

    private fun generate(): JsonObject {
        val root = schemaOf(VideoProject.serializer().descriptor, null, null)
        return buildJsonObject {
            put("\$schema", "https://json-schema.org/draft/2020-12/schema")
            put("\$id", "https://github.com/ruizcan/viral-studio-ai/skills/viral-studio-3d/schema/video-project.schema.json")
            put("title", "Viral Studio AI — proyecto de video 3D (schemaVersion $PROJECT_SCHEMA_VERSION)")
            put("description", "Generado desde el modelo Kotlin (SchemaExportTest). La app aplica además ProjectValidator: referencias, rangos y colores.")
            put("\$ref", (root as JsonObject)["\$ref"]!!)
            put("\$defs", JsonObject(defs))
        }
    }

    @Test fun schemaFileMatchesKotlinModel() {
        val text = ProjectJson.encodeToString(JsonObject.serializer(), generate()) + "\n"
        val file = listOf(File("../skills"), File("skills")).first { it.isDirectory }.resolve("viral-studio-3d/schema/video-project.schema.json")
        if (System.getenv("REGENERATE_SCHEMA") == "1" || !file.exists()) {
            file.parentFile.mkdirs(); file.writeText(text)
        }
        assertEquals("Esquema desactualizado: regenera con REGENERATE_SCHEMA=1", text, file.readText())
    }
}
