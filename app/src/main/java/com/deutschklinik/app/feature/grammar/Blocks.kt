package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.ui.Chip
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.core.grammar.Block
import com.deutschklinik.core.grammar.Grader
import com.deutschklinik.core.grammar.HelpInfo
import com.deutschklinik.core.grammar.Markup

/** The chapter page's own words in the chosen explanation language (`U()`). */
class LessonWords(private val help: HelpInfo?, val lang: String) {
    operator fun invoke(s: String, vararg v: Any): String = help?.ui(lang, s, *v) ?: HelpInfo.fill(s, v.map { it.toString() })
}
val LocalLessonWords = compositionLocalOf { LessonWords(null, "de") }

val CREAM_SHAPE = RoundedCornerShape(19.dp)

/** `.gr-cream` */
@Composable
fun Cream(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Dk.c
    Column(modifier.fillMaxWidth().clip(CREAM_SHAPE).background(c.cream).border(1.dp, c.creamLine, CREAM_SHAPE).padding(horizontal = 16.dp, vertical = 17.dp)) {
        if (!title.isNullOrEmpty()) Text(Grader.unmark(title), Modifier.padding(bottom = 11.dp).semantics { heading() }, color = c.creamInk, style = DkType.fraunces(18f, line = 1.3f))
        content()
    }
}

@Composable
fun Foot(text: String?, modifier: Modifier = Modifier) { if (!text.isNullOrEmpty()) MarkupText(remember(text) { Markup.rich(text) }, DkType.inter(14.4f), modifier, Dk.c.creamInk) }

/** `.gr-say`: hears a sentence; markup is removed first. */
@Composable
fun SayButton(text: String, modifier: Modifier = Modifier, small: Boolean = false) {
    val c = Dk.c; val speaker = LocalGraph.current.speaker; val plain = remember(text) { Grader.plain(text) }; val on = speaker.playing == plain; val label = com.deutschklinik.app.ui.tr("Listen", "Anhören")
    Box(modifier.size(if (small) 44.dp else 48.dp).clip(CircleShape).clickable(role = Role.Button) { speaker.sentence(plain) }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (small) 30.dp else 36.dp).clip(CircleShape).background(c.card).border(1.dp, if (on) c.ac else c.line, CircleShape), contentAlignment = Alignment.Center) { LucideIcon(if (on) "audio-lines" else "volume-2", size = if (small) 14.dp else 16.dp, tint = if (on) c.ac else c.mut) }
    }
}

/** Cards side by side where there is room, rows with equal height. */
@Composable
fun <T> CardGrid(items: List<T>, columns: Int, gap: androidx.compose.ui.unit.Dp = 10.dp, modifier: Modifier = Modifier, card: @Composable (T, Modifier) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(columns)) {
            if (columns == 1) card(row[0], Modifier.fillMaxWidth())
            else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) { for (x in row) card(x, Modifier.weight(1f).fillMaxHeight()); repeat(columns - row.size) { Spacer(Modifier.weight(1f)) } }
        }
    }
}

/** One explanation block. `reflist` is drawn by the chapter page itself, row by row. */
@Composable
fun LessonBlock(b: Block, modifier: Modifier = Modifier) {
    val scene = b.conceptSceneSVG
    if (scene == null) { BlockBody(b, modifier); return }
    Column(modifier) {
        SvgImage(scene, Modifier.fillMaxWidth().widthIn(max = 560.dp).clip(CREAM_SHAPE).border(1.dp, Dk.c.creamLine, CREAM_SHAPE))
        Spacer(Modifier.height(12.dp)); BlockBody(b, Modifier)
    }
}

