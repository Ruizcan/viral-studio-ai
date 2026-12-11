package com.viralstudio.ai.engine.project

import com.viralstudio.ai.engine.mesh.Shapes

/** Error de validación con la ruta JSON donde ocurre (p. ej. "scenes[1].nodes[0].geometry.type"). */
data class ValidationError(val path: String, val message: String) {
    override fun toString() = "$path: $message"
}

/**
 * Valida un proyecto YA RESUELTO (componentes expandidos). Los mensajes están en español y
 * señalan la ruta exacta para que un agente o una persona los corrija.
 */
object ProjectValidator {
    const val MAX_GRAPHICS_PER_SCENE = 40

    val ENV_TYPES = listOf("space", "gradient", "sky", "studio", "image")
    val LIGHT_TYPES = listOf("directional", "point", "ambient", "hemisphere")
    val TRANSITIONS = listOf("fade", "crossfade", "wipe", "slide", "zoom", "flash", "blur", "none")
    val DIRECTIONS = listOf("left", "right", "up", "down")
    val TEXT_STYLES = listOf("title", "subtitle", "caption", "label", "kicker", "number")
    val ENTERS = listOf("fade", "rise", "pop", "typewriter", "slide", "zoom", "none")
    val EXITS = listOf("fade", "fall", "zoom", "none")
    val QUALITIES = listOf("bajo", "medio", "alto")
    val DISTRIBUTIONS = listOf("ring", "circle", "sphere", "box", "grid", "disk", "cluster", "pila")
    val EMITTERS = listOf("point", "sphere", "ring", "box", "disk")
    val ANIM_PROPS = mapOf(
        "position" to 3, "position.x" to 1, "position.y" to 1, "position.z" to 1,
        "rotation" to 3, "rotation.x" to 1, "rotation.y" to 1, "rotation.z" to 1,
        "scale" to 3, "scale.x" to 1, "scale.y" to 1, "scale.z" to 1,
        "opacity" to 1, "emissiveIntensity" to 1,
    )
    const val MAX_TOTAL_SECONDS = 180f
    const val MAX_NODES_PER_SCENE = 1500

    /** Informa de los modelos disponibles: ruta → clips (null si no existe). */
    fun interface ModelInfo { fun clips(asset: String): List<String>? }

