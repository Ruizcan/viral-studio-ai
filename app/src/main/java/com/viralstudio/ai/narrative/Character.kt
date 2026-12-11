package com.viralstudio.ai.narrative

import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.VPath
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Personaje modular. Cada campo es intercambiable: piel, pelo, ropa, accesorios, edad.
 * Los valores se validan contra [CharacterParts]; los desconocidos se informan, no se inventan.
 */
@Serializable
data class CharacterSpec(
    /** Preset de partida (ver [CharacterPresets]); el resto de campos lo modifican. */
    val preset: String = "hombre_adulto",
    val name: String? = null,
    val gender: String? = null,      // hombre | mujer
    val age: String? = null,         // nino | adolescente | adulto | mayor
    val skin: String? = null,        // color #rrggbb o nombre de tono (ver CharacterParts.SKINS)
    val hair: String? = null,        // estilo (CharacterParts.HAIR)
    val hairColor: String? = null,
    val top: String? = null,         // prenda superior (CharacterParts.TOPS)
    val topColor: String? = null,
    val bottom: String? = null,      // pantalon | short | falda
    val bottomColor: String? = null,
    val shoes: String? = null,
    val accessories: List<String> = emptyList(), // gafas | barba | bigote | gorra | estetoscopio | mascarilla
)

/** Partes disponibles (catálogo cerrado: el compilador y la IA sólo pueden elegir de aquí). */
object CharacterParts {
    val SKINS = linkedMapOf(
        "clara" to "#f6d3b8", "media" to "#e0ac86", "morena" to "#b97c55", "oscura" to "#7a4a2e", "muy_clara" to "#fbe3d1",
    )
    val HAIR = listOf("corto", "peinado", "largo", "coleta", "mono", "rizado", "afro", "calvo", "canoso_corto")
    val HAIR_COLORS = linkedMapOf(
        "negro" to "#1f1a17", "castano" to "#5a3a22", "rubio" to "#d9b061", "pelirrojo" to "#b5532a", "canoso" to "#c9c9cc", "azul" to "#3a5cc7",
    )
    val TOPS = listOf("camiseta", "camisa", "sudadera", "vestido", "bata", "pijama", "uniforme_medico", "chaqueta", "bata_paciente")
    val BOTTOMS = listOf("pantalon", "short", "falda")
    val ACCESSORIES = listOf("gafas", "barba", "bigote", "gorra", "estetoscopio", "mascarilla")
    val GENDERS = listOf("hombre", "mujer")
    val AGES = listOf("nino", "adolescente", "adulto", "mayor")
}

/** Personajes listos para usar. */
object CharacterPresets {
    val ALL: Map<String, CharacterSpec> = linkedMapOf(
        "hombre_adulto" to CharacterSpec("hombre_adulto", gender = "hombre", age = "adulto", skin = "media", hair = "corto", hairColor = "castano", top = "camiseta", topColor = "#3d6fd1", bottom = "pantalon", bottomColor = "#2c3346", shoes = "#2b2b2b"),
        "mujer_adulta" to CharacterSpec("mujer_adulta", gender = "mujer", age = "adulto", skin = "clara", hair = "largo", hairColor = "castano", top = "camisa", topColor = "#e2566e", bottom = "pantalon", bottomColor = "#2f3a5a", shoes = "#3b2a2a"),
        "chico_joven" to CharacterSpec("chico_joven", gender = "hombre", age = "adolescente", skin = "morena", hair = "rizado", hairColor = "negro", top = "sudadera", topColor = "#f2a33a", bottom = "pantalon", bottomColor = "#34405e", shoes = "#f0f0f0"),
        "chica_joven" to CharacterSpec("chica_joven", gender = "mujer", age = "adolescente", skin = "media", hair = "coleta", hairColor = "negro", top = "camiseta", topColor = "#7c5cd6", bottom = "falda", bottomColor = "#2b2f45", shoes = "#f0f0f0"),
        "nino" to CharacterSpec("nino", gender = "hombre", age = "nino", skin = "clara", hair = "peinado", hairColor = "rubio", top = "camiseta", topColor = "#3fb37f", bottom = "short", bottomColor = "#3a4f7a", shoes = "#d04a3a"),
        "nina" to CharacterSpec("nina", gender = "mujer", age = "nino", skin = "morena", hair = "mono", hairColor = "negro", top = "vestido", topColor = "#f27fa8", bottom = "falda", bottomColor = "#f27fa8", shoes = "#5a3a8a"),
        "abuelo" to CharacterSpec("abuelo", gender = "hombre", age = "mayor", skin = "clara", hair = "canoso_corto", hairColor = "canoso", top = "camisa", topColor = "#8a7a5c", bottom = "pantalon", bottomColor = "#4a4136", shoes = "#3a2a1a", accessories = listOf("gafas", "bigote")),
        "abuela" to CharacterSpec("abuela", gender = "mujer", age = "mayor", skin = "media", hair = "mono", hairColor = "canoso", top = "chaqueta", topColor = "#7a5ca8", bottom = "falda", bottomColor = "#4b3d63", shoes = "#2b2b2b", accessories = listOf("gafas")),
        "doctora" to CharacterSpec("doctora", gender = "mujer", age = "adulto", skin = "morena", hair = "coleta", hairColor = "castano", top = "bata", topColor = "#ffffff", bottom = "pantalon", bottomColor = "#2a8c8c", shoes = "#f0f0f0", accessories = listOf("estetoscopio")),
        "doctor" to CharacterSpec("doctor", gender = "hombre", age = "adulto", skin = "clara", hair = "peinado", hairColor = "negro", top = "uniforme_medico", topColor = "#2fa3a3", bottom = "pantalon", bottomColor = "#2fa3a3", shoes = "#f0f0f0", accessories = listOf("estetoscopio", "gafas")),
        "paciente" to CharacterSpec("paciente", gender = "hombre", age = "adulto", skin = "media", hair = "corto", hairColor = "negro", top = "bata_paciente", topColor = "#9fc6e8", bottom = "pantalon", bottomColor = "#9fc6e8", shoes = "#d8d8d8"),
        "hombre_barba" to CharacterSpec("hombre_barba", gender = "hombre", age = "adulto", skin = "oscura", hair = "calvo", hairColor = "negro", top = "chaqueta", topColor = "#3b4a3a", bottom = "pantalon", bottomColor = "#252525", shoes = "#5a3a22", accessories = listOf("barba")),
        "mujer_afro" to CharacterSpec("mujer_afro", gender = "mujer", age = "adulto", skin = "oscura", hair = "afro", hairColor = "negro", top = "camiseta", topColor = "#f2c14e", bottom = "pantalon", bottomColor = "#3a3f6e", shoes = "#f0f0f0"),
    )