@Composable
private fun BlockBody(b: Block, modifier: Modifier) {
    val c = Dk.c; val u = LocalLessonWords.current; val wide = LocalWide.current
    when (b.type) {
        "scenes" -> Cream(b.title, modifier) {
            CardGrid(b.sceneItems.orEmpty(), if (wide) 2 else 1, 14.dp) { s, m ->
                Column(m.clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd)) {
                    SvgImage(s.svg, Modifier.fillMaxWidth())
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(Grader.unmark(s.title), color = c.fg, style = DkType.bodySemi)
                        MarkupText(remember(s) { Markup.fmt(s.example) }, DkType.news(17f)); Foot(s.explain)
                    }
                }
            }
        }
        "q3" -> Cream(b.title, modifier) {
            CardGrid(b.q3Items.orEmpty(), if (wide) 3 else 1) { i, m ->
                val k = i.k.firstOrNull(); val col = c.case(k) ?: c.ac
                TopLineCard(col, m) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        i.icon?.let { Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.caseSoft(k) ?: c.acSoft), contentAlignment = Alignment.Center) { LucideIcon(it, size = 18.dp, tint = col) } }
                        Column { Text(Grader.unmark(i.q), color = col, style = DkType.fraunces(25f, line = 1.1f)); Text(Grader.unmark(i.c).uppercase(), color = col, style = DkType.inter(11.5f, FontWeight.Bold, 1.4f, .07.em)) }
                    }
                    Text(Grader.unmark(i.t), Modifier.padding(top = 7.dp), color = c.fg, style = DkType.inter(14.4f))
                    MarkupText(remember(i) { Markup.fmt(i.ex) }, DkType.news(16.8f), Modifier.padding(top = 6.dp), c.mut)
                }
            }
        }
        "slots" -> Cream(b.title, modifier) { for (row in b.slotRows) Slots(row); Foot(b.note) }
        "table" -> CaseTable(b, modifier)
        "merk" -> Row(modifier.fillMaxWidth().clip(DkShapeMd).background(c.fg).padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            LucideIcon("lightbulb", size = 22.dp, tint = c.grammar("sun"))
            Column {
                Text(u("Merksatz").uppercase(), color = c.bg.copy(alpha = .7f), style = DkType.inter(11.2f, FontWeight.Bold, 1.4f, .08.em))
                MarkupText(remember(b) { Markup.fmt(b.text.orEmpty()) }, DkType.news(20f, line = 1.4f), Modifier.padding(top = 6.dp), color = c.bg, inverse = true)
            }
        }
        "machine" -> Machine(b, modifier)
        "verbs" -> Cream(b.title, modifier) {
            b.pattern?.let { Text(Grader.unmark(it), Modifier.padding(bottom = 10.dp), color = c.creamInk, style = DkType.news(16f, italic = true)) }
            CardGrid(b.verbItems.orEmpty(), if (wide) 3 else 1, 8.dp) { v, m ->
                Column(m.clip(DkShapeMd).background(c.card).border(1.dp, c.creamLine, DkShapeMd).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    WholeWord(v.getOrElse(0) { "" }, DkType.inter(15.7f, FontWeight.Bold))
                    MarkupText(remember(v) { Markup.fmt(v.getOrElse(1) { "" }) }, DkType.news(16.5f), color = c.mut)
                }
            }
        }
        "cards" -> Cream(b.title, modifier) {
            CardGrid(b.cardItems.orEmpty(), if (wide) 3 else 1) { i, m ->
                val col = c.case(i.k.firstOrNull()?.takeIf { it in "nda" && i.k.length == 1 }) ?: when (i.k) { "der" -> c.der; "die" -> c.die; "das" -> c.das; "neu" -> c.neu; "ok" -> c.ok; "b", "bad" -> c.bad; "w", "warn" -> c.warn; "f", "fg" -> c.fg; else -> c.ac }
                TopLineCard(col, m) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        i.icon?.let { LucideIcon(it, size = 17.dp, tint = col) }
                        Text(Grader.unmark(i.t), color = col, style = DkType.fraunces(21f, FontWeight.Bold))
                    }
                    if (!i.s.isNullOrEmpty()) Text(Grader.unmark(i.s!!).uppercase(), Modifier.padding(top = 2.dp, bottom = 3.dp), color = c.mut, style = DkType.inter(11.5f, FontWeight.Bold, 1.4f, .06.em))
                    if (!i.p.isNullOrEmpty()) MarkupText(remember(i) { Markup.rich(i.p!!) }, DkType.inter(14.7f), Modifier.padding(top = 7.dp))
                    if (!i.ex.isNullOrEmpty()) MarkupText(remember(i) { Markup.fmt(i.ex!!) }, DkType.news(16.8f), Modifier.padding(top = 8.dp), c.mut)
                    if (i.ws.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (w in i.ws) WholeWord(w, DkType.news(16.8f), Modifier.clip(RoundedCornerShape(7.dp)).background(c.panel).border(1.dp, c.line, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                }
            }
            Foot(b.foot, Modifier.padding(top = 11.dp))
        }
        "grid" -> Cream(b.title, modifier) { Grid(b); Foot(b.foot, Modifier.padding(top = 11.dp)) }
        "conj" -> Conjugation(b, modifier)
        "dialog" -> Cream(b.title, modifier) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                b.lines.orEmpty().forEachIndexed { i, l ->
                    val right = i % 2 == 1
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, if (right) Alignment.End else Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
                        if (right) SayButton(l.getOrElse(1) { "" }, small = true)
                        Column(Modifier.weight(1f, fill = false), horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
                            Text(Grader.unmark(l.getOrElse(0) { "" }), color = c.mut, style = DkType.inter(12f, FontWeight.Bold))
                            MarkupText(remember(l) { Markup.fmt(l.getOrElse(1) { "" }) }, DkType.news(17.5f), Modifier.clip(DkShapeMd).background(if (right) c.acSoft else c.card).border(1.dp, c.creamLine, DkShapeMd).padding(horizontal = 13.dp, vertical = 8.dp))
                        }
                        if (!right) SayButton(l.getOrElse(1) { "" }, small = true)
                    }
                }
            }
            Foot(b.foot, Modifier.padding(top = 11.dp))
        }
        "note" -> {
            val shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 14.dp, bottomEnd = 14.dp)
            Row(modifier.fillMaxWidth().clip(shape).background(androidx.compose.ui.graphics.lerp(c.card, c.warn, .09f)).drawBehind { drawRect(c.warn, Offset.Zero, Size(4.dp.toPx(), size.height)) }.padding(horizontal = 16.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                LucideIcon("triangle-alert", Modifier.padding(top = 2.dp), size = 19.dp, tint = c.warn)
                Column { Text(Grader.unmark(b.title.orEmpty()), color = c.fg, style = DkType.bodySemi); MarkupText(remember(b) { Markup.fmt(b.text.orEmpty()) }, DkType.inter(15.2f), Modifier.padding(top = 5.dp)) }
            }
        }
        "html" -> Cream(b.title, modifier) { HtmlContent(b.rawHTML.orEmpty(), DkType.inter(15.2f, line = 1.55f), Dk.c.creamInk); Foot(b.foot, Modifier.padding(top = 9.dp)) }
        else -> android.util.Log.w("Grammar", "unknown block ${b.type}")
    }
}

