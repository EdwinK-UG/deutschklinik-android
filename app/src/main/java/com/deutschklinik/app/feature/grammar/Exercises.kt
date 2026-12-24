package com.deutschklinik.app.feature.grammar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.net.arr
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.net.long
import com.deutschklinik.app.net.obj
import com.deutschklinik.app.net.text
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.ui.AskSheet
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalReducedMotion
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.JsText
import com.deutschklinik.core.grammar.Answer
import com.deutschklinik.core.grammar.ExType
import com.deutschklinik.core.grammar.Exercise
import com.deutschklinik.core.grammar.ExerciseSession
import com.deutschklinik.core.grammar.ExerciseSession.Outcome
import com.deutschklinik.core.grammar.Grader
import com.deutschklinik.core.grammar.Item
import com.deutschklinik.core.grammar.Markup
import com.deutschklinik.core.grammar.Seg
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random

private val SENTENCE get() = DkType.news(19.2f, line = 1.6f)
private val ANSWER_KEYS = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next, hintLocales = LocaleList("de-DE"))

/** One exercise: `exHTML()` with "Prüfen", "Lösung zeigen" and "Neu". [label]: "Übung 3" or "Extra 1". */
@Composable
fun ExerciseCard(o: OpenChapter, x: Exercise, label: String, modifier: Modifier = Modifier) {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c; val u = LocalLessonWords.current; val scope = rememberCoroutineScope()
    val s = o.session(x); val store = g.grammar
    fun put(n: ExerciseSession) { o.sessions[x.id] = n; store.note(o.n, "ue-${x.id}") }
    val answer = { i: Int, a: Answer -> put(o.session(x).answer(i, a)) }
    var bursts by remember { mutableIntStateOf(0) }; var full by remember { mutableStateOf(false) }
    val free = remember { mutableStateMapOf<Int, List<Pair<Char, String>>>() }; var freeText by remember { mutableStateOf<String?>(null) }; var asking by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    val graded = x.kind != ExType.free

    Column(modifier.fillMaxWidth().clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).padding(horizontal = 16.dp, vertical = 17.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label.uppercase(), Modifier.clip(CircleShape).background(c.acSoft).padding(horizontal = 9.dp, vertical = 4.dp), color = c.ac, style = DkType.inter(11.2f, FontWeight.Bold, 1.3f, .08.em))
            Text(Grader.unmark(x.title), Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(19.2f, line = 1.25f)); ExerciseBadge(o.n, x)
        }
        if (x.instr.isNotEmpty()) MarkupText(remember(x.instr) { Markup.rich(x.instr.replace("<", "&lt;")) }, DkType.sub, Modifier.padding(top = 7.dp, bottom = 12.dp), c.mut)
        if (!x.see.isNullOrEmpty()) FlowRow(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(u("Zuerst ansehen:"), color = c.mut, style = DkType.inter(14f))
            for (l in x.see!!) DkButton({ app.open(Route.Chapter(l.n)) }, small = true, icon = "book-open", text = store.catalog?.chapters?.get(l.n)?.let { "${u("Kapitel")} ${it.displayNo} · ${it.title}" } ?: l.label)
        }
        if (x.kind == ExType.cases) CaseLegend(listOf('n' to "1× Nominativ", 'd' to "2× Dativ", 'a' to "3× Akkusativ"), Modifier.padding(bottom = 10.dp))
        x.bank?.let { Bank(it, x.bankDone) }
        x.before?.let { LessonBlock(it, Modifier.padding(bottom = 13.dp)) }
        Frame(x) { Items(x, s, answer, free) }

        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 13.dp)); com.deutschklinik.app.ui.Hairline(); androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Box {
                DkButton({
                    if (!graded) { if (s.answers.all { (it as? Answer.Text)?.value.isNullOrBlank() }) app.showToast(u("Schreib zuerst einen Satz.")) else if (x.noLT) scope.launch { freeText = freeCheck(g, o, x, s, u, free) } else asking = true }
                    else {
                        val r = s.check(store.pass)
                        if (r.outcome == Outcome.Nothing) app.showToast(u("Bearbeite zuerst die Aufgaben."))
                        else { put(r); if (r.outcome == Outcome.Counted) { store.record(o.n, r); if (r.result!!.passed) { full = r.result!!.score == r.result!!.total; bursts++ } } }
                    }
                }, kind = BtnKind.Primary, icon = "check", busy = busy, text = u("Prüfen"))
                if (bursts > 0 && !LocalReducedMotion.current) Burst(bursts, full, Modifier.align(Alignment.TopCenter))
            }
            if (graded) DkButton({ put(s.show()) }, enabled = s.canShow, icon = "eye", text = u("Lösung zeigen"))
            DkButton({ scope.launch { store.reset(o, x) }; free.clear(); freeText = null }, icon = "rotate-ccw", text = u("Neu"))
        }
        val r = s.result; val pass = Math.round(store.pass * 100).toInt()
        val text = when {
            freeText != null -> freeText
            s.outcome == Outcome.Shown -> u("Lösung angezeigt. Mit „Neu“ kannst du es noch einmal versuchen.")
            r == null -> null
            s.outcome == Outcome.NotCounted -> u("%1 von %2 richtig – zählt nicht, weil die Lösung angezeigt wurde.", r.score, r.total)
            r.passed -> u("%1 von %2 richtig (%3 %) – bestanden!", r.score, r.total, r.percent)
            else -> u("%1 von %2 richtig (%3 %) – noch nicht bestanden (ab %4 %)", r.score, r.total, r.percent, pass)
        }
        val sight = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        LaunchedEffect(text) { if (text != null) sight.bringIntoView() }        // the result may lie below the screen's edge
        if (text != null) Text(text, Modifier.padding(top = 7.dp).bringIntoViewRequester(sight).semantics { liveRegion = LiveRegionMode.Polite }, color = if (s.outcome != Outcome.Counted) c.fg else if (r!!.passed) c.ok else c.warn, style = DkType.inter(14.4f, FontWeight.SemiBold))
    }
    if (asking) AskSheet(
        tr("Check your sentences?", "Sätze prüfen lassen?"), tr("Send the sentences in this exercise to LanguageTool for a grammar check? Avoid personal information.", "Die Sätze dieser Übung zur Grammatikprüfung an LanguageTool senden? Bitte keine persönlichen Angaben verwenden."),
        tr("Send", "Senden"), tr("Cancel", "Abbrechen"), onNo = { asking = false }, onYes = { asking = false; busy = true; scope.launch { freeText = freeCheck(g, o, x, s, u, free); busy = false } },
    )
}

