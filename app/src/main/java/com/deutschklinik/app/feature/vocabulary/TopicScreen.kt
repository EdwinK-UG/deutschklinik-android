package com.deutschklinik.app.feature.vocabulary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.grammar.BackLink
import com.deutschklinik.app.feature.grammar.CardGrid
import com.deutschklinik.app.feature.grammar.ChapterProgress
import com.deutschklinik.app.feature.grammar.ExerciseCard
import com.deutschklinik.app.feature.grammar.HtmlContent
import com.deutschklinik.app.feature.grammar.LessonBlock
import com.deutschklinik.app.feature.grammar.LessonPicture
import com.deutschklinik.app.feature.grammar.LessonTaps
import com.deutschklinik.app.feature.grammar.LessonWords
import com.deutschklinik.app.feature.grammar.LocalLessonTaps
import com.deutschklinik.app.feature.grammar.LocalLessonWords
import com.deutschklinik.app.feature.grammar.MarkupText
import com.deutschklinik.app.feature.grammar.OpenChapter
import com.deutschklinik.app.feature.grammar.Piece
import com.deutschklinik.app.feature.grammar.PieceList
import com.deutschklinik.app.feature.grammar.PillButton
import com.deutschklinik.app.feature.grammar.PlayBox
import com.deutschklinik.app.feature.grammar.SayButton
import com.deutschklinik.app.feature.grammar.SectionHead
import com.deutschklinik.app.feature.grammar.SpeakCard
import com.deutschklinik.app.feature.grammar.SyncNotice
import com.deutschklinik.app.feature.grammar.TappedWord
import com.deutschklinik.app.feature.grammar.WordPopup
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Chip
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkSheet
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.SiteFooter
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.grammar.Grader
import com.deutschklinik.core.grammar.Markup
import com.deutschklinik.core.vocabulary.Topic
import com.deutschklinik.core.vocabulary.TopicWord
import com.deutschklinik.core.vocabulary.WordSection
import kotlinx.coroutines.launch

/** What the learner is doing with a topic's words; kept while the page is open. */
class TopicState(val topic: Topic) {
    var cards by mutableStateOf(false)
    var group by mutableStateOf("")
    var selecting by mutableStateOf(false)
    var picked by mutableStateOf(emptySet<String>())
    var open by mutableStateOf<String?>(null)
    val shown: List<TopicWord> get() = topic.words.filter { group.isEmpty() || it.g == group }
}

/** A vocabulary topic A1–B1 (`renderVocab()`). The lesson speaks German to the learner, as on the website. */
@Composable
fun TopicPage(o: OpenChapter, s: TopicState, part: String?) {
    val app = LocalApp.current; val topic = s.topic
    val u = remember { LessonWords(null, "de") }
    var tapped by remember { mutableStateOf<TappedWord?>(null) }; var target by rememberSaveable { mutableStateOf(part) }
    fun jump(key: String) { val x = topic.exercises.firstOrNull { "ue-${it.id}" == key }; o.closed.remove(if (x == null) key else if (x.isMore) "grs-m" else "grs-u"); target = key }
    LaunchedEffect(Unit) { target?.let(::jump) }
    val taps = remember(o) { LessonTaps({ w, at -> tapped = TappedWord(w, at) }, { l -> Regex("^#/[gv]/(\\d+)(?:/(.+))?$").find(l)?.let { app.open(Route.Chapter(it.groupValues[1].toInt(), it.groupValues[2].ifEmpty { null })) } }) }
    CompositionLocalProvider(LocalLessonWords provides u, LocalLessonTaps provides taps) {
        PieceList(pieces(o, s, u, ::jump), target) { target = null }
        tapped?.let { WordPopup(it, emptyMap()) { tapped = null } }
        s.open?.let { WordSheet(s, it) }
    }
}