@Composable
private fun TopLineCard(line: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Dk.c; val shape = RoundedCornerShape(16.dp)
    Column(modifier.clip(shape).background(c.card).border(1.dp, c.creamLine, shape).drawBehind { drawRect(line, size = Size(size.width, 4.dp.toPx())) }.padding(start = 14.dp, end = 14.dp, top = 15.dp, bottom = 13.dp), content = content)
}

/** A whole term that is looked up as it stands (`.gw` around a phrase). */
@Composable
fun WholeWord(word: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier, color: Color = Dk.c.fg) =
    MarkupText(remember(word) { listOf(com.deutschklinik.core.grammar.Span(Grader.unmark(word), word = Grader.unmark(word))) }, style, modifier, color)

@Composable
private fun Slots(row: List<Block.Slot>) {
    val c = Dk.c; val u = LocalLessonWords.current
    @Composable fun slot(s: Block.Slot) {
        val roles = s.role.split(' ').filter { it.isNotEmpty() }; val k = roles.firstOrNull { it in setOf("n", "d", "a") }?.first(); val shape = RoundedCornerShape(11.dp)
        val line = c.case(k) ?: if ("q" in roles) c.ac else if ("v" in roles) c.fg else c.line
        val fill = c.caseSoft(k) ?: if ("q" in roles) c.acSoft else if ("v" in roles) c.fg else if ("vt" in roles) Color.Transparent else c.card
        val ink = c.case(k) ?: if ("q" in roles) c.ac else if ("v" in roles) c.bg else c.fg
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            MarkupText(remember(s) { Markup.fmt(s.text) }, DkType.news(18f, weight = if ("v" in roles || "vt" in roles) FontWeight.Medium else FontWeight.Normal, line = 1.35f),
                Modifier.clip(shape).background(fill).then(if ("vt" in roles) Modifier.dashed(c.fg) else Modifier.border(1.5.dp, line, shape)).padding(horizontal = 10.dp, vertical = 6.dp), ink)
            Text(Grader.unmark(s.label).uppercase(), color = if (k != null || "q" in roles) ink else c.mut, style = DkType.inter(11f, FontWeight.Bold, 1.3f, .04.em))
        }
    }
    val i = row.indexOfFirst { it.role == "d" }; val pair = i >= 0 && row.getOrNull(i + 1)?.role == "a"
    FlowRow(Modifier.padding(bottom = 13.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEachIndexed { k, s ->
            if (pair && k == i + 1) return@forEachIndexed
            if (!(pair && k == i)) { slot(s); return@forEachIndexed }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { slot(s); slot(row[k + 1]) }
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(width = 72.dp, height = 18.dp).drawBehind {      // the accusative thing goes to the dative person
                        val w = size.width; val h = size.height; val s2 = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                        drawPath(Path().apply { moveTo(w * .92f, h * .18f); quadraticTo(w * .5f, h * 1.25f, w * .08f, h * .28f) }, c.dat, style = s2)
                        drawPath(Path().apply { moveTo(w * .02f, h * .1f); lineTo(w * .13f, h * .2f); lineTo(w * .05f, h * .55f); close() }, c.dat)
                    })
                    Text(u("die Person bekommt die Sache"), color = c.mut, style = DkType.inter(12f))
                }
            }
        }
    }
}