@Composable
private fun ExerciseBadge(n: Int, x: Exercise) {
    val c = Dk.c; val u = LocalLessonWords.current; val store = LocalGraph.current.grammar; store.tick
    if (!x.isGraded) { Pill(u("ohne Note"), c.line2, c.mut); return }
    val b = store.results.best(n, x.id) ?: return
    if (store.passed(b)) Pill(u("bestanden · %1 %", b.percent), lerp(c.card, c.ok, .15f), c.ok, "circle-check") else Pill(u("bestes Ergebnis %1 %", b.percent), lerp(c.card, c.warn, .15f), c.warn)
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, icon: String? = null) = Row(Modifier.clip(CircleShape).background(bg).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    if (icon != null) LucideIcon(icon, size = 13.dp, tint = fg); Text(text, color = fg, style = DkType.inter(12.2f, FontWeight.Bold, 1.3f))
}

@Composable
private fun Bank(words: List<String>, firstDone: Boolean) {
    val c = Dk.c; val shape = RoundedCornerShape(9.dp)
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 13.dp).clip(shape).background(c.cream).border(2.dp, c.creamLine, shape).padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        words.forEachIndexed { i, w ->
            val done = firstDone && i == 0
            Text(buildAnnotatedString { append(w); if (i < words.size - 1) { val a = length; append(" ·"); addStyle(SpanStyle(color = c.faint, textDecoration = TextDecoration.None), a, length) } }, Modifier.alpha(if (done) .6f else 1f), color = c.creamInk, style = DkType.inter(14.4f, FontWeight.SemiBold, 1.4f).copy(textDecoration = if (done) TextDecoration.LineThrough else null))
        }
    }
}

