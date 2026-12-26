package com.deutschklinik.app.feature.dictionary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.ArticleBadge
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Disclose
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkCard
import com.deutschklinik.app.ui.DkSheet
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.QuietEmpty
import com.deutschklinik.app.ui.RetryBox
import com.deutschklinik.app.ui.RunsText
import com.deutschklinik.app.ui.Syllables
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.dictionary.DefRow
import com.deutschklinik.core.dictionary.Definition
import com.deutschklinik.core.dictionary.DefinitionParser
import com.deutschklinik.core.dictionary.DictExample
import com.deutschklinik.core.dictionary.DictIndex
import com.deutschklinik.core.dictionary.DictSense
import com.deutschklinik.core.dictionary.Headword
import com.deutschklinik.core.dictionary.Relation
import com.deutschklinik.core.dictionary.Run
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Article(val row: DefRow, val def: Definition)

/** An entry being read: its article comes first, the English follows. */
private class Reading {
    var article by mutableStateOf<Article?>(null); var failed by mutableStateOf(false); var tries by mutableIntStateOf(0)
    var english by mutableStateOf<Map<String, String>?>(null); var englishFailed by mutableStateOf(false)
}

@Composable
private fun rememberReading(e: Headword): Reading {
    val g = LocalGraph.current; val r = remember(e.word) { Reading() }
    LaunchedEffect(e.word, r.tries) {
        r.failed = false
        r.article = attempt {
            val row = g.dictionary.definition(e)
            withContext(Dispatchers.Default) { Article(row, DefinitionParser.parse(row.html, e.pos)) }
        }.getOrElse { r.failed = true; return@LaunchedEffect }
        g.speaker.warm(e.word)
    }
    LaunchedEffect(r.article, r.tries) {
        val a = r.article ?: return@LaunchedEffect
        if (e.pos == "Info" || a.def.notice != null) { r.english = emptyMap(); return@LaunchedEffect }
        r.englishFailed = false
        attempt { g.english.translations(e, a.row.html) }.onSuccess { r.english = it }.onFailure { r.englishFailed = true }
    }
    return r
}

@Composable
private fun NoArticle(r: Reading) =
    if (r.failed) RetryBox(tr("The definitions couldn't be loaded. Please check your internet connection.", "Die Bedeutungen konnten nicht geladen werden. Bitte prüfe die Internetverbindung.")) { r.tries++ }
    else Loading(text = tr("Loading dictionary …", "Wörterbuch wird geladen …"))

/** The answer side of a flashcard (`fmtDef(e, 'card')`): picture, up to three meanings with one example each, and the way to the rest. */
@Composable
fun CardArticle(e: Headword, onMore: () -> Unit) {
    val g = LocalGraph.current; val app = LocalApp.current; val r = rememberReading(e); val a = r.article ?: return NoArticle(r)
    val open = { w: String -> app.open(Route.Word(w), Tab.Words) }
    if (e.hasPicture) Picture(e, a.row.html, g, Modifier.fillMaxWidth().padding(bottom = 12.dp), bare = true)
    a.def.notice?.let { RunsText(it, DkType.definition, onWord = open); return }
    Senses(a.def.senses.take(3), r.english.orEmpty(), g, open, brief = true)
    val more = a.def.senses.size - 3
    if (more > 0) com.deutschklinik.app.ui.TextLink(if (more == 1) tr("+ 1 more meaning in the entry", "+ 1 weitere Bedeutung im Eintrag") else tr("+ $more more meanings in the entry", "+ $more weitere Bedeutungen im Eintrag"), onMore, Modifier.padding(top = 6.dp))
}

/** A word's page (`viewWord()`, `entryHTML()`, `fmtDef()`, `index.html:760-873`). */
@Composable
fun WordScreen(word: String) = Page {
    val app = LocalApp.current
    var query by rememberSaveable { mutableStateOf("") }
    val open = remember { { w: String -> query = ""; app.open(Route.Word(w), Tab.Words) } }
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        IconBtn("arrow-left", tr("Back", "Zurück"), { app.back() }, tint = Dk.c.fg, background = Dk.c.panel, border = true)
        SearchField(query, { query = it }, Modifier.weight(1f), compact = true) { query = "" }
    }
    WithDictionary { index ->
        if (query.isNotBlank()) { Suggestions(index, query, open); return@WithDictionary }
        val e = index.entry(word)
        if (e == null) Missing(word) else Entry(index, e, open)
    }
}