    fun validate(p: VideoProject, models: ModelInfo? = null): List<ValidationError> {
        val e = ArrayList<ValidationError>()
        fun err(path: String, msg: String) { e += ValidationError(path, msg) }
        if (p.schemaVersion != PROJECT_SCHEMA_VERSION) err("schemaVersion", "Debe ser $PROJECT_SCHEMA_VERSION (es ${p.schemaVersion})")
        if (p.id.isBlank() || !p.id.matches(Regex("[a-z0-9][a-z0-9_-]{0,63}"))) err("id", "Usa minúsculas, números, '-' o '_' (máx. 64)")
        if (p.title.isBlank()) err("title", "El título no puede estar vacío")
        if (p.width !in 16..4096 || p.height !in 16..4096 || p.width % 2 != 0 || p.height % 2 != 0) err("width/height", "Dimensiones pares entre 16 y 4096")
        if (p.fps !in 1..60) err("fps", "Debe estar entre 1 y 60")
        if (p.style !in Styles.NAMES) err("style", "Estilo '${p.style}' no válido: ${Styles.NAMES}")
        if (p.quality !in QUALITIES) err("quality", "Calidad '${p.quality}' no válida: $QUALITIES")
        p.targetDurationSeconds?.let { if (it < 1f || it > MAX_TOTAL_SECONDS) err("targetDurationSeconds", "Debe estar entre 1 y $MAX_TOTAL_SECONDS s") }
        val assetIds = HashSet<String>()
        p.assets.forEachIndexed { i, a ->
            if (!assetIds.add(a.id)) err("assets[$i].id", "Id repetido '${a.id}'")
            if (a.type !in listOf("gltf", "image")) err("assets[$i].type", "Tipo '${a.type}' no válido (gltf | image)")
            if (a.path.isBlank()) err("assets[$i].path", "Ruta vacía")
        }
        if (p.scenes.isEmpty()) err("scenes", "Se necesita al menos una escena")
        val sceneIds = HashSet<String>()
        var total = 0f
        p.scenes.forEachIndexed { si, s ->
            val sp = "scenes[$si]"
            if (!sceneIds.add(s.id)) err("$sp.id", "Id de escena repetido '${s.id}'")
            if (s.durationSeconds <= 0f || s.durationSeconds > 120f) err("$sp.durationSeconds", "Duración entre 0 y 120 s")
            total += s.durationSeconds
            s.transition?.let { t ->
                if (t.type !in TRANSITIONS) err("$sp.transition.type", "Transición '${t.type}' no válida: $TRANSITIONS")
                if (t.direction !in DIRECTIONS) err("$sp.transition.direction", "Dirección '${t.direction}' no válida: $DIRECTIONS")
                if (si == 0 && t.type != "none" && t.type != "fade") err("$sp.transition", "La primera escena sólo admite 'fade' o 'none'")
                val prev = p.scenes.getOrNull(si - 1)?.durationSeconds ?: s.durationSeconds
                if (t.duration < 0f || t.duration >= minOf(prev, s.durationSeconds)) err("$sp.transition.duration", "Debe ser ≥ 0 y menor que la duración de ambas escenas")
                if (si > 0 && t.type != "none") total -= t.duration
                t.color?.let { c -> if (!Rgba.isValid(c)) err("$sp.transition.color", "Color inválido '$c'") }
            }
            validateEnv(s.environment, "$sp.environment", assetIds, ::err)
            validateCamera(s.camera, s.durationSeconds, "$sp.camera", ::err)
            var shadowCasters = 0; var points = 0; var dirs = 0
            s.lights.forEachIndexed { li, l ->
                val lp = "$sp.lights[$li]"
                if (l.type !in LIGHT_TYPES) err("$lp.type", "Tipo de luz '${l.type}' no válido: $LIGHT_TYPES")
                if (l.type == "directional") dirs++
                if (l.type == "point") points++
                if (l.castShadow) { shadowCasters++; if (l.type != "directional") err("$lp.castShadow", "Sólo las luces direccionales proyectan sombras") }
                color(l.color, "$lp.color", ::err); l.skyColor?.let { color(it, "$lp.skyColor", ::err) }; l.groundColor?.let { color(it, "$lp.groundColor", ::err) }
                vec(l.direction, 3, "$lp.direction", ::err); vec(l.position, 3, "$lp.position", ::err)
                if (l.intensity < 0f) err("$lp.intensity", "No puede ser negativa")
                l.animations.forEachIndexed { ai, a ->
                    val dim = when (a.property) { "intensity" -> 1; "position" -> 3; else -> { err("$lp.animations[$ai].property", "Las luces sólo animan 'intensity' o 'position'"); -1 } }
                    if (dim > 0) validateKeys(a, dim, "$lp.animations[$ai]", ::err)
                }
            }
            if (shadowCasters > 1) err("$sp.lights", "Sólo una luz puede proyectar sombras")
            if (dirs > 2) err("$sp.lights", "Máximo 2 luces direccionales")
            if (points > 4) err("$sp.lights", "Máximo 4 luces puntuales")
            val ids = HashSet<String>()
            var count = 0
            fun visit(n: NodeSpec, np: String) {
                count++
                if (n.id.isNotEmpty()) ids += n.id
                validateNode(n, np, p, assetIds, models, ::err)
                n.children.forEachIndexed { ci, c -> visit(c, "$np.children[$ci]") }
            }
            s.nodes.forEachIndexed { ni, n -> visit(n, "$sp.nodes[$ni]") }
            if (count > MAX_NODES_PER_SCENE) err("$sp.nodes", "Demasiados nodos ($count > $MAX_NODES_PER_SCENE)")
            s.texts.forEachIndexed { ti, t -> validateText(t, s.durationSeconds, ids, "$sp.texts[$ti]", ::err) }
            if (s.graphics.size > MAX_GRAPHICS_PER_SCENE) err("$sp.graphics", "Demasiados gráficos (${s.graphics.size} > $MAX_GRAPHICS_PER_SCENE)")
            s.graphics.forEachIndexed { gi, g -> validateGraphic(g, s.durationSeconds, ids, "$sp.graphics[$gi]", ::err) }
            s.post?.let { po -> po.tint?.let { color(it, "$sp.post.tint", ::err) } }
        }
        if (total > MAX_TOTAL_SECONDS) err("scenes", "Duración total ${"%.1f".format(total)} s > $MAX_TOTAL_SECONDS s")
        return e
    }