@Composable
private fun Frame(x: Exercise, content: @Composable () -> Unit) {
    val c = Dk.c; if (x.frame == null) { content(); return }
    val form = x.frame == "form"; val mail = x.frame == "mail"; val shape = RoundedCornerShape(if (form) 8.dp else 14.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(if (x.frame == "card") c.cream else c.card).border(if (form) 2.dp else 1.dp, if (x.frame == "card") c.creamLine else c.line, shape)) {
        if (form || mail) Row(Modifier.fillMaxWidth().background(if (form) c.primary else c.panel).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ink = if (form) c.onPrimary else c.mut; val title = x.subject ?: if (form) "Formular" else "Neue Nachricht"
            LucideIcon(if (form) "clipboard-list" else "mail", size = 16.dp, tint = ink); Text(if (form) title.uppercase() else title, color = ink, style = DkType.inter(13.6f, if (form) FontWeight.Bold else FontWeight.Normal))
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) { content() }
    }
}

@Composable
private fun Items(x: Exercise, s: ExerciseSession, answer: (Int, Answer) -> Unit, free: Map<Int, List<Pair<Char, String>>>) {
    val c = Dk.c
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (LocalWide.current && (x.cols || x.grid)) (if (x.grid) (maxWidth / 190.dp).toInt().coerceIn(1, 4) else 2) else 1
        val room = maxWidth / columns - (if (x.flow) 6 else 44).dp
        Column(Modifier.fillMaxWidth()) {
            if (x.kind == ExType.match) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(DkShapeMd).background(c.cream).border(1.dp, c.creamLine, DkShapeMd).padding(horizontal = 13.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                s.options.forEachIndexed { k, r -> Text(buildAnnotatedString { append(Grader.LETTERS[k] + ") "); addStyle(SpanStyle(color = c.ac, fontWeight = FontWeight.Bold), 0, length); append(r) }, color = c.fg, style = DkType.inter(15.2f, line = 1.45f)) }
            }
            if (x.flow && s.items.all { it is Item.Fill && it.scene == null && it.pic == null }) { FillText(s, s.items.indices.toList(), room, answer, numbered = true); return@Column }
            s.items.indices.chunked(columns).forEachIndexed { r, row ->
                if (r > 0) Box(Modifier.fillMaxWidth().padding(vertical = 1.dp).drawBehind { drawLine(c.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))) })
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { for (i in row) ItemRow(x, s, i, room, answer, free[i], Modifier.weight(1f)); repeat(columns - row.size) { Box(Modifier.weight(1f)) } }
            }
        }
    }
}

@Composable
private fun ItemRow(x: Exercise, s: ExerciseSession, i: Int, room: Dp, answer: (Int, Answer) -> Unit, notes: List<Pair<Char, String>>?, modifier: Modifier) {
    val c = Dk.c; val u = LocalLessonWords.current; val item = s.items[i]; val res = s.result?.items?.getOrNull(i)?.takeIf { i in s.marked }
    val bad = res?.ok == false && !s.shown; val shake = remember { Animatable(0f) }; val reduced = LocalReducedMotion.current
    LaunchedEffect(res) { if (bad && !reduced) shake.animateTo(0f, keyframes { durationMillis = 300; -4f at 75; 4f at 225; 0f at 300 }) }
    val state = when (res?.ok) { true -> tr("right", "richtig"); false -> tr("not right yet", "noch nicht richtig"); null -> "" }
    Row(modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 3.dp).size(26.dp).clip(CircleShape).background(when (res?.ok) { true -> c.ok; false -> c.bad; null -> c.line2 }).semantics { if (state.isNotEmpty()) stateDescription = state }, contentAlignment = Alignment.Center) {
            Text("${i + 1}", color = if (res == null) c.mut else Color.White, style = DkType.inter(12f, FontWeight.Bold, 1f))
        }
        Column(Modifier.weight(1f).offset { androidx.compose.ui.unit.IntOffset(shake.value.dp.roundToPx(), 0) }) {
            item.scene?.let { SvgImage(it, Modifier.fillMaxWidth().widthIn(max = 416.dp).padding(bottom = 10.dp).clip(DkShapeMd).border(1.dp, c.line, DkShapeMd)) }
            (item as? Item.Fill)?.pic?.let { ItemPicture(it) }; (item as? Item.Choice)?.pic?.let { ItemPicture(it) }
            when (item) {
                is Item.Fill -> FillText(s, listOf(i), room, answer)
                is Item.Choice -> ChoiceItem(s, i, item, answer)
                is Item.Cases -> CasesItem(s, i, item, answer)
                is Item.Type -> TypeItem(s, i, item, answer)
                is Item.Order -> OrderItem(s, i, item, answer)
                is Item.Match -> MatchItem(s, i, item, answer)
                is Item.Select -> SelectItem(s, i, item, answer)
                is Item.Free -> FreeItem(s, i, item, answer, notes)
            }
            val sol = when { s.shown && !(s.result?.items?.getOrNull(i)?.ok == true && i in s.marked) -> u("Richtig: "); res?.ok == true && res.ci -> u("Richtig – aber achte auf Groß- und Kleinschreibung: "); else -> null }
            if (sol != null) Text(sol + Grader.solution(item, s.options), Modifier.padding(top = 4.dp), color = c.ok, style = DkType.inter(13.6f, line = 1.45f))
        }
    }
}