@Composable
private fun Missing(word: String) {
    val app = LocalApp.current
    val ask = rememberEntryRequest()
    QuietEmpty(
        "words", tr("A new word to discover.", "Ein neues Wort zum Entdecken."),
        "„$word“ " + tr("has no entry yet. Suggestions are checked before publication.", "hat noch keinen Eintrag. Vorschläge werden vor der Veröffentlichung geprüft."),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            DkButton({ ask(word) }, kind = BtnKind.Primary, text = tr("Suggest this word", "Dieses Wort vorschlagen"))
            DkButton({ app.back() }, text = tr("Back to search", "Zurück zur Suche"))
        }
    }
}

@Composable
private fun Entry(index: DictIndex, e: Headword, open: (String) -> Unit) {
    val g = LocalGraph.current; val r = rememberReading(e); val english = r.english
    LaunchedEffect(r.article) { if (r.article != null) g.dictionary.recordRecent(e.word) }
    val a = r.article ?: return NoArticle(r)
    val c = Dk.c
    DkCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), padding = androidx.compose.foundation.layout.PaddingValues(if (LocalWide.current) 24.dp else 19.dp)) {
        Head(e, g)
        val picture: @Composable (Modifier) -> Unit = { m -> if (e.hasPicture) Picture(e, a.row.html, g, m) }
        val text: @Composable () -> Unit = {
            if (e.pos != "Info" && a.def.notice == null) when {
                r.englishFailed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("English temporarily unavailable", "Englisch gerade nicht verfügbar"), color = c.mut, style = DkType.small)
                    com.deutschklinik.app.ui.TextLink(tr("Retry", "Erneut versuchen"), { r.tries++ }, Modifier.padding(start = 8.dp))
                }
                english == null -> Text(tr("Loading English …", "Englisch wird geladen …"), Modifier.padding(top = 10.dp), color = c.mut, style = DkType.small)
            }
            Body(a.def, english.orEmpty(), g, open)
        }
        if (LocalWide.current && e.hasPicture) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f)) { text() }
            picture(Modifier.width(250.dp))
        } else { picture(Modifier.fillMaxWidth().padding(top = 12.dp)); text() }
        if (e.ai) Row(
            Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(11.dp)).background(c.panel).border(1.dp, c.line2, RoundedCornerShape(11.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LucideIcon("info", Modifier.padding(top = 2.dp), size = 14.dp, tint = c.mut)
            Text(
                tr("This entry was made with AI because the word is missing from the dictionary. The example sentences are real sentences from newspapers and Wikipedia (Leipzig Corpora Collection).",
                    "Dieser Eintrag wurde mit KI erstellt, weil das Wort im Wörterbuch fehlt. Die Beispielsätze sind echte Sätze aus Zeitungen und Wikipedia (Leipzig Corpora Collection)."),
                color = c.mut, style = DkType.inter(12.5f),
            )
        }
        Hairline(Modifier.padding(top = 18.dp, bottom = 10.dp), c.line2)
        WordActions(index, e)
        WordMap(index, e, a.row, open)
    }
}

@Composable
private fun Head(e: Headword, g: AppGraph) {
    val c = Dk.c
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.weight(1f).padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Syllables(e.syllables, DkType.headword, Modifier.semantics { heading(); contentDescription = e.plain })
            if (e.article.isNotEmpty()) ArticleBadge(e.article, size = 18f)
            if (e.pos.isNotEmpty()) Text(
                e.posLabel.uppercase(), Modifier.border(1.dp, c.line, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                color = c.mut, style = DkType.inter(11f, FontWeight.Bold, 1.2f, androidx.compose.ui.unit.TextUnit(.04f, androidx.compose.ui.unit.TextUnitType.Em)),
            )
            if (e.ai) Row(Modifier.clip(CircleShape).background(c.acSoft).padding(horizontal = 9.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                LucideIcon("sparkles", size = 12.dp, tint = c.ac)
                Text(tr("AI entry", "KI-Eintrag"), color = c.ac, style = DkType.inter(11.5f, FontWeight.Bold, 1.3f))
            }
        }
        SpeakButton(g.speaker.playing == e.plain, tr("Listen to the pronunciation", "Aussprache anhören")) { g.speaker.word(e.word) }
    }
}

