package com.viralstudio.ai.engine.gl

import android.content.res.AssetManager
import android.opengl.GLES30
import com.viralstudio.ai.core.math.Mat4
import com.viralstudio.ai.engine.scene.FrameState
import com.viralstudio.ai.engine.scene.Geometry
import com.viralstudio.ai.engine.scene.Scene3D
import com.viralstudio.ai.engine.scene.SceneElement
import com.viralstudio.ai.engine.scene.SceneEvaluator
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Dibuja una [Scene3D] con OpenGL ES 3.0. Debe crearse, usarse y liberarse SIEMPRE en el
 * mismo hilo con un contexto EGL activo (el de la vista previa o el del exportador).
 *
 * Orden de pasadas: fondo → estrellas → planeta → partículas → atmósfera → sol → viñeta → títulos.
 */
class SceneRenderer(assets: AssetManager) {

    private val bgProgram = GlProgram.fromAssets(assets, "fullscreen.vert", "background.frag")
    private val starProgram = GlProgram.fromAssets(assets, "stars.vert", "stars.frag")
    private val planetProgram = GlProgram.fromAssets(assets, "planet.vert", "planet.frag")
    private val atmoProgram = GlProgram.fromAssets(assets, "planet.vert", "atmosphere.frag")
    private val particleProgram = GlProgram.fromAssets(assets, "particles.vert", "particles.frag")
    private val sunProgram = GlProgram.fromAssets(assets, "fullscreen.vert", "sunglow.frag")
    private val vignetteProgram = GlProgram.fromAssets(assets, "fullscreen.vert", "vignette.frag")
    private val titleProgram = GlProgram.fromAssets(assets, "title.vert", "title.frag")

    private val quad = GlMesh(Geometry.fullscreenQuad, intArrayOf(2))
    private val sphere = Geometry.uvSphere(128, 64).let { GlMesh(it.vertices, intArrayOf(3, 2), it.indices) }

    private var scene: Scene3D? = null
    private val starMeshes = HashMap<SceneElement.Starfield, GlMesh>()
    private val ringMeshes = HashMap<SceneElement.ParticleRing, GlMesh>()
    private val titleTextures = HashMap<SceneElement.Title, TitleTexture>()

    init {
        checkGl("SceneRenderer.init")
    }

    /** Prepara los recursos de GPU de la escena (estrellas, partículas, textos). */
    fun setScene(newScene: Scene3D) {
        val errors = newScene.validate()
        require(errors.isEmpty()) { "Escena inválida: ${errors.joinToString()}" }
        releaseSceneResources()
        scene = newScene
        newScene.elements.forEach { e ->
            when (e) {
                is SceneElement.Starfield -> {
                    val d = Geometry.starfield(e.count, e.radius, e.seed)
                    if (d.vertexCount > 0) starMeshes[e] = GlMesh(d.vertices, intArrayOf(3, 3))
                }
                is SceneElement.ParticleRing -> {
                    val d = Geometry.particleRing(e.count, e.innerRadius, e.outerRadius, e.thickness, e.speed, e.seed)
                    if (d.vertexCount > 0) ringMeshes[e] = GlMesh(d.vertices, intArrayOf(4, 2))
                }
                is SceneElement.Title -> titleTextures[e] = TitleTexture(e)
                else -> Unit
            }
        }
        checkGl("setScene")
    }

    /** Dibuja el [frame] de la escena actual en el framebuffer activo de tamaño [width]×[height]. */
    fun render(frame: Int, width: Int, height: Int): FrameState {
        val sc = scene ?: throw IllegalStateException("No hay escena cargada")
        val fs = SceneEvaluator.evaluate(sc, frame)
        val aspect = width.toFloat() / height
        val resScale = height / 1920f

        GLES30.glViewport(0, 0, width, height)
        GLES30.glDepthMask(true)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        // 1. Fondo
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        val bg = sc.elements.filterIsInstance<SceneElement.Background>().firstOrNull() ?: SceneElement.Background()
        val eye = fs.camera.eye
        val yaw = atan2(eye.x, eye.z)
        val pitch = atan2(eye.y, sqrt(eye.x * eye.x + eye.z * eye.z))
        bgProgram.use()
        bgProgram.set3f("uTop", bg.topColor.toArray())
        bgProgram.set3f("uBottom", bg.bottomColor.toArray())
        bgProgram.set3f("uNebula", bg.nebulaColor.toArray())
        bgProgram.set1f("uNebulaIntensity", bg.nebulaIntensity)
        bgProgram.set1f("uTime", fs.timeSeconds)
        bgProgram.set1f("uSeed", (bg.seed % 997).toFloat())
        bgProgram.set1f("uAspect", aspect)
        bgProgram.set2f("uParallax", -yaw * 0.35f, -pitch * 0.35f)
        quad.draw(GLES30.GL_TRIANGLE_STRIP)

        // 2. Estrellas (sólo rotación de cámara: están "en el infinito")
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        val viewRot = fs.camera.view.m.copyOf().also { it[12] = 0f; it[13] = 0f; it[14] = 0f }
        val skyViewProj = (fs.camera.projection * Mat4(viewRot)).m
        starMeshes.forEach { (e, mesh) ->
            starProgram.use()
            starProgram.setMat4("uViewProj", skyViewProj)
            starProgram.set1f("uTime", fs.timeSeconds)
            starProgram.set1f("uPointScale", resScale.coerceAtLeast(0.35f))
            starProgram.set1f("uTwinkle", e.twinkle)
            mesh.draw(GLES30.GL_POINTS)
        }

        // 3. Planeta (opaco, escribe profundidad)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LESS)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        val viewProj = fs.camera.viewProjection.m
        fs.planets.forEach { p ->
            val e = p.element
            planetProgram.use()
            planetProgram.setMat4("uModel", p.model.m)
            planetProgram.setMat4("uViewProj", viewProj)
            planetProgram.setMat3("uNormalMat", p.model.upper3x3())
            planetProgram.set1f("uShellScale", 1f)
            planetProgram.set3f("uSunDir", fs.sunDirection.toArray())
            planetProgram.set3f("uSunColor", sc.sun.color.toArray())
            planetProgram.set1f("uSunIntensity", sc.sun.intensity)
            planetProgram.set3f("uCamPos", eye.toArray())
            planetProgram.set1f("uTime", fs.timeSeconds)
            planetProgram.set1f("uSeed", (e.seed % 997).toFloat())
            planetProgram.set1f("uCloudCoverage", e.cloudCoverage)
            planetProgram.set1f("uCityLights", e.cityLights)
            planetProgram.set1f("uExposure", sc.exposure)
            planetProgram.set3f("uOceanDeep", e.oceanDeep.toArray())
            planetProgram.set3f("uOceanShallow", e.oceanShallow.toArray())
            planetProgram.set3f("uLandLow", e.landLow.toArray())
            planetProgram.set3f("uLandHigh", e.landHigh.toArray())
            planetProgram.set3f("uAtmo", e.atmosphereColor.toArray())
            sphere.draw(GLES30.GL_TRIANGLES)
        }

        // 4. Partículas orbitales (prueba de profundidad, sin escritura, aditivas)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        fs.rings.forEach { r ->
            if (r.opacity <= 0f) return@forEach
            val mesh = ringMeshes[r.element] ?: return@forEach
            particleProgram.use()
            particleProgram.setMat4("uModel", r.model.m)
            particleProgram.setMat4("uViewProj", viewProj)
            particleProgram.set1f("uTime", fs.timeSeconds)
            particleProgram.set1f("uSizePx", r.element.sizePx)
            particleProgram.set1f("uResScale", resScale)
            particleProgram.set1f("uOpacity", r.opacity)
            particleProgram.set3f("uColorA", r.element.colorA.toArray())
            particleProgram.set3f("uColorB", r.element.colorB.toArray())
            mesh.draw(GLES30.GL_POINTS)
        }