@Composable
private fun ItemPicture(svg: String) = SvgImage(svg, Modifier.widthIn(max = 96.dp).padding(bottom = 6.dp))

private fun ExerciseSession.texts(i: Int): List<String> = (answers.getOrNull(i) as? Answer.Texts)?.values.orEmpty()
private fun ExerciseSession.seed(i: Int) = Random(System.identityHashCode(items) * 31 + i)

/** Sentences with gaps: one text with the fields inside it, so it wraps like the printed sentence. */
@Composable
private fun FillText(s: ExerciseSession, which: List<Int>, room: Dp, answer: (Int, Answer) -> Unit, numbered: Boolean = false) {
    val c = Dk.c; val density = androidx.compose.ui.platform.LocalDensity.current; val em = with(density) { SENTENCE.fontSize.toDp() }; val inline = HashMap<String, InlineTextContent>(); val measure = rememberTextMeasurer(); val leadStyle = DkType.inter(12.8f, FontWeight.SemiBold, 1.3f)
    val text = buildAnnotatedString {
        for (i in which) {
            val item = s.items[i] as Item.Fill
            item.lead?.let {
                val size = measure.measure(it, leadStyle, maxLines = 1); val w = with(density) { size.size.width.toDp() } + 17.dp; val h = with(density) { size.size.height.toDp() } + 5.dp
                appendInlineContent("lead$i", it); append(" ")
                inline["lead$i"] = InlineTextContent(Placeholder((minOf(w, room) / em).em, (h / em).em, PlaceholderVerticalAlign.TextCenter)) { t -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)).background(c.line2), contentAlignment = Alignment.Center) { Text(t, color = c.mut, style = leadStyle, maxLines = 1) } }
            }
            for (seg in item.segs) when (seg) {
                is Seg.Text -> append(seg.text)
                is Seg.Gap -> {
                    val id = "$i.${seg.index}"; val width = minOf(em * (maxOf(4, seg.ok.maxOf { it.length }) * .62f + 1.3f), room)
                    appendInlineContent(id, "…")
                    inline[id] = InlineTextContent(Placeholder((width / em).em, 1.95.em, PlaceholderVerticalAlign.TextCenter)) { Gap(s, i, seg, answer) }
                    if (numbered) { val a = length; append("\u00A0(${i + 1})"); addStyle(SpanStyle(color = c.mut, fontFamily = DkType.small.fontFamily, fontSize = .6.em, baselineShift = androidx.compose.ui.text.style.BaselineShift(.4f)), a, length) }
                }
                else -> {}
            }
            if (numbered) append(" ")
        }
    }
    Text(text, color = c.fg, style = SENTENCE.copy(lineHeight = 2.05.em), inlineContent = inline)
}