@Composable
private fun pieces(o: OpenChapter, s: TopicState, u: LessonWords, jump: (String) -> Unit): List<Piece> {
    val t = s.topic; val g = LocalGraph.current; val main = t.exercises.filter { !it.isMore }; val more = t.exercises.filter { it.isMore }
    val sections = listOf(Triple("grs-l", "Wortliste", "list"), Triple("grs-t", "Tipps", "lightbulb"), Triple("grs-u", "Übungen", "pencil"), Triple("grs-m", "Mehr üben", "plus"), Triple("grs-s", "Sprechen", "mic"))
        .filter { (k) -> when (k) { "grs-t" -> t.tips.isNotEmpty(); "grs-m" -> more.isNotEmpty(); "grs-s" -> t.dialogs.isNotEmpty() || t.speak != null; else -> true } }
    val known = g.vocabulary.known(t.n)
    return buildList {
        fun p(key: String, sticky: Boolean = false, content: @Composable () -> Unit) { add(Piece(key, sticky, content)) }
        p("top") { Column { BackLink(true); SyncNotice() } }
        p("hero") { TopicHero(t, u) }
        p("toc", sticky = true) {
            val all = sections.all { o.closed[it.first] == true }
            Column {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((k, name, icon) in sections) PillButton(name, icon, { jump(k) })
                    PillButton(if (all) "Alles aufklappen" else "Alles zuklappen", if (all) "chevrons-up-down" else "chevrons-down-up", { for (x in sections) if (all) o.closed.remove(x.first) else o.closed[x.first] = true }, dashed = true)
                }
                Hairline()
            }
        }
        sections.forEachIndexed { i, (key, name) ->
            p(key) { SectionHead(i + 1, name, o.closed[key] == true, if (key == "grs-l") "${t.words.size} Wörter" else null) { if (o.closed[key] == true) o.closed.remove(key) else o.closed[key] = true } }
            if (o.closed[key] == true) return@forEachIndexed
            when (key) {
                "grs-l" -> {
                    p("lhead") { ListHead(s) }
                    if (s.cards) {
                        p("groups") { ChipRow(Modifier.padding(bottom = 8.dp)) { Chip("Alle", s.group.isEmpty(), { s.group = "" }); for (x in t.groups) Chip(x, s.group == x, { s.group = x }) } }
                        val columns = if (LocalWide.current) 4 else 2
                        s.shown.chunked(columns).forEachIndexed { k, row -> p("w$k") { CardGrid(row, columns, 8.dp, Modifier.padding(bottom = 8.dp)) { w, m -> PictureCard(s, w, m) } } }
                    } else t.wordlist.forEachIndexed { k, sec -> p("l$k") { WordRows(s, sec, known, k == 0, k == t.wordlist.lastIndex) } }
                    t.info?.takeIf { it.isNotBlank() }?.let { info -> p("info") { Labelled("Info", Dk.c.das, Dk.c.card) { HtmlContent(info, DkType.inter(14.7f, line = 1.5f)) } } }
                    p("marks") { MarkBar(s, known) }
                }
                "grs-t" -> t.tips.forEachIndexed { k, tip -> p("t$k") { Labelled("Tipp", Dk.c.der, Color.Transparent) { MarkupText(remember(tip.text) { Markup.rich(tip.text) }, DkType.inter(16f, line = 1.55f)); tip.note?.let { Text(Grader.unmark(it), Modifier.padding(top = 9.dp, bottom = 5.dp).rotate(-1f).shadow(2.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)).background(Dk.c.card).border(1.dp, Dk.c.line, RoundedCornerShape(6.dp)).padding(horizontal = 13.dp, vertical = 7.dp), color = Dk.c.fg, style = DkType.news(16.8f, italic = true)) } } } }
                "grs-u" -> {
                    p("pass") { Text("Bestanden ab ${Math.round(g.grammar.pass * 100)} % richtigen Antworten. Die Lösung können Sie nach dem ersten Prüfen ansehen.", Modifier.padding(bottom = 12.dp), color = Dk.c.mut, style = DkType.sub) }
                    main.forEachIndexed { k, x -> p("ue-${x.id}") { ExerciseCard(o, x, "Übung ${k + 1}", Modifier.padding(bottom = 15.dp)) } }
                }
                "grs-m" -> {
                    p("play") { Box(Modifier.padding(bottom = 14.dp)) { PlayBox("Die Wörter auch im Spiel üben:", "Allein spielen", "Live mit Gruppe", t.n) } }
                    more.forEachIndexed { k, x -> p("ue-${x.id}") { ExerciseCard(o, x, "Extra ${k + 1}", Modifier.padding(bottom = 15.dp)) } }
                }
                "grs-s" -> {
                    t.dialogs.forEachIndexed { k, b -> p("d$k") { LessonBlock(b, Modifier.padding(bottom = 14.dp)) } }
                    t.speak?.takeIf { it.items.isNotEmpty() }?.let { sp ->
                        p("sintro") { Text(Grader.unmark(sp.intro), Modifier.padding(bottom = 13.dp), color = Dk.c.mut, style = DkType.sub) }
                        p("speak") { CardGrid(sp.items.indices.toList(), if (LocalWide.current) 2 else 1, 11.dp) { k, m -> SpeakCard(o, sp, k, u, m) } }
                    }
                }
            }
        }
        p("source") { Sources() }
        p("footer") { SiteFooter() }
    }
}

