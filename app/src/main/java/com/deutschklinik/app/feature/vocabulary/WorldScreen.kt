package com.deutschklinik.app.feature.vocabulary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.grammar.CardGrid
import com.deutschklinik.app.feature.grammar.OpenChapter
import com.deutschklinik.app.feature.grammar.Piece
import com.deutschklinik.app.feature.grammar.PieceList
import com.deutschklinik.app.feature.grammar.SyncNotice
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.Disclose
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkCheck
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkSelect
import com.deutschklinik.app.ui.DkSheet
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.RetryBox
import com.deutschklinik.app.ui.SiteFooter
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.app.ui.TextLink
import com.deutschklinik.core.JsText
import com.deutschklinik.core.grammar.Attempt
import com.deutschklinik.core.vocabulary.Topic
import com.deutschklinik.core.vocabulary.WorldExample
import com.deutschklinik.core.vocabulary.WorldQuestion
import com.deutschklinik.core.vocabulary.WorldRound
import com.deutschklinik.core.vocabulary.WorldSource
import com.deutschklinik.core.vocabulary.WorldWord
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** One go at a round: only a finished round counts, and looking at the answer earns nothing. */
class WorldPlay(val round: WorldRound) {
    var questions by mutableStateOf<List<WorldQuestion>?>(null); var failed by mutableStateOf(false)
    var index by mutableIntStateOf(0)
    var given by mutableStateOf(""); var checked by mutableStateOf(false); var skipped by mutableStateOf(false)
    val answers = ArrayList<Triple<String, String, Boolean>>()
    var recorded = false
    val finished: Boolean get() = questions?.let { index >= it.size } == true
}

/** What is chosen on a C1 page (`C1_VOCAB.mount()`). */
class WorldState(val topic: Topic) {
    val words = topic.c1Words; val byId = words.associateBy { it.id }; val rounds = topic.c1Rounds
    val groups = words.flatMap { w -> w.groups.ifEmpty { listOf(w.group) } }.distinct()
    private val search = words.associate { it.id to WorldQuestion.norm(it.label + " " + it.en.joinToString(" ") + " " + it.note.orEmpty()) }
    var picked by mutableStateOf(emptySet<String>()); var game by mutableStateOf(emptySet<String>())
    var group by mutableStateOf(""); var query by mutableStateOf(""); var page by mutableIntStateOf(1); var roundPage by mutableIntStateOf(1); var compact by mutableStateOf(false)
    var play by mutableStateOf<WorldPlay?>(null); var open by mutableStateOf<String?>(null)
    val found: List<WorldWord> get() { val q = WorldQuestion.norm(query); return words.filter { w -> (group.isEmpty() || group in w.groups.ifEmpty { listOf(w.group) }) && (q.isEmpty() || q in search.getValue(w.id)) } }
    fun toggle(id: String) { picked = if (id in picked) picked - id else picked + id }
    fun toggleGame(id: String) { game = if (id in game) game - id else game + id }
    companion object { const val PAGE = 24 }
}

@Composable
private fun Overline(text: String, modifier: Modifier = Modifier) = Text(text.uppercase(), modifier, color = Dk.c.mut, style = DkType.inter(10.6f, FontWeight.Bold, 1.5f).copy(letterSpacing = DkType.eyebrow.letterSpacing))

/** `.vw-button`: round and quiet, or blue. */
@Composable
private fun WorldButton(text: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, icon: String? = null, trailing: String? = null, onClick: () -> Unit) {
    val c = Dk.c; val ink = if (primary) c.onPrimary else c.fg
    Row(
        modifier.alpha(if (enabled) 1f else .45f).heightIn(min = 48.dp).clip(CircleShape).background(if (primary) c.primary else c.card).border(1.dp, if (primary) c.primary else c.line, CircleShape).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) { icon?.let { LucideIcon(it, size = 16.dp, tint = ink) }; Text(text, Modifier.weight(1f, fill = false), color = ink, style = DkType.inter(12.8f, line = 1.3f), textAlign = TextAlign.Center); trailing?.let { LucideIcon(it, size = 16.dp, tint = ink) } }
}
@Composable
private fun Underlined(text: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.CenterStart) { Text(text, color = Dk.c.fg, style = DkType.inter(12.8f).copy(textDecoration = TextDecoration.Underline)) }

/** The drawing of a word, made when it comes into view. */
@Composable
fun WorldArt(key: String, modifier: Modifier = Modifier, make: suspend () -> String?) {
    val g = LocalGraph.current; var svg by remember(key) { mutableStateOf(g.vocabulary.drawn(key)) }
    LaunchedEffect(key) { if (svg == null) svg = g.vocabulary.draw(key, make) }
    Box(modifier.aspectRatio(10f / 7f)) { svg?.let { SvgImage(it, Modifier.fillMaxSize(), keepAspect = false) } }
}

