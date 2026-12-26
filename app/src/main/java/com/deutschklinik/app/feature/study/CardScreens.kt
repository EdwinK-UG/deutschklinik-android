package com.deutschklinik.app.feature.study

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.dictionary.CardArticle
import com.deutschklinik.app.feature.dictionary.SpeakButton
import com.deutschklinik.app.feature.dictionary.WithDictionary
import com.deutschklinik.app.feature.vocabulary.WorldCard
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.WordsSection
import com.deutschklinik.app.ui.ArticleBadge
import com.deutschklinik.app.ui.AskSheet
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeXl
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.QuietEmpty
import com.deutschklinik.app.ui.SiteArt
import com.deutschklinik.app.ui.Syllables
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.account.Cards
import com.deutschklinik.core.dictionary.DictIndex
import com.deutschklinik.core.dictionary.DictText
import com.deutschklinik.core.dictionary.Headword
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject

/** The time, refreshed often enough for cards that come back within minutes. */
@Composable
private fun rememberNow(key: Any?): Long {
    var now by remember(key) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(key) { while (true) { delay(10_000); now = System.currentTimeMillis() } }
    return now
}

/** `viewDecks()` */
@Composable
fun DecksPage() = Page {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c; var delete by rememberSaveable { mutableStateOf<String?>(null) }
    WordsTabs()
    PageTitle(tr("Flashcards", "Karteikarten"))
    Text(tr("A few words today. More remembered tomorrow.", "Heute ein paar Wörter. Morgen mehr im Gedächtnis."), Modifier.padding(top = 4.dp, bottom = 16.dp), color = c.mut, style = DkType.sub)
    val decks = g.study.decks; val now = rememberNow(decks)
    if (decks.isEmpty()) QuietEmpty("memory", tr("Make a little space for words.", "Ein kleiner Platz für deine Wörter."), tr("Choose “Study as a card” in a dictionary entry.", "Wähle „Als Karte lernen“ in einem Wörterbucheintrag.")) {
        DkButton({ app.openWords(WordsSection.Search) }, text = tr("Find your first word", "Dein erstes Wort entdecken"))
    }
    for ((id, d) in decks) {
        val q = Cards.queue(d, now); val n = Cards.cards(d).size
        PanelCard("layers", Cards.name(d), { app.open(Route.Study(id), Tab.Words) }, meta = {
            Text(buildAnnotatedString {
                append("$n " + (if (n == 1) tr("card", "Karte") else tr("cards", "Karten")) + " · ")
                withStyle(SpanStyle(color = c.neu)) { append("${q.new.size} " + tr("new", "neu")) }; append(" · ")
                withStyle(SpanStyle(color = c.die)) { append("${q.learning.size} " + tr("learning", "lernen")) }; append(" · ")
                withStyle(SpanStyle(color = c.das)) { append("${q.review.size} " + tr("due", "fällig")) }
            }, color = c.mut, style = DkType.small)
        }, trailing = { IconBtn("x", tr("Delete deck ", "Stapel löschen: ") + Cards.name(d), { delete = id }, size = 17.dp) })
    }
    val gone = delete?.let { id -> decks[id]?.let { id to it } }
    if (gone != null) AskSheet(tr("Delete this deck?", "Stapel löschen?"), "„${Cards.name(gone.second)}“ · " + tr("The cards and their learning progress are removed on all your devices.", "Die Karten und ihr Lernstand werden auf allen deinen Geräten gelöscht."),
        tr("Delete", "Löschen"), tr("Cancel", "Abbrechen"), danger = true, onNo = { delete = null }) { delete = null; g.study.deleteDeck(gone.first) }
}