    /** Combina el preset con los cambios del proyecto y devuelve los colores ya resueltos. */
    fun resolve(spec: CharacterSpec): ResolvedCharacter {
        val base = ALL[spec.preset] ?: ALL.getValue("hombre_adulto")
        fun <T> pick(a: T?, b: T?, d: T): T = a ?: b ?: d
        val gender = pick(spec.gender, base.gender, "hombre")
        val age = pick(spec.age, base.age, "adulto")
        fun color(v: String?, table: Map<String, String>, d: String): Int {
            val s = v ?: d
            return Col.hex(table[s] ?: s)
        }
        return ResolvedCharacter(
            gender = gender, age = age,
            skin = color(spec.skin ?: base.skin, CharacterParts.SKINS, "media"),
            hair = pick(spec.hair, base.hair, "corto"),
            hairColor = color(spec.hairColor ?: base.hairColor, CharacterParts.HAIR_COLORS, "castano"),
            top = pick(spec.top, base.top, "camiseta"),
            topColor = Col.hex(spec.topColor ?: base.topColor ?: "#3d6fd1"),
            bottom = pick(spec.bottom, base.bottom, "pantalon"),
            bottomColor = Col.hex(spec.bottomColor ?: base.bottomColor ?: "#2c3346"),
            shoes = Col.hex(spec.shoes ?: base.shoes ?: "#2b2b2b"),
            accessories = (base.accessories + spec.accessories).toSet(),
        )
    }

    /** Errores de catálogo (piezas que no existen). */
    fun validate(spec: CharacterSpec, path: String): List<String> {
        val e = mutableListOf<String>()
        if (spec.preset !in ALL) e += "$path.preset: '${spec.preset}' no existe (${ALL.keys.joinToString()})"
        spec.gender?.let { if (it !in CharacterParts.GENDERS) e += "$path.gender: '$it' no existe" }
        spec.age?.let { if (it !in CharacterParts.AGES) e += "$path.age: '$it' no existe" }
        spec.hair?.let { if (it !in CharacterParts.HAIR) e += "$path.hair: '$it' no existe (${CharacterParts.HAIR.joinToString()})" }
        spec.top?.let { if (it !in CharacterParts.TOPS) e += "$path.top: '$it' no existe (${CharacterParts.TOPS.joinToString()})" }
        spec.bottom?.let { if (it !in CharacterParts.BOTTOMS) e += "$path.bottom: '$it' no existe" }
        spec.accessories.forEach { if (it !in CharacterParts.ACCESSORIES) e += "$path.accessories: '$it' no existe" }
        fun col(v: String?, table: Map<String, String>, f: String) {
            if (v != null && v !in table && runCatching { Col.hex(v) }.isFailure) e += "$path.$f: '$v' no es un color ni un nombre conocido"
        }
        col(spec.skin, CharacterParts.SKINS, "skin"); col(spec.hairColor, CharacterParts.HAIR_COLORS, "hairColor")
        col(spec.topColor, emptyMap(), "topColor"); col(spec.bottomColor, emptyMap(), "bottomColor"); col(spec.shoes, emptyMap(), "shoes")
        return e
    }
}