@Composable
private fun WordArt(s: WorldState, id: String, hide: Boolean, modifier: Modifier) { val g = LocalGraph.current; WorldArt("${s.topic.n}/$id/$hide", modifier) { g.grammar.worldArt(s.topic.n, id, hide) } }

/** A C1 "Wortwelt" (`grammatik/vocabulary.js`): discover words, choose them, and recall them in small rounds. */
@Composable
fun WorldPage(o: OpenChapter, s: WorldState, part: String?) {
    val g = LocalGraph.current; val app = LocalApp.current
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    fun start(r: WorldRound) { s.open = null; s.play = WorldPlay(r); g.grammar.note(o.n, "ue-${r.id}") }
    LaunchedEffect(Unit) { if (part?.startsWith("ue-") == true && s.play == null) s.rounds.firstOrNull { "ue-${it.id}" == part }?.let(::start) }
    val play = s.play
    if (play != null) { BackHandler { s.play = null }; Round(o, s, play, ::start); return }
    Box(Modifier.fillMaxSize()) {
        PieceList(homePieces(o, s, { target = it }, ::start), target) { target = null }
        if (s.picked.isNotEmpty() || s.game.isNotEmpty()) Tray(s, Modifier.align(Alignment.BottomCenter)) { ids -> app.practiceWords(o.n, ids) }
    }
    s.open?.let { id -> s.byId[id]?.let { WordSheet(s, it) } }
}

