package com.viralstudio.ai.render

import android.opengl.GLES30
import com.viralstudio.ai.engine.gl.GlException
import com.viralstudio.ai.engine.project.DrawItem
import com.viralstudio.ai.engine.project.FrameScene
import com.viralstudio.ai.engine.project.M4
import com.viralstudio.ai.engine.project.ProceduralTextures
import com.viralstudio.ai.engine.project.QualityLevel
import com.viralstudio.ai.engine.project.SceneFrame
import com.viralstudio.ai.engine.project.ShaderSource
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Ejecutor GLES 3.0 del motor v2. Dibuja un [FrameScene] (evaluado por
 * [com.viralstudio.ai.engine.project.ProjectEvaluator]) con los shaders de assets/shaders/v2.
 * Las pasadas son las mismas que las del arnés de verificación tools/render-preview/harness-v2.js:
 *
 *  1. sombras (mapa de profundidad con comparación ⇒ PCF por hardware);
 *  2. escena en un FBO MSAA: entorno → opacos → halos atmosféricos → transparentes
 *     ordenados → partículas; resolución del MSAA;
 *  3. postproceso: DOF (blur a media resolución), bloom (a un cuarto), composición tonal;
 *  4. textos (texturas premultiplicadas) y, si hay transición, mezcla de las dos escenas.
 *
 * Debe crearse, usarse y liberarse en el hilo del contexto EGL. El resultado se escribe en el
 * framebuffer que esté enlazado al llamar a [render].
 */
class ProjectRenderer(private val assets: ProjectAssets, val quality: QualityLevel) {
    private fun src(n: String) = assets.assets.open("shaders/v2/$n").bufferedReader().use { it.readText() }
    private fun prog(vs: String, fs: String, defines: List<String> = emptyList()) =
        Program(ShaderSource.preprocess(vs, ::src, defines), ShaderSource.preprocess(fs, ::src), "$vs+$fs$defines")

    private val std = prog("std.vert", "std.frag")
    private val stdSkin = prog("std.vert", "std.frag", listOf("SKINNED"))
    private val stdInst = prog("std.vert", "std.frag", listOf("INSTANCED"))
    private val depth = prog("std.vert", "depth.frag")
    private val depthSkin = prog("std.vert", "depth.frag", listOf("SKINNED"))
    private val depthInst = prog("std.vert", "depth.frag", listOf("INSTANCED"))
    private val atmo = prog("std.vert", "atmo.frag")
    private val env = prog("fullscreen.vert", "env.frag")
    private val part = prog("particles.vert", "particles.frag")
    private val bake = prog("fullscreen.vert", "bake.frag")
    private val bright = prog("fullscreen.vert", "bright.frag")
    private val blur = prog("fullscreen.vert", "blur.frag")
    private val comp = prog("fullscreen.vert", "composite.frag")
    private val trans = prog("fullscreen.vert", "transition.frag")
    private val text = prog("text.vert", "text.frag")
    private val programs = listOf(std, stdSkin, stdInst, depth, depthSkin, depthInst, atmo, env, part, bake, bright, blur, comp, trans, text)

    val cache = GpuCache(assets)

    private val quadVbo = genBuffer()
    private val quadVao = genVao()
    private val white = genTexture()
    private val shadowTex = genTexture()
    private val shadowFb = genFramebuffer()
    private val baked = HashMap<Int, Int>()

    // Objetivos dependientes del tamaño de salida
    private var outW = 0
    private var outH = 0
    private var sw = 0
    private var sh = 0
    private var msFb = 0
    private val msRbs = IntArray(2)
    private var sceneRT: Target? = null
    private var halfA: Target? = null
    private var halfB: Target? = null
    private var quartA: Target? = null
    private var quartB: Target? = null
    private var outA: Target? = null
    private var outB: Target? = null
    private var samples = 0