    private fun color(c: String?, path: String, err: (String, String) -> Unit) {
        if (c != null && !Rgba.isValid(c)) err(path, "Color inválido '$c' (usa #RRGGBB o #RRGGBBAA)")
    }

    private fun vec(v: List<Float>, n: Int, path: String, err: (String, String) -> Unit) {
        if (v.size != n) err(path, "Se esperaban $n números")
        if (v.any { it.isNaN() || it.isInfinite() }) err(path, "Valores no finitos")
    }

    private fun validateEnv(env: EnvironmentSpec, path: String, assets: Set<String>, err: (String, String) -> Unit) {
        if (env.type !in ENV_TYPES) err("$path.type", "Entorno '${env.type}' no válido: $ENV_TYPES")
        listOf(env.top to "top", env.bottom to "bottom", env.horizon to "horizon", env.nebulaColor to "nebulaColor", env.fogColor to "fogColor")
            .forEach { (c, n) -> color(c, "$path.$n", err) }
        env.stars?.let { if (it !in 0f..1f) err("$path.stars", "Entre 0 y 1") }
        if (env.nebula !in 0f..1f) err("$path.nebula", "Entre 0 y 1")
        if (env.fogDensity < 0f || env.fogDensity > 1f) err("$path.fogDensity", "Entre 0 y 1")
        env.ground?.let { g ->
            color(g.color, "$path.ground.color", err)
            if (g.texture != null && ProceduralTextures.index(g.texture) < 0) err("$path.ground.texture", "Textura '${g.texture}' desconocida")
        }
        if (env.type == "image") {
            val img = env.image
            if (img == null) err("$path.image", "El entorno 'image' necesita 'image'")
            else if (!img.startsWith("user:") && img !in assets) err("$path.image", "Imagen '$img' no declarada en 'assets'")
        }
    }

    private fun validateCamera(c: CameraSpec, duration: Float, path: String, err: (String, String) -> Unit) {
        if (c.fov !in 10f..120f) err("$path.fov", "Entre 10 y 120 grados")
        if (c.keyframes.isEmpty()) err("$path.keyframes", "Se necesita al menos un keyframe")
        var last = -1f
        c.keyframes.forEachIndexed { i, k ->
            val kp = "$path.keyframes[$i]"
            if (k.t < 0f || k.t > duration + 1e-3f) err("$kp.t", "Fuera de la escena (0..$duration s)")
            if (k.t <= last) err("$kp.t", "Los tiempos deben ser crecientes")
            last = k.t
            vec(k.position, 3, "$kp.position", err); vec(k.target, 3, "$kp.target", err)
            if (k.position.size == 3 && k.target.size == 3 && k.position.zip(k.target).all { (a, b) -> kotlin.math.abs(a - b) < 1e-4f }) err(kp, "position y target no pueden coincidir")
            k.fov?.let { if (it !in 10f..120f) err("$kp.fov", "Entre 10 y 120 grados") }
            if (!EasingNames.isValid(k.easing)) err("$kp.easing", "Curva '${k.easing}' no válida: ${EasingNames.all.keys}")
        }
        if (c.shake < 0f || c.shake > 10f) err("$path.shake", "Entre 0 y 10")
        c.dof?.let { if (it.aperture !in 0f..1f) err("$path.dof.aperture", "Entre 0 y 1") }
    }