@Composable
private fun homePieces(o: OpenChapter, s: WorldState, jump: (String) -> Unit, start: (WorldRound) -> Unit): List<Piece> {
    val g = LocalGraph.current; val c = Dk.c; g.grammar.tick; val t = s.topic; val wide = LocalWide.current
    fun best(r: WorldRound): Attempt? = g.grammar.results.best(o.n, r.id)
    val done = s.rounds.count { g.grammar.passed(best(it)) }; val found = s.found; val visible = found.take(s.page * WorldState.PAGE)
    return buildList {
        fun p(key: String, content: @Composable () -> Unit) { add(Piece(key, false, content)) }
        p("top") { Column { BackRow("Wortschatz", "C1 · Wortwelt ${o.n - 260}") { g.app.back() }; SyncNotice() } }
        p("hero") {
            @Composable fun words(m: Modifier) = Column(m) {
                Overline("Deutsch fürs echte Leben", Modifier.padding(bottom = 16.dp))
                Text(t.title, Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(if (wide) 50f else 37.6f, FontWeight.Medium, 1.06f, -.04f))
                Text(t.tagline, Modifier.padding(top = 18.dp), color = c.mut, style = DkType.inter(if (wide) 17f else 14.4f, line = 1.7f))
                FlowRow(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    WorldButton("Lernen starten", primary = true, trailing = "arrow-right") { (s.rounds.firstOrNull { !g.grammar.passed(best(it)) } ?: s.rounds.firstOrNull())?.let(start) }
                    Underlined("${s.words.size} Wörter entdecken") { jump("words") }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$done von ${s.rounds.size} Runden", color = c.mut, style = DkType.inter(11.5f)); Bar(done, s.rounds.size, Modifier.weight(1f))
                }
            }
            @Composable fun art(m: Modifier) = t.heroSVG?.let { SvgImage(it, m) } ?: Unit
            if (wide) Row(Modifier.padding(vertical = 26.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) { words(Modifier.weight(1.35f)); art(Modifier.weight(.8f)) }
            else Column(Modifier.padding(top = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) { art(Modifier.width(224.dp).align(Alignment.CenterHorizontally)); words(Modifier.fillMaxWidth()) }
        }
        p("words") { Column { Hairline(Modifier.padding(bottom = 26.dp)); Head("Entdecken", "Wörter, die bleiben.", "${found.size} Wörter & Wendungen") } }
        p("controls") {
            Column {
                DkField(s.query, { s.query = it; s.page = 1 }, placeholder = "Ein Wort, eine Bedeutung …", leading = { LucideIcon("search", Modifier.padding(start = 13.dp, end = 3.dp), size = 17.dp, tint = c.mut) }, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    trailing = if (s.query.isEmpty()) null else ({ IconBtn("x", "Löschen", { s.query = "" }, size = 17.dp) }))
                DkSelect(null, s.group, listOf("" to "Alle Wortgruppen") + s.groups.map { it to it }, { s.group = it; s.page = 1 }, Modifier.padding(top = 8.dp))
                FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Underlined("Ganzes Kapitel auswählen") { s.picked = s.words.mapTo(LinkedHashSet()) { it.id } }
                    if (s.group.isNotEmpty() || s.query.isNotEmpty()) Underlined("Diese Treffer auswählen") { s.picked = s.picked + found.map { it.id } }
                    Row(Modifier.clip(CircleShape).background(c.line2).padding(3.dp).selectableGroup()) {
                        for ((compact, text) in listOf(false to "Bildkarten", true to "Kompakt")) { val on = s.compact == compact
                            Box(Modifier.heightIn(min = 42.dp).clip(CircleShape).background(if (on) c.card else Color.Transparent).selectable(on, role = Role.RadioButton) { s.compact = compact }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text(text, color = if (on) c.fg else c.mut, style = DkType.inter(12f)) } }
                    }
                }
            }
        }
        if (visible.isEmpty()) p("none") { Text("Kein Treffer. Versuch ein anderes Wort oder eine englische Bedeutung.", Modifier.fillMaxWidth().padding(36.dp), color = c.mut, style = DkType.sub, textAlign = TextAlign.Center) }
        val columns = if (s.compact) (if (wide) 2 else 1) else if (wide) 4 else 2
        visible.chunked(columns).forEach { row -> p("t${row[0].id}") { CardGrid(row, columns, if (wide) 14.dp else 10.dp, Modifier.padding(bottom = if (s.compact) 8.dp else 10.dp)) { w, m -> if (s.compact) CompactTile(s, w, m) else Tile(s, w, m) } } }
        if (visible.size < found.size) p("more") { More("Weitere ${minOf(WorldState.PAGE, found.size - visible.size)} entdecken", "${visible.size} von ${found.size}") { s.page++ } }
        p("rounds") { Column(Modifier.padding(top = 26.dp)) { Hairline(Modifier.padding(bottom = 28.dp)); Head("Abrufen statt nur lesen", "Eine kleine Runde.", "$done / ${s.rounds.size} geschafft"); Text("Erkennen, im Kontext ergänzen, später wiederholen. Jede Runde wird bewertet.", Modifier.padding(bottom = 14.dp), color = c.mut, style = DkType.inter(13.6f, line = 1.7f)) } }
        val shown = s.rounds.take(s.roundPage * 6); val two = if (wide) 2 else 1
        shown.withIndex().chunked(two).forEach { row -> p("r${row[0].index}") { CardGrid(row.toList(), two, 8.dp, Modifier.padding(bottom = 8.dp)) { (i, r), m -> RoundLink(i, r, best(r), m) { start(r) } } } }
        if (shown.size < s.rounds.size) p("morer") { More("Weitere Runden", "${shown.size} von ${s.rounds.size}") { s.roundPage++ } }
        p("method") { Method(s) }
        p("sources") { Origin(s) }
        p("footer") { Column { SiteFooter(); if (s.picked.isNotEmpty() || s.game.isNotEmpty()) Spacer(Modifier.height(84.dp)) } }
    }
}

@Composable
private fun BackRow(text: String, end: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    TextLink(text, onClick, icon = "arrow-left", color = Dk.c.mut); Spacer(Modifier.weight(1f)); Text(end, color = Dk.c.mut, style = DkType.inter(12f))
}

@Composable
private fun Bar(n: Int, of: Int, modifier: Modifier = Modifier) = Box(modifier.height(3.dp).clip(CircleShape).background(Dk.c.line)) { Box(Modifier.fillMaxWidth(if (of == 0) 0f else (n / of.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(Dk.c.ac)) }

@Composable
private fun Head(over: String, title: String, count: String) = Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f)) { Overline(over, Modifier.padding(bottom = 5.dp)); Text(title, Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.fraunces(28.8f, FontWeight.Normal, 1.15f, -.03f)) }
    Text(count, Modifier.widthIn(max = 116.dp).padding(top = 2.dp), color = Dk.c.mut, style = DkType.inter(11.5f, line = 1.4f), textAlign = TextAlign.End)
}