@Composable
private fun Gap(s: ExerciseSession, i: Int, g: Seg.Gap, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; val v = s.texts(i).getOrElse(g.index) { "" }; val right = s.result?.items?.getOrNull(i)?.gapRight?.getOrNull(g.index)?.takeIf { i in s.marked }
    val solved = s.shown && right != true; val ok = right == true || solved; val focus = remember { MutableInteractionSource() }; val focused by focus.collectIsFocusedAsState()
    val line = if (ok) c.ok else if (right == false) c.bad else c.ac
    val name = tr("Answer ${i + 1}, gap ${g.index + 1}", "Antwort ${i + 1}, Lücke ${g.index + 1}"); val state = if (right == null) "" else if (right) tr("right", "richtig") else tr("not right yet", "noch nicht richtig")
    BasicTextField(
        v, { t -> answer(i, Answer.Texts(s.texts(i).toMutableList().also { it[g.index] = t })) }, Modifier.fillMaxSize().padding(horizontal = 2.dp).semantics { contentDescription = name; if (state.isNotEmpty()) stateDescription = state },
        readOnly = s.shown, singleLine = true, textStyle = SENTENCE.copy(color = if (ok) c.ok else if (right == false) c.bad else c.fg, fontWeight = if (ok) FontWeight.Medium else FontWeight.Normal, textAlign = TextAlign.Center, lineHeight = 1.2.em),
        keyboardOptions = ANSWER_KEYS, cursorBrush = SolidColor(c.ac), interactionSource = focus,
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize().padding(vertical = 2.dp).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(if (ok) lerp(c.card, c.ok, .14f) else if (right == false) lerp(c.card, c.bad, .12f) else if (focused) lerp(c.card, c.ac, .22f) else c.acSoft)
                .drawBehind { val h = 2.dp.toPx(); drawRect(line, Offset(0f, size.height - h), Size(size.width, h)) }.padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                if (v.isEmpty() && g.hint != null) Text("${g.hint} …", color = c.faint, style = SENTENCE.copy(lineHeight = 1.2.em)); inner()
            }
        },
    )
}

/** Words of a text piece for [SentenceFlow]: what is glued to its neighbours and what starts a new line. */
private fun pieces(t: String, glued: Boolean): List<Pair<String, Join>> {
    val out = ArrayList<Pair<String, Join>>(); var join = if (glued) Join.Glued else Join.Space; val word = StringBuilder()
    fun end() { if (word.isNotEmpty()) { out.add(word.toString() to join); word.clear(); join = Join.Space } }
    var first = true
    for (ch in t) { if (ch == '\n') { end(); join = Join.Line } else if (JsText.isSpace(ch) && ch != '\u00A0') { end(); if (join == Join.Glued) join = Join.Space } else word.append(ch); first = false }
    end(); return out
}

@Composable
private fun Sentence(segs: List<Seg>, special: @Composable SentenceScope.(Seg, Join) -> Unit) {
    val c = Dk.c
    SentenceFlow(Modifier.fillMaxWidth(), lineGap = 5.dp) {
        var glued = true                       // the piece before ended without a space
        for (seg in segs) {
            if (seg is Seg.Text) {
                for ((w, j) in pieces(seg.text, glued)) Text(w, Modifier.join(j), color = c.fg, style = SENTENCE)
                glued = seg.text.lastOrNull()?.let { !JsText.isSpace(it) } ?: glued
            } else { special(seg, if (glued) Join.Glued else Join.Space); glued = true }
        }
    }
}

@Composable
private fun ChoiceItem(s: ExerciseSession, i: Int, item: Item.Choice, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; val shape = RoundedCornerShape(9.dp)
    val shuffled = remember(s.items) { val r = s.seed(i); item.picks.map { it.options.shuffled(r) } }
    Sentence(item.segs) { seg, join ->
        val p = seg as? Seg.Pick ?: return@Sentence; val now = s.texts(i).getOrElse(p.index) { "" }; val before = (s.own.getOrNull(i) as? Answer.Texts)?.values?.getOrNull(p.index)
        shuffled[p.index].forEachIndexed { k, o ->
            val on = !s.shown && now == o; val right = s.shown && o == p.right; val wrong = s.shown && !right && before == o
            Text(
                o, Modifier.join(if (k == 0) join else Join.Space).clip(shape).background(if (on) c.primary else if (right) c.ok else if (wrong) lerp(c.card, c.bad, .14f) else c.panel)
                    .border(1.5.dp, if (on) c.primary else if (right) c.ok else if (wrong) c.bad else c.line, shape)
                    .clickable(enabled = !s.shown, role = Role.RadioButton) { answer(i, Answer.Texts(s.texts(i).toMutableList().also { it[p.index] = if (on) "" else o })) }
                    .semantics { selected = on || right }.padding(horizontal = 10.dp, vertical = 6.dp),
                color = if (on) c.onPrimary else if (right) (if (c.dark) c.bg else Color.White) else if (wrong) c.bad else c.fg, style = DkType.news(17f, line = 1.35f).copy(textDecoration = if (wrong) TextDecoration.LineThrough else null),
            )
        }
    }
}