    private fun validateKeys(a: AnimationSpec, dim: Int, path: String, err: (String, String) -> Unit) {
        if (a.keyframes.isEmpty()) err("$path.keyframes", "Se necesita al menos un keyframe")
        var last = Float.NEGATIVE_INFINITY
        a.keyframes.forEachIndexed { i, k ->
            val v = k.v.toFloats()
            if (v == null || v.size != dim) err("$path.keyframes[$i].v", "Se esperaba ${if (dim == 1) "un número" else "una lista de $dim números"}")
            if (k.t < last) err("$path.keyframes[$i].t", "Los tiempos deben ser crecientes")
            last = k.t
            if (!EasingNames.isValid(k.easing)) err("$path.keyframes[$i].easing", "Curva '${k.easing}' no válida")
        }
    }

    private fun validateNode(n: NodeSpec, path: String, p: VideoProject, assets: Set<String>, models: ModelInfo?, err: (String, String) -> Unit) {
        vec(n.position, 3, "$path.position", err); vec(n.rotation, 3, "$path.rotation", err); vec(n.scale, 3, "$path.scale", err)
        if (n.component != null) err("$path.component", "Componente sin resolver '${n.component}'")
        n.geometry?.let { g ->
            if (g.type !in Shapes.TYPES) err("$path.geometry.type", "Geometría '${g.type}' no válida: ${Shapes.TYPES}")
            if (g.segments !in 3..256) err("$path.geometry.segments", "Entre 3 y 256")
            if (g.rings !in 2..256) err("$path.geometry.rings", "Entre 2 y 256")
            if (g.type == "lathe" && (g.profile.size < 2 || g.profile.any { it.size != 2 })) err("$path.geometry.profile", "lathe necesita ≥ 2 puntos [radio, y]")
            if (g.type == "branch" && (g.path.size < 2 || g.path.any { it.size != 3 })) err("$path.geometry.path", "branch necesita ≥ 2 puntos [x, y, z] para el tronco")
            if (g.type == "bundle" && g.count !in 1..64) err("$path.geometry.count", "bundle: entre 1 y 64 fibras")
            if (g.type == "tube" && (g.path.size < 2 || g.path.any { it.size != 3 })) err("$path.geometry.path", "tube necesita ≥ 2 puntos [x, y, z]")
            if (listOf(g.radius, g.width, g.height, g.depth).any { it <= 0f }) err("$path.geometry", "Las dimensiones deben ser positivas")
        }
        n.material?.let { m ->
            val mp = "$path.material"
            color(m.color, "$mp.color", err); color(m.emissive, "$mp.emissive", err); color(m.atmosphere, "$mp.atmosphere", err); color(m.rimColor, "$mp.rimColor", err)
            if (m.texture != null && ProceduralTextures.index(m.texture) < 0) err("$mp.texture", "Textura '${m.texture}' desconocida: ${ProceduralTextures.NAMES}")
            if (m.image != null && !m.image.startsWith("user:") && m.image !in assets) err("$mp.image", "Imagen '${m.image}' no declarada en 'assets'")
            if (m.opacity !in 0f..1f) err("$mp.opacity", "Entre 0 y 1")
            if (m.metallic !in 0f..1f || m.roughness !in 0f..1f) err(mp, "metallic y roughness entre 0 y 1")
            if (m.clouds !in 0f..1f) err("$mp.clouds", "Entre 0 y 1")
        }
        n.model?.let { m ->
            val known = m.asset.startsWith("library:") || m.asset.startsWith("user:") || m.asset in assets
            if (!known) err("$path.model.asset", "Modelo '${m.asset}' no declarado en 'assets'")
            if (m.geometryConflict(n)) err("$path.model", "Un nodo no puede tener 'model' y 'geometry' a la vez")
            color(m.tint, "$path.model.tint", err)
            if (known && models != null) {
                val clips = models.clips(resolveModelPath(m.asset, p))
                if (clips == null) err("$path.model.asset", "No se pudo cargar el modelo '${m.asset}'")
                else if (m.clip != null && clips.none { it.equals(m.clip, true) }) err("$path.model.clip", "Clip '${m.clip}' no existe; disponibles: $clips")
            }
        }
        n.animations.forEachIndexed { ai, a ->
            val dim = ANIM_PROPS[a.property]
            if (dim == null) err("$path.animations[$ai].property", "Propiedad '${a.property}' no animable: ${ANIM_PROPS.keys}")
            else validateKeys(a, dim, "$path.animations[$ai]", err)
        }
        n.spin?.let { vec(it, 3, "$path.spin", err) }
        n.orbit?.let { vec(it.center, 3, "$path.orbit.center", err); if (it.radius < 0f) err("$path.orbit.radius", "No puede ser negativo") }
        n.bob?.let { if (it.period <= 0f) err("$path.bob.period", "Debe ser positivo") }
        n.pulse?.let { if (it.period <= 0f) err("$path.pulse.period", "Debe ser positivo") }
        if (n.from != null && n.to != null && n.to <= n.from) err("$path.to", "'to' debe ser mayor que 'from'")
        if (n.timeScale <= 0f) err("$path.timeScale", "Debe ser positivo")
        n.instances?.let { s ->
            if (s.count !in 1..2000) err("$path.instances.count", "Entre 1 y 2000")
            if (s.distribution !in DISTRIBUTIONS) err("$path.instances.distribution", "Distribución '${s.distribution}' no válida: $DISTRIBUTIONS")
            if (n.geometry == null) err("$path.instances", "Las instancias necesitan 'geometry' en el mismo nodo")
            vec(s.size, 3, "$path.instances.size", err)
        }
        n.particles?.let { s ->
            if (s.count !in 1..6000) err("$path.particles.count", "Entre 1 y 6000")
            if (s.emitter !in EMITTERS) err("$path.particles.emitter", "Emisor '${s.emitter}' no válido: $EMITTERS")
            if (s.lifetime <= 0f) err("$path.particles.lifetime", "Debe ser positivo")
            color(s.color, "$path.particles.color", err); color(s.color2, "$path.particles.color2", err)
            vec(s.direction, 3, "$path.particles.direction", err); vec(s.gravity, 3, "$path.particles.gravity", err)
        }
    }