@Composable
private fun More(text: String, count: String, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { WorldButton(text, onClick = onClick); Text(count, color = Dk.c.mut, style = DkType.inter(11.5f)) }

@Composable
private fun Pick(s: WorldState, w: WorldWord, modifier: Modifier) {
    val on = w.id in s.picked; val label = "${w.label} auswählen"
    Box(modifier.size(48.dp).toggleable(on, role = Role.Checkbox) { s.toggle(w.id) }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) { DkCheck(on) }
}

@Composable
private fun GameAdd(s: WorldState, w: WorldWord, modifier: Modifier) {
    val c = Dk.c; val on = w.id in s.game; val label = w.label + if (on) " aus Spiel entfernen" else " zum Spiel hinzufügen"
    Row(modifier.heightIn(min = 44.dp).toggleable(on, role = Role.Switch) { s.toggleGame(w.id) }.semantics { contentDescription = label }.padding(vertical = 5.dp).clip(CircleShape).background(if (on) c.mix(c.ac, 15, c.card) else Color.Transparent).padding(horizontal = 10.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        LucideIcon(if (on) "check" else "plus", size = 13.dp, tint = if (on) c.fg else c.mut); Text(if (on) "Im Spiel" else "Spiel", color = if (on) c.fg else c.mut, style = DkType.inter(11f))
    }
}

/** "die Armlehne": the article small beside the word. */
@Composable
private fun TileTitle(w: WorldWord, size: Float, modifier: Modifier = Modifier) = Text(buildAnnotatedString {
    w.article?.let { withStyle(SpanStyle(color = Dk.c.mut, fontFamily = DkType.inter(10f).fontFamily, fontSize = DkType.inter(10.4f).fontSize, letterSpacing = DkType.inter(10f).letterSpacing)) { append("$it ") } }; append(w.term)
}, modifier, color = Dk.c.fg, style = DkType.fraunces(size, FontWeight.Medium, 1.28f, -.025f))

@Composable
private fun Tile(s: WorldState, w: WorldWord, modifier: Modifier) {
    val c = Dk.c; val on = w.id in s.picked; val shape = RoundedCornerShape(17.dp)
    Box(modifier.clip(shape).background(c.card).border(if (on) 2.dp else 1.dp, if (on) c.ac else c.line2, shape).clickable(role = Role.Button, onClickLabel = "Wort entdecken") { s.open = w.id }) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 46.dp)) {
            WordArt(s, w.id, false, Modifier.fillMaxWidth())
            TileTitle(w, 18f, Modifier.padding(top = 7.dp, bottom = 4.dp))
            Text(w.en.take(2).joinToString(" · "), color = c.mut, style = DkType.inter(11.2f, line = 1.5f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Pick(s, w, Modifier.align(Alignment.TopStart)); GameAdd(s, w, Modifier.align(Alignment.BottomEnd).padding(end = 4.dp))
    }
}

@Composable
private fun CompactTile(s: WorldState, w: WorldWord, modifier: Modifier) {
    val c = Dk.c; val on = w.id in s.picked; val shape = RoundedCornerShape(14.dp)
    Row(modifier.clip(shape).background(c.card).border(if (on) 2.dp else 1.dp, if (on) c.ac else c.line2, shape).clickable(role = Role.Button, onClickLabel = "Wort entdecken") { s.open = w.id }.heightIn(min = 90.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Pick(s, w, Modifier); WordArt(s, w.id, false, Modifier.width(56.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp)) { TileTitle(w, 18.2f); Text(w.en.take(2).joinToString(" · "), Modifier.padding(top = 3.dp), color = c.mut, style = DkType.inter(11.2f, line = 1.5f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        GameAdd(s, w, Modifier)
    }
}

@Composable
private fun RoundLink(i: Int, r: WorldRound, best: Attempt?, modifier: Modifier, onClick: () -> Unit) {
    val c = Dk.c; val ok = LocalGraph.current.grammar.passed(best); val shape = RoundedCornerShape(16.dp)
    Row(modifier.clip(shape).background(c.card).border(1.dp, c.line2, shape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 75.dp).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(28.dp)) { if (ok) LucideIcon("check", size = 19.dp, tint = c.ok) else Text("${i + 1}".padStart(2, '0'), color = c.faint, style = DkType.inter(16f)) }
        Column(Modifier.weight(1f)) {
            Text(r.title, color = c.fg, style = DkType.inter(13.4f, FontWeight.Medium, 1.4f))
            Text("${r.wordIds.size} Wörter · ${if (r.mode == "context") "Im Kontext" else "Bedeutungen"}" + if (best == null) "" else " · ${JsText.percent(best.score, best.total)} %", Modifier.padding(top = 3.dp), color = c.mut, style = DkType.inter(11f))
        }
        LucideIcon("arrow-right", size = 17.dp, tint = c.mut)
    }
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.link(url: String, text: String) { withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)))) { append(text) } }

@Composable
private fun Method(s: WorldState) {
    var open by rememberSaveable { mutableStateOf(false) }; val c = Dk.c
    Column(Modifier.padding(top = 24.dp)) {
        Hairline()
        Disclose("So lernst du mit dieser Wortwelt", open, { open = !open }) {
            for ((b, t) in listOf("1. Verstehen." to "Öffne ein Wort. Verbinde Bedeutung, Merkbild und belegten Kontext.", "2. Erinnern." to "Versuche die Antwort, bevor du sie ansiehst. Ein Fehler zeigt dir, was du wiederholen kannst.", "3. Verteilen." to "Erstelle Lernkarten und komm zu den fälligen Karten zurück. Die Abstände richten sich nach deinen Antworten.", "4. Anwenden." to "Spiele mit deinen Wörtern. Sprich oder schreibe danach einen eigenen Satz."))
                Text(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.fg)) { append(b) }; append(" $t") }, Modifier.padding(bottom = 10.dp), color = c.mut, style = DkType.inter(13.2f, line = 1.7f))
            Text(buildAnnotatedString { append("Lernprinzipien: "); link("https://doi.org/10.1126/science.1152408", "Abrufübungen"); append(" und "); link("https://doi.org/10.1177/1529100612453266", "verteilte Wiederholung"); append(". Ein Bild hilft beim Verstehen; die eigene Erinnerung prüfst du ohne eingeblendete Lösung.") }, Modifier.padding(bottom = 12.dp), color = c.mut, style = DkType.inter(11.8f, line = 1.75f))
        }
    }
}

