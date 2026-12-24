package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.ui.Dk
import kotlin.math.max
import kotlin.math.min

/**
 * A table whose columns share the width like an HTML table: each gets at least its longest word, the rest goes to the
 * columns with long text. Only when even the longest words don't fit does it scroll sideways.
 */
@Composable
fun DkTable(columns: Int, rows: Int, modifier: Modifier = Modifier, cell: @Composable (row: Int, column: Int) -> Unit) {
    val c = Dk.c; val shape = RoundedCornerShape(14.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        Box(Modifier.clip(shape).background(c.card).border(1.dp, c.creamLine, shape).horizontalScroll(rememberScrollState())) {
            Layout({ for (r in 0 until rows) for (k in 0 until columns) cell(r, k) }) { cells, _ ->
                val least = IntArray(columns); val most = IntArray(columns)
                cells.forEachIndexed { i, m -> val k = i % columns; least[k] = max(least[k], m.minIntrinsicWidth(Constraints.Infinity)); most[k] = max(most[k], m.maxIntrinsicWidth(Constraints.Infinity)) }
                val w = widths(least, most, room)
                val h = IntArray(rows) { r -> (0 until columns).maxOf { k -> cells[r * columns + k].minIntrinsicHeight(w[k]) } }
                val placed = cells.mapIndexed { i, m -> m.measure(Constraints.fixed(w[i % columns], h[i / columns])) }
                layout(w.sum(), h.sum()) {
                    var y = 0
                    for (r in 0 until rows) { var x = 0; for (k in 0 until columns) { placed[r * columns + k].placeRelative(x, y); x += w[k] }; y += h[r] }
                }
            }
        }
    }
}

internal fun widths(least: IntArray, most: IntArray, room: Int): IntArray {
    val lo = least.sum(); val hi = most.sum()
    if (lo >= room) return least
    if (hi <= room) { val extra = room - hi; return IntArray(most.size) { most[it] + (extra.toLong() * most[it] / max(1, hi)).toInt() }.also { it[it.size - 1] += room - it.sum() } }
    // every column gets its longest word, then room in proportion to what it still lacks
    val spare = room - lo; val want = hi - lo
    return IntArray(least.size) { least[it] + min((spare.toLong() * (most[it] - least[it]) / max(1, want)).toInt(), most[it] - least[it]) }.also { it[it.size - 1] += room - it.sum() }
}