/** Tap a phrase to go through Nominativ, Dativ, Akkusativ. */
@Composable
private fun CasesItem(s: ExerciseSession, i: Int, item: Item.Cases, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; val measure = rememberTextMeasurer(4); val shape = RoundedCornerShape(8.dp)
    Sentence(item.segs) { seg, join ->
        val t = seg as? Seg.Tag ?: return@Sentence; val now = s.texts(i).getOrElse(t.index) { "" }; val k = now.firstOrNull(); val name = Grader.caseNames[now].orEmpty(); val ink = c.case(k)
        Text(
            t.text, Modifier.join(join).padding(top = 17.dp)
                .drawBehind { if (ink != null) { val l = measure.measure(name.uppercase(), DkType.inter(9.5f, FontWeight.Bold, 1.2f)); drawText(l, ink, Offset((size.width - l.size.width) / 2, -l.size.height - 1.dp.toPx())) } }
                .clip(shape).background(c.caseSoft(k) ?: Color.Transparent).then(if (ink != null) Modifier.border(1.5.dp, ink, shape) else Modifier.dashed(c.faint, 8.dp))
                .clickable(enabled = !s.shown, role = Role.Button) { val seq = listOf("", "n", "d", "a"); answer(i, Answer.Texts(s.texts(i).toMutableList().also { it[t.index] = seq[(seq.indexOf(now) + 1) % 4] })) }
                .semantics { stateDescription = name.ifEmpty { "–" } }.padding(horizontal = 8.dp, vertical = 4.dp),
            color = ink ?: c.fg, style = SENTENCE.copy(lineHeight = 1.4.em),
        )
    }
}

@Composable
private fun AnswerField(value: String, on: (String) -> Unit, name: String, modifier: Modifier = Modifier, lines: Int = 1, enabled: Boolean = true, placeholder: String = "") {
    val c = Dk.c; val i = remember { MutableInteractionSource() }; val focused by i.collectIsFocusedAsState(); val shape = RoundedCornerShape(10.dp)
    BasicTextField(value, on, modifier.semantics { contentDescription = name }, readOnly = !enabled, singleLine = lines == 1, minLines = lines, textStyle = DkType.news(18f, line = 1.45f).copy(color = c.fg), cursorBrush = SolidColor(c.ac), interactionSource = i,
        keyboardOptions = if (lines == 1) ANSWER_KEYS else KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false, hintLocales = LocaleList("de-DE")),
        decorationBox = { inner -> Box(Modifier.heightIn(min = 46.dp).clip(shape).background(c.panel).border(if (focused) 2.dp else 1.5.dp, if (focused) c.ac else c.line, shape).padding(horizontal = 11.dp, vertical = 8.dp), contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart) { if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.faint, style = DkType.news(18f, line = 1.45f)); inner() } })
}

@Composable
private fun TypeItem(s: ExerciseSession, i: Int, item: Item.Type, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; val u = LocalLessonWords.current; val v = (s.answers[i] as? Answer.Text)?.value.orEmpty()
    if (item.q.isNotEmpty()) Text(remember(item.q, c) { buildAnnotatedString { var last = 0; for (m in Regex("\\[([^\\]]*)\\]").findAll(item.q)) { append(item.q.substring(last, m.range.first)); val a = length; append(m.groupValues[1]); addStyle(SpanStyle(color = c.ac, background = c.acSoft), a, length); last = m.range.last + 1 }; append(item.q.substring(last)) } }, Modifier.padding(bottom = 6.dp), color = c.mut, style = DkType.news(17f, line = 1.45f))
    if (item.pre.isNotEmpty()) Text(item.pre, Modifier.padding(bottom = 3.dp), color = c.fg, style = DkType.news(18f, line = 1.45f))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        AnswerField(v, { answer(i, Answer.Text(it)) }, u("Antwort %1", i + 1), Modifier.weight(1f), if (item.long) item.rows.coerceIn(2, 10) else 1, !s.shown)
        if (item.end.isNotEmpty()) Text(item.end, color = c.fg, style = DkType.news(19f))
    }
}