@Composable
private fun Origin(s: WorldState) {
    var open by rememberSaveable { mutableStateOf(false) }; val c = Dk.c
    Column {
        Hairline()
        Disclose("Quellen & vollständige Wortliste", open, { open = !open }) {
            Text("Alle ${s.words.size} Einträge dieses Kapitels sind hier enthalten. Grundlage: Deutsch intensiv Wortschatz C1, Klett, Kapitel ${s.topic.n - 260}. Die Wortkarten, Illustrationen und Abrufübungen wurden neu gestaltet. Beispiele sind belegte Sätze und Wortverbindungen aus Tatoeba, Wiktionary oder den jeweils verlinkten Originalquellen. Es wurden keine neuen deutschen Beispielsätze generiert. Lückentexte sind aus diesen Belegen abgeleitet; Auslassungen sind mit … markiert. Englische Belegübersetzungen ohne eigene Quellenangabe sind redaktionelle Übersetzungen.", Modifier.padding(bottom = 10.dp), color = c.mut, style = DkType.inter(11.8f, line = 1.75f))
            CardGrid(s.words, if (LocalWide.current) 3 else 2, 0.dp) { w, m -> Box(m.heightIn(min = 48.dp).clickable(role = Role.Button) { s.open = w.id }.padding(end = 8.dp), contentAlignment = Alignment.CenterStart) { Text(w.label, color = c.fg, style = DkType.inter(12.5f, line = 1.35f).copy(textDecoration = TextDecoration.Underline)) } }
        }
        Hairline()
    }
}

/** The chosen words, at the bottom of the page. */
@Composable
private fun Tray(s: WorldState, modifier: Modifier, play: (List<String>) -> Unit) {
    val c = Dk.c; val g = LocalGraph.current; val shape = RoundedCornerShape(18.dp)
    FlowRow(modifier.widthIn(max = 768.dp).fillMaxWidth().padding(8.dp).shadow(14.dp, shape).clip(shape).background(c.card).border(1.dp, c.line, shape).padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${s.picked.size}", color = c.ac, style = DkType.inter(16f, FontWeight.SemiBold)); Text("ausgewählt", color = c.mut, style = DkType.inter(11.5f))
            IconBtn("x", "Keine", { s.picked = emptySet(); s.game = emptySet() }, size = 16.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WorldButton("Lernkarten", enabled = s.picked.isNotEmpty(), icon = "layers") { g.vocabulary.worldCards(s.topic, s.words.filter { it.id in s.picked }) }
            WorldButton(if (s.game.isEmpty()) "Ins Spiel" else "${s.game.size} im Spiel", primary = true, icon = "gamepad-2") { play((s.game + s.picked).toList()) }
        }
    }
}

/** Where a sentence comes from, with links to it, its translation and the original. */
@Composable
private fun SourceText(x: WorldSource, modifier: Modifier = Modifier) = Text(buildAnnotatedString {
    fun safe(u: String?) = u?.takeIf { it.startsWith("https://") }
    safe(x.url)?.let { link(it, x.title) } ?: append(x.title)
    x.author?.let { append(" · $it") }; safe(x.translationUrl)?.let { append(" · "); link(it, "EN" + x.translationAuthor?.let { a -> " · $a" }.orEmpty()) }
    x.license?.let { append(" · $it") }; safe(x.original)?.let { append(" · "); link(it, "Originalbeleg") }
}, modifier, color = Dk.c.mut, style = DkType.inter(10.6f, line = 1.7f))