data class ResolvedCharacter(
    val gender: String, val age: String, val skin: Int, val hair: String, val hairColor: Int,
    val top: String, val topColor: Int, val bottom: String, val bottomColor: Int, val shoes: Int,
    val accessories: Set<String>,
) {
    val female get() = gender == "mujer"
    /** Escala global del cuerpo y escala relativa de la cabeza según la edad. */
    val bodyScale get() = when (age) { "nino" -> 0.62f; "adolescente" -> 0.9f; "mayor" -> 0.96f; else -> 1f }
    val headScale get() = when (age) { "nino" -> 1.32f; "adolescente" -> 1.06f; else -> 1f }
}

/**
 * Pose articulada. Ángulos en grados; 0 = el segmento cuelga hacia abajo y los positivos lo
 * llevan hacia delante (dirección en la que mira el personaje). Rodillas negativas = flexión.
 */
data class Pose(
    var rootX: Float = 0f, var rootY: Float = 0f,
    /** Rotación de todo el cuerpo alrededor de la cadera (90 = acostado). */
    var bodyRot: Float = 0f,
    var lean: Float = 0f, var headTilt: Float = 0f,
    /** -1..1: hacia dónde gira la cara (desplaza ojos, nariz y boca). */
    var headTurn: Float = 0.35f,
    var shoulderB: Float = 4f, var elbowB: Float = 8f, var shoulderF: Float = -4f, var elbowF: Float = 8f,
    var hipB: Float = 2f, var kneeB: Float = 0f, var hipF: Float = -2f, var kneeF: Float = 0f,
    /** Respiración (escala vertical del torso, 1 = reposo). */
    var breath: Float = 1f,
) {
    fun lerp(o: Pose, t: Float) = Pose(
        l(rootX, o.rootX, t), l(rootY, o.rootY, t), l(bodyRot, o.bodyRot, t), l(lean, o.lean, t), l(headTilt, o.headTilt, t),
        l(headTurn, o.headTurn, t), l(shoulderB, o.shoulderB, t), l(elbowB, o.elbowB, t), l(shoulderF, o.shoulderF, t),
        l(elbowF, o.elbowF, t), l(hipB, o.hipB, t), l(kneeB, o.kneeB, t), l(hipF, o.hipF, t), l(kneeF, o.kneeF, t), l(breath, o.breath, t),
    )
    private fun l(a: Float, b: Float, t: Float) = a + (b - a) * t
}

/** Expresión facial. */
data class Face(
    var eyeOpen: Float = 1f, var pupil: Float = 1f, var gazeX: Float = 0.3f, var gazeY: Float = 0f,
    /** Cejas: ángulo (positivo = preocupación, interior arriba; negativo = enfado) y altura. */
    var browAngle: Float = 0f, var browRaise: Float = 0f,
    var smile: Float = 0.25f, var mouthOpen: Float = 0f, var mouthWide: Float = 1f,
    var blush: Float = 0f, var tears: Float = 0f, var sweat: Float = 0f,
    /** Resplandor frío en la cara (pantalla del teléfono en la oscuridad). */
    var screenGlow: Float = 0f,
) {
    fun lerp(o: Face, t: Float) = Face(
        l(eyeOpen, o.eyeOpen, t), l(pupil, o.pupil, t), l(gazeX, o.gazeX, t), l(gazeY, o.gazeY, t), l(browAngle, o.browAngle, t),
        l(browRaise, o.browRaise, t), l(smile, o.smile, t), l(mouthOpen, o.mouthOpen, t), l(mouthWide, o.mouthWide, t),
        l(blush, o.blush, t), l(tears, o.tears, t), l(sweat, o.sweat, t), l(screenGlow, o.screenGlow, t),
    )
    private fun l(a: Float, b: Float, t: Float) = a + (b - a) * t

    companion object {
        val EXPRESSIONS: Map<String, Face> = linkedMapOf(
            "neutral" to Face(),
            "feliz" to Face(eyeOpen = 0.85f, smile = 1f, mouthOpen = 0.35f, blush = 0.5f, browRaise = 0.3f),
            "triste" to Face(eyeOpen = 0.7f, browAngle = 18f, smile = -0.8f, gazeY = 0.5f),
            "sorpresa" to Face(eyeOpen = 1.3f, pupil = 0.75f, browRaise = 1f, smile = 0f, mouthOpen = 0.8f, mouthWide = 0.6f),
            "miedo" to Face(eyeOpen = 1.35f, pupil = 0.6f, browAngle = 22f, browRaise = 0.8f, smile = -0.6f, mouthOpen = 0.55f, mouthWide = 0.8f, sweat = 1f),
            "enojo" to Face(eyeOpen = 0.8f, browAngle = -22f, browRaise = -0.3f, smile = -0.6f, mouthOpen = 0.15f),
            "cansado" to Face(eyeOpen = 0.45f, browAngle = 10f, smile = -0.2f, gazeY = 0.4f),
            "dormido" to Face(eyeOpen = 0f, smile = 0.1f),
            "pensativo" to Face(eyeOpen = 0.85f, gazeX = 0.6f, gazeY = -0.6f, browAngle = -6f, browRaise = 0.4f, smile = -0.1f),
            "asco" to Face(eyeOpen = 0.6f, browAngle = -12f, smile = -0.9f, mouthOpen = 0.2f, mouthWide = 0.8f),
            "curioso" to Face(eyeOpen = 1.1f, browRaise = 0.6f, browAngle = 6f, smile = 0.3f, gazeX = 0.7f),
        )
    }
}

