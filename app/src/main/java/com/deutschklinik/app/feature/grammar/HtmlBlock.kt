package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkColors
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Fraunces
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.Inter
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Newsreader
import com.deutschklinik.app.ui.SvgCss
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.core.grammar.Grader
import com.deutschklinik.core.grammar.Html
import com.deutschklinik.core.grammar.Markup

private val VARIABLE = Regex("var\\(\\s*--([a-z0-9-]+)\\s*\\)")
private fun Html.Element.color(name: String, c: DkColors): Color? = style[name]?.let { v -> VARIABLE.find(v)?.let { SvgCss.variable(it.groupValues[1], c) } }
/** "1.15rem" in sp, "20px" in dp numbers. */
private fun size(v: String?): Float? = v?.let { it.removeSuffix("rem").toFloatOrNull()?.times(16f) ?: it.removeSuffix("px").toFloatOrNull() }

private val STECK = RoundedCornerShape(16.dp)

/** A word's picture: a drawing, or an icon on its article's colour ("icon:name:der", `VKIT.tile()`). */
@Composable
fun LessonPicture(pic: String, modifier: Modifier = Modifier) {
    if (!pic.startsWith("icon:")) { SvgImage(pic, modifier); return }
    val c = Dk.c; val (_, name, tone) = pic.split(':', limit = 3); val article = tone.takeIf { it == "der" || it == "die" || it == "das" }
    BoxWithConstraints(modifier.aspectRatio(4f / 3f).background(if (article != null) c.articleSoft(article) else c.cream), contentAlignment = Alignment.Center) { LucideIcon(name, size = maxHeight * .52f, tint = if (article != null) c.article(article) else c.creamInk) }
}

/** Notices, small tables and drawings that a topic's author wrote as HTML, drawn with native parts. */
@Composable
fun HtmlContent(html: String, style: TextStyle, color: Color = Dk.c.fg, modifier: Modifier = Modifier) {
    val nodes = remember(html) { Html.parse(html) }
    Column(modifier.fillMaxWidth()) { Nodes(nodes, style, color, TextAlign.Start) }
}

@Composable
private fun ColumnScope.Nodes(nodes: List<Html>, style: TextStyle, color: Color, align: TextAlign) {
    val runs = remember(nodes) { val out = ArrayList<Any>(); for (n in nodes) { if (n is Html.Text || n is Html.Element && n.inline) { @Suppress("UNCHECKED_CAST") (out.lastOrNull() as? ArrayList<Html> ?: ArrayList<Html>().also(out::add)).add(n) } else out.add(n) }; out }
    for (r in runs) if (r is ArrayList<*>) { @Suppress("UNCHECKED_CAST") Inline(r as List<Html>, style, color, align) } else Element(r as Html.Element, style, color, align)
}