private val CUT = Regex("[.…]…|…|\\[.*?….*?]")
@Composable
fun WorldQuote(x: WorldExample, frame: Boolean = true) {
    val c = Dk.c; val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).then(if (frame) Modifier.clip(shape).background(c.card).border(1.dp, c.line, shape).padding(15.dp) else Modifier)) {
        if (x.fragment) Overline("Belegte Wortverbindung / Überschrift", Modifier.padding(bottom = 5.dp)) else if (CUT.containsMatchIn(x.de)) Overline("Belegauszug", Modifier.padding(bottom = 5.dp))
        Text(x.de, color = c.fg, style = DkType.news(17f, line = 1.6f)); x.en?.let { Text(it, Modifier.padding(top = 7.dp), color = c.mut, style = DkType.inter(12.6f, line = 1.6f)) }
        x.source?.let { SourceText(it, Modifier.padding(top = 10.dp)) }
    }
}

@Composable
private fun Note(text: String) { val c = Dk.c; Text(text, Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)).background(c.mix(c.ac, 15, c.card)).drawBehind { drawRect(c.ac, size = Size(2.dp.toPx(), size.height)) }.padding(horizontal = 13.dp, vertical = 7.dp), color = c.fg, style = DkType.inter(13.2f, line = 1.65f)) }

@Composable
private fun WordSheet(s: WorldState, w: WorldWord) = DkSheet({ s.open = null }) {
    val c = Dk.c; val g = LocalGraph.current; val spoken = w.label.replace("der/die", "der"); var more by rememberSaveable(w.id) { mutableStateOf(false) }
    Overline(w.group)
    Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).width(176.dp).clip(RoundedCornerShape(22.dp)).background(c.card).padding(5.dp)) { WordArt(s, w.id, false, Modifier.fillMaxWidth()) }
    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(w.label, Modifier.weight(1f).semantics { heading() }, color = c.fg, style = DkType.fraunces(33.6f, FontWeight.Medium, 1.15f, -.03f))
        IconBtn(if (g.speaker.playing == spoken) "audio-lines" else "volume-2", "${w.label} aussprechen", { g.speaker.sentence(spoken) }, tint = c.fg, background = c.card, border = true)
    }
    Text(w.en.joinToString(" · "), Modifier.padding(top = 6.dp), color = c.mut, style = DkType.inter(14.4f, line = 1.5f))
    if (w.forms.isNotEmpty()) Text(w.forms.joinToString(" · "), Modifier.padding(top = 7.dp), color = c.mut, style = DkType.inter(12.2f, line = 1.7f))
    w.pattern?.takeIf { it != w.label }?.let { Text(it.replace("|", ""), Modifier.padding(top = 7.dp), color = c.mut, style = DkType.inter(12.6f, line = 1.7f)) }
    w.note?.let { Note(it) }
    Hairline(Modifier.padding(top = 14.dp, bottom = 14.dp))
    Text("So wird es verwendet.", Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(19f))
    if (w.examples.isEmpty()) Text("Erkunde die Bedeutung und die Wortverbindungen oben.", Modifier.padding(vertical = 8.dp), color = c.mut, style = DkType.sub) else for (x in w.examples.take(2)) WorldQuote(x)
    w.contrast?.let { Note(it) }
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorldButton("Diese Wortkarte", primary = true, icon = "layers") { s.open = null; g.vocabulary.worldCards(s.topic, listOf(w)) }
        WorldButton(if (w.id in s.game) "Im Spiel" else "Ins Spiel", icon = if (w.id in s.game) "check" else "plus") { s.toggleGame(w.id) }
    }
    Hairline()
    Disclose("Wortinformationen & Herkunft", more, { more = !more }) {
        Text("Wortliste, Kapitel ${s.topic.n - 260}, PDF-Seite ${w.page.orEmpty()}. ${w.editorialNote.orEmpty()}".trim(), Modifier.padding(bottom = 6.dp), color = c.mut, style = DkType.inter(11.8f, line = 1.75f)); for (x in w.sources) SourceText(x, Modifier.padding(bottom = 6.dp))
    }
}