@Composable
private fun Body(d: Definition, english: Map<String, String>, g: AppGraph, open: (String) -> Unit) {
    val c = Dk.c
    val notice = d.notice
    if (notice != null) {
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (d.star) Text("★", color = c.ac, style = DkType.definition)
            RunsText(notice, DkType.definition, onWord = open)
        }
        return
    }
    if (d.star || d.grammar.isNotEmpty()) Row(Modifier.padding(top = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (d.star) Text("★", Modifier.semantics { contentDescription = "Grundwortschatz" }, color = c.ac, style = DkType.inter(15f, line = 1.45f))
        RunsText(d.grammar, DkType.inter(13.8f), color = c.mut, onWord = open)
    } else Spacer(Modifier.height(14.dp))
    Senses(d.senses.take(3), english, g, open)
    if (d.senses.size > 3) {
        var more by rememberSaveable { mutableStateOf(false) }
        Disclose(tr("More meanings", "Weitere Bedeutungen") + " · ${d.senses.size - 3}", more, { more = !more }, Modifier.padding(top = 6.dp), DkType.smallSemi) { Senses(d.senses.drop(3), english, g, open, Modifier.padding(top = 8.dp)) }
    }
    if (d.idioms.isNotEmpty() || d.idiomRest != null) {
        var more by rememberSaveable { mutableStateOf(false) }
        Hairline(Modifier.padding(top = 14.dp), c.line2)
        Disclose(tr("Idioms", "Redewendungen"), more, { more = !more }) {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                for (i in d.idioms) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(c.mix(c.ac, 40, c.card)))
                    RunsText(i, DkType.definition, onWord = open)
                }
                d.idiomRest?.let { Extras(it, emptyMap(), g, open) }
            }
        }
    }
    if (d.derived.isNotEmpty()) {
        var more by rememberSaveable { mutableStateOf(false) }
        Hairline(Modifier.padding(top = 6.dp), c.line2)
        Disclose(tr("Word forms & derivatives", "Wortformen & Ableitungen"), more, { more = !more }) { RunsText(d.derived, DkType.news(16f), Modifier.padding(bottom = 8.dp), onWord = open) }
    }
}

@Composable
private fun Senses(list: List<DictSense>, english: Map<String, String>, g: AppGraph, open: (String) -> Unit, modifier: Modifier = Modifier, brief: Boolean = false) {
    val c = Dk.c
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (s in list) Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            if (s.number != null) Text(
                s.number!!, Modifier.padding(top = 4.dp).clip(RoundedCornerShape(5.dp)).background(c.primary).widthIn(min = 19.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                color = c.onPrimary, style = DkType.inter(11.5f, FontWeight.Bold, 1.25f),
            )
            Column(Modifier.weight(1f)) {
                english[s.key]?.let { Text(it, Modifier.padding(bottom = 4.dp), color = c.ac, style = DkType.inter(14.2f, FontWeight.SemiBold, 1.45f)) }
                if (s.meaning.isNotEmpty()) RunsText(s.meaning, DkType.definition.copy(lineHeight = DkType.news(17f, line = 1.55f).lineHeight), onWord = open)
                if (brief) s.examples.firstOrNull()?.let { Example(it, english[it.key], g, open) } else Extras(s, english, g, open)
            }
        }
    }
}

/** Examples (two at first), compounds and notes of one meaning. */
@Composable
private fun Extras(s: DictSense, english: Map<String, String>, g: AppGraph, open: (String) -> Unit) {
    val c = Dk.c
    for (x in s.examples.take(2)) Example(x, english[x.key], g, open)
    if (s.examples.size > 2) {
        var more by rememberSaveable(s.key) { mutableStateOf(false) }
        Disclose(tr("More examples", "Weitere Beispiele"), more, { more = !more }) { for (x in s.examples.drop(2)) Example(x, english[x.key], g, open) }
    }
    @Composable fun lines(title: String, key: String, rows: List<List<Run>>) {
        if (rows.isEmpty()) return
        var more by rememberSaveable(s.key, key) { mutableStateOf(false) }
        Disclose(title, more, { more = !more }) { Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { for (r in rows) RunsText(r, DkType.inter(13.8f), color = c.mut, onWord = open) } }
    }
    lines(tr("Compound words", "Zusammengesetzte Wörter"), "k", s.compounds)
    lines(tr("Usage note", "Hinweis zum Gebrauch"), "i", s.notes)
}

