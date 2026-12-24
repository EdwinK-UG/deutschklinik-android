package com.deutschklinik.app.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import com.deutschklinik.core.dictionary.Run
import com.deutschklinik.core.dictionary.RunStyle

/** Dictionary text with the site's styles (`.def …`, `index.html:99-182`). `#/w/…` links open words in the app. */
@Composable
fun RunsText(runs: List<Run>, style: TextStyle, modifier: Modifier = Modifier, color: Color = Dk.c.fg, grammar: Color = Dk.c.mut, onWord: (String) -> Unit = {}) {
    val c = Dk.c
    val text = remember(runs, color, c, onWord) { annotate(runs, color, grammar, c, onWord) }
    Text(text, modifier, color = color, style = style)
}

private fun annotate(runs: List<Run>, color: Color, grammar: Color, c: DkColors, onWord: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    for (r in runs) when (r.style) {
        RunStyle.Plain -> append(r.text)
        RunStyle.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(r.text) }
        RunStyle.Grammar -> withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = grammar)) { append(r.text) }
        RunStyle.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(r.text) }
        RunStyle.Small -> withStyle(SpanStyle(fontFamily = Inter, fontSize = .76.em, letterSpacing = .04.em, color = c.mut)) { append(r.text) }
        RunStyle.Muted -> withStyle(SpanStyle(color = c.mut)) { append(r.text) }
        RunStyle.Badge -> withStyle(SpanStyle(fontFamily = Inter, fontSize = .74.em, fontWeight = FontWeight.Bold, color = c.ac)) { append(r.text) }
        RunStyle.Link, RunStyle.Source -> {
            val span = if (r.style == RunStyle.Source) SpanStyle(fontFamily = Inter, fontSize = .7.em, fontStyle = FontStyle.Normal, color = c.mut)
            else SpanStyle(color = c.ac, textDecoration = TextDecoration.Underline)
            val s = TextLinkStyles(span, pressedStyle = SpanStyle(background = c.acSoft))
            when {
                r.href.startsWith("#/w/") -> withLink(LinkAnnotation.Clickable("word", s) { onWord(android.net.Uri.decode(r.href.removePrefix("#/w/"))) }) { append(r.text) }
                r.href.isNotEmpty() -> withLink(LinkAnnotation.Url(r.href, s)) { append(r.text) }
                else -> withStyle(span) { append(r.text) }
            }
        }
    }
}

/** A headword with its syllable dots in grey (`sylHTML()`). */
@Composable
fun Syllables(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val c = Dk.c
    Text(buildAnnotatedString {
        text.split('·').forEachIndexed { i, part ->
            if (i > 0) withStyle(SpanStyle(color = c.faint, fontWeight = FontWeight.Normal)) { append('·') }
            append(part)
        }
    }, modifier, color = c.fg, style = style)
}