@Composable
private fun OrderItem(s: ExerciseSession, i: Int, item: Item.Order, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; val all = remember(s.items) { Grader.shuffledTiles(item, s.seed(i)) }; val placed = (s.answers[i] as? Answer.Placed)?.tiles.orEmpty()
    val pool = remember(all, placed) { all.toMutableList().also { p -> placed.forEach { p.remove(it) } } }
    fun set(t: List<String>) = answer(i, Answer.Placed(t, item.tiles.size - t.size))
    @Composable fun tile(t: String, on: Boolean, tap: () -> Unit) {
        val shape = RoundedCornerShape(10.dp)
        Box(Modifier.heightIn(min = 46.dp).clip(shape).clickable(enabled = !s.shown, role = Role.Button, onClickLabel = if (on) tr("Take back", "Zurücklegen") else tr("Add to the sentence", "In den Satz legen"), onClick = tap), contentAlignment = Alignment.Center) {
            Text(t, Modifier.clip(shape).background(if (on) c.acSoft else c.panel).border(1.5.dp, if (on) lerp(c.line, c.ac, .4f) else c.line, shape).padding(horizontal = 11.dp, vertical = 5.dp), color = c.fg, style = DkType.news(17.5f, line = 1.35f))
        }
    }
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 50.dp).drawBehind { drawRect(c.line, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) }.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (placed.isEmpty()) Text(LocalLessonWords.current("Tippe die Teile unten an …"), Modifier.padding(vertical = 12.dp), color = c.faint, style = DkType.inter(14.4f))
        placed.forEachIndexed { k, t -> tile(t, true) { set(placed.toMutableList().also { it.removeAt(k) }) } }
        if (pool.isEmpty()) Text(item.end, color = c.fg, style = DkType.news(19.2f))
    }
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (t in pool) tile(t, false) { set(placed + t) } }
}

@Composable
private fun MatchItem(s: ExerciseSession, i: Int, item: Item.Match, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; var open by remember { mutableStateOf(false) }; val now = (s.answers[i] as? Answer.Letter)?.index; val res = s.result?.items?.getOrNull(i)?.ok?.takeIf { i in s.marked }; val left = item.left
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(item.left, Modifier.weight(1f), color = c.fg, style = DkType.news(19.2f, weight = FontWeight.Medium, line = 1.4f))
        Box {
            Row(Modifier.heightIn(min = 48.dp).clip(DkShapeMd).background(c.card).border(1.dp, if (res == true) c.ok else if (res == false) c.bad else c.line, DkShapeMd).clickable(enabled = !s.shown, role = Role.DropdownList) { open = true }
                .semantics { contentDescription = left; stateDescription = now?.let { s.options.getOrNull(it) } ?: "–" }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(now?.let { "${Grader.LETTERS[it]})" } ?: "–", color = c.fg, style = DkType.body); LucideIcon("chevron-down", size = 16.dp, tint = c.mut)
            }
            DropdownMenu(open, { open = false }, containerColor = c.card) {
                DropdownMenuItem({ Text("–", color = c.fg, style = DkType.body) }, { open = false; answer(i, Answer.Letter(null)) })
                s.options.forEachIndexed { k, r -> DropdownMenuItem({ Text("${Grader.LETTERS[k]}) $r", color = c.fg, style = if (k == now) DkType.bodySemi else DkType.body) }, { open = false; answer(i, Answer.Letter(k)) }) }
            }
        }
    }
}

@Composable
private fun SelectItem(s: ExerciseSession, i: Int, item: Item.Select, answer: (Int, Answer) -> Unit) {
    val c = Dk.c; val now = (s.answers[i] as? Answer.Picks)?.indices.orEmpty()
    Text(item.q, Modifier.padding(bottom = 9.dp), color = c.fg, style = DkType.news(19.2f, line = 1.45f))
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        item.options.forEachIndexed { k, o ->
            val on = k in now
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(DkShapeMd).background(if (on) c.acSoft else c.card).border(1.dp, if (on) c.ac else c.line, DkShapeMd).clickable(enabled = !s.shown, role = Role.Checkbox) { answer(i, Answer.Picks(if (on) now - k else now + k)) }
                .semantics { selected = on }.padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(19.dp).clip(RoundedCornerShape(5.dp)).background(if (on) c.primary else c.card).border(1.5.dp, if (on) c.primary else c.faint, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) { if (on) LucideIcon("check", size = 14.dp, tint = c.onPrimary) }
                Text(o, Modifier.weight(1f), color = c.fg, style = DkType.news(17.5f, line = 1.4f))
            }
        }
    }
}

