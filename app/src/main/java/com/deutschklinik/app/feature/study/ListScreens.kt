package com.deutschklinik.app.feature.study

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.dictionary.Grid
import com.deutschklinik.app.feature.dictionary.TopicGrid
import com.deutschklinik.app.feature.dictionary.WithDictionary
import com.deutschklinik.app.feature.dictionary.number
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.WordsSection
import com.deutschklinik.app.ui.AskSheet
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Chip
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkCheck
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkSheet
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.QuietEmpty
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.account.Cards
import com.deutschklinik.core.dictionary.DictText

/** The four parts of *Words*: on the website they are four buttons of its navigation. */
@Composable
fun WordsTabs() {
    val app = LocalApp.current; val g = LocalGraph.current
    if (!g.account.signedIn) return
    ChipRow(Modifier.padding(bottom = 10.dp)) {
        for ((s, text) in listOf(WordsSection.Search to tr("Search", "Suche"), WordsSection.Topics to tr("Topics", "Themen"), WordsSection.Lists to tr("Lists", "Listen"), WordsSection.Cards to tr("Cards", "Karten")))
            Chip(text, selected = app.wordsSection == s, onClick = { app.openWords(s) })
    }
}

@Composable
fun TopicsPage() = Page {
    WordsTabs()
    PageTitle(tr("All topics", "Alle Themen"))
    Text(tr("Follow your curiosity.", "Folge deiner Neugier."), Modifier.padding(top = 4.dp, bottom = 16.dp), color = Dk.c.mut, style = DkType.sub)
    WithDictionary { index -> TopicGrid(index) }
}

/** `.panelcard`: icon, name, one line, and a button at the end. */
@Composable
fun PanelCard(icon: String, title: String, onClick: () -> Unit, meta: @Composable () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = Dk.c
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 76.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(DkShapeMd).background(c.acSoft), contentAlignment = Alignment.Center) { LucideIcon(icon, size = 20.dp, tint = c.ac) }
        Column(Modifier.weight(1f)) {
            Text(title, color = c.fg, style = DkType.inter(16.8f, FontWeight.Bold, 1.35f))
            meta()
        }
        trailing()
    }
}

@Composable
fun wordCount(n: Int): String = number(n) + " " + if (n == 1) tr("word", "Wort") else tr("words", "Wörter")

/** `viewLists()` */
@Composable
fun ListsPage() = Page {
    val g = LocalGraph.current; val app = LocalApp.current; var new by rememberSaveable { mutableStateOf(false) }
    WordsTabs()
    PageTitle(tr("Revision lists", "Revisionslisten"))
    Text(tr("Collect words and turn them into flashcards.", "Sammle Wörter und verwandle sie in Karteikarten."), Modifier.padding(top = 4.dp, bottom = 14.dp), color = Dk.c.mut, style = DkType.sub)
    DkButton({ new = true }, Modifier.padding(bottom = 14.dp), kind = BtnKind.Primary, icon = "plus", text = tr("New list", "Neue Liste"))
    val lists = g.study.lists
    if (lists.isEmpty()) QuietEmpty("words", tr("Your words, collected.", "Deine Wörter, gesammelt."), tr("Save a word from its dictionary entry.", "Speichere ein Wort direkt aus dem Wörterbuch.")) {
        DkButton({ app.openWords(WordsSection.Search) }, text = tr("Find a word", "Ein Wort entdecken"))
    }
    for ((id, l) in lists) PanelCard("list", Cards.name(l), { app.open(Route.ListDetail(id), Tab.Words) }, meta = { Text(wordCount(Cards.words(l).size), color = Dk.c.mut, style = DkType.small) })
    if (new) NameSheet(tr("New list", "Neue Liste"), tr("Give your revision list a name.", "Gib der Revisionsliste einen Namen."), "", tr("Create", "Erstellen"), { new = false }) { new = false; app.open(Route.ListDetail(g.study.createList(it)), Tab.Words) }
}

