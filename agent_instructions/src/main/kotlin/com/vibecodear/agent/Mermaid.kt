package com.vibecodear.agent

import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.Layer
import java.text.Normalizer

/** Mermaid sources for docs/ARCHITECTURE.md; GitHub renders them as diagrams. */
object Mermaid {

    fun architecture(bp: Blueprint): String = buildString {
        val ids = bp.components.mapIndexed { i, c -> c.id to "c$i" }.toMap()
        appendLine("flowchart LR")
        Layer.entries.forEach { layer ->
            val inLayer = bp.components.filter { it.kind.layer == layer }
            if (inLayer.isEmpty()) return@forEach
            appendLine("  subgraph ${layer.name}[\"${text(layer.label)}\"]")
            inLayer.forEach { c -> appendLine("    ${ids[c.id]}${shape(c.kind.layer, "${text(c.name)}<br/><small>${text(c.kind.label)}</small>")}") }
            appendLine("  end")
        }
        bp.connections.forEach { c ->
            val label = if (c.label.isBlank()) "" else "|\"${text(c.label)}\"|"
            appendLine("  ${ids[c.from]} -->$label ${ids[c.to]}")
        }
    }

    fun screenFlow(bp: Blueprint): String = buildString {
        val sIds = bp.screens.mapIndexed { i, s -> s.id to "s$i" }.toMap()
        val cIds = bp.components.mapIndexed { i, c -> c.id to "c$i" }.toMap()
        appendLine("flowchart TD")
        bp.screens.forEach { s -> appendLine("  ${sIds[s.id]}[\"${text(s.name)}\"]") }
        val called = bp.screens.flatMap { s -> s.elements.mapNotNull { it.calls } }.distinct()
        called.forEach { id -> bp.component(id)?.let { appendLine("  ${cIds[id]}${shape(it.kind.layer, text(it.name))}") } }
        bp.screens.forEach { s ->
            s.elements.forEach { e ->
                e.navigateTo?.let { appendLine("  ${sIds[s.id]} -->|\"${text(e.label)}\"| ${sIds[it]}") }
                e.calls?.let { appendLine("  ${sIds[s.id]} -.->|\"${text(e.label)}\"| ${cIds[it]}") }
            }
        }
    }

    fun entities(bp: Blueprint): String = buildString {
        appendLine("erDiagram")
        bp.entities.forEach { e ->
            appendLine("  ${word(e.name)} {")
            e.fields.forEach { f -> appendLine("    ${word(f.type)} ${word(f.name)}${if (f.sensitive) " \"sensible\"" else ""}") }
            appendLine("  }")
        }
        bp.entities.forEach { e ->
            e.fields.forEach { f ->
                val target = bp.entities.firstOrNull { it.id == f.references } ?: return@forEach
                appendLine("  ${word(e.name)} }o--|| ${word(target.name)} : \"${text(f.name)}\"")
            }
        }
    }

    private fun shape(layer: Layer, label: String) = when (layer) {
        Layer.DATA -> "[(\"$label\")]"
        Layer.EXTERNAL -> "{{\"$label\"}}"
        Layer.FRONTEND -> "([\"$label\"])"
        Layer.BACKEND -> "[\"$label\"]"
    }

    /** Text inside quotes: no quotes, brackets that close the node, or line breaks. */
    private fun text(s: String) = s.replace("\"", "#quot;").replace("\n", " ").replace("<", "‹").replace(">", "›").take(80)

    /** erDiagram names and types must be single words without accents. */
    internal fun word(s: String): String {
        val ascii = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        return ascii.replace(Regex("[^A-Za-z0-9_]+"), "_").trim('_').ifEmpty { "x" }.let { if (it[0].isDigit()) "_$it" else it }
    }
}