/**
 * Dibuja un personaje en coordenadas locales: origen en el suelo entre los pies, mirando a
 * +x. El llamador aplica posición, escala y espejo (mirar a la izquierda).
 */
object CharacterDrawer {
    private const val HIP_Y = -330f
    private const val SHOULDER_Y = -560f
    private const val THIGH = 165f
    private const val SHIN = 150f
    private const val UPPER_ARM = 128f
    private const val FOREARM = 118f

    /** Posición local de la mano delantera (para sujetar objetos). Calculada con la misma pose. */
    fun frontHand(c: ResolvedCharacter, p: Pose): Pair<Float, Float> {
        val sh = shoulderPos(c, p, front = true)
        return limbEnd(sh.first, sh.second, p.shoulderF + p.lean, p.elbowF, UPPER_ARM, FOREARM)
    }

    /** Posición local del centro de la cabeza. */
    fun headCenter(c: ResolvedCharacter, p: Pose): Pair<Float, Float> {
        val (nx, ny) = torsoTop(p)
        val hs = c.headScale
        return rot(nx, ny - 78f * hs, nx, ny, p.lean)
    }

    private fun torsoTop(p: Pose): Pair<Float, Float> = rot(0f, SHOULDER_Y - 10f, 0f, HIP_Y, p.lean)

    private fun shoulderPos(c: ResolvedCharacter, p: Pose, front: Boolean): Pair<Float, Float> {
        val half = if (c.female) 54f else 62f
        val x = if (front) half * 0.55f else -half * 0.55f
        return rot(x, SHOULDER_Y + 14f, 0f, HIP_Y, p.lean)
    }

    fun draw(g: Gfx, c: ResolvedCharacter, p: Pose, f: Face, light: Light) {
        g.save()
        g.translate(p.rootX, p.rootY)
        if (p.bodyRot != 0f) {
            g.translate(0f, HIP_Y)
            g.rotate(-p.bodyRot)
            g.translate(0f, -HIP_Y)
        }
        val skin = light.lit(c.skin)
        val skinDark = Col.darker(skin, 0.14f)
        val top = light.lit(c.topColor)
        val bottom = light.lit(c.bottomColor)
        val shoes = light.lit(c.shoes)
        val longSleeve = c.top in setOf("camisa", "sudadera", "bata", "pijama", "chaqueta", "uniforme_medico")
        val farShade = -0.18f

        // --- brazo trasero ---------------------------------------------------------------
        drawArm(g, c, p, front = false, skin = Col.shade(skin, farShade), sleeve = Col.shade(top, farShade), longSleeve = longSleeve)
        // --- piernas ------------------------------------------------------------------------
        drawLeg(g, c, p, front = false, legColor = Col.shade(bottom, farShade), skin = Col.shade(skin, farShade), shoes = Col.shade(shoes, farShade))
        drawLeg(g, c, p, front = true, legColor = bottom, skin = skin, shoes = shoes)
        // --- torso ----------------------------------------------------------------------------
        g.save()
        g.translate(0f, HIP_Y); g.rotate(p.lean); g.scale(1f, p.breath); g.translate(0f, -HIP_Y)
        drawTorso(g, c, top, bottom, light)
        g.restore()
        // --- cabeza ---------------------------------------------------------------------------
        val (hx, hy) = headCenter(c, p)
        // cuello
        val (tx, ty) = torsoTop(p)
        g.line(tx, ty + 6f, hx * 0.9f + tx * 0.1f, hy + 40f * c.headScale, Paint.of(skinDark), 30f)
        g.save()
        g.translate(hx, hy); g.rotate(p.headTilt + p.lean * 0.3f); g.scale(c.headScale, c.headScale)
        drawHead(g, c, p, f, skin, light)
        g.restore()
        // --- brazo delantero ------------------------------------------------------------------
        drawArm(g, c, p, front = true, skin = skin, sleeve = top, longSleeve = longSleeve)
        if ("estetoscopio" in c.accessories) drawStethoscope(g, p, light)
        g.restore()
    }

