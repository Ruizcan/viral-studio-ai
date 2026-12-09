package com.viralstudio.ai.probe
import com.viralstudio.ai.narrative.*
fun printCatalog() {
    println("SETS ${Sets.ALL.size}: " + Sets.ALL.entries.joinToString(" ") { it.key + "[" + it.value.spots.keys.joinToString(",") + "]" })
    println("ACTIONS ${Actions.ALL.size}: " + Actions.ALL.keys.joinToString(","))
    println("PROPS ${Props.ALL.size}: " + Props.ALL.entries.groupBy { it.value.category }.entries.joinToString(" ") { it.key + "{" + it.value.joinToString(",") { e -> e.key } + "}" })
    println("FACES: " + Face.EXPRESSIONS.keys.joinToString(","))
    println("PRESETS: " + CharacterPresets.ALL.keys.joinToString(","))
    println("GENRES ${NarrativeCatalog.GENRES} MOODS ${NarrativeCatalog.MOODS} SHOTS ${NarrativeCatalog.SHOTS} MOVES ${NarrativeCatalog.MOVES} FX ${Fx.ALL.keys}")
}
