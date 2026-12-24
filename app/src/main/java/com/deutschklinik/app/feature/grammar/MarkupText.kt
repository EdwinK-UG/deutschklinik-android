package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.deutschklinik.app.ui.DarkDkColors
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkColors
import com.deutschklinik.app.ui.LightDkColors
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.grammar.Span

/** What a tap on a word or on a link in lesson text does. */
class LessonTaps(val word: (String, Rect) -> Unit = { _, _ -> }, val link: (String) -> Unit = {})
val LocalLessonTaps = compositionLocalOf { LessonTaps() }

fun DkColors.case(k: Char?): Color? = when (k) { 'n' -> nom; 'd' -> dat; 'a' -> akk; 'e' -> ac; else -> null }
fun DkColors.caseSoft(k: Char?): Color? = when (k) { 'n' -> nomSoft; 'd' -> datSoft; 'a' -> akkSoft; 'e' -> acSoft; else -> null }

/**
 * Lesson text with its coloured case marks (`.cs`). Words are found from the tapped position, so a long example costs one
 * text, not one element per word. [inverse]: on the dark "Merksatz" box marks have no background.
 */
@Composable
fun MarkupText(spans: List<Span>, style: TextStyle, modifier: Modifier = Modifier, color: Color = Dk.c.fg, align: TextAlign? = null, inverse: Boolean = false) {
    val c = Dk.c; val taps by rememberUpdatedState(LocalLessonTaps.current)
    // on the box in the opposite colour the case colours of the other theme can be read
    val ink = if (inverse) (if (c.dark) LightDkColors else DarkDkColors) else c
    val marks = remember(spans) { ArrayList<Triple<Char, Int, Int>>() }
    val text = remember(spans, c, color) {
        marks.clear()
        buildAnnotatedString {
            // the room beside the letters of a marked part (its CSS padding): a narrow space that never breaks the line
            fun room(m: Char) { if (m == 'e') return; val at = length; append('\u202F'); addStyle(SpanStyle(fontSize = if (m in "vt") 1.15.em else .7.em), at, length) }
            spans.forEachIndexed { i, s ->
                val m = s.mark?.takeIf { s.text.isNotEmpty() }
                if (m != null && spans.getOrNull(i - 1)?.mark != m) { marks.add(Triple(m, length, 0)); room(m) }
                val from = length; append(s.text)
                if (m != null) addStyle(SpanStyle(color = if (m == 'v') (if (inverse) c.fg else c.bg) else if (m == 't') color else if (m == 'e') c.ac else ink.case(m)!!, fontWeight = FontWeight.SemiBold), from, length)
                if (s.bold) addStyle(SpanStyle(fontWeight = FontWeight.Bold), from, length)
                if (s.italic) addStyle(SpanStyle(fontStyle = FontStyle.Italic), from, length)
                if (s.strike) addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), from, length)
                s.word?.let { addStringAnnotation("w", it, from, length) }
                s.href?.let { addStyle(SpanStyle(color = c.ac, textDecoration = TextDecoration.Underline), from, length); addStringAnnotation("a", it, from, length) }
                if (m != null && spans.getOrNull(i + 1)?.mark != m) { room(m); marks[marks.lastIndex] = marks.last().copy(third = length) }
            }
        }
    }
    val words = remember(spans) { spans.mapNotNull { it.word }.distinct().take(12) }; val links = remember(spans) { spans.mapNotNull { it.href }.distinct() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val where = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val lookUp = tr("Look up", "Nachschlagen"); val openLink = tr("Open link", "Link öffnen")
    val active = words.isNotEmpty() || links.isNotEmpty()
    Text(
        text,
        modifier
            .then(if (!active) Modifier else Modifier.onGloballyPositioned { where[0] = it }
                .semantics {
                    customActions = words.map { w -> CustomAccessibilityAction("$lookUp: $w") { taps.word(w, where[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero); true } } +
                        links.map { l -> CustomAccessibilityAction(openLink) { taps.link(l); true } }
                }
                .pointerInput(text) {
                    detectTapGestures { p ->
                        val l = layout ?: return@detectTapGestures; val i = l.getOffsetForPosition(p)
                        // the position rounds to the nearest gap between letters: look at both neighbours
                        val hit = listOf(i, i - 1).firstOrNull { it in 0 until text.length && l.getBoundingBox(it).inflate(6.dp.toPx()).contains(p) } ?: return@detectTapGestures
                        text.getStringAnnotations("a", hit, hit + 1).firstOrNull()?.let { taps.link(it.item); return@detectTapGestures }
                        text.getStringAnnotations("w", hit, hit + 1).firstOrNull()?.let { w ->
                            val box = l.getPathForRange(w.start, w.end).getBounds(); val o = where[0]?.takeIf { it.isAttached }?.boundsInWindow()?.topLeft ?: Offset.Zero
                            taps.word(w.item, box.translate(o))
                        }
                    }
                })
            .then(if (marks.isEmpty()) Modifier else Modifier.drawBehind {
                val l = layout ?: return@drawBehind
                for ((k, from, to) in marks) {
                    if (to > l.layoutInput.text.length) continue
                    val pad = style.fontSize.toPx() * (if (k == 'e') .05f else .02f); val r = CornerRadius(style.fontSize.toPx() * .3f)
                    val first = l.getLineForOffset(from); val last = l.getLineForOffset(to - 1)
                    for (line in first..last) {
                        val a = maxOf(from, l.getLineStart(line)); val b = minOf(to, l.getLineEnd(line, true)); if (a >= b) continue
                        val x0 = l.getBoundingBox(a).left - pad; val x1 = l.getBoundingBox(b - 1).right + pad
                        // the box follows the letters, not the taller line
                        val base = l.getLineBaseline(line); val top = base - style.fontSize.toPx() * .92f; val h = style.fontSize.toPx() * 1.22f
                        val at = Offset(x0, top); val size = Size(x1 - x0, h)
                        when (k) {
                            'v' -> drawRoundRect(if (inverse) c.bg else c.fg, at, size, r)
                            't' -> drawRoundRect(color, at + Offset(1.dp.toPx(), 0f), Size(size.width - 2.dp.toPx(), size.height), r, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                            else -> {
                                if (!inverse || k == 'e') drawRoundRect(c.caseSoft(k)!!, at, size, r)
                                drawRect((if (k == 'e') c else ink).case(k)!!, Offset(x0, top + h - 2.dp.toPx()), Size(x1 - x0, 2.dp.toPx()))
                            }
                        }
                    }
                }
            }),
        color = color, style = style, textAlign = align, onTextLayout = { layout = it },
    )
}