    private fun drawTorso(g: Gfx, c: ResolvedCharacter, top: Int, bottom: Int, light: Light) {
        val sw = if (c.female) 58f else 70f
        val hw = if (c.female) 60f else 54f
        val waist = if (c.female) 46f else 52f
        val y0 = SHOULDER_Y - 6f
        val y1 = HIP_Y + 12f
        val ym = (y0 + y1) / 2 + 20f
        val body = VPath().moveTo(-sw + 18f, y0)
            .lineTo(sw - 18f, y0).quadTo(sw + 2f, y0, sw + 2f, y0 + 26f)
            .quadTo(waist + 6f, ym, hw, y1).lineTo(-hw, y1)
            .quadTo(-waist - 6f, ym, -sw - 2f, y0 + 26f).quadTo(-sw - 2f, y0, -sw + 18f, y0).close()
        // Cintura / pantalón bajo la prenda
        g.fill(VPath().roundRect(-hw, y1 - 30f, hw * 2, 50f, 16f), Paint.of(bottom))
        val shade = Paint.Linear(-sw, 0f, sw, 0f, intArrayOf(Col.lighter(top, 0.06f), top, Col.darker(top, 0.16f)), floatArrayOf(0f, 0.55f, 1f))
        when (c.top) {
            "vestido", "bata_paciente" -> {
                val skirt = VPath().moveTo(-hw + 2f, y1 - 26f).lineTo(hw - 2f, y1 - 26f).lineTo(hw + 34f, y1 + 150f)
                    .quadTo(0f, y1 + 166f, -hw - 34f, y1 + 150f).close()
                g.fill(skirt, Paint.of(Col.darker(top, 0.05f)))
                g.fill(body, shade)
            }
            "bata" -> {
                g.fill(body, shade)
                // Faldón de la bata que cae por delante de la cadera
                val coat = VPath().moveTo(-hw - 4f, y1 - 40f).lineTo(hw + 4f, y1 - 40f).lineTo(hw + 14f, y1 + 120f)
                    .lineTo(-hw - 14f, y1 + 120f).close()
                g.fill(coat, Paint.of(Col.darker(top, 0.06f)))
                g.line(0f, y0 + 20f, 0f, y1 + 118f, Paint.of(Col.darker(top, 0.22f)), 3f)
                g.fill(VPath().roundRect(18f, ym, 32f, 34f, 6f), Paint.of(Col.darker(top, 0.12f)))
            }
            else -> g.fill(body, shade)
        }
        // Detalles de prenda
        val detail = Paint.of(Col.darker(top, 0.25f))
        when (c.top) {
            "camisa", "chaqueta" -> {
                g.fill(VPath().moveTo(-20f, y0).lineTo(0f, y0 + 34f).lineTo(20f, y0).close(), Paint.of(light.lit(Col.hex(if (c.top == "camisa") "#f4f4f4" else "#2b2b2b"))))
                g.line(0f, y0 + 34f, 0f, y1 - 6f, detail, 3f)
                for (i in 0..2) g.fillCircle(6f, y0 + 60f + i * 50f, 4f, detail)
            }
            "sudadera" -> {
                g.fill(VPath().roundRect(-34f, ym - 6f, 68f, 50f, 14f), Paint.of(Col.darker(top, 0.1f)))
                g.stroke(VPath().moveTo(-34f, y0 + 4f).quadTo(0f, y0 + 40f, 34f, y0 + 4f), Paint.of(Col.darker(top, 0.2f)), 10f)
            }
            "uniforme_medico" -> g.fill(VPath().moveTo(-24f, y0).lineTo(0f, y0 + 44f).lineTo(24f, y0).close(), Paint.of(Col.darker(top, 0.2f)))
            "pijama", "bata_paciente" -> for (i in 0..3) g.fillCircle(-26f + (i % 2) * 50f, y0 + 50f + i * 46f, 7f, Paint.of(Col.lighter(top, 0.35f)))
            "camiseta" -> g.stroke(VPath().moveTo(-22f, y0 + 1f).quadTo(0f, y0 + 22f, 22f, y0 + 1f), Paint.of(Col.darker(top, 0.18f)), 6f)
            "bata" -> {
                g.stroke(VPath().moveTo(-26f, y0).lineTo(-6f, y0 + 120f), detail, 4f)
                g.stroke(VPath().moveTo(26f, y0).lineTo(6f, y0 + 120f), detail, 4f)
            }
        }
    }

    private fun drawLeg(g: Gfx, c: ResolvedCharacter, p: Pose, front: Boolean, legColor: Int, skin: Int, shoes: Int) {
        val hx = if (front) 22f else -22f
        val hip = rot(hx, HIP_Y, 0f, HIP_Y, 0f)
        val a1 = if (front) p.hipF else p.hipB
        val k = if (front) p.kneeF else p.kneeB
        val (kx, ky) = seg(hip.first, hip.second, a1, THIGH)
        val (fx, fy) = seg(kx, ky, a1 + k, SHIN)
        val pantsLong = c.bottom == "pantalon"
        val skirt = c.bottom == "falda" || c.top == "vestido"
        if (pantsLong) {
            g.line(hip.first, hip.second, kx, ky, Paint.of(legColor), 46f)
            g.line(kx, ky, fx, fy, Paint.of(legColor), 40f)
        } else {
            g.line(hip.first, hip.second, kx, ky, Paint.of(skin), 36f)
            g.line(kx, ky, fx, fy, Paint.of(skin), 32f)
            if (!skirt) g.line(hip.first, hip.second, hip.first + (kx - hip.first) * 0.55f, hip.second + (ky - hip.second) * 0.55f, Paint.of(legColor), 48f)
        }
        // Zapato: apunta hacia delante, perpendicular a la espinilla
        val ang = a1 + k
        val dx = cos(rad(ang)); val dy = -sin(rad(ang))
        val toeX = fx + dx * 34f; val toeY = fy + dy * 34f
        g.stroke(VPath().moveTo(fx - dx * 10f, fy - dy * 10f).lineTo(toeX, toeY), Paint.of(shoes), 30f)
    }