/** An example sentence. The whole line is the button for its audio. */
@Composable
private fun Example(x: DictExample, english: String?, g: AppGraph, open: (String) -> Unit) {
    val c = Dk.c
    val playing = g.speaker.playing == x.plain
    Row(
        Modifier.fillMaxWidth().padding(top = 3.dp).clip(RoundedCornerShape(9.dp)).clickable(role = Role.Button, onClickLabel = tr("Listen to the example", "Beispiel anhören")) { g.speaker.sentence(x.plain) }.heightIn(min = 48.dp).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(Modifier.padding(top = 9.dp).size(6.dp).clip(CircleShape).background(c.die.copy(alpha = .55f)))
        Column(Modifier.weight(1f)) {
            RunsText(x.runs, DkType.news(17f, italic = true, line = 1.5f), color = c.fg.copy(alpha = .92f), grammar = c.fg.copy(alpha = .92f), onWord = open)
            if (english != null) Text(english, Modifier.padding(top = 2.dp), color = c.mut, style = DkType.inter(13.2f, line = 1.55f))
        }
        LucideIcon(if (playing) "audio-lines" else "volume-2", Modifier.padding(top = 4.dp, end = 4.dp), size = 16.dp, tint = if (playing) c.ac else c.mut)
    }
}

@Composable
private fun Picture(e: Headword, html: String, g: AppGraph, modifier: Modifier, bare: Boolean = false) {
    val c = Dk.c
    val app = LocalApp.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var list by remember(e.word) { mutableStateOf<List<WordPicture>>(emptyList()) }
    var at by remember(e.word) { mutableIntStateOf(0) }
    var busy by remember(e.word) { mutableStateOf<String?>("load") }
    suspend fun photos() { busy = "load"; list = g.pictures.photosFor(e); at = 0; busy = null }
    LaunchedEffect(e.word) {
        val first = attempt { g.pictures.first(e) }.getOrNull()
        if (first != null) { list = listOf(first); busy = null } else photos()
    }
    fun drop(p: WordPicture) { list = list - p; at = 0; if (list.isEmpty() && p.kind != WordPicture.Kind.Photo) scope.launch { photos() } }
    fun generate() {
        val s = g.session
        if (s == null) { app.presentSheet(com.deutschklinik.app.state.SheetMode.SignIn); app.showToast(app.t("Sign in to generate a picture.", "Bitte anmelden, um ein Bild zu erzeugen.")); return }
        busy = "make"
        scope.launch {
            attempt { g.pictures.generate(e, html, s()) }.onSuccess { list = listOf(it); at = 0 }
                .onFailure { app.showToast(app.t("No new picture right now. Please try again later.", "Gerade kein neues Bild möglich. Bitte später noch einmal versuchen.")) }
            busy = null
        }
    }
    val p = list.getOrNull(at)
    if (busy == null && p == null) return
    val shape = RoundedCornerShape(13.dp)
    Column(modifier) {
        val square = p?.kind == WordPicture.Kind.Own
        Box(Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(if (square && busy == null) 1f else 4f / 3f).clip(shape).background(c.panel).border(1.dp, c.line, shape), contentAlignment = Alignment.Center) {
            if (busy != null) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), color = c.ac, strokeWidth = 2.5.dp)
                Text(if (busy == "make") tr("Generating picture …", "Bild wird erzeugt …") else tr("Loading picture …", "Bild wird geladen …"), color = c.mut, style = DkType.small)
            } else if (p != null) AsyncImage(
                p.file ?: p.url, tr("Picture: ", "Bild: ") + e.plain, Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 4f / 3f),
                contentScale = if (square) ContentScale.Fit else ContentScale.Crop, onError = { drop(p) },
            )
        }
        if (p != null && !bare) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            when (p.kind) {
                WordPicture.Kind.Own -> SmallPill("refresh-cw", tr("Another picture", "anderes Bild")) { busy = "load"; scope.launch { val s = g.pictures.shared(e); if (s != null) { list = listOf(s); at = 0; busy = null } else photos() } }
                WordPicture.Kind.Ai -> {
                    SmallPill("refresh-cw", tr("New picture", "neu erzeugen")) { generate() }
                    if (e.pos == "n") SmallPill(null, tr("Photo", "Foto"), accent = true) { scope.launch { val before = list; photos(); if (list.isEmpty()) { list = before; app.showToast(app.t("No photo for this word.", "Kein Foto zu diesem Wort.")) } } }
                }
                WordPicture.Kind.Photo -> {
                    if (list.size > 1) SmallPill("refresh-cw", tr("Another picture", "anderes Bild")) { at = (at + 1) % list.size }
                    SmallPill("sparkles", tr("AI", "KI"), accent = true) { busy = "load"; scope.launch { val s = g.pictures.shared(e); if (s != null) { list = listOf(s); at = 0; busy = null } else { busy = null; generate() } } }
                }
            }
            val caption = if (p.kind == WordPicture.Kind.Ai) tr("AI picture", "KI-Bild") else p.caption
            if (caption.isNotEmpty()) Text(caption, Modifier.weight(1f).then(if (p.link.isNotEmpty()) Modifier.heightIn(min = 40.dp).clickable(role = Role.Button) { runCatching { uri.openUri(p.link) } }.padding(vertical = 11.dp) else Modifier), color = c.mut, style = DkType.inter(11.5f, line = 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable
private fun SmallPill(icon: String?, text: String, accent: Boolean = false, onClick: () -> Unit) {
    val c = Dk.c
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(shape).background(if (accent) c.acSoft else c.panel).border(1.dp, if (accent) c.mix(c.ac, 35, c.line) else c.line, shape).padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) LucideIcon(icon, size = 12.dp, tint = if (accent) c.ac else c.mut)
            Text(text, color = if (accent) c.ac else c.mut, style = DkType.inter(12f, FontWeight.SemiBold, 1.3f), maxLines = 1)
        }
    }
}