@Composable
private fun TopicHero(t: Topic, u: LessonWords) {
    val c = Dk.c; val app = LocalApp.current; val wide = LocalWide.current
    @Composable fun words(m: Modifier) = Column(m) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Eyebrow("Wortschatz ${t.level} · Thema ${t.topicNo}", Modifier.weight(1f, fill = false), c.mut); LevelBadge(t.level) }
        Text(t.title, Modifier.padding(top = 3.dp, bottom = 5.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(if (wide) 36f else 28.8f, FontWeight.Medium, 1.12f, -.035f))
        if (t.kicker.isNotEmpty()) Text(Grader.unmark(t.kicker), Modifier.padding(bottom = 10.dp), color = c.mut, style = DkType.news(21f, italic = true, line = 1.35f))
        MarkupText(remember(t.intro) { Markup.rich(t.intro) }, DkType.inter(16f, line = 1.55f), Modifier.padding(bottom = 14.dp))
        ChapterProgress(t.n, u)
        DkButton({ app.practice(t.n, false) }, Modifier.padding(top = 10.dp), small = true, icon = "gamepad-2", text = "Im Spiel üben")
    }
    @Composable fun picture(m: Modifier) = Column(m.clip(RoundedCornerShape(22.dp)).background(c.cream).border(1.dp, c.creamLine, RoundedCornerShape(22.dp))) {
        t.heroSVG?.let { SvgImage(it, Modifier.fillMaxWidth()) }
        if (t.hero.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            MarkupText(remember(t.hero) { Markup.fmt(t.hero) }, DkType.news(20.8f, line = 1.4f), Modifier.weight(1f, fill = false), align = TextAlign.Center); SayButton(t.hero)
        }
    }
    if (wide) Row(Modifier.padding(top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) { words(Modifier.weight(1f)); picture(Modifier.weight(1.05f)) }
    else Column(Modifier.padding(top = 6.dp, bottom = 14.dp)) { picture(Modifier.fillMaxWidth()); Spacer(Modifier.height(18.dp)); words(Modifier.fillMaxWidth()) }
}