    private fun drawArm(g: Gfx, c: ResolvedCharacter, p: Pose, front: Boolean, skin: Int, sleeve: Int, longSleeve: Boolean) {
        val (sx, sy) = shoulderPos(c, p, front)
        val a1 = (if (front) p.shoulderF else p.shoulderB) + p.lean
        val e = if (front) p.elbowF else p.elbowB
        val (ex, ey) = seg(sx, sy, a1, UPPER_ARM)
        val (hx, hy) = seg(ex, ey, a1 + e, FOREARM)
        val w1 = if (c.female) 28f else 32f
        if (longSleeve) {
            g.line(sx, sy, ex, ey, Paint.of(sleeve), w1 + 4f)
            g.line(ex, ey, hx, hy, Paint.of(sleeve), w1)
            // puño
            val (cx, cy) = seg(ex, ey, a1 + e, FOREARM - 14f)
            g.line(cx, cy, hx, hy, Paint.of(Col.darker(sleeve, 0.1f)), w1 + 2f)
        } else {
            g.line(sx, sy, ex, ey, Paint.of(skin), w1 - 4f)
            g.line(ex, ey, hx, hy, Paint.of(skin), w1 - 6f)
            val (mx, my) = seg(sx, sy, a1, UPPER_ARM * 0.5f)
            g.line(sx, sy, mx, my, Paint.of(sleeve), w1 + 8f)
        }
        // Mano
        g.fillCircle(hx, hy + 4f, if (c.female) 17f else 19f, Paint.of(skin))
    }

    /** Sólo la cabeza, centrada en el origen (vista cenital, primeros planos frontales). */
    fun drawHeadOnly(g: Gfx, c: ResolvedCharacter, p: Pose, f: Face, light: Light) {
        g.save(); g.scale(c.headScale, c.headScale)
        drawHead(g, c, p, f, light.lit(c.skin), light)
        g.restore()
    }