        // 5. Atmósfera (caras traseras de la capa exterior)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_FRONT)
        fs.planets.forEach { p ->
            val shell = 1f + p.element.atmosphereThickness.coerceIn(0.01f, 0.3f)
            atmoProgram.use()
            atmoProgram.setMat4("uModel", p.model.m)
            atmoProgram.setMat4("uViewProj", viewProj)
            atmoProgram.setMat3("uNormalMat", p.model.upper3x3())
            atmoProgram.set1f("uShellScale", shell)
            atmoProgram.set3f("uSunDir", fs.sunDirection.toArray())
            atmoProgram.set3f("uCamPos", eye.toArray())
            atmoProgram.set3f("uAtmo", p.element.atmosphereColor.toArray())
            atmoProgram.set1f("uEdge", sqrt(1f - 1f / (shell * shell)))
            atmoProgram.set1f("uIntensity", 1f)
            sphere.draw(GLES30.GL_TRIANGLES)
        }
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)

        // 6. Sol y destellos de lente
        if (fs.sunVisibility > 0.001f && sc.sun.glow > 0f) {
            sunProgram.use()
            sunProgram.set2f("uSun", fs.sunNdcX, fs.sunNdcY)
            sunProgram.set1f("uAspect", aspect)
            sunProgram.set1f("uVisibility", fs.sunVisibility)
            sunProgram.set1f("uGlow", sc.sun.glow)
            sunProgram.set3f("uColor", sc.sun.color.toArray())
            quad.draw(GLES30.GL_TRIANGLE_STRIP)
        }

        // 7. Viñeta (multiplica el destino)
        if (sc.vignette > 0f) {
            GLES30.glBlendFunc(GLES30.GL_ZERO, GLES30.GL_SRC_COLOR)
            vignetteProgram.use()
            vignetteProgram.set1f("uAmount", sc.vignette.coerceIn(0f, 1f))
            vignetteProgram.set1f("uAspect", aspect)
            quad.draw(GLES30.GL_TRIANGLE_STRIP)
        }

        // 8. Títulos (alfa premultiplicado)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        fs.titles.forEach { t ->
            if (t.opacity <= 0f) return@forEach
            val tex = titleTextures[t.element] ?: return@forEach
            titleProgram.use()
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.textureId)
            titleProgram.set1i("uTex", 0)
            titleProgram.set1f("uOpacity", t.opacity)
            titleProgram.set2f(
                "uHalfSize",
                tex.widthPx / tex.referenceWidth.toFloat() * t.scale,
                // Altura relativa a la anchura de referencia: conserva la proporción del bitmap.
                tex.heightPx * aspect / tex.referenceWidth.toFloat() * t.scale,
            )
            titleProgram.set2f("uCenter", 0f, t.element.y + t.offsetY)
            quad.draw(GLES30.GL_TRIANGLE_STRIP)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
        checkGl("render frame $frame")
        return fs
    }

    private fun releaseSceneResources() {
        starMeshes.values.forEach { it.release() }
        ringMeshes.values.forEach { it.release() }
        titleTextures.values.forEach { it.release() }
        starMeshes.clear(); ringMeshes.clear(); titleTextures.clear()
    }

    fun release() {
        releaseSceneResources()
        listOf(bgProgram, starProgram, planetProgram, atmoProgram, particleProgram, sunProgram, vignetteProgram, titleProgram)
            .forEach { it.release() }
        quad.release()
        sphere.release()
    }
}