/** One study session (`viewStudy()`, `renderCard()`): think, turn the card, say how well it went. */
@Composable
fun StudyPage(id: String) {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c
    val deck = g.study.decks[id]
    if (deck == null) { LaunchedEffect(Unit) { app.back() }; return }
    val now = rememberNow(deck)
    val q = Cards.queue(deck, now); val key = q.all.firstOrNull()
    var start by rememberSaveable(id) { mutableIntStateOf(0) }
    var shown by rememberSaveable(id) { mutableStateOf<String?>(null) }
    if (start == 0) start = q.size
    if (key == null) {
        Page {
            Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SiteArt("memory", Modifier.widthIn(max = 190.dp))
                PageTitle(tr("All done", "Alles erledigt"), Modifier.padding(top = 10.dp))
                Text(tr("No cards are due in “${Cards.name(deck)}”.", "Keine fälligen Karten in „${Cards.name(deck)}“."), Modifier.padding(top = 6.dp, bottom = 16.dp), color = c.mut, style = DkType.sub, textAlign = TextAlign.Center)
                DkButton({ app.back() }, icon = "arrow-left", text = tr("Decks", "Stapel"))
            }
        }
        return
    }
    val card = Cards.cards(deck)[key] as? JsonObject ?: return
    val world = card["vocabulary"] as? JsonObject
    val open = shown == key
    @Composable fun frame(front: @Composable ColumnScope.() -> Unit, back: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 608.dp).fillMaxSize().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BackTo(Cards.name(deck)) { app.back() } }
                val spoken = "${q.new.size} " + tr("new", "neu") + ", ${q.learning.size} " + tr("learning", "lernen") + ", ${q.review.size} " + tr("due", "fällig")
                Row(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Count(q.new.size, c.neu); Count(q.learning.size, c.die); Count(q.review.size, c.das) }
            }
            Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).height(4.dp).clip(CircleShape).background(c.line2)) {
                Box(Modifier.fillMaxWidth(((start - q.size).coerceAtLeast(0) / start.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(c.ac))
            }
            if (!open) Column(
                Modifier.weight(1f).fillMaxWidth().padding(bottom = 14.dp).clip(DkShapeXl).background(c.card).border(1.dp, c.line, DkShapeXl)
                    .clickable(role = Role.Button, onClickLabel = tr("Show the answer", "Antwort zeigen")) { shown = key }.verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                front()
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    LucideIcon("rotate-ccw", size = 15.dp, tint = c.mut); Text(tr("Show the answer", "Antwort zeigen"), color = c.mut, style = DkType.small)
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().clip(DkShapeXl).background(c.card).border(1.dp, c.line, DkShapeXl).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp)) { back() }
                Grades(card, now) { grade -> shown = null; g.study.answer(id, key, grade) }
            }
        }
    }
    if (world != null) { frame({ WorldCard(world, false) }, { WorldCard(world, true) }); return }
    var index by remember { mutableStateOf<DictIndex?>(g.dictionary.index) }
    if (index == null) { Page { WithDictionary { index = it } }; return }
    val e = index!!.entry(key)
    frame({
        Text(tr("Front", "Vorderseite").uppercase(), color = c.mut, style = DkType.inter(10.9f, FontWeight.Bold, 1.4f))
        Text(e?.word ?: key, Modifier.semantics { heading(); contentDescription = DictText.plainWord(key) }, color = c.fg, style = DkType.fraunces(38f, line = 1.15f, tracking = -.02f), textAlign = TextAlign.Center)
        if (e != null) PartOfSpeech(e)
    }, {
        if (e == null) Text(tr("This word is no longer in the dictionary.", "Dieses Wort steht nicht mehr im Wörterbuch."), color = c.mut, style = DkType.sub)
        else {
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(9.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (e.article.isNotEmpty()) ArticleBadge(e.article, size = 16f)
                    Syllables(e.syllables, DkType.fraunces(28f, line = 1.25f, tracking = -.02f), Modifier.semantics { heading(); contentDescription = e.plain })
                    PartOfSpeech(e)
                }
                SpeakButton(g.speaker.playing == e.plain, tr("Listen to the pronunciation", "Aussprache anhören")) { g.speaker.word(e.word) }
            }
            Hairline(Modifier.padding(bottom = 12.dp), c.line2)
            CardArticle(e) { app.open(Route.Word(e.word), Tab.Words) }
        }
    })
}

@Composable
private fun PartOfSpeech(e: Headword) {
    val text = e.posLabel; if (text.isEmpty()) return
    Text(text.uppercase(), Modifier.border(1.dp, Dk.c.line, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 4.dp), color = Dk.c.mut, style = DkType.inter(10.5f, FontWeight.Bold, 1.2f))
}

/** A small button back to the page above, cut with "…" when its name is long. */
@Composable
fun BackTo(text: String, onClick: () -> Unit) {
    val c = Dk.c
    Row(
        Modifier.heightIn(min = 48.dp).padding(vertical = 5.dp).clip(RoundedCornerShape(13.dp)).background(c.panel).border(1.dp, c.line, RoundedCornerShape(13.dp)).clickable(role = Role.Button, onClickLabel = tr("Back", "Zurück"), onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) { LucideIcon("arrow-left", size = 15.dp, tint = c.fg); Text(text, color = c.fg, style = DkType.buttonSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun Count(n: Int, color: Color) = Box(Modifier.widthIn(min = 32.dp).clip(CircleShape).background(Dk.c.card).border(1.dp, Dk.c.line, CircleShape).padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
    Text("$n", color = color, style = DkType.inter(12.8f, FontWeight.Bold, 1.3f))
}

/** Again, hard, good, easy, each with the time until the card returns. */
@Composable
private fun Grades(card: JsonObject, now: Long, onGrade: (Cards.Grade) -> Unit) {
    val c = Dk.c
    val items = listOf(
        Triple(Cards.Grade.Again, tr("Again", "Nochmal"), Color(0xFFE11D48)), Triple(Cards.Grade.Hard, tr("Hard", "Schwer"), Color(0xFFB86700)),
        Triple(Cards.Grade.Good, tr("Good", "Gut"), Color(0xFF0B8259)), Triple(Cards.Grade.Easy, tr("Easy", "Einfach"), c.primary),
    )
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (row in items.chunked(if (large) 2 else 4)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            for ((g, text, color) in row) Column(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).background(color).clickable(role = Role.Button) { onGrade(g) }.padding(horizontal = 3.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text(text, color = Color.White, style = DkType.inter(14f, FontWeight.Bold, 1.25f), textAlign = TextAlign.Center)
                Text(Cards.label(card, g, now), color = Color.White, style = DkType.inter(11f, FontWeight.SemiBold, 1.25f))
            }
        }
    }
}