/** List or picture cards, and choosing words for flashcards. */
@Composable
private fun ListHead(s: TopicState) {
    val c = Dk.c; val g = LocalGraph.current; val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column {
        Text("Tippen Sie auf ein Wort: Übersetzung, Formen, Aussprache und Beispielsätze. Mit dem Häkchen markieren Sie Wörter, die Sie schon kennen.", color = c.mut, style = DkType.sub)
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(CircleShape).background(c.card).border(1.dp, c.line, CircleShape).padding(3.dp)) {
                for ((cards, icon, text) in listOf(Triple(false, "list", "Liste"), Triple(true, "image", "Bildkarten"))) {
                    val on = s.cards == cards
                    Row(Modifier.heightIn(min = 42.dp).clip(CircleShape).background(if (on) c.fg else Color.Transparent).toggleable(on, role = Role.RadioButton) { s.cards = cards }.padding(horizontal = 13.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        LucideIcon(icon, size = 15.dp, tint = if (on) c.bg else c.mut); Text(text, color = if (on) c.bg else c.mut, style = DkType.smallSemi)
                    }
                }
            }
            if (!s.selecting) DkButton({ s.selecting = true }, small = true, icon = "square-check", text = "Wörter für Lernkarten auswählen")
        }
        if (s.selecting) FlowRow(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(DkShapeMd).background(c.acSoft).padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text("${s.picked.size} " + (if (s.picked.size == 1) "Wort" else "Wörter") + " ausgewählt", color = c.fg, style = DkType.smallSemi)
            DkButton({ s.picked = s.picked + (if (s.cards) s.shown else s.topic.words).map { it.w } }, small = true, text = "Alle")
            DkButton({ s.picked = emptySet() }, small = true, text = "Keine")
            DkButton({ val w = s.picked.toList(); s.picked = emptySet(); s.selecting = false; scope.launch { g.vocabulary.toCards(s.topic, w, "Auswahl") } }, enabled = s.picked.isNotEmpty(), kind = BtnKind.Primary, small = true, icon = "layers", text = "Als Lernkarten")
            DkButton({ s.selecting = false; s.picked = emptySet() }, small = true, text = "Fertig")
        }
    }
}

private fun TopicState.tap(w: TopicWord) { if (selecting) picked = if (w.w in picked) picked - w.w else picked + w.w else open = w.w }

/** "der Tisch, -e" with the article in its colour. */
@Composable
private fun wordText(w: TopicWord, plural: Boolean) = buildAnnotatedString {
    val c = Dk.c
    if (!w.ar.isNullOrEmpty()) { withStyle(SpanStyle(color = c.article(w.tone), fontWeight = FontWeight.SemiBold)) { append(w.ar) }; append(" ") }
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(w.shown) }
    if (plural && w.plural.isNotEmpty()) withStyle(SpanStyle(color = c.mut, fontSize = DkType.small.fontSize)) { append(", " + w.plural) }
}

@Composable
private fun WordRows(s: TopicState, sec: WordSection, known: Set<String>, first: Boolean, last: Boolean) {
    val c = Dk.c; val wide = LocalWide.current; val large = LocalDensity.current.fontScale > 1.3f
    com.deutschklinik.app.feature.grammar.Slice(first, last, c.card, c.line, 8.dp) {
        Column(Modifier.fillMaxWidth().padding(top = if (first) 13.dp else 6.dp, bottom = if (last) 12.dp else 4.dp)) {
            Text(Grader.unmark(sec.heading), Modifier.padding(start = 8.dp, bottom = 3.dp).semantics { heading() }, color = c.ac, style = DkType.fraunces(18.4f, line = 1.3f))
            val rows = remember(sec, s.topic) { sec.rows.map { r -> r.mapNotNull(s.topic::entry) }.filter { it.isNotEmpty() } }
            // The site sets single words in two columns when there is room for them.
            val lines = if (wide) buildList { var single: TopicWord? = null; for (r in rows) if (r.size > 1) { single?.let { add(listOf(it)) }; single = null; add(r) } else if (single == null) single = r[0] else { add(listOf(single!!, r[0])); single = null }; single?.let { add(listOf(it)) } } else rows
            for (r in lines) if (r.size > 1 && !large) Row { for (w in r) WordEntry(s, w, w.w in known, Modifier.weight(1f)) } else for (w in r) WordEntry(s, w, w.w in known, Modifier.fillMaxWidth())
            for (line in sec.box) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp).clip(DkShapeMd).background(c.cream).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val text = remember(line) { BOLD.replace(line, "$1") }; Text(remember(line) { bold(line) }, Modifier.weight(1f).padding(vertical = 8.dp), color = c.creamInk, style = DkType.inter(15f, line = 1.45f)); SayButton(text, small = true)
            }
        }
    }
}
private val BOLD = Regex("\\{b:([^}]*)\\}")
private fun bold(s: String) = buildAnnotatedString { var at = 0; for (m in BOLD.findAll(s)) { append(s.substring(at, m.range.first)); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }; at = m.range.last + 1 }; append(s.substring(at)) }

