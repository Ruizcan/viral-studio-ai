package com.viralstudio.ai.probe

import com.google.ai.edge.litertlm.*

@OptIn(ExperimentalApi::class)
fun regexProbe(engine: Engine) {
    val sys = "Respondes solo con líneas CLAVE: valor."
    val user = "Escribe un guion de 3 líneas sobre un gato: TITULO: ..., NARRA: ..., NARRA: ..."
    val tests = listOf(
        "TITULO: [^\\n]+\\n", "TITULO:[^\\n]+\\n", "TITULO: .+\\n", "TITULO: [a-zA-Z ]+\\n",
        "(TITULO|NARRA): [^\\n]{1,80}\\n(NARRA: [^\\n]{1,80}\\n){1,3}", "[A-Z]+: [^\\n]+",
        "TITULO: [^\\n]{1,320}\\n", "TITULO: [\\s\\S]{1,100}",
    )
    for (rx in tests) {
        val conv = engine.createConversation(ConversationConfig(systemInstruction = Contents.of(sys),
            samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.8, seed = 1), enableResponseFormat = true, maxOutputToken = 120))
        val text = try {
            conv.sendMessage(user, emptyMap(), null, null, null, null, null, ResponseFormat.regex(rx)).contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
        } catch (e: Throwable) { "EXCEPCION: $e" }
        println("RX «$rx» → «${text.replace("\n", "⏎")}»")
        conv.close()
    }
}