/** A round: one question after the other, then the result (`paintRound()`, `finishRound()`). */
@Composable
private fun Round(o: OpenChapter, s: WorldState, p: WorldPlay, start: (WorldRound) -> Unit) {
    val g = LocalGraph.current; val c = Dk.c; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(p, again) { if (p.questions == null) { p.failed = false; attempt { g.vocabulary.questions(o.n, p.round) }.onSuccess { p.questions = it }.onFailure { p.failed = true } } }
    val qs = p.questions
    if (qs == null) { Page(footer = false) { BackRow("Wortwelt", "") { s.play = null }; if (p.failed) RetryBox("Die Runde konnte nicht geladen werden.") { again++ } else Loading() }; return }
    if (p.finished) { Finish(o, s, p, start); return }
    val q = qs[p.index]; val w = s.byId[q.wordId]
    fun check(skip: Boolean) {
        if (p.checked) return
        if (!skip && p.given.isBlank()) { g.app.showToast("Gib zuerst eine Antwort ein."); return }
        p.skipped = skip; p.answers.add(Triple(q.wordId, if (skip) "" else p.given, !skip && q.right(p.given))); p.checked = true
    }
    fun next() { g.speaker.stop(); p.given = ""; p.checked = false; p.skipped = false; p.index++ }
    androidx.compose.runtime.key(p.index) {
        Page(footer = false) {
            BackRow("Wortwelt", "${p.index + 1} / ${qs.size}") { s.play = null }
            Bar(p.index, qs.size, Modifier.fillMaxWidth().semantics { stateDescription = "${p.index} / ${qs.size}" })
            Overline(p.round.title, Modifier.padding(top = 20.dp, bottom = 6.dp))
            Text(when (q.kind) { "context" -> "Ein Wort fehlt."; "recall" -> "Wie heißt es auf Deutsch?"; else -> "Was bedeutet das?" }, Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(if (LocalWide.current) 44f else 32f, FontWeight.Medium, 1.1f, -.035f))
            @Composable fun ColumnScope.question() {
                Text(q.p, color = c.fg, style = DkType.news(23f, line = 1.5f)); if (q.sub.isNotEmpty()) Text(q.sub, Modifier.padding(top = 4.dp), color = c.mut, style = DkType.inter(12.8f, line = 1.6f))
                if (q.t == "mc") Column(Modifier.padding(vertical = 16.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    q.o.forEachIndexed { i, text -> Choice(text, p.given == "$i", p.checked, i == q.c) { p.given = "$i" } }
                } else Column(Modifier.padding(vertical = 16.dp)) {
                    Text("Deine Antwort", Modifier.padding(bottom = 7.dp), color = c.mut, style = DkType.inter(12.4f))
                    DkField(p.given, { p.given = it.take(300) }, placeholder = "Erst überlegen …", enabled = !p.checked, keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { check(false) }))
                }
                if (!p.checked) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { WorldButton("Prüfen", primary = true) { check(false) }; TextLink("Weiß ich noch nicht", { check(true) }, color = c.mut) }
                else {
                    val ok = p.answers.last().third; val shape = RoundedCornerShape(18.dp)
                    Column(Modifier.fillMaxWidth().clip(shape).background(c.card).border(1.dp, c.line, shape).padding(17.dp)) {
                        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                            Text(if (ok) "Richtig." else if (p.skipped) "Hier ist die Verbindung." else "Noch nicht. Merk dir die Verbindung.", color = if (ok) c.ok else c.fg, style = DkType.inter(14f, FontWeight.Bold))
                            Text(q.solution, Modifier.padding(top = 5.dp), color = c.fg, style = DkType.inter(14f, line = 1.6f)); if (w != null) Text("${w.label} · ${w.en.firstOrNull().orEmpty()}", Modifier.padding(top = 4.dp), color = c.mut, style = DkType.inter(11.8f))
                        }
                        w?.examples?.firstOrNull()?.let { WorldQuote(it, frame = false) }
                        WorldButton(if (p.index + 1 == qs.size) "Runde abschließen" else "Weiter", Modifier.padding(top = 6.dp), primary = true, trailing = if (p.index + 1 == qs.size) null else "arrow-right", onClick = ::next)
                    }
                }
                q.source?.let { var open by rememberSaveable { mutableStateOf(false) }; Disclose("Belegquelle", open, { open = !open }, Modifier.padding(top = 8.dp)) { SourceText(it) } }
            }
            if (LocalWide.current) Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                Box(Modifier.weight(.8f).clip(RoundedCornerShape(24.dp)).background(c.card).padding(22.dp)) { WordArt(s, q.wordId, true, Modifier.fillMaxWidth()) }; Column(Modifier.weight(1.3f)) { question() }
            } else { WordArt(s, q.wordId, true, Modifier.padding(top = 12.dp, bottom = 6.dp).width(160.dp).align(Alignment.CenterHorizontally)); question() }
        }
    }
}

@Composable
private fun Choice(text: String, on: Boolean, checked: Boolean, right: Boolean, choose: () -> Unit) {
    val c = Dk.c; val shape = RoundedCornerShape(14.dp); val line = if (checked && right) c.ok else if (on) (if (checked) c.bad else c.ac) else c.line
    Row(Modifier.fillMaxWidth().clip(shape).background(if (on) c.mix(c.ac, 15, c.card) else c.card).border(1.dp, line, shape).selectable(on, enabled = !checked, role = Role.RadioButton, onClick = choose).heightIn(min = 56.dp).padding(horizontal = 15.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp).border(if (on) 5.5.dp else 1.5.dp, if (on) c.ac else c.faint, CircleShape)); Text(text, Modifier.weight(1f), color = c.fg, style = DkType.inter(14f, line = 1.5f))
        if (checked && right) LucideIcon("check", size = 18.dp, tint = c.ok) else if (checked && on) LucideIcon("x", size = 18.dp, tint = c.bad)
    }
}