    private fun drawHead(g: Gfx, c: ResolvedCharacter, p: Pose, f: Face, skin: Int, light: Light) {
        val hair = light.lit(c.hairColor)
        val turn = p.headTurn.coerceIn(-1f, 1f)
        val ox = turn * 14f
        // Pelo trasero
        when (c.hair) {
            "largo" -> g.fill(VPath().roundRect(-66f, -50f, 132f, 150f, 50f), Paint.of(Col.darker(hair, 0.12f)))
            "coleta" -> g.fill(VPath().ellipse(-70f - ox, 10f, 26f, 58f), Paint.of(Col.darker(hair, 0.1f)))
            "mono" -> g.fillCircle(0f - ox * 0.5f, -78f, 34f, Paint.of(Col.darker(hair, 0.08f)))
            "afro" -> g.fillCircle(0f, -24f, 96f, Paint.of(Col.darker(hair, 0.05f)))
        }
        // Orejas
        g.fillEllipse(-62f + ox * 0.3f, 6f, 13f, 18f, Paint.of(Col.darker(skin, 0.08f)))
        g.fillEllipse(62f + ox * 0.3f, 6f, 13f, 18f, Paint.of(Col.darker(skin, 0.08f)))
        // Cabeza
        val headPaint = Paint.Radial(-14f + ox, -18f, 90f, intArrayOf(Col.lighter(skin, 0.07f), skin, Col.darker(skin, 0.1f)), floatArrayOf(0f, 0.7f, 1f))
        g.fill(VPath().ellipse(0f, 0f, 60f, 68f), headPaint)
        if (f.screenGlow > 0f) g.fill(VPath().ellipse(0f, 0f, 60f, 68f), Paint.glow(ox * 2f, 30f, 110f, Col.withA(Col.hex("#9fd8ff"), 0.55f * f.screenGlow)))
        // Mejillas
        if (f.blush > 0f) {
            val bp = Paint.of(Col.withA(Col.hex("#ff7a8a"), 0.35f * f.blush))
            g.fill(VPath().ellipse(-32f + ox, 22f, 15f, 9f), bp)
            g.fill(VPath().ellipse(32f + ox, 22f, 15f, 9f), bp)
        }
        drawEyes(g, c, f, ox, skin)
        // Nariz
        g.stroke(VPath().moveTo(ox * 1.3f + 2f, 4f).quadTo(ox * 1.3f + 10f, 22f, ox * 1.3f - 2f, 26f), Paint.of(Col.darker(skin, 0.22f)), 4f)
        drawMouth(g, f, ox, skin)
        if ("barba" in c.accessories) {
            g.fill(VPath().moveTo(-56f, 6f).quadTo(-50f, 70f, 0f, 74f).quadTo(50f, 70f, 56f, 6f).quadTo(30f, 40f, 0f, 44f).quadTo(-30f, 40f, -56f, 6f).close(), Paint.of(hair))
            drawMouth(g, f, ox, skin)
        }
        if ("bigote" in c.accessories) g.fill(VPath().ellipse(ox * 1.2f, 33f, 22f, 6f), Paint.of(hair))
        if ("mascarilla" in c.accessories) g.fill(VPath().roundRect(-46f + ox * 0.6f, 8f, 92f, 52f, 18f), Paint.of(light.lit(Col.hex("#bfe6f2"))))
        // Pelo delantero
        when (c.hair) {
            "corto" -> g.fill(VPath().moveTo(-62f, -8f).cubicTo(-70f, -80f, 66f, -92f, 62f, -10f).quadTo(40f, -40f, 10f, -44f).quadTo(-30f, -46f, -62f, -8f).close(), Paint.of(hair))
            "peinado" -> g.fill(VPath().moveTo(-62f, -4f).cubicTo(-72f, -90f, 70f, -96f, 62f, -6f).quadTo(56f, -52f, -20f, -48f).quadTo(-44f, -34f, -62f, -4f).close(), Paint.of(hair))
            "largo" -> g.fill(VPath().moveTo(-64f, 40f).cubicTo(-80f, -96f, 80f, -96f, 64f, 40f).quadTo(58f, -30f, 18f, -46f).quadTo(-40f, -36f, -48f, 30f).close(), Paint.of(hair))
            "coleta", "mono" -> g.fill(VPath().moveTo(-62f, -2f).cubicTo(-70f, -88f, 70f, -88f, 62f, -2f).quadTo(48f, -48f, 0f, -50f).quadTo(-48f, -48f, -62f, -2f).close(), Paint.of(hair))
            "rizado" -> for (i in 0..8) { val a = rad(200f + i * 17.5f); g.fillCircle(cos(a) * 58f, sin(a) * 62f - 6f, 24f, Paint.of(if (i % 2 == 0) hair else Col.darker(hair, 0.08f))) }
            "afro" -> g.fill(VPath().moveTo(-60f, -4f).cubicTo(-64f, -70f, 64f, -70f, 60f, -4f).quadTo(30f, -36f, 0f, -36f).quadTo(-30f, -36f, -60f, -4f).close(), Paint.of(hair))
            "canoso_corto" -> {
                g.fill(VPath().ellipse(-56f, -10f, 14f, 26f), Paint.of(hair)); g.fill(VPath().ellipse(56f, -10f, 14f, 26f), Paint.of(hair))
                g.stroke(VPath().moveTo(-50f, -44f).quadTo(0f, -74f, 50f, -44f), Paint.of(Col.withA(hair, 0.6f)), 6f)
            }
            "calvo" -> g.fill(VPath().ellipse(-12f + ox, -46f, 22f, 10f), Paint.of(Col.withA(Col.WHITE, 0.15f)))
        }
        if ("gorra" in c.accessories) {
            g.fill(VPath().moveTo(-64f, -26f).cubicTo(-64f, -96f, 64f, -96f, 64f, -26f).close(), Paint.of(light.lit(Col.hex("#d9443a"))))
            g.fill(VPath().ellipse(46f + ox, -26f, 44f, 10f), Paint.of(light.lit(Col.hex("#b3352d"))))
        }
        if ("gafas" in c.accessories) {
            val gp = Paint.of(light.lit(Col.hex("#2a2a2a")))
            g.stroke(VPath().roundRect(-44f + ox, -16f, 36f, 28f, 9f), gp, 4f)
            g.stroke(VPath().roundRect(8f + ox, -16f, 36f, 28f, 9f), gp, 4f)
            g.line(-8f + ox, -6f, 8f + ox, -6f, gp, 4f)
        }
        if (f.sweat > 0f) {
            val sw = Col.withA(Col.hex("#9fd6ff"), 0.85f * f.sweat)
            g.fill(VPath().moveTo(56f, -40f).quadTo(66f, -18f, 56f, -14f).quadTo(46f, -18f, 56f, -40f).close(), Paint.of(sw))
        }
        if (f.tears > 0f) {
            val tp = Paint.of(Col.withA(Col.hex("#7cc8ff"), 0.9f))
            val len = 30f + 40f * f.tears
            g.line(-22f + ox, 12f, -24f + ox, 12f + len, tp, 7f)
            g.line(22f + ox, 12f, 24f + ox, 12f + len, tp, 7f)
        }
    }