@Composable
private fun WordEntry(s: TopicState, w: TopicWord, known: Boolean, modifier: Modifier) {
    val c = Dk.c; val g = LocalGraph.current; val on = w.w in s.picked
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(9.dp)).background(if (on) c.acSoft else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
        val label = "${w.w}: " + if (s.selecting) "auswählen" else "kenne ich"
        Box(Modifier.size(width = 38.dp, height = 48.dp).toggleable(if (s.selecting) on else known, role = Role.Checkbox) { if (s.selecting) s.tap(w) else g.vocabulary.mark(s.topic.n, w.w, it) }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            val lit = if (s.selecting) on else known; val color = if (s.selecting) c.ac else c.ok
            Box(Modifier.size(22.dp).clip(if (s.selecting) RoundedCornerShape(6.dp) else CircleShape).background(if (lit) color else c.card).border(1.5.dp, if (lit) color else c.line, if (s.selecting) RoundedCornerShape(6.dp) else CircleShape), contentAlignment = Alignment.Center) { if (lit) LucideIcon("check", size = 13.dp, tint = Color.White) }
        }
        Text(wordText(w, true), Modifier.weight(1f).clickable(role = Role.Button) { s.tap(w) }.heightIn(min = 48.dp).wrapContentHeight().padding(end = 6.dp, top = 9.dp, bottom = 9.dp), color = if (known && !s.selecting) c.mut else c.fg, style = DkType.inter(15.7f, line = 1.4f))
    }
}

@Composable
private fun PictureCard(s: TopicState, w: TopicWord, modifier: Modifier) {
    val c = Dk.c; val on = w.w in s.picked; val shape = RoundedCornerShape(16.dp); val bar = c.article(w.tone)
    Column(
        modifier.clip(shape).background(c.card).border(if (on) 2.dp else 1.dp, if (on) c.ac else c.line, shape).clickable(role = Role.Button) { s.tap(w) }
            .drawBehind { val x = 9.dp.toPx(); drawRoundRect(bar, Offset(x, -3.dp.toPx()), Size(size.width - 2 * x, 6.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())) }.padding(9.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(11.dp)).background(c.cream)) { w.picSVG?.let { LessonPicture(it, Modifier.fillMaxWidth()) }; if (on) Box(Modifier.padding(6.dp).size(24.dp).clip(CircleShape).background(c.ac), contentAlignment = Alignment.Center) { LucideIcon("check", size = 14.dp, tint = Color.White) } }
        Text(wordText(w, false), Modifier.padding(top = 6.dp), color = c.fg, style = DkType.fraunces(16f, line = 1.25f))
        if (w.line.isNotEmpty()) Text(w.line, color = c.mut, style = DkType.inter(12.2f, line = 1.4f))
        Text(w.en.take(2).joinToString(", "), color = c.fg.copy(alpha = .8f), style = DkType.inter(13.1f, line = 1.4f).copy(fontStyle = FontStyle.Italic))
    }
}

/** A line in a colour with its label below the start, and the text under it (`.vk-tip`, `.vk-info`). */
@Composable
private fun Labelled(label: String, color: Color, fill: Color, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).background(fill)) {
    Box(Modifier.fillMaxWidth().height(2.dp).background(color))
    val tag = if (Dk.c.dark) androidx.compose.ui.graphics.lerp(color, Color.Black, .5f) else androidx.compose.ui.graphics.lerp(color, Color.Black, .12f)
    Text(label.uppercase(), Modifier.background(tag).padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White, style = DkType.inter(10.9f, FontWeight.ExtraBold, 1.3f))
    Column(Modifier.fillMaxWidth().padding(horizontal = if (fill == Color.Transparent) 2.dp else 12.dp, vertical = 8.dp)) { content() }
}