@Composable
private fun FreeItem(s: ExerciseSession, i: Int, item: Item.Free, answer: (Int, Answer) -> Unit, notes: List<Pair<Char, String>>?) {
    val c = Dk.c; val u = LocalLessonWords.current
    Text(item.q, Modifier.padding(bottom = 6.dp), color = c.mut, style = DkType.news(17f))
    AnswerField((s.answers[i] as? Answer.Text)?.value.orEmpty(), { answer(i, Answer.Text(it)) }, u("Antwort %1", i + 1), Modifier.fillMaxWidth(), 2, placeholder = item.placeholder)
    if (notes != null) Column(Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) { for ((k, t) in notes) Text(t, color = when (k) { 'e' -> c.bad; 'h' -> c.warn; else -> c.ok }, style = DkType.inter(13.8f, line = 1.45f)) }
}

/** `freeCheck()`: rules of the chapter plus LanguageTool, only after the learner agreed. Never graded. */
private suspend fun freeCheck(g: com.deutschklinik.app.AppGraph, o: OpenChapter, x: Exercise, s: ExerciseSession, u: LessonWords, out: MutableMap<Int, List<Pair<Char, String>>>): String {
    var good = 0; var done = 0; out.clear()
    s.answers.forEachIndexed { i, a ->
        val t = JsText.trim((a as? Answer.Text)?.value.orEmpty()); if (t.isEmpty()) return@forEachIndexed
        done++
        val notes = ArrayList(g.grammar.freeNotes(o.n, x.id, t, u.lang).map { (kind, note) -> (kind.firstOrNull() ?: 'h') to note })
        if (!x.noLT) attempt {
            val r = g.http.send(okhttp3.Request.Builder().url("https://api.languagetool.org/v2/check").post(okhttp3.FormBody.Builder().add("text", t).add("language", "de-DE").build()).build())
            for (m in (com.deutschklinik.app.net.AppJson.parseToJsonElement(r.text) as JsonObject).arr("matches").orEmpty().filterIsInstance<JsonObject>()) {
                val at = m.long("offset")!!.toInt(); val bad = t.substring(at.coerceIn(0, t.length), (at + m.long("length")!!.toInt()).coerceIn(0, t.length))
                val better = m.arr("replacements").orEmpty().filterIsInstance<JsonObject>().mapNotNull { it.text("value") }.take(2).joinToString(" oder ") { "„$it“" }; val cat = m.obj("rule")?.obj("category")?.text("id").orEmpty()
                notes.add((if (Regex("TYPOS|CASING").containsMatchIn(cat)) 'h' else 'e') to "„$bad“: ${m.text("shortMessage")?.ifEmpty { null } ?: m.text("message").orEmpty()}${if (better.isNotEmpty()) " Besser: $better." else ""}")
            }
        }.onFailure { notes.add('h' to u("Die automatische Rechtschreibprüfung ist gerade nicht erreichbar.")) }
        if (notes.none { it.first == 'e' }) good++
        out[i] = notes.ifEmpty { listOf('k' to u("Keine Fehler gefunden. Gut gemacht! (Die Prüfung findet nicht jeden Fehler.)")) }
    }
    return u("%1 von %2 Sätzen ohne erkannte Fehler.", good, done)
}

/** The little stars after a passed exercise. */
@Composable
private fun Burst(id: Int, big: Boolean, modifier: Modifier) {
    val c = Dk.c; val t = remember(id) { Animatable(0f) }; val bits = remember(id) { List(if (big) 14 else 7) { Triple(Random.nextFloat() * 160 - 80, -40 - Random.nextFloat() * 90, Random.nextFloat() * 360) } }
    LaunchedEffect(id) { t.animateTo(1f, tween(1000, easing = LinearOutSlowInEasing)) }
    if (t.value < 1f) Box(modifier.size(1.dp)) { bits.forEachIndexed { i, (x, y, r) -> Text("✦★•✿"[i % 4].toString(), Modifier.graphicsLayer { translationX = x.dp.toPx() * t.value; translationY = y.dp.toPx() * t.value; rotationZ = r * t.value; alpha = 1 - t.value; clip = false }, color = listOf(c.nom, c.dat, c.akk)[i % 3], style = TextStyle(fontSize = DkType.cardTitle.fontSize), softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Visible) } }
}