/** `viewList(id)` */
@Composable
fun ListPage(id: String) {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c
    val list = g.study.lists[id]
    if (list == null) { LaunchedEffect(Unit) { app.back() }; return }
    val words = Cards.words(list)
    var off by rememberSaveable(id) { mutableStateOf(emptyList<String>()) }
    var rename by rememberSaveable { mutableStateOf(false) }; var delete by rememberSaveable { mutableStateOf(false) }
    Page {
        DkButton({ app.back() }, small = true, icon = "arrow-left", text = tr("Lists", "Listen"))
        PageTitle(Cards.name(list), Modifier.padding(top = 6.dp))
        WithDictionary { index ->
            // Words the dictionary no longer has stay in the list, so nothing a learner saved is lost.
            val known = words.filter(index::contains); val picked = known.filter { it !in off }
            Text(wordCount(words.size), Modifier.padding(top = 3.dp, bottom = 12.dp), color = c.mut, style = DkType.small)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (known.isNotEmpty()) {
                    DkButton({ g.study.cardsFromList(Cards.name(list), picked) }, kind = BtnKind.Primary, small = true, icon = "zap", text = tr("Create cards", "Karten erstellen") + if (picked.size < known.size) " · ${picked.size}" else "")
                    DkButton({ off = if (off.none { it in known }) known else emptyList() }, small = true, text = if (off.none { it in known }) tr("Clear selection", "Keine wählen") else tr("Select all", "Alle wählen"))
                }
                DkButton({ rename = true }, small = true, text = tr("Rename", "Umbenennen"))
                DkButton({ delete = true }, small = true, text = tr("Delete", "Löschen"))
            }
            if (words.isEmpty()) QuietEmpty("words", tr("This list is empty.", "Diese Liste ist leer."), tr("Open a word and tap “Add to list”.", "Öffne ein Stichwort und tippe „Zur Liste“."), Modifier.padding(top = 10.dp)) {
                DkButton({ app.openWords(WordsSection.Search) }, text = tr("Find a word", "Ein Wort entdecken"))
            }
            Grid(words, if (LocalWide.current) 2 else 1, 9.dp, Modifier.padding(top = 12.dp)) { w, m ->
                val e = index.entry(w)
                Row(m.fillMaxWidth().heightIn(min = 52.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd), verticalAlignment = Alignment.CenterVertically) {
                    val on = e != null && w !in off
                    Box(
                        Modifier.size(48.dp).toggleable(on, enabled = e != null, role = Role.Checkbox) { off = if (it) off - w else off + w }.semantics { contentDescription = app.t("Make a card: ", "Karte erstellen: ") + DictText.plainWord(w) },
                        contentAlignment = Alignment.Center,
                    ) { DkCheck(on) }
                    Row(
                        Modifier.weight(1f).clickable(enabled = e != null, role = Role.Button) { app.open(Route.Word(w), Tab.Words) }.heightIn(min = 52.dp).padding(end = 6.dp, top = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c.article(e?.article)))
                        Text(w, color = if (e == null) c.mut else c.fg, style = DkType.news(17.5f, weight = FontWeight.Bold, line = 1.3f))
                    }
                    IconBtn("x", tr("Remove from the list: ", "Aus der Liste nehmen: ") + DictText.plainWord(w), { g.study.remove(id, w) }, size = 17.dp)
                }
            }
        }
    }
    if (rename) NameSheet(tr("Rename", "Umbenennen"), "", Cards.name(list), tr("Save", "Speichern"), { rename = false }) { rename = false; g.study.renameList(id, it) }
    if (delete) AskSheet(tr("Delete this list?", "Liste löschen?"), "„${Cards.name(list)}“ · " + wordCount(words.size), tr("Delete", "Löschen"), tr("Cancel", "Abbrechen"), danger = true, onNo = { delete = false }) { delete = false; g.study.deleteList(id) }
}