@Composable
private fun MarkBar(s: TopicState, known: Set<String>) {
    val c = Dk.c; val g = LocalGraph.current; val scope = androidx.compose.runtime.rememberCoroutineScope(); val t = s.topic; val n = t.words.count { it.w in known }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).padding(15.dp)) {
        Text("Welche Wörter kennen Sie? Markieren Sie.", color = c.fg, style = DkType.bodySemi)
        Text("Lernen Sie die unbekannten Wörter mit Lernkarten.", Modifier.padding(top = 2.dp, bottom = 8.dp), color = c.mut, style = DkType.sub)
        Text(buildAnnotatedString { withStyle(SpanStyle(color = c.fg, fontWeight = FontWeight.Bold)) { append("$n") }; append(" von ${t.words.size} Wörtern markiert") }, Modifier.padding(bottom = 8.dp), color = c.mut, style = DkType.small)
        DkButton({ scope.launch { g.vocabulary.toCards(t, t.words.filter { it.w !in known }.map { it.w }, "") } }, kind = BtnKind.Primary, small = true, icon = "layers", text = "${t.words.size - n} unbekannte Wörter als Lernkarten")
    }
}

/** A word with everything the topic knows about it (`vocabSheet()`). */
@Composable
private fun WordSheet(s: TopicState, open: String) = DkSheet({ s.open = null }) {
    val c = Dk.c; val g = LocalGraph.current; val app = LocalApp.current; val uri = LocalUriHandler.current
    val list = s.shown; val k = list.indexOfFirst { it.w == open }.coerceAtLeast(0); val x = list.getOrNull(k) ?: s.topic.byWord[open] ?: return@DkSheet
    LaunchedEffect(x.w) { g.speaker.stop() }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        x.picSVG?.let { Box(Modifier.width(106.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(13.dp)).background(c.cream)) { LessonPicture(it, Modifier.fillMaxWidth()) } }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(buildAnnotatedString {
                    val tone = x.tone?.let(c::article) ?: c.fg
                    if (!x.ar.isNullOrEmpty()) { withStyle(SpanStyle(color = tone, fontSize = DkType.body.fontSize, fontWeight = FontWeight.Bold)) { append(x.ar) }; append(" ") }
                    withStyle(SpanStyle(color = tone)) { append(x.shown) }
                }, Modifier.weight(1f, fill = false).semantics { heading() }, color = c.fg, style = DkType.fraunces(26f, line = 1.18f))
                IconBtn(if (g.speaker.playing == x.label) "audio-lines" else "volume-2", "Aussprache anhören", { g.speaker.recording(x.audioURL, x.label) }, tint = c.ac)
            }
            Text(listOfNotNull(x.kind.ifEmpty { null }, x.ipa).joinToString(" · "), color = c.mut, style = DkType.inter(12.8f))
            val forms = when {
                x.ps == "n" -> when { x.pf -> "nur Plural"; x.sg -> "meist nur Singular"; x.pl.isNullOrEmpty() -> ""; else -> "die ${x.pl} (Plural)" }
                x.ps == "adj" && !x.comp.isNullOrEmpty() -> "${x.w} · ${x.comp} · ${x.sup.orEmpty()}"
                else -> ""
            }
            if (forms.isNotEmpty()) Text(forms, Modifier.padding(top = 3.dp), color = c.fg, style = DkType.inter(14f))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 11.dp).clip(RoundedCornerShape(13.dp)).background(c.acSoft).padding(horizontal = 13.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("EN", Modifier.padding(top = 3.dp), color = c.ac, style = DkType.inter(10.9f, FontWeight.ExtraBold, 1.3f))
        Text(buildAnnotatedString { x.en.forEachIndexed { i, e -> if (i == 0) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(e) } else append("  ·  $e") } }, color = c.fg, style = DkType.inter(16.3f, line = 1.4f))
    }
    if (x.ps == "v" && x.pres != null) FlowRow(Modifier.padding(bottom = 11.dp), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            TopicWord.PERSONS.forEachIndexed { i, who -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(who, Modifier.widthIn(min = 74.dp), color = c.mut, style = DkType.inter(14.4f)); Text(x.pres!!.getOrElse(i) { "" } + if (x.refl) " " + TopicWord.REFLEXIVE[i] else "", color = c.fg, style = DkType.inter(14.4f, FontWeight.Bold)) } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            for ((name, form) in listOf("Präteritum" to "er/sie ${x.prt.orEmpty()}", "Perfekt" to "er/sie ${if (x.aux == "sein") "ist" else "hat"}${if (x.refl) " sich" else ""} ${x.pp.orEmpty()}")) Column { Text(name.uppercase(), color = c.mut, style = DkType.inter(11.2f, FontWeight.SemiBold, 1.3f)); Text(form, color = c.fg, style = DkType.inter(14.4f)) }
        }
    }
    x.note?.let { Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(13.dp)).background(c.cream).border(1.dp, c.creamLine, RoundedCornerShape(13.dp)).padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { LucideIcon("lightbulb", Modifier.padding(top = 2.dp), size = 15.dp, tint = c.nom); Text(it, color = c.creamInk, style = DkType.inter(14.4f, line = 1.45f)) } }
    if (x.examples.isNotEmpty()) {
        Text("Beispiele".uppercase(), Modifier.padding(top = 5.dp, bottom = 6.dp), color = c.mut, style = DkType.eyebrow)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).border(1.dp, c.line, RoundedCornerShape(13.dp))) {
            x.examples.forEachIndexed { i, e ->
                if (i > 0) Hairline()
                val de = e.getOrElse(0) { "" }
                Row(Modifier.padding(start = 12.dp, end = 2.dp, top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(buildAnnotatedString { for ((t, on) in x.mark(de)) if (on) withStyle(SpanStyle(color = c.ac, fontWeight = FontWeight.Bold)) { append(t) } else append(t) }, Modifier.weight(1f), color = c.fg, style = DkType.news(17f, line = 1.45f))
                    SayButton(de, small = true)
                }
                Text(buildAnnotatedString {
                    append(e.getOrElse(1) { "" })
                    e.getOrNull(2)?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) }?.let { id -> append("  "); withLink(LinkAnnotation.Url("https://tatoeba.org/de/sentences/show/$id", TextLinkStyles(SpanStyle(color = c.mut, fontSize = DkType.inter(12f).fontSize, textDecoration = TextDecoration.Underline)))) { append("Tatoeba") } }
                }, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 9.dp), color = c.mut, style = DkType.inter(14f, line = 1.45f))
            }
        }
    }
    if (list.size > 1) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val before = list[(k - 1 + list.size) % list.size]; val after = list[(k + 1) % list.size]
        DkButton({ s.open = before.w }, Modifier.weight(1f), small = true, icon = "arrow-left", text = before.w); DkButton({ s.open = after.w }, Modifier.weight(1f), small = true, trailingIcon = "arrow-right", text = after.w)
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DkButton({ s.open = null; g.scope.launch { app.open(Route.Word(g.vocabulary.inDictionary(x.w) ?: x.w), Tab.Words) } }, small = true, icon = "book-open", text = "Großes Wörterbuch")
        DkButton({ s.open = null }, kind = BtnKind.Primary, small = true, text = "Fertig")
    }
    if (!x.audioFile.isNullOrEmpty()) Text(buildAnnotatedString {
        val link = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
        append("Aussprache: "); withLink(LinkAnnotation.Url("https://commons.wikimedia.org/wiki/File:" + android.net.Uri.encode(x.audioFile), link)) { append(x.audioFile) }
        append(" (Wikimedia Commons) · Formen: "); withLink(LinkAnnotation.Url("https://de.wiktionary.org/wiki/" + android.net.Uri.encode(x.w), link)) { append("Wiktionary") }
    }, Modifier.padding(top = 6.dp), color = c.mut, style = DkType.inter(11.6f, line = 1.5f))
}

@Composable
private fun Sources() = Text(buildAnnotatedString {
    val link = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)); fun to(url: String, name: String) = withLink(LinkAnnotation.Url(url, link)) { append(name) }
    append("Übersetzungen und Formen nach "); to("https://de.wiktionary.org", "Wiktionary"); append(" (CC BY-SA), Beispielsätze von "); to("https://tatoeba.org", "Tatoeba"); append(" (CC BY 2.0 FR), Aussprache von ")
    to("https://commons.wikimedia.org", "Wikimedia Commons"); append(". Bilder, Wortliste, Tipps und Übungen: Wörterbuch.")
}, Modifier.padding(top = 26.dp, bottom = 6.dp), color = Dk.c.mut, style = DkType.inter(12f, line = 1.55f))
