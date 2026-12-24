package com.deutschklinik.app.feature.dictionary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.ui.Disclose
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.dictionary.DefRow
import com.deutschklinik.core.dictionary.DictIndex
import com.deutschklinik.core.dictionary.Headword
import com.deutschklinik.core.dictionary.Relation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** "A little word universe.": related words around the entry (`wordMap()`, `index.html:1268-1295`). */
@Composable
fun WordMap(index: DictIndex, e: Headword, row: DefRow, open: (String) -> Unit) {
    val c = Dk.c
    var preview by rememberSaveable(e.word) { mutableStateOf<String?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val small = maxWidth < 480.dp
        val orbit = remember(row, small) { row.orbit(if (small) 6 else 8) { index.mapTarget(it) != null } }
        if (orbit.isEmpty()) return@BoxWithConstraints
        Column {
            Hairline(Modifier.padding(top = 20.dp, bottom = 18.dp))
            Text(tr("A little word universe.", "Dein kleines Wörteruniversum."), Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(19.5f, line = 1.3f))
            Text(tr("Tap to explore", "Antippen & entdecken"), Modifier.padding(top = 3.dp), color = c.mut, style = DkType.inter(12.5f))
            Universe(e.plain, orbit, small) { preview = it }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (r in Relation.entries) if (row.map[r].orEmpty().any { index.mapTarget(it) != null }) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(relationColor(r)))
                    Text(tr(r.en, r.de), color = c.mut, style = DkType.inter(12f))
                }
            }
            var about by rememberSaveable { mutableStateOf(false) }
            Disclose(tr("About these connections", "Über diese Verbindungen"), about, { about = !about }, Modifier.padding(top = 6.dp), DkType.inter(12.5f)) {
                Text(
                    tr("Word families, synonyms and opposites come from the dictionary. Related ideas are suggestions from a language model. The spatial layout is illustrative; distances do not measure similarity.",
                        "Wortfamilien, Synonyme und Gegenteile stammen aus dem Wörterbuch. Verwandte Ideen sind Vorschläge eines Sprachmodells. Die räumliche Anordnung dient der Darstellung; Abstände messen keine Ähnlichkeit."),
                    color = c.mut, style = DkType.inter(12.5f),
                )
            }
        }
        preview?.let { w -> orbit.firstOrNull { it.first == w }?.let { (_, r) -> WordPreview(index, w, r, { preview = null }, open) } }
    }
}

@Composable
private fun Universe(center: String, orbit: List<Pair<String, Relation>>, small: Boolean, onTap: (String) -> Unit) {
    val c = Dk.c
    val height: Dp = if (small) 400.dp else 420.dp
    val rx = .35f; val ry = if (small) 148.dp else 127.dp; val ring = if (small) 125.dp else 127.dp
    val colors = orbit.map { relationColor(it.second) }
    // The angle of each word, starting at the top; the same numbers place the words and draw their lines.
    fun x(i: Int, w: Float) = w / 2 + cos(-PI / 2 + PI * 2 * i / orbit.size).toFloat() * w * rx
    fun y(i: Int, cy: Float, r: Float) = cy + sin(-PI / 2 + PI * 2 * i / orbit.size).toFloat() * r
    Layout(
        content = {
            for ((i, o) in orbit.withIndex()) Box(
                Modifier.heightIn(min = 48.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { onTap(o.first) },
                contentAlignment = Alignment.Center,
            ) { Pill(o.first, colors[i], RoundedCornerShape(14.dp), if (small) 118.dp else 150.dp) }
            CenterPill(center)
        },
        modifier = Modifier.fillMaxWidth().height(height).drawBehind {
            val cx = size.width / 2; val cy = size.height * .46f; val d = 1.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Color(0xFF4C6592).copy(alpha = if (c.dark) .18f else .12f), Color.Transparent), Offset(cx, cy + 45 * d), size.width * rx + 18 * d), size.width * rx + 18 * d, Offset(cx, cy + 45 * d))
            drawOval(c.line, Offset(cx - size.width * rx, cy + 20 * d - ring.toPx()), Size(size.width * rx * 2, ring.toPx() * 2), .65f, Stroke(d))
            for (i in orbit.indices) {
                val nx = x(i, size.width); val ny = y(i, cy, ry.toPx())
                drawPath(Path().apply { moveTo(cx, cy + 14 * d); quadraticTo((cx + nx) / 2, cy + 35 * d, nx, ny + 6 * d) }, colors[i], .28f, Stroke(1.2f * d))
            }
        },
    ) { measurables, constraints ->
        val placed = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val w = constraints.maxWidth.toFloat(); val cy = constraints.maxHeight * .46f
            placed.dropLast(1).forEachIndexed { i, p ->
                // Long words stay inside the card.
                val left = (x(i, w) - p.width / 2).coerceIn(0f, maxOf(0f, w - p.width))
                p.place(left.toInt(), (y(i, cy, ry.toPx()) - p.height / 2).toInt())
            }
            val m = placed.last()
            m.place(((w - m.width) / 2).toInt(), (cy - m.height / 2).toInt())
        }
    }
}

@Composable
private fun Pill(text: String, color: Color, shape: Shape, max: Dp) {
    val c = Dk.c
    // The coloured edge below the pill, as on the site.
    Box(Modifier.background(color.copy(alpha = .17f), shape).padding(bottom = 4.dp)) {
        Text(
            text, Modifier.widthIn(min = 64.dp, max = max).clip(shape).background(c.card).border(1.dp, c.mix(color, 42, c.card), shape).padding(horizontal = 11.dp, vertical = 7.dp),
            color = c.fg, style = DkType.inter(12.3f, FontWeight.SemiBold, 1.35f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CenterPill(text: String) {
    val c = Dk.c
    val shape = RoundedCornerShape(22.dp)
    Box(Modifier.background(c.ac.copy(alpha = .16f), shape).padding(bottom = 7.dp)) {
        Text(
            text, Modifier.widthIn(min = 98.dp, max = 190.dp).clip(shape).background(Brush.linearGradient(listOf(c.card, c.acSoft))).border(1.dp, c.line, shape).padding(horizontal = 18.dp, vertical = 17.dp),
            color = c.fg, style = DkType.fraunces(18f, line = 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}