/** Asks for a name (`newList()`, `renameList()`). */
@Composable
fun NameSheet(title: String, text: String, start: String, go: String, onClose: () -> Unit, onName: (String) -> Unit) = DkSheet(onClose) {
    var name by rememberSaveable { mutableStateOf(start) }; val focus = remember { FocusRequester() }
    Text(title, Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.section)
    if (text.isNotEmpty()) Text(text, Modifier.padding(top = 5.dp), color = Dk.c.mut, style = DkType.sub)
    DkField(name, { name = it.take(80) }, Modifier.padding(top = 12.dp), placeholder = tr("e.g. Exam chapter 3", "z. B. Prüfung Kapitel 3"), fieldModifier = Modifier.focusRequester(focus),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onName(name) }))
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
        DkButton(onClose, text = tr("Cancel", "Abbrechen"))
        DkButton({ onName(name) }, kind = BtnKind.Primary, text = go)
    }
}

/** Choosing a list for a word (`openAdd()`), and asking visitors for an account first (`needAccount()`). */
@Composable
fun StudySheets() {
    val g = LocalGraph.current; val app = LocalApp.current; val study = g.study; val c = Dk.c
    // Closing the account form without signing in drops what was to be saved.
    LaunchedEffect(study.asking, app.sheet, g.account.signedIn) { if (!study.asking && app.sheet == null && !g.account.signedIn) study.dropWish() }
    if (study.asking) DkSheet({ study.asking = false }) {
        val w = study.wish
        Text(w?.word?.let { tr("Save “${DictText.plainWord(it)}” to a list", "„${DictText.plainWord(it)}“ in einer Liste speichern") } ?: tr("Save this collection", "Diese Sammlung speichern"), Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
        Text(tr("Create a free account to make your own word lists. They are saved for you on every device.", "Erstelle ein kostenloses Konto und lege deine eigenen Wortlisten an. Sie sind auf jedem Gerät für dich gespeichert."), Modifier.padding(top = 6.dp, bottom = 16.dp), color = c.mut, style = DkType.sub)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            DkButton({ app.presentSheet(SheetMode.SignIn); study.asking = false }, text = tr("Sign in", "Anmelden"))
            DkButton({ app.presentSheet(SheetMode.SignUp); study.asking = false }, kind = BtnKind.Primary, text = tr("Create free account", "Kostenloses Konto erstellen"))
        }
    }
    val word = study.adding ?: return
    DkSheet({ study.adding = null }) {
        var name by rememberSaveable { mutableStateOf("") }; val lists = study.lists
        fun create() { if (name.isBlank()) app.showToast(app.t("Enter a name", "Name eingeben")) else { study.createList(name, listOf(word)); study.adding = null; app.showToast(app.t("List “${name.trim()}” created", "Liste „${name.trim()}“ erstellt")) } }
        Text(tr("Add “${DictText.plainWord(word)}”", "„${DictText.plainWord(word)}“ hinzufügen"), Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
        Text(if (lists.isEmpty()) tr("Give your first list a name.", "Gib deiner ersten Liste einen Namen.") else tr("Choose a list or make a new one.", "Wähle eine Liste oder erstelle eine neue."), Modifier.padding(top = 5.dp, bottom = 10.dp), color = c.mut, style = DkType.sub)
        for ((id, l) in lists) Row(
            Modifier.fillMaxWidth().clip(DkShapeMd).clickable(role = Role.Button) { study.add(id, word); study.adding = null }.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            LucideIcon(if (word in Cards.words(l)) "check" else "list", size = 18.dp, tint = c.ac)
            Text(Cards.name(l), Modifier.weight(1f), color = c.fg, style = DkType.body)
            Text(number(Cards.words(l).size), color = c.mut, style = DkType.small)
        }
        DkField(name, { name = it.take(80) }, Modifier.padding(top = 8.dp), placeholder = tr("New list …", "Neue Liste …"),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { create() }))
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.End) { DkButton(::create, kind = BtnKind.Primary, icon = "plus", text = tr("New list & add", "Neue Liste & hinzufügen")) }
    }
}