@Composable
private fun Finish(o: OpenChapter, s: WorldState, p: WorldPlay, start: (WorldRound) -> Unit) {
    val g = LocalGraph.current; val c = Dk.c; val score = p.answers.count { it.third }; val total = p.questions!!.size; val passed = total > 0 && score / total.toDouble() >= g.grammar.pass
    LaunchedEffect(p) { if (!p.recorded) { p.recorded = true; g.grammar.record(o.n, p.round.id, score, total, passed, p.answers.map { it.second }) } }
    val missed = p.answers.filter { !it.third }.map { it.first }.distinct()
    Page {
        Column(Modifier.widthIn(max = 736.dp).fillMaxWidth().align(Alignment.CenterHorizontally).padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            s.topic.heroSVG?.let { SvgImage(it, Modifier.width(192.dp).padding(bottom = 20.dp)) }
            Overline(if (passed) "Gut verbunden." else "Die erste Verbindung steht.")
            Text("$score von $total", Modifier.padding(top = 6.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(44f, FontWeight.Medium, 1.1f, -.035f))
            Text("${JsText.percent(score, total)} % · " + if (passed) "Runde bestanden" else "Bestanden ab ${Math.round(g.grammar.pass * 100)} %", Modifier.padding(top = 6.dp), color = c.fg, style = DkType.body)
            Text(if (missed.isEmpty()) "Komm später zu deinen Lernkarten zurück. Mit Abstand wird Erinnern wertvoller." else "Diese Wörter profitieren von einer zweiten Begegnung.", Modifier.padding(top = 14.dp, bottom = 22.dp), color = c.mut, style = DkType.inter(13.6f, line = 1.7f), textAlign = TextAlign.Center)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)) {
                WorldButton("Zur Wortwelt", primary = true) { s.play = null }
                if (missed.isNotEmpty()) WorldButton("${missed.size} Wörter als Lernkarten", icon = "layers") { g.vocabulary.worldCards(s.topic, s.words.filter { it.id in missed }) }
                WorldButton("Noch einmal") { start(p.round) }
            }
        }
    }
}

/** A C1 word on a flashcard (`cardHTML()`); everything it shows was saved with the card. */
@Composable
fun WorldCard(card: JsonObject, revealed: Boolean) {
    val c = Dk.c; val g = LocalGraph.current; val w = remember(card) { attempt { AppJson.decodeFromJsonElement(WorldWord.serializer(), card) }.getOrNull() } ?: return
    val display = remember(card) { (card["display"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content ?: listOfNotNull(w.article, w.term).joinToString(" ") }
    if (!revealed) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Erst erinnern. Dann umdrehen.", color = c.mut, style = DkType.inter(11.5f, FontWeight.SemiBold)); Text(w.en.take(2).joinToString(" · "), color = c.fg, style = DkType.fraunces(29f, line = 1.2f), textAlign = TextAlign.Center)
        Text(if (w.article != null) "Auf Deutsch, mit Artikel" else "Das deutsche Wort oder die Wendung", color = c.mut, style = DkType.small)
    } else Column(Modifier.fillMaxWidth()) {
        WorldArt("card/${w.id}", Modifier.width(176.dp).align(Alignment.CenterHorizontally)) { g.grammar.payloadArt(card.toString()) }
        Overline("C1 · Deine Wortkarte", Modifier.padding(top = 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { Text(display, Modifier.weight(1f).semantics { heading() }, color = c.fg, style = DkType.fraunces(28.8f, FontWeight.Medium, 1.2f)); val t = display.replace("der/die", "der"); IconBtn(if (g.speaker.playing == t) "audio-lines" else "volume-2", "$display aussprechen", { g.speaker.sentence(t) }, tint = c.ac) }
        Text(w.en.joinToString(" · "), Modifier.padding(top = 4.dp), color = c.mut, style = DkType.inter(14.4f, line = 1.5f)); if (w.forms.isNotEmpty()) Text(w.forms.joinToString(" · "), Modifier.padding(top = 6.dp), color = c.mut, style = DkType.inter(12.2f, line = 1.7f))
        w.note?.let { Note(it) }; w.examples.firstOrNull()?.let { WorldQuote(it) }
    }
}