fun Modifier.dashed(color: Color, radius: androidx.compose.ui.unit.Dp = 11.dp) = drawBehind {
    val w = 2.dp.toPx(); drawRoundRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), androidx.compose.ui.geometry.CornerRadius(radius.toPx()), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

private fun Modifier.cell(bg: Color, line: Color?, head: Boolean = false) = background(bg).drawBehind { if (line != null) drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.padding(horizontal = 9.dp, vertical = if (head) 7.dp else 8.dp)

@Composable
private fun Grid(b: Block) {
    val c = Dk.c; val rows = remember(b) { b.textRows }; val cols = maxOf(b.head?.size ?: 0, rows.maxOfOrNull { it.size } ?: 0); if (cols == 0) return
    val label = b.hasRowLabels != false; val top = if (b.head != null) 1 else 0
    DkTable(cols, rows.size + top) { r, k ->
        if (r < top) Box(Modifier.cell(c.panel, c.line2, true), contentAlignment = Alignment.CenterStart) { Text(Grader.unmark(b.head!!.getOrElse(k) { "" }).uppercase(), color = c.mut, style = DkType.inter(11.5f, FontWeight.Bold, 1.35f, .05.em)) }
        else {
            val i = r - top; val t = rows[i].getOrElse(k) { "" }; val bg = if (i in b.hl.orEmpty()) androidx.compose.ui.graphics.lerp(c.card, c.ac, .07f) else c.card
            Box(Modifier.cell(bg, if (i < rows.size - 1) c.line2 else null), contentAlignment = Alignment.CenterStart) {
                if (k == 0 && label) Text(Grader.unmark(t).replace(' ', '\u00A0'), color = c.mut, style = DkType.inter(13.5f, FontWeight.SemiBold, 1.35f)) else MarkupText(remember(t) { Markup.cell(t) }, DkType.news(16.5f, line = 1.4f))
            }
        }
    }
}

/** der/ein in three cases: articles that differ from the nominative are marked, and the dative plural -n. */
@Composable
private fun CaseTable(b: Block, modifier: Modifier) {
    val c = Dk.c; val sets = b.sets.orEmpty(); var on by rememberSaveable { mutableIntStateOf(0) }; val rows = sets.getOrNull(on)?.rows.orEmpty(); val head = b.head.orEmpty()
    val names = listOf("Nom.", "Akk.", "Dat."); val full = listOf("Nominativ", "Akkusativ", "Dativ"); val colors = listOf(c.nom, c.akk, c.dat)
    Cream(b.title, modifier) {
        ChipRow(Modifier.padding(bottom = 6.dp)) { sets.forEachIndexed { i, s -> Chip(s.name, i == on, { on = i }) } }
        DkTable(head.size + 1, rows.size + 1) { r, k ->
            Box(Modifier.cell(if (r == 0) c.panel else c.card, if (r < rows.size) c.line2 else null, r == 0), contentAlignment = Alignment.CenterStart) {
                if (r == 0) Text(if (k == 0) "" else Grader.unmark(head[k - 1]).uppercase(), color = c.mut, style = DkType.inter(10.5f, FontWeight.Bold, 1.3f, .03.em))
                else if (k == 0) Text(names.getOrElse(r - 1) { "" }, Modifier.semantics { contentDescription = full.getOrElse(r - 1) { "" } }, color = colors.getOrElse(r - 1) { c.fg }, style = DkType.inter(12.5f, FontWeight.Bold))
                else {
                    val t = rows[r - 1].getOrElse(k - 1) { "" }; val art = t.substringBefore(' '); val noun = t.substringAfter(' ', ""); val first = rows[0].getOrElse(k - 1) { "" }.substringBefore(' ')
                    val changed = r > 1 && art != first && art != "–"; val n = noun.endsWith("+n")
                    MarkupText(remember(t, changed) { listOfNotNull(com.deutschklinik.core.grammar.Span(art, if (changed) (if (r == 2) 'a' else 'd') else null, bold = !changed), com.deutschklinik.core.grammar.Span(" " + noun.removeSuffix("+n")), if (n) com.deutschklinik.core.grammar.Span("n", 'd') else null) }, DkType.news(15.5f, line = 1.3f))
                }
            }
        }
        Foot(b.foot, Modifier.padding(top = 11.dp))
    }
}

private val PERSONS = listOf("ich", "du", "er/sie/es", "wir", "ihr", "sie/Sie")

@Composable
private fun Conjugation(b: Block, modifier: Modifier) {
    val c = Dk.c; val verbs = b.verbs.orEmpty(); var on by rememberSaveable { mutableIntStateOf(0) }; val v = verbs.getOrNull(on) ?: return; val wide = LocalWide.current
    Cream(b.title, modifier) {
        Foot(b.intro, Modifier.padding(bottom = 6.dp))
        ChipRow(Modifier.padding(bottom = 8.dp)) { verbs.forEachIndexed { i, x -> Chip(x.infinitive, i == on, { on = i }, style = DkType.news(16f, line = 1.3f)) } }
        val order = v.forms.indices.toList().let { ix -> if (wide && ix.size == 6) listOf(0, 3, 1, 4, 2, 5) else ix }     // columns: singular, plural
        CardGrid(order, if (wide) 2 else 1, 6.dp) { i, m ->
            val f = v.forms[i]; val who = PERSONS.getOrElse(i) { "" }
            Row(m.clip(DkShapeMd).background(c.card).border(1.dp, c.creamLine, DkShapeMd).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(who, Modifier.width(74.dp), color = c.mut, style = DkType.inter(12.8f, FontWeight.SemiBold))
                ConjForm(v.infinitive, f, Modifier.weight(1f)); SayButton(who.substringBefore('/') + " " + f, small = true)
            }
        }
        Foot(v.note, Modifier.padding(top = 9.dp))
    }
}

@Composable
private fun ConjForm(infinitive: String, form: String, modifier: Modifier) {
    val c = Dk.c; val spans = remember(infinitive, form) { Markup.ending(infinitive, form) }
    Text(androidx.compose.ui.text.buildAnnotatedString { for (s in spans) { val a = length; append(s.text); if (s.mark == 'e') addStyle(androidx.compose.ui.text.SpanStyle(color = c.ac, fontWeight = FontWeight.Medium, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), a, length) } }, modifier, color = c.fg, style = DkType.news(20f, line = 1.4f))
}

/** `machine`: nouns or pronouns as objects, and how their order changes. */
@Composable
private fun Machine(b: Block, modifier: Modifier) {
    val c = Dk.c; var d by rememberSaveable { mutableStateOf(false) }; var a by rememberSaveable { mutableStateOf(false) }
    val dat = b.datForms.orEmpty(); val akk = b.akkForms.orEmpty(); if (dat.size < 2 || akk.size < 2) return
    val order = if (a) listOf('a', 'd') else listOf('d', 'a'); val word = { k: Char -> if (k == 'd') dat[if (d) 1 else 0] else akk[if (a) 1 else 0] }
    Cream(b.title, modifier) {
        b.intro?.let { Text(Grader.unmark(it), Modifier.padding(bottom = 9.dp), color = c.creamInk, style = DkType.inter(14.4f)) }
        ChipRow(Modifier.padding(bottom = 10.dp)) { Chip("${dat[0]} → ${dat[1]}", d, { d = !d }); Chip("${akk[0]} → ${akk[1]}", a, { a = !a }) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            MarkupText(remember(d, a, b) { Markup.rich(b.start.orEmpty() + " " + order.joinToString(" ") { "{$it:${word(it)}}" } + b.end.orEmpty()) }, DkType.news(23f), Modifier.weight(1f))
            SayButton(b.start.orEmpty() + " " + order.joinToString(" ") { word(it) } + b.end.orEmpty())
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(DkShapeMd).background(c.card).padding(horizontal = 13.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LucideIcon("info", Modifier.padding(top = 2.dp), size = 16.dp, tint = c.ac)
            Text(Grader.unmark(b.rules?.get((if (d) "p" else "n") + (if (a) "p" else "n")).orEmpty()), color = c.fg, style = DkType.sub)
        }
    }
}

/** The legend of the case colours. */
@Composable
fun CaseLegend(items: List<Pair<Char, String>>, modifier: Modifier = Modifier) = FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    for ((k, t) in items) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(Dk.c.case(k)!!)); Text(t, color = Dk.c.mut, style = DkType.inter(12.8f)) }
}