/** The preview behind a word of the map (`wmCard()`): meaning, English, one example, and the way to the full entry. */
@Composable
fun WordPreview(index: DictIndex, word: String, relation: Relation, onClose: () -> Unit, open: (String) -> Unit) {
    val g = LocalGraph.current
    val c = Dk.c
    val e = index.mapTarget(word) ?: return
    var row by remember(word) { mutableStateOf<DefRow?>(null) }
    var english by remember(word) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(word) {
        val r = attempt { g.dictionary.definition(e) }.getOrNull() ?: return@LaunchedEffect
        row = r
        attempt { english = g.english.translations(e, r.html) }
    }
    val sense = remember(row) { row?.let { DefinitionParser.parse(it.html, e.pos).senses.firstOrNull { s -> s.plain.isNotEmpty() } } }
    DkSheet(onClose) {
        Eyebrow(tr(relation.oneEn, relation.oneDe), color = relationColor(relation))
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Syllables(e.syllables, DkType.fraunces(26f, line = 1.2f), Modifier.weight(1f, fill = false))
            if (e.article.isNotEmpty()) ArticleBadge(e.article)
        }
        english[sense?.key]?.let { Text(it, Modifier.padding(bottom = 4.dp), color = c.ac, style = DkType.inter(14.5f, FontWeight.SemiBold)) }
        row?.let { Text(DefinitionParser.gloss(it.html), color = c.fg, style = DkType.definition) }
        sense?.examples?.firstOrNull()?.takeIf { it.plain.length < 220 }?.let { x ->
            Row(Modifier.padding(top = 10.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.width(2.dp).fillMaxHeight().background(c.die.copy(alpha = .35f)))
                Column { Text(x.plain, color = c.fg, style = DkType.example); english[x.key]?.let { Text(it, color = c.mut, style = DkType.small) } }
            }
        }
        Hairline(Modifier.padding(top = 16.dp, bottom = 10.dp), c.line2)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SpeakButton(g.speaker.playing == e.plain, tr("Listen to the pronunciation", "Aussprache anhören")) { g.speaker.word(e.word) }
            DkButton({ onClose(); open(e.word) }, kind = BtnKind.Primary, small = true, trailingIcon = "arrow-up-right", text = tr("Open full entry", "Ganzer Eintrag"))
        }
    }
}

@Composable
fun relationColor(r: Relation) = when (r) { Relation.Synonym -> Dk.c.das; Relation.Opposite -> Dk.c.die; Relation.Family -> Dk.c.der; Relation.Related -> Dk.c.neu }