    private fun drawEyes(g: Gfx, c: ResolvedCharacter, f: Face, ox: Float, skin: Int) {
        val open = f.eyeOpen.coerceIn(0f, 1.4f)
        for (side in intArrayOf(-1, 1)) {
            val ex = side * 23f + ox
            val ey = -6f
            val rx = 12f * (if (c.age == "nino") 1.15f else 1f)
            val ry = 14f * (if (c.age == "nino") 1.15f else 1f) * (0.75f + 0.25f * open.coerceAtMost(1.3f))
            if (open < 0.12f) {
                // Ojo cerrado: curva
                g.stroke(VPath().moveTo(ex - rx, ey + 2f).quadTo(ex, ey + 9f, ex + rx, ey + 2f), Paint.of(Col.hex("#2a1d18")), 4f)
            } else {
                g.fill(VPath().ellipse(ex, ey, rx, ry), Paint.of(Col.hex("#fbfbfb")))
                val pr = 7.5f * f.pupil
                val px = ex + f.gazeX * (rx - pr - 1f)
                val py = ey + f.gazeY * (ry - pr - 1f)
                g.fillCircle(px, py, pr, Paint.of(Col.hex("#3a2a22")))
                g.fillCircle(px - pr * 0.35f, py - pr * 0.4f, pr * 0.32f, Paint.of(Col.WHITE))
                // Párpado superior: cubre según apertura
                if (open < 1f) {
                    val lid = ey - ry + 2f * ry * (1f - open)
                    g.fill(VPath().moveTo(ex - rx - 2f, ey - ry - 3f).lineTo(ex + rx + 2f, ey - ry - 3f).lineTo(ex + rx + 2f, lid)
                        .quadTo(ex, lid + 4f, ex - rx - 2f, lid).close(), Paint.of(skin))
                    g.stroke(VPath().moveTo(ex - rx, lid).quadTo(ex, lid + 4f, ex + rx, lid), Paint.of(Col.darker(skin, 0.35f)), 3f)
                }
            }
            // Ceja
            val by = ey - 24f - f.browRaise * 9f
            // Extremo interior (hacia la nariz) sube con ángulo positivo (preocupación/miedo)
            val browCol = if (c.hair == "calvo") Col.hex("#3a2a22") else Col.darker(c.hairColor, 0.1f)
            g.stroke(VPath().moveTo(ex - side * 13f, by - f.browAngle * 0.28f).lineTo(ex + side * 13f, by + f.browAngle * 0.28f), Paint.of(browCol), 6f)
        }
    }

    private fun drawMouth(g: Gfx, f: Face, ox: Float, skin: Int) {
        val mx = ox * 1.2f
        val my = 40f
        val w = 18f * f.mouthWide
        val curve = f.smile * 10f
        if (f.mouthOpen < 0.08f) {
            g.stroke(VPath().moveTo(mx - w, my - curve * 0.4f).quadTo(mx, my + curve, mx + w, my - curve * 0.4f), Paint.of(Col.hex("#6e2b2b")), 5f)
        } else {
            val h = 4f + 20f * f.mouthOpen
            val top = my - curve * 0.3f
            val path = VPath().moveTo(mx - w, top).quadTo(mx, top + curve * 0.6f, mx + w, top)
                .quadTo(mx + w * 0.8f, top + h + curve * 0.4f, mx, top + h + curve * 0.5f)
                .quadTo(mx - w * 0.8f, top + h + curve * 0.4f, mx - w, top).close()
            g.fill(path, Paint.of(Col.hex("#5a1f22")))
            if (f.smile > 0.4f) g.fill(VPath().roundRect(mx - w * 0.7f, top + 1f, w * 1.4f, h * 0.28f, 3f), Paint.of(Col.hex("#f7f3ee")))
            g.fill(VPath().ellipse(mx, top + h * 0.8f + curve * 0.3f, w * 0.45f, h * 0.22f), Paint.of(Col.hex("#d9606a")))
        }
    }

    private fun drawStethoscope(g: Gfx, p: Pose, light: Light) {
        val (tx, ty) = torsoTop(p)
        val col = Paint.of(light.lit(Col.hex("#30343c")))
        g.stroke(VPath().moveTo(tx - 30f, ty + 4f).quadTo(tx - 34f, ty + 120f, tx + 4f, ty + 130f).quadTo(tx + 34f, ty + 120f, tx + 30f, ty + 4f), col, 6f)
        g.fillCircle(tx + 4f, ty + 136f, 12f, Paint.of(light.lit(Col.hex("#b9c2cc"))))
    }

    // --- geometría ------------------------------------------------------------------------
    private fun rad(d: Float) = (d * PI / 180.0).toFloat()

    /** Extremo de un segmento de longitud [len] que parte de (x,y) con ángulo [a] (0 = abajo, + = delante). */
    private fun seg(x: Float, y: Float, a: Float, len: Float) = Pair(x + sin(rad(a)) * len, y + cos(rad(a)) * len)

    private fun limbEnd(x: Float, y: Float, a1: Float, a2: Float, l1: Float, l2: Float): Pair<Float, Float> {
        val (ex, ey) = seg(x, y, a1, l1)
        return seg(ex, ey, a1 + a2, l2)
    }

    /** Rota (x,y) alrededor de (px,py) [deg] grados (inclinación hacia delante = positivo). */
    private fun rot(x: Float, y: Float, px: Float, py: Float, deg: Float): Pair<Float, Float> {
        if (abs(deg) < 1e-4f) return Pair(x, y)
        val a = rad(deg)
        val dx = x - px; val dy = y - py
        return Pair(px + dx * cos(a) - dy * sin(a), py + dx * sin(a) + dy * cos(a))
    }
}

/** Iluminación ambiental de la escena: tinte multiplicativo + exposición. */
data class Light(val tint: Int = Col.WHITE, val exposure: Float = 1f) {
    fun lit(c: Int): Int {
        if (tint == Col.WHITE && exposure == 1f) return c
        val m = Col.mul(c, tint)
        return if (exposure == 1f) m else Col.shade(m, (exposure - 1f).coerceIn(-1f, 1f))
    }
}
