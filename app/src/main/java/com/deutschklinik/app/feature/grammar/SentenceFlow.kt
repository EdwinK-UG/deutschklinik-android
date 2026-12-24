package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.layout.LayoutScopeMarker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** How a piece joins the one before it: glued ("Lampe" + "."), after a space, or on a new line. */
enum class Join { Glued, Space, Line }

@LayoutScopeMarker
@Stable
object SentenceScope { fun Modifier.join(j: Join): Modifier = this then JoinElement(j) }

private data class JoinElement(val j: Join) : ModifierNodeElement<JoinNode>() {
    override fun create() = JoinNode(j)
    override fun update(node: JoinNode) { node.j = j }
    override fun InspectorInfo.inspectableProperties() { name = "join" }
}
private class JoinNode(var j: Join) : Modifier.Node(), ParentDataModifierNode { override fun Density.modifyParentData(parentData: Any?): Any = j }

/** A sentence made of words, fields and buttons: wraps like text, keeps one baseline, never starts a line with a comma. */
@Composable
fun SentenceFlow(modifier: Modifier = Modifier, space: Dp = 5.dp, lineGap: Dp = 4.dp, content: @Composable SentenceScope.() -> Unit) {
    Layout({ SentenceScope.content() }, modifier) { items, constraints ->
        val room = constraints.maxWidth; val gap = space.roundToPx()
        val p = items.map { it.measure(Constraints(maxWidth = room)) }; val joins = items.map { it.parentData as? Join ?: Join.Space }
        val lines = ArrayList<MutableList<Pair<Placeable, Int>>>(); var line = ArrayList<Pair<Placeable, Int>>(); var x = 0
        fun turn() { if (line.isNotEmpty()) { lines.add(line); line = ArrayList() }; x = 0 }
        var i = 0
        while (i < p.size) {
            var end = i + 1; while (end < p.size && joins[end] == Join.Glued) end++
            val run = (i until end).sumOf { p[it].width }
            if (joins[i] == Join.Line) turn()
            var lead = if (line.isEmpty()) 0 else gap
            if (x + lead + run > room) { turn(); lead = 0 }
            for (k in i until end) {
                if (line.isNotEmpty() && x + lead + p[k].width > room) { turn(); lead = 0 }
                line.add(p[k] to x + lead); x += lead + p[k].width; lead = 0
            }
            i = end
        }
        turn()
        fun base(q: Placeable) = q[FirstBaseline].let { if (it == AlignmentLine.Unspecified) q.height * 3 / 4 else it }
        val between = lineGap.roundToPx(); var y = 0
        val rows = lines.map { l -> val up = l.maxOf { base(it.first) }; val down = l.maxOf { it.first.height - base(it.first) }; Triple(l, y, up).also { y += up + down + between } }
        val width = if (constraints.hasBoundedWidth) max(constraints.minWidth, if (constraints.minWidth == room) room else lines.maxOfOrNull { l -> l.maxOf { it.second + it.first.width } } ?: 0) else x
        layout(width, max(constraints.minHeight, (y - between).coerceAtLeast(0))) {
            for ((l, top, up) in rows) for ((q, left) in l) q.placeRelative(left, top + up - base(q))
        }
    }
}