    private fun ModelSpec.geometryConflict(n: NodeSpec) = n.geometry != null

    private fun validateText(t: TextSpec, duration: Float, ids: Set<String>, path: String, err: (String, String) -> Unit) {
        if (t.text.isBlank()) err("$path.text", "Texto vacío")
        if (t.text.length > 220) err("$path.text", "Texto demasiado largo (máx. 220 caracteres)")
        if (t.style !in TEXT_STYLES) err("$path.style", "Estilo '${t.style}' no válido: $TEXT_STYLES")
        if (t.enter !in ENTERS) err("$path.enter", "Entrada '${t.enter}' no válida: $ENTERS")
        if (t.exit !in EXITS) err("$path.exit", "Salida '${t.exit}' no válida: $EXITS")
        if (t.x !in 0f..1f || t.y !in 0f..1f) err(path, "x e y entre 0 y 1")
        if (t.from < 0f || t.from >= duration) err("$path.from", "Debe estar dentro de la escena (0..$duration s)")
        t.to?.let { if (it <= t.from) err("$path.to", "'to' debe ser mayor que 'from'") }
        t.size?.let { if (it !in 12f..300f) err("$path.size", "Entre 12 y 300 px") }
        color(t.color, "$path.color", err); color(t.accent, "$path.accent", err); color(t.box, "$path.box", err)
        if (t.follow != null && t.follow !in ids) err("$path.follow", "No existe un nodo con id '${t.follow}' en la escena")
        if ((t.countFrom != null) != (t.countTo != null)) err(path, "countFrom y countTo van juntos")
        if (t.countFrom != null && !t.text.contains("{n}")) err("$path.text", "Los contadores necesitan '{n}' en el texto")
        if (t.maxWidth !in 0.1f..1f) err("$path.maxWidth", "Entre 0.1 y 1")
    }