@Composable
private fun ColumnScope.Element(e: Html.Element, base: TextStyle, inherited: Color, align0: TextAlign) {
    val c = Dk.c; val color = e.color("color", c) ?: inherited; val style = base.with(e)
    val align = when (e.style["text-align"]) { "center" -> TextAlign.Center; "right" -> TextAlign.End; "left" -> TextAlign.Start; else -> align0 }
    when {
        e.tag == "svg" -> if (e.source.contains("data-cap")) TapDrawing(e.source) else SvgImage(e.source, Modifier.widthIn(max = 560.dp).fillMaxWidth().align(Alignment.CenterHorizontally), contentDescription = e.attrs["aria-label"])
        e.tag == "table" -> HtmlTable(e, style, color)
        e.has("vk-cap") -> Unit // the caption belongs to the drawing that can be tapped
        e.has("vk-steck") -> {
            val photo = e.children.filterIsInstance<Html.Element>().firstOrNull { it.has("ph") }?.children?.filterIsInstance<Html.Element>()?.firstOrNull { it.tag == "svg" }
            BoxWithConstraints(Modifier.fillMaxWidth().clip(STECK).background(c.card).border(1.dp, c.line, STECK).padding(horizontal = 16.dp, vertical = 14.dp)) {
                val text = DkType.news(17.3f, line = 1.5f).with(e); val rest = e.children.filter { it !is Html.Element || !it.has("ph") }
                @Composable fun picture() = photo?.let { Box(Modifier.size(112.dp).clip(RoundedCornerShape(13.dp)).background(SvgCss.variable("sky1", c) ?: c.acSoft)) { SvgImage(it.source, Modifier.size(112.dp)) } }
                if (maxWidth > 488.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { picture(); Column(Modifier.weight(1f)) { Nodes(rest, text, color, align) } }
                else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { picture(); Column(Modifier.fillMaxWidth()) { Nodes(rest, text, color, align) } }
            }
        }
        e.style["display"] == "flex" -> Row(Modifier.fillMaxWidth().then(if (e.style["align-items"] == "flex-end") Modifier.height(IntrinsicSize.Min) else Modifier), horizontalArrangement = Arrangement.spacedBy((size(e.style["gap"]) ?: 8f).dp), verticalAlignment = if (e.style["align-items"] == "flex-end") Alignment.Bottom else Alignment.CenterVertically) {
            for (x in e.children.filterIsInstance<Html.Element>()) Column(if (x.style["flex"]?.startsWith("1") == true) Modifier.weight(1f) else Modifier, horizontalAlignment = if (x.style["text-align"] == "center") Alignment.CenterHorizontally else Alignment.Start) { Element(x, style, color, align) }
        }
        e.style["height"] != null && e.children.isEmpty() -> Box(Modifier.fillMaxWidth().height((size(e.style["height"]) ?: 0f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background((e.color("background", c) ?: c.line).copy(alpha = e.style["opacity"]?.toFloatOrNull() ?: 1f)))
        e.tag == "p" -> { val top = size(e.style["margin"]?.substringBefore(' ')); Column(Modifier.fillMaxWidth().padding(top = (top ?: 0f).dp, bottom = 6.dp)) { Nodes(e.children, style, color, align) } }
        else -> Column(Modifier.fillMaxWidth()) { Nodes(e.children, style, color, align) }
    }
}

private fun TextStyle.with(e: Html.Element): TextStyle {
    var s = this
    size(e.style["font-size"])?.let { s = s.copy(fontSize = it.sp) }
    e.style["font-family"]?.let { s = s.copy(fontFamily = if (it.startsWith("Fraunces")) Fraunces else if (it.startsWith("Inter")) Inter else Newsreader) }
    e.style["line-height"]?.toFloatOrNull()?.let { s = s.copy(lineHeight = s.fontSize * it) } ?: run { if (s.fontSize != fontSize) s = s.copy(lineHeight = s.fontSize * (lineHeight.value / fontSize.value)) }
    return s
}

/** Text with bold, links and line breaks; white space counts as in a browser. */
@Composable
private fun Inline(nodes: List<Html>, style: TextStyle, color: Color, align: TextAlign) {
    val c = Dk.c; val taps = LocalLessonTaps.current
    val text = remember(nodes, c, color, taps) {
        buildAnnotatedString {
            var space = true // at the start, and after a break, spaces are dropped
            fun put(n: Html) {
                when (n) {
                    is Html.Text -> { val t = com.deutschklinik.core.JsText.squeeze(n.text); val lead = n.text.firstOrNull()?.let { it == ' ' || it == '\n' || it == '\t' } == true; val u = (if (lead && !space) " " else "") + t.trim(' '); if (u.isNotEmpty()) append(u); if (u.isNotEmpty()) space = false
                        if (t.isNotBlank() && n.text.last().let { it == ' ' || it == '\n' || it == '\t' }) { append(" "); space = true } }
                    is Html.Element -> {
                        if (n.tag == "br") { append("\n"); space = true; return }
                        val span = SpanStyle(
                            color = n.color("color", c) ?: Color.Unspecified, fontSize = size(n.style["font-size"])?.sp ?: if (n.tag == "small") style.fontSize * .83f else androidx.compose.ui.unit.TextUnit.Unspecified,
                            fontWeight = if (n.tag == "b" || n.tag == "strong") FontWeight.Bold else null, fontStyle = if (n.tag == "i" || n.tag == "em") FontStyle.Italic else null,
                            fontFamily = n.style["font-family"]?.let { if (it.startsWith("Fraunces")) Fraunces else Inter },
                            textDecoration = when (n.tag) { "u" -> TextDecoration.Underline; "s" -> TextDecoration.LineThrough; else -> null },
                        )
                        val href = n.attrs["href"]
                        if (n.tag == "a" && href != null) {
                            val look = TextLinkStyles(SpanStyle(color = c.ac, textDecoration = TextDecoration.Underline))
                            withLink(if (href.startsWith("https://")) LinkAnnotation.Url(href, look) else LinkAnnotation.Clickable(href, look) { taps.link(href) }) { n.children.forEach(::put) }
                        } else withStyle(span) { n.children.forEach(::put) }
                    }
                }
            }
            nodes.forEach(::put)
        }
    }
    if (text.isNotBlank()) Text(text, Modifier.fillMaxWidth().padding(vertical = 1.dp), color = color, style = style, textAlign = align)
}

/** Rows of cells. On narrow screens a wide table can be moved sideways, as on the website. */
@Composable
private fun HtmlTable(e: Html.Element, style: TextStyle, color: Color) {
    val c = Dk.c
    val rows = remember(e) { tableRows(e).map { r -> r.children.filterIsInstance<Html.Element>().filter { it.tag == "td" || it.tag == "th" } } }
    val grid = e.has("gr-tbl"); val columns = rows.maxOfOrNull { r -> r.sumOf { it.attrs["colspan"]?.toIntOrNull() ?: 1 } } ?: return
    // how wide each column would like to be, from its longest line of text
    val want = remember(rows) { IntArray(columns) { k -> rows.maxOf { r -> var at = 0; var w = 0; for (x in r) { val span = x.attrs["colspan"]?.toIntOrNull() ?: 1; if (at == k && span == 1) w = longest(x); at += span }; w }.coerceIn(3, 26) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val em = with(androidx.compose.ui.platform.LocalDensity.current) { style.fontSize.toDp() }; val natural = em * (want.sum() * .56f) + 20.dp * columns
        val wide = natural > maxWidth && columns > 2
        Column(if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier) {
            rows.forEachIndexed { i, r ->
                Row(Modifier.then(if (wide) Modifier.widthIn(min = natural) else Modifier).height(IntrinsicSize.Min)) {
                    var at = 0
                    r.forEachIndexed { k, x ->
                        val span = x.attrs["colspan"]?.toIntOrNull() ?: 1; val weight = (at until minOf(at + span, columns)).sumOf { want[it] }.coerceAtLeast(1); at += span
                        val cell = style.with(x).let { if (x.tag == "th" || !grid && i == 0 && rows.size > 1 && !x.children.any { n -> n is Html.Element && n.tag == "b" }) it.copy(fontWeight = FontWeight.SemiBold) else it }
                        val tint = x.color("color", c) ?: if (x.tag == "th") c.mut else color
                        Column((if (wide) Modifier.widthIn(min = em * (weight * .56f) + 20.dp) else Modifier.weight(weight.toFloat())).fillMaxHeight().padding(horizontal = 8.dp, vertical = 5.dp)) { Nodes(x.children, cell, tint, TextAlign.Start) }
                        if (!grid && k < r.lastIndex) Box(Modifier.fillMaxHeight().widthIn(min = 1.dp, max = 1.dp).background(c.line))
                    }
                }
                if (i == 0 || grid && i < rows.lastIndex) Hairline()
            }
        }
    }
}
private fun tableRows(x: Html.Element): List<Html.Element> = if (x.tag == "tr") listOf(x) else x.children.filterIsInstance<Html.Element>().flatMap(::tableRows)
private fun plain(n: Html): String = when (n) { is Html.Text -> n.text; is Html.Element -> if (n.tag == "br") "\n" else n.children.joinToString("", transform = ::plain) }
private fun longest(x: Html.Element) = plain(x).split('\n').maxOf { it.trim().length }

private val PERSON = Regex("<g ([^>]*data-cap=(?:\"[^\"]*\"|'[^']*')[^>]*)>")
private val MOVE = Regex("translate\\(\\s*([-\\d.]+)[ ,]+([-\\d.]+)")
private val RING = Regex("<circle[^>]*class=\"ring\"[^>]*/>")
private val BOX = Regex("viewBox=\"\\s*([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)")

/** A drawing with people to tap (`.vk-tree [data-cap]`): the person is ringed, spoken, and described below. */
@Composable
private fun ColumnScope.TapDrawing(svg: String) {
    class Spot(val x: Float, val y: Float, val caption: String, val say: String)
    val c = Dk.c; val speaker = LocalGraph.current.speaker; var on by remember(svg) { mutableStateOf<Int?>(null) }
    val plain = remember(svg) { svg.replace(RING, "") }; val box = remember(svg) { BOX.find(svg)?.groupValues?.drop(1)?.map { it.toFloat() } ?: listOf(0f, 0f, 1f, 1f) }
    val spots = remember(svg) { PERSON.findAll(svg).mapNotNull { m -> val a = Html.attributes(m.groupValues[1]); MOVE.find(a["transform"].orEmpty())?.let { Spot(it.groupValues[1].toFloat(), it.groupValues[2].toFloat(), a["data-cap"].orEmpty(), a["data-say"].orEmpty()) } }.toList() }
    BoxWithConstraints(Modifier.widthIn(max = 560.dp).fillMaxWidth().align(Alignment.CenterHorizontally).aspectRatio(box[2] / box[3])) {
        SvgImage(plain, Modifier.fillMaxWidth()); val unit = maxWidth / box[2]; val r = unit * 38f
        spots.forEachIndexed { i, p ->
            val label = Grader.plain(p.caption)
            Box(Modifier.offset(unit * (p.x - box[0]) - r, unit * (p.y - box[1]) - r).size(r * 2).clip(CircleShape).then(if (on == i) Modifier.border(3.dp, c.ac, CircleShape) else Modifier).clickable(role = Role.Button) { on = i; speaker.stop(); speaker.sentence(Grader.plain(p.say.ifEmpty { p.caption })) }.semantics { contentDescription = label })
        }
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(top = 7.dp), contentAlignment = Alignment.TopCenter) { on?.let(spots::getOrNull)?.let { MarkupText(remember(it.caption) { Markup.fmt(it.caption) }, DkType.news(18f, line = 1.45f), color = c.creamInk, align = TextAlign.Center) } }
}
