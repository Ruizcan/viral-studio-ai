package com.viralstudio.ai.narrative.comp

/** Storyboard legible (Markdown) de una producción: lo que se revisa antes de renderizar. */
object StoryboardDoc {
    fun markdown(plan: ProductionPlan, realSeconds: List<Float>? = null): String = buildString {
        val p = plan.production
        appendLine("# Storyboard — ${p.concept.title}")
        appendLine()
        appendLine("**Formato:** ${ProductionSkills.of(p.concept.format)?.label ?: p.concept.format} · **Género:** ${p.concept.genre}" + (p.concept.humor?.let { " · **Humor:** $it" } ?: ""))
        appendLine()
        appendLine("**Concepto:** ${p.concept.logline}")
        appendLine()
        appendLine("**Narrador:** ${p.concept.narrator}")
        appendLine()
        appendLine("**Estilo audiovisual:** ${p.concept.visualStyle}")
        appendLine()
        appendLine("**Gancho:** ${p.concept.hook} · **Cierre:** ${p.concept.closing}")
        appendLine()
        appendLine("**Protagonista:** ${p.protagonist ?: "—"} (mismo personaje en todos los planos donde aparece)")
        appendLine()
        appendLine("## Líneas de voz (texto hablado separado de la actuación)")
        appendLine()
        appendLine("| # | Plano | Texto pronunciado | Actuación | Pausa antes / después |")
        appendLine("|---|---|---|---|---|")
        plan.lines.forEachIndexed { i, l ->
            appendLine("| ${i + 1} | ${p.shots[plan.shotOfLine(i)].id} | ${l.text} | ${l.tags.joinToString { it.id }.ifEmpty { "—" }} | %.2f s / %.2f s |".format(l.pauseBefore, l.pauseAfter))
        }
        appendLine()
        appendLine("## Planos")
        p.shots.forEachIndexed { i, s ->
            appendLine()
            appendLine("### ${i + 1}. `${s.id}` — ${CameraType.of(s.camera)?.label ?: s.camera}")
            appendLine()
            appendLine("| Campo | Valor |")
            appendLine("|---|---|")
            fun row(k: String, v: String) = appendLine("| $k | ${v.ifBlank { "—" }} |")
            row("Narración exacta", "«${plan.narration(i)}»")
            row("Intención", s.intent)
            row("Escenario", "${s.setting} (`${s.comp.stage}`)")
            row("Personajes", s.characters.joinToString())
            row("Objetos", s.objects.joinToString())
            row("Acción principal", s.action)
            row("Acciones secundarias", s.secondary.joinToString("; "))
            row("Cámara", "${CameraType.of(s.camera)?.label ?: s.camera} · movimiento ${s.cameraMove} · tramos: " +
                s.comp.camera.joinToString(" → ") { (CameraType.of(it.type)?.label ?: it.type) + (it.word?.let { w -> " en «$w»" } ?: "") + (if (it.slow < 1f) " (cámara lenta ×${it.slow})" else "") })
            row("Estado inicial → final", "${s.startState} → ${s.endState}")
            row("Efectos visuales", (s.vfx + s.comp.overlays.map { it.kind }).distinct().joinToString())
            row("Texto en pantalla", s.label ?: "")
            row("Dirección de voz", plan.shotLines[i].map { plan.lines[it] }.flatMap { it.tags }.distinct().joinToString { it.id })
            row("Sonido", listOfNotNull(s.ambience?.let { "ambiente: ${SoundCatalog.ambienceLabel(it)}" }).plus(s.sfx.map { c -> c.id + (c.word?.let { " en «$it»" } ?: "") }).joinToString("; "))
            row("Duración", (s.estSeconds?.let { "estimada %.1f s".format(it) } ?: "") + (realSeconds?.getOrNull(i)?.let { " · real (audio) %.2f s".format(it) } ?: ""))
        }
    }
}