    private fun validateGraphic(g: GraphicSpec, duration: Float, ids: Set<String>, path: String, err: (String, String) -> Unit) {
        if (g.type !in MotionGraphics.TYPES) err("$path.type", "Componente '${g.type}' no válido: ${MotionGraphics.TYPES}")
        if (g.enter !in MotionGraphics.ENTERS) err("$path.enter", "Entrada '${g.enter}' no válida: ${MotionGraphics.ENTERS}")
        if (g.exit !in MotionGraphics.EXITS) err("$path.exit", "Salida '${g.exit}' no válida: ${MotionGraphics.EXITS}")
        if (g.from < 0f || g.from >= duration + 1e-3f) err("$path.from", "Debe estar dentro de la escena (0..$duration s)")
        g.to?.let { if (it <= g.from) err("$path.to", "'to' debe ser mayor que 'from'") }
        if (g.x !in -0.5f..1.5f || g.y !in -0.5f..1.5f) err(path, "x e y fuera de rango")
        if (g.w !in 0.02f..1f || g.h !in 0.02f..1f) err(path, "w y h entre 0.02 y 1")
        g.size?.let { if (it !in 8f..400f) err("$path.size", "Entre 8 y 400 px") }
        listOf(g.color, g.accent, g.background).forEachIndexed { i, c -> color(c, "$path.${listOf("color", "accent", "background")[i]}", err) }
        g.items.forEachIndexed { i, it -> color(it.color, "$path.items[$i].color", err) }
        g.routes.forEachIndexed { i, r -> color(r.color, "$path.routes[$i].color", err); if (r.points.size < 2 || r.points.any { it.size != 2 }) err("$path.routes[$i].points", "≥ 2 puntos [x, z]") }
        if (g.follow != null && g.follow !in ids) err("$path.follow", "No existe un nodo con id '${g.follow}' en la escena")
        if (g.target != null && g.target !in ids) err("$path.target", "No existe un nodo con id '${g.target}' en la escena")
        g.tracks.filter { it !in ids }.forEach { err("$path.tracks", "No existe un nodo con id '$it' en la escena") }
        if (g.points.any { it.size != 2 }) err("$path.points", "Cada punto es [x, y] en 0..1")
        when (g.type) {
            "titulo", "etiqueta", "tarjeta", "franja" -> if (g.text.isNullOrBlank()) err("$path.text", "El componente '${g.type}' necesita texto")
            "flecha", "conexion", "regla" -> if ((g.follow == null && g.points.isEmpty()) || (g.target == null && g.points.size < 2)) err(path, "'${g.type}' necesita dos extremos (follow/target o points)")
            "barras", "comparacion", "lineas", "proceso" -> if (g.items.isEmpty()) err("$path.items", "'${g.type}' necesita items")
            "fecha" -> { if (g.dateFrom?.let(MotionGraphics::parseDate) == null) err("$path.dateFrom", "Fecha aaaa-mm-dd obligatoria"); g.dateTo?.let { if (MotionGraphics.parseDate(it) == null) err("$path.dateTo", "Fecha aaaa-mm-dd") } }
            "minimapa" -> if (g.bounds.size != 4) err("$path.bounds", "minimapa necesita bounds [minX, minZ, maxX, maxZ]")
            "subtitulos" -> if (g.words.isEmpty()) err("$path.words", "subtitulos necesita palabras con tiempos")
            "ruta" -> if (g.world.size < 2 || g.world.any { it.size != 3 }) err("$path.world", "ruta necesita ≥ 2 puntos del mundo [x, y, z]")
            "distancia" -> if (g.follow == null || g.target == null) err(path, "distancia necesita follow y target")
            "ondas" -> if (g.follow == null && g.points.isEmpty()) err(path, "ondas necesita follow")
        }
        if ((g.text?.length ?: 0) > 220) err("$path.text", "Texto demasiado largo (máx. 220 caracteres)")
    }

    /** Ruta de carga de un modelo: biblioteca, importado por el usuario o asset del proyecto. */
    fun resolveModelPath(asset: String, p: VideoProject): String =
        AssetLibrary.modelPath(asset) ?: if (asset.startsWith("user:")) asset else p.assets.firstOrNull { it.id == asset }?.path ?: asset
}