    init {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        val q = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, q.size * 4, floatBuffer(q), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, white)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE,
            java.nio.ByteBuffer.allocateDirect(4).put(byteArrayOf(-1, -1, -1, -1)).also { it.position(0) })
        texParams(GLES30.GL_NEAREST, GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_DEPTH_COMPONENT24, quality.shadowSize, quality.shadowSize)
        texParams(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_MODE, GLES30.GL_COMPARE_REF_TO_TEXTURE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_FUNC, GLES30.GL_LEQUAL)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFb)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, shadowTex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        checkComplete("sombras")
        check("init")
    }

    private fun check(op: String) {
        val e = GLES30.glGetError()
        if (e != GLES30.GL_NO_ERROR) throw GlException("Error OpenGL 0x${Integer.toHexString(e)} en $op")
    }

    private fun drawQuad() {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun ensureTargets(w: Int, h: Int) {
        if (w == outW && h == outH) return
        releaseTargets()
        outW = w; outH = h
        sw = (w * quality.renderScale / 2f).roundToInt() * 2
        sh = (h * quality.renderScale / 2f).roundToInt() * 2
        val maxS = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_MAX_SAMPLES, maxS, 0)
        samples = minOf(quality.msaa, maxS[0])
        if (samples > 1) {
            msFb = genFramebuffer()
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, msFb)
            GLES30.glGenRenderbuffers(2, msRbs, 0)
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, msRbs[0])
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples, GLES30.GL_RGBA8, sw, sh)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, msRbs[0])
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, msRbs[1])
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples, GLES30.GL_DEPTH_COMPONENT24, sw, sh)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, msRbs[1])
            checkComplete("MSAA x$samples")
        }
        sceneRT = Target(sw, sh, samples <= 1)
        halfA = Target(sw / 2, sh / 2, false); halfB = Target(sw / 2, sh / 2, false)
        val qw = max(2, sw / 4); val qh = max(2, sh / 4)
        quartA = Target(qw, qh, false); quartB = Target(qw, qh, false)
        outA = Target(w, h, false); outB = Target(w, h, false)
        check("objetivos ${w}x$h")
    }

    private fun releaseTargets() {
        listOfNotNull(sceneRT, halfA, halfB, quartA, quartB, outA, outB).forEach { it.release() }
        sceneRT = null; halfA = null; halfB = null; quartA = null; quartB = null; outA = null; outB = null
        if (msFb != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(msFb), 0)
            GLES30.glDeleteRenderbuffers(2, msRbs, 0)
            msFb = 0
        }
        outW = 0; outH = 0
    }

    // ---- texturas procedurales (bake.frag), una vez por tipo y calidad
    private fun bakedTex(kind: Int): Int = baked.getOrPut(kind) {
        val sphere = kind in SPHERE_KINDS
        val w = if (sphere) quality.bakeSize else quality.bakeSize / 2
        val h = quality.bakeSize / 2
        val levels = floor(ln(max(w, h).toDouble()) / ln(2.0)).toInt() + 1
        val t = genTexture()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, levels, GLES30.GL_RGBA8, w, h)
        texParams(GLES30.GL_LINEAR_MIPMAP_LINEAR, GLES30.GL_REPEAT, if (sphere) GLES30.GL_CLAMP_TO_EDGE else GLES30.GL_REPEAT)
        val fb = genFramebuffer()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fb)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t, 0)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_CULL_FACE)
        bake.use(); bake.i1("uKind", kind); bake.f1("uSeed", 0f)
        drawQuad()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glDeleteFramebuffers(1, intArrayOf(fb), 0)
        check("horneado $kind")
        t
    }

    /**
     * Sube a la GPU todo lo que usa [fs] (mallas, partículas, texturas horneadas, imágenes y
     * textos) ANTES de enlazar los framebuffers de la escena. Llamarlo con frames de muestra
     * (p. ej. uno por escena) precarga los recursos y evita tirones al empezar cada escena.
     */
    fun prepare(fs: FrameScene) {
        for (sf in listOfNotNull(fs.primary, fs.secondary)) {
            for (d in sf.draws) {
                cache.mesh(d.mesh)
                if (d.material.texture >= 0) bakedTex(d.material.texture)
                if (d.material.clouds > 0f) bakedTex(CLOUDS)
                d.material.image?.let { cache.image(it) }
            }
            sf.atmospheres.forEach { cache.mesh(it.mesh) }
            sf.particles.forEach { cache.particles(it.key) }
            sf.texts.forEach { cache.text(it.look) }
            sf.env.image?.let { cache.image(it) }
        }
    }

    /** Dibuja [fs] a [width]×[height] en el framebuffer enlazado actualmente. */
    fun render(fs: FrameScene, width: Int, height: Int) {
        val bound = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, bound, 0)
        val out = bound[0]
        prepare(fs)
        ensureTargets(width, height)
        val tr = fs.transition
        if (tr != null) {
            renderScene(fs.primary, fs.frame, outA!!.fb)
            fs.secondary?.let { renderScene(it, fs.frame, outB!!.fb) }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, out)
            GLES30.glViewport(0, 0, width, height)
            GLES30.glDisable(GLES30.GL_BLEND)
            trans.use()
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outA!!.tex); trans.i1("uA", 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (fs.secondary != null) outB!!.tex else outA!!.tex); trans.i1("uB", 1)
            trans.i1("uType", tr.type); trans.f1("uProgress", tr.progress); trans.f2("uDirVec", tr.dirX, tr.dirY)
            trans.f3("uColor", tr.color); trans.f2("uTexel", 1f / width, 1f / height)
            drawQuad()
        } else {
            renderScene(fs.primary, fs.frame, out)
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        check("frame ${fs.frame}")
    }

    private fun isTransparent(d: DrawItem) = d.material.opacity < 0.999f || texAlphaMode(d.material.texture) == 2

    private fun setStd(p: Program, sf: SceneFrame, d: DrawItem, shadowOn: Boolean) {
        val m = d.material; val cam = sf.camera; val l = sf.lights
        p.m4("uModel", d.model); p.m3("uNormalMat", M4.normalMatrix(d.model)); p.m4("uViewProj", cam.viewProj)
        p.m4("uLightViewProj", sf.shadow?.lightViewProj ?: ZERO16)
        p.f3("uCamPos", cam.position)
        p.f4("uColor", m.color[0], m.color[1], m.color[2], m.color.getOrElse(3) { 1f })
        p.f1("uMetallic", m.metallic); p.f1("uRoughness", m.roughness)
        p.f3("uEmissive", m.emissive); p.i1("uUnlit", if (m.unlit) 1 else 0)
        // Textura: procedural horneada, imagen (glTF o importada) o ninguna.
        val image = if (m.texture < 0) m.image?.let { cache.image(it) } ?: 0 else 0
        val texId = when { m.texture >= 0 -> bakedTex(m.texture); image != 0 -> image; else -> white }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        p.i1("uTex", 0)
        p.i1("uHasTex", if (m.texture >= 0 || image != 0) 1 else 0)
        p.i1("uTexAlpha", if (m.texture >= 0) texAlphaMode(m.texture) else 0)
        p.i1("uTexColored", if (m.texture in 0..9 || image != 0) 1 else 0)
        p.f1("uTexScale", m.textureScale)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (m.clouds > 0f) bakedTex(CLOUDS) else white)
        p.i1("uClouds", 1); p.f1("uCloudAmount", m.clouds); p.f1("uCloudShift", m.cloudShift)
        p.f1("uRim", m.rim); p.f3("uRimColor", m.rimColor)
        p.i1("uDirCount", l.dirCount)
        for (i in 0 until 2) {
            dirDir[i * 3] = l.dirs[i * 6]; dirDir[i * 3 + 1] = l.dirs[i * 6 + 1]; dirDir[i * 3 + 2] = l.dirs[i * 6 + 2]
            dirCol[i * 3] = l.dirs[i * 6 + 3]; dirCol[i * 3 + 1] = l.dirs[i * 6 + 4]; dirCol[i * 3 + 2] = l.dirs[i * 6 + 5]
        }
        p.f3v("uDirDir", dirDir, 2); p.f3v("uDirColor", dirCol, 2)
        p.i1("uPointCount", l.pointCount)
        for (i in 0 until 4) {
            for (k in 0 until 4) ptPos[i * 4 + k] = l.points[i * 8 + k]
            for (k in 0 until 3) ptCol[i * 3 + k] = l.points[i * 8 + 4 + k]
        }
        p.f4v("uPointPos", ptPos, 4); p.f3v("uPointColor", ptCol, 4)
        p.f3("uSky", l.sky); p.f3("uGround", l.ground)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        p.i1("uShadowMap", 2); p.i1("uShadowOn", if (shadowOn) 1 else 0)
        p.f1("uShadowTexel", 1f / quality.shadowSize); p.i1("uPcf", quality.pcf)
        p.f3("uFogColor", sf.env.fogColor); p.f1("uFogDensity", sf.env.fogDensity); p.f1("uExposure", 1f)
        p.f1("uFocus", cam.focus); p.f1("uAperture", cam.aperture); p.f1("uOpacity", m.opacity)
        p.i1("uTransparent", if (isTransparent(d)) 1 else 0); p.i1("uDoubleSided", if (m.doubleSided) 1 else 0)
        d.joints?.let { p.m4v("uJoints", it, it.size / 16) }
    }

    private val dirDir = FloatArray(6)
    private val dirCol = FloatArray(6)
    private val ptPos = FloatArray(16)
    private val ptCol = FloatArray(12)

    private fun stdFor(d: DrawItem) = when { d.instances != null -> stdInst; d.skinned -> stdSkin; else -> std }
    private fun depthFor(d: DrawItem) = when { d.instances != null -> depthInst; d.skinned -> depthSkin; else -> depth }
    private fun drawItem(d: DrawItem) = cache.mesh(d.mesh).draw(d.instances) { cache.scratch(d.instances?.size ?: 0) }

    private fun renderScene(sf: SceneFrame, frame: Int, out: Int) {
        val scene = sceneRT!!
        // 1) sombras
        val shadow = sf.shadow
        if (shadow != null) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFb)
            GLES30.glViewport(0, 0, quality.shadowSize, quality.shadowSize)
            GLES30.glDepthMask(true); GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST); GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_CULL_FACE)
            for (d in sf.draws) {
                if (!d.castShadow || isTransparent(d)) continue
                val p = depthFor(d); p.use()
                p.m4("uModel", d.model); p.m3("uNormalMat", M4.normalMatrix(d.model))
                p.m4("uViewProj", shadow.lightViewProj); p.m4("uLightViewProj", shadow.lightViewProj)
                d.joints?.let { p.m4v("uJoints", it, it.size / 16) }
                drawItem(d)
            }
        }
        // 2) escena
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, if (msFb != 0) msFb else scene.fb)
        GLES30.glViewport(0, 0, sw, sh)
        GLES30.glDepthMask(true)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_CULL_FACE)
        val e = sf.env
        env.use()
        env.m4("uInvViewProj", sf.camera.invViewProj); env.i1("uType", e.type)
        env.f3("uTop", e.top); env.f3("uBottom", e.bottom); env.f3("uHorizon", e.horizon)
        env.f1("uStars", e.stars); env.f1("uNebula", e.nebula); env.f3("uNebulaColor", e.nebulaColor)
        env.f1("uSeed", e.seed); env.f3("uSunDir", e.sunDir)
        val envImage = e.image?.let { cache.image(it) } ?: 0
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (envImage != 0) envImage else white)
        env.i1("uImage", 0); env.i1("uHasImage", if (envImage != 0) 1 else 0)
        env.f1("uImageAspect", if (envImage != 0) cache.imageAspect(e.image!!) else 1f)
        env.f1("uScreenAspect", outW.toFloat() / outH); env.f1("uAperture", sf.camera.aperture)
        drawQuad()

        GLES30.glEnable(GLES30.GL_DEPTH_TEST); GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        val transparent = ArrayList<DrawItem>()
        for (d in sf.draws) {
            if (isTransparent(d)) { transparent += d; continue }
            if (d.material.doubleSided) GLES30.glDisable(GLES30.GL_CULL_FACE) else { GLES30.glEnable(GLES30.GL_CULL_FACE); GLES30.glCullFace(GLES30.GL_BACK) }
            val p = stdFor(d); p.use(); setStd(p, sf, d, shadow != null)
            drawItem(d)
        }
        // halos atmosféricos: aditivos, caras traseras, sin escribir profundidad ni alfa (CoC)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ZERO, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_CULL_FACE); GLES30.glCullFace(GLES30.GL_FRONT)
        for (a in sf.atmospheres) {
            atmo.use()
            atmo.m4("uModel", a.model); atmo.m3("uNormalMat", M4.normalMatrix(a.model))
            atmo.m4("uViewProj", sf.camera.viewProj); atmo.m4("uLightViewProj", ZERO16)
            atmo.f3("uCamPos", sf.camera.position); atmo.f3("uAtmoColor", a.color); atmo.f1("uStrength", a.strength)
            atmo.i1("uHasLight", if (sf.lights.dirCount > 0) 1 else 0); atmo.f3("uLightDir", sf.lights.dirs)
            cache.mesh(a.mesh).draw(null) { cache.scratch(0) }
        }
        GLES30.glCullFace(GLES30.GL_BACK)
        // transparentes, de atrás hacia delante
        val cp = sf.camera.position
        fun dist(d: DrawItem): Float { val x = d.model[12] - cp[0]; val y = d.model[13] - cp[1]; val z = d.model[14] - cp[2]; return x * x + y * y + z * z }
        transparent.sortByDescending { dist(it) }
        GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ZERO, GLES30.GL_ONE)
        for (d in transparent) {
            if (d.material.doubleSided) GLES30.glDisable(GLES30.GL_CULL_FACE) else GLES30.glEnable(GLES30.GL_CULL_FACE)
            val p = stdFor(d); p.use(); setStd(p, sf, d, shadow != null)
            drawItem(d)
        }
        // partículas
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        for (pd in sf.particles) {
            val b = cache.particles(pd.key)
            part.use()
            if (pd.additive) GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ZERO, GLES30.GL_ONE)
            else GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ZERO, GLES30.GL_ONE)
            part.m4("uModel", pd.model); part.m4("uViewProj", sf.camera.viewProj)
            part.f1("uTime", pd.time); part.f1("uLifetime", pd.lifetime); part.f1("uSize", pd.size)
            part.f3("uGravity", if (pd.gravity.size == 3) pd.gravity else ZERO3); part.f1("uSwirl", pd.swirl)
            part.f1("uViewportH", sh.toFloat()); part.f1("uProjY", sf.camera.proj[5])
            part.f3("uColor", pd.color); part.f3("uColor2", pd.color2); part.f1("uOpacity", pd.opacity)
            part.i1("uAdditive", if (pd.additive) 1 else 0)
            GLES30.glBindVertexArray(b.vao); GLES30.glDrawArrays(GLES30.GL_POINTS, 0, b.count); GLES30.glBindVertexArray(0)
        }
        GLES30.glDepthMask(true); GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        if (msFb != 0) {
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, msFb)
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, scene.fb)
            GLES30.glBlitFramebuffer(0, 0, sw, sh, 0, 0, sw, sh, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
            // El contenido MSAA no se reutiliza: evita su escritura de vuelta a memoria (GPUs de mosaico).
            GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 2, intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_DEPTH_ATTACHMENT), 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }

        // 3) postproceso
        val post = sf.post
        val dof = quality.dof && sf.camera.aperture > 0f
        fun pass(p: Program, dst: Target, srcTex: Int, setup: (Program) -> Unit) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fb); GLES30.glViewport(0, 0, dst.w, dst.h)
            p.use(); GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTex)
            p.i1("uTex", 0); setup(p); drawQuad()
        }
        val ha = halfA!!; val hb = halfB!!; val qa = quartA!!; val qb = quartB!!
        if (dof) {
            pass(blur, ha, scene.tex) { it.f2("uDir", 1.5f / sw, 0f) }
            pass(blur, hb, ha.tex) { it.f2("uDir", 0f, 3f / sh) }
            pass(blur, ha, hb.tex) { it.f2("uDir", 3f / sw, 0f) }
            pass(blur, hb, ha.tex) { it.f2("uDir", 0f, 3f / sh) }
        }
        val bloom = quality.bloom && post.bloom > 0f
        if (bloom) {
            pass(bright, qa, scene.tex) { it.f2("uTexel", 1f / sw, 1f / sh); it.f1("uThreshold", post.bloomThreshold) }
            for (i in 0 until 2) {
                pass(blur, qb, qa.tex) { it.f2("uDir", (1f + i) / qa.w, 0f) }
                pass(blur, qa, qb.tex) { it.f2("uDir", 0f, (1f + i) / qa.h) }
            }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, out); GLES30.glViewport(0, 0, outW, outH)
        comp.use()
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scene.tex); comp.i1("uScene", 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hb.tex); comp.i1("uBlurred", 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, qa.tex); comp.i1("uBloom", 2)
        comp.i1("uDof", if (dof) 1 else 0); comp.i1("uBloomOn", if (bloom) 1 else 0); comp.f1("uBloomStrength", post.bloom)
        comp.f1("uExposure", post.exposure); comp.f1("uSaturation", post.saturation); comp.f1("uContrast", post.contrast)
        comp.f1("uVignette", post.vignette); comp.f1("uGrain", post.grain); comp.f3("uTint", post.tint)
        comp.f1("uFrame", frame.toFloat()); comp.f1("uAspect", outW.toFloat() / outH)
        drawQuad()

        // 4) textos (alfa premultiplicado)
        if (sf.texts.isNotEmpty()) {
            GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            text.use()
            for (t in sf.texts) {
                val tt = cache.text(t.look)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tt.tex)
                text.i1("uTex", 0); text.f1("uOpacity", t.opacity)
                text.f2("uHalfSize", tt.w / 1080f * t.scale, tt.h / 1080f * (outW.toFloat() / outH) * t.scale)
                text.f2("uCenter", t.x * 2f - 1f, 1f - t.y * 2f)
                drawQuad()
            }
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // 5) motion graphics (Canvas → textura; sólo se vuelve a subir si cambió)
        if (sf.overlay.isNotEmpty()) {
            val slot = if (outB != null && out == outB!!.fb) 1 else 0
            val (bmp, changed) = overlays[slot].draw(sf.overlay, outW, outH)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, overlayTex[slot])
            if (changed || overlaySize[slot] != outW * outH) {
                if (overlaySize[slot] != outW * outH) {
                    android.opengl.GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                    texParams(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_CLAMP_TO_EDGE)
                    overlaySize[slot] = outW * outH
                } else {
                    android.opengl.GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bmp)
                }
            }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, out); GLES30.glViewport(0, 0, outW, outH)
            GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            text.use()
            text.i1("uTex", 0); text.f1("uOpacity", 1f)
            text.f2("uHalfSize", 1f, 1f); text.f2("uCenter", 0f, 0f)
            drawQuad()
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private val overlays = arrayOf(OverlayRasterizer(), OverlayRasterizer())
    private val overlayTex = intArrayOf(genTexture(), genTexture())
    private val overlaySize = intArrayOf(0, 0)

    fun release() {
        overlays.forEach { it.release() }
        GLES30.glDeleteTextures(2, overlayTex, 0)
        releaseTargets()
        cache.release()
        baked.values.forEach { GLES30.glDeleteTextures(1, intArrayOf(it), 0) }; baked.clear()
        GLES30.glDeleteTextures(2, intArrayOf(white, shadowTex), 0)
        GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFb), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(quadVao), 0)
        programs.forEach { it.release() }
    }

    companion object {
        private val SPHERE_KINDS = setOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 23, 24)
        private val CLOUDS = ProceduralTextures.CLOUDS
        private val ZERO16 = FloatArray(16)
        private val ZERO3 = FloatArray(3)
        /** 0 = sin alfa; 1 = máscara especular (océanos de la Tierra); 2 = opacidad. */
        fun texAlphaMode(k: Int) = when (k) { 0 -> 1; CLOUDS, RINGS, SOMBRA -> 2; else -> 0 }
        private val RINGS = ProceduralTextures.index("rings")
        private val SOMBRA = ProceduralTextures.SOMBRA
    }
}
