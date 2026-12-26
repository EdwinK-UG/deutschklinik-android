package com.deutschklinik.app.feature.dictionary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.ArticleBadge
import com.deutschklinik.app.ui.Chip
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Disclose
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.RetryBox
import com.deutschklinik.app.ui.SiteArt
import com.deutschklinik.app.ui.Syllables
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.dictionary.AiEntry
import com.deutschklinik.core.dictionary.DictIndex
import com.deutschklinik.core.dictionary.Headword
import com.deutschklinik.core.dictionary.Topic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

@Composable
fun number(n: Int): String = NumberFormat.getIntegerInstance(if (LocalApp.current.lang.code == "de") Locale.GERMANY else Locale.UK).format(n)

/** Loads the word index and shows [content] once it is there. */
@Composable
fun WithDictionary(content: @Composable (DictIndex) -> Unit) {
    val store = LocalGraph.current.dictionary
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { store.ensureCore() }
    val index = store.index
    when {
        index != null -> content(index)
        store.state == DictionaryStore.State.Failed -> RetryBox(
            tr("The dictionary couldn't be loaded. Please check your internet connection.", "Das Wörterbuch konnte nicht geladen werden. Bitte prüfe die Internetverbindung."), Modifier.padding(top = 20.dp),
        ) { scope.launch { store.ensureCore() } }
        else -> {
            val p = (store.state as? DictionaryStore.State.Loading)?.progress
            Loading(text = tr("Loading dictionary …", "Wörterbuch wird geladen …") + if (p != null && p > 0 && p < 1) " ${(p * 100).toInt()} %" else "")
        }
    }
}

/** The dictionary's start page (`viewHome()`, `index.html:661-731`). */
@Composable
fun SearchScreen(header: @Composable () -> Unit = {}) {
    val app = LocalApp.current
    val g = LocalGraph.current
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(app.pendingQuery) { app.pendingQuery?.let { query = it; app.pendingQuery = null } }
    Page {
        header()
        // While someone is looking for a word, the results get the room above the keyboard.
        if (query.isBlank()) SearchHero()
        SearchField(query, { query = it }, Modifier.padding(top = if (query.isBlank()) 10.dp else 0.dp, bottom = 12.dp))
        WithDictionary { index ->
            if (query.isNotBlank()) Suggestions(index, query) { app.open(Route.Word(it), Tab.Words) }
            else Discover(index, g)
        }
    }
}

@Composable
private fun SearchHero() {
    val c = Dk.c
    Text(
        buildAnnotatedString {
            append(tr("A word opens\na ", "Ein Wort.\nEine "))
            withStyle(SpanStyle(color = c.ac, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium)) { append(tr("world.", "neue Welt.")) }
        },
        Modifier.padding(top = 14.dp, bottom = 10.dp).semantics { heading() }, color = c.fg, style = DkType.hero,
    )
    Text(tr("German words. English meanings. New connections.", "Deutsche Wörter. Englische Bedeutungen. Neue Verbindungen."), Modifier.widthIn(max = 480.dp).padding(bottom = 8.dp), color = c.mut, style = DkType.body)
}

@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, onSearch: (() -> Unit)? = null) {
    val g = LocalGraph.current
    val app = LocalApp.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    fun submit() {
        onSearch?.invoke()
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            if (!g.dictionary.ensureCore()) return@launch
            val hit = withContext(Dispatchers.Default) { g.dictionary.index?.search(q, 1) }?.firstOrNull()
            focus.clearFocus()
            if (hit != null) app.open(Route.Word(hit.word), Tab.Words)
        }
    }
    Box(modifier.shadow(if (compact) 0.dp else 10.dp, DkShapeLg, ambientColor = Dk.c.fg.copy(alpha = .10f), spotColor = Dk.c.fg.copy(alpha = .16f))) {
        DkField(
            query, onQuery, placeholder = tr("Search for a word …", "Wort suchen …"), shape = if (compact) DkShapeMd else DkShapeLg,
            style = DkType.inter(if (compact) 15.5f else 16.5f, line = 1.35f),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            trailing = {
                if (query.isEmpty()) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LucideIcon("search", size = 20.dp, tint = Dk.c.mut) }
                else IconBtn("x", tr("Clear search", "Suche leeren"), { onQuery("") }, size = 18.dp)
            },
        )
    }
}

/** Results while typing; a word nobody has yet can be asked for (`bindSearchBox()`). */
@Composable
fun Suggestions(index: DictIndex, query: String, onOpen: (String) -> Unit) {
    val c = Dk.c
    val hits by produceState<List<Headword>?>(null, index, query) { value = withContext(Dispatchers.Default) { index.search(query, 40) } }
    val list = hits ?: return
    val focus = LocalFocusManager.current
    if (list.isEmpty() && !AiEntry.canAskFor(query)) {
        Text(tr("No matching words.", "Keine passenden Wörter."), Modifier.padding(vertical = 14.dp), color = c.mut, style = DkType.sub)
        return
    }
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.card).border(1.dp, c.line, shape).padding(vertical = 5.dp)) {
        if (list.isEmpty()) {
            val word = query.trim()
            val ask = rememberEntryRequest()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { focus.clearFocus(); ask(word) }.padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                LucideIcon("sparkles", size = 20.dp, tint = c.ac)
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("„$word“") }
                    append(tr(" is not in the dictionary.\n", " ist nicht im Wörterbuch.\n"))
                    withStyle(SpanStyle(color = c.ac, fontWeight = FontWeight.SemiBold)) { append(tr("Create an entry with AI", "Eintrag mit KI erstellen")) }
                    append(tr(" – with real example sentences", " – mit echten Beispielsätzen"))
                }, color = c.fg, style = DkType.sub)
            }
        } else for (e in list) Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { focus.clearFocus(); onOpen(e.word) }.padding(horizontal = 15.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(c.article(e.article)))
            Text(e.word, Modifier.weight(1f), color = c.fg, style = DkType.news(17.5f, weight = FontWeight.Bold, line = 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(e.article, Headword.POS_LABELS[e.pos].orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), color = c.mut, style = DkType.inter(12f))
        }
    }
}

@Composable
private fun Discover(index: DictIndex, g: com.deutschklinik.app.AppGraph) {
    val app = LocalApp.current
    val c = Dk.c
    val open = { w: String -> app.open(Route.Word(w), Tab.Words) }
    val recent = g.dictionary.recent.filter(index::contains).take(5)
    if (recent.isNotEmpty()) ChipRow(Modifier.padding(top = 2.dp, bottom = 6.dp)) {
        Text(tr("Recent", "Zuletzt").uppercase(), color = c.mut, style = DkType.eyebrow)
        for (w in recent) Chip(w, onClick = { open(w) })
    }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Follow your curiosity.", "Folge deiner Neugier."), Modifier.weight(1.3f).semantics { heading() }, color = c.fg, style = DkType.fraunces(21.6f, line = 1.3f, tracking = -.025f))
        Text(tr("A few places to begin", "Ein paar erste Entdeckungen"), Modifier.weight(1f, fill = false), color = c.mut, style = DkType.inter(12.5f))
    }
    val gallery = remember(index) { DictIndex.FEATURED.mapNotNull(index::topic).ifEmpty { index.topics.take(6) } }
    Grid(gallery, if (LocalWide.current) 3 else 2, 10.dp) { t, m -> TopicCard(t, index.counts[t.id] ?: 0, m) }
    var all by rememberSaveable { mutableStateOf(false) }
    Hairline(Modifier.padding(top = 20.dp))
    Disclose(tr("All topics", "Alle Themen") + " · ${index.topics.size}", all, { all = !all }) { TopicGrid(index, Modifier.padding(top = 4.dp, bottom = 14.dp)) }

    val today = remember(index) { index.wordOfDay() }
    if (today != null) {
        Hairline(Modifier.padding(top = 18.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(DkShapeMd).clickable(role = Role.Button) { open(today.word) }.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Eyebrow(tr("A word for today", "Dein Wort für heute"), color = c.mut)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (today.article.isNotEmpty()) ArticleBadge(today.article, size = 13.5f)
                    Syllables(today.syllables, DkType.fraunces(26f, line = 1.2f), Modifier.weight(1f, fill = false))
                    LucideIcon("arrow-up-right", size = 21.dp, tint = c.fg)
                }
            }
            SpeakButton(g.speaker.playing == today.plain, tr("Hear today’s word", "Heutiges Wort anhören")) { g.speaker.word(today.word) }
        }
        Hairline()
    }
    OfflineSection(index, g)
}

@Composable
private fun OfflineSection(index: DictIndex, g: com.deutschklinik.app.AppGraph) {
    val c = Dk.c
    var open by rememberSaveable { mutableStateOf(false) }
    Disclose(tr("Offline dictionary", "Offline-Wörterbuch"), open, { open = !open }, Modifier.padding(top = 10.dp)) {
        when (val s = g.english.offline) {
            is EnglishStore.Offline.Saving -> Column(Modifier.widthIn(max = 420.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator({ s.progress }, Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = c.ac, trackColor = c.line, drawStopIndicator = {})
                Text(tr("Saving dictionary …", "Wörterbuch wird gespeichert …") + " ${(s.progress * 100).toInt()} %", color = c.mut, style = DkType.small)
            }
            EnglishStore.Offline.Saved -> Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                LucideIcon("circle-check", size = 17.dp, tint = c.ok)
                Text(tr("Dictionary saved on this device", "Wörterbuch auf diesem Gerät gespeichert"), color = c.fg, style = DkType.small)
            }
            else -> {
                DkButton({ g.english.saveForOffline(g.dictionary) }, small = true, icon = "download", text = tr("Save for offline use", "Offline speichern") + " (" + tr("about", "etwa") + " 25 MB)")
                if (s == EnglishStore.Offline.Failed) Text(tr("Download failed. Please try again online.", "Download fehlgeschlagen. Bitte online erneut versuchen."), Modifier.padding(top = 4.dp), color = c.bad, style = DkType.small)
            }
        }
        Text(number(index.mainCount) + " " + tr("headwords", "Stichwörter"), Modifier.padding(top = 4.dp, bottom = 8.dp), color = c.mut, style = DkType.small)
    }
}

@Composable
fun SpeakButton(playing: Boolean, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    IconBtn(if (playing) "audio-lines" else "volume-2", label, onClick, modifier, tint = if (playing) Dk.c.ac else Dk.c.mut, size = 19.dp, background = Dk.c.card, border = true)

/** Equal columns in a scrolling page; rows get the height of their tallest card. */
@Composable
fun <T> Grid(items: List<T>, columns: Int, gap: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, cell: @Composable (T, Modifier) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(columns)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (x in row) cell(x, Modifier.weight(1f).fillMaxHeight())
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

fun topicArt(id: String): String = when (id) { "essen" -> "food"; "natur" -> "nature"; "reisen" -> "travel"; "arbeit" -> "work"; "gefuehle" -> "heart"; "tiere" -> "animal"; else -> "words" }

/** `CICON`, `index.html:753-759`. */
private val TOPIC_ICONS = ("essen:utensils familie:users koerper:person-standing gesundheit:stethoscope gefuehle:heart charakter:drama denken:brain sprache:message-circle " +
    "bildung:graduation-cap arbeit:briefcase geld:euro wirtschaft:trending-up recht:scale politik:landmark militaer:shield religion:church kunst:palette musik:music sport:trophy " +
    "freizeit:dice-5 reisen:luggage verkehr:car stadt:building-2 wohnen:house kleidung:shirt natur:mountain tiere:paw-print pflanzen:leaf wetter:cloud-sun zeit:clock zahlen:hash " +
    "farben:shapes technik:cog computer:laptop wissenschaft:microscope landwirt:tractor werkzeug:wrench haushalt:cooking-pot beziehung:heart-handshake gesellschaft:users-round " +
    "gefahr:triangle-alert bewegung:compass geografie:globe geschichte:scroll material:layers mengen:package abstrakt:sparkles verwaltung:folder-open alltag:list-checks kommunikation:phone")
    .split(' ').associate { it.substringBefore(':') to it.substringAfter(':') }
fun topicIcon(id: String): String = TOPIC_ICONS[id] ?: "tag"

@Composable
private fun TopicCard(t: Topic, count: Int, modifier: Modifier) {
    val app = LocalApp.current
    val c = Dk.c
    Column(
        modifier.clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).clickable(role = Role.Button) { app.open(Route.Category(t.id), Tab.Words) }.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 13.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SiteArt(topicArt(t.id), Modifier.heightIn(max = 112.dp)) }
        Text(t.label, color = c.fg, style = DkType.inter(13.5f, FontWeight.SemiBold, 1.4f))
        WordCount(count)
    }
}

@Composable
private fun WordCount(count: Int) = Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(number(count) + " " + tr("words", "Wörter"), color = Dk.c.mut, style = DkType.inter(12f, line = 1.4f))
    LucideIcon("arrow-up-right", size = 12.dp, tint = Dk.c.mut)
}

/** All 50 topics as small rows with icons (`cardCat()`). */
@Composable
fun TopicGrid(index: DictIndex, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val c = Dk.c
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f
    Grid(index.topics, if (LocalWide.current) 3 else if (large) 1 else 2, 8.dp, modifier) { t, m ->
        Row(
            m.heightIn(min = 60.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd).clickable(role = Role.Button) { app.open(Route.Category(t.id), Tab.Words) }.padding(horizontal = 11.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            LucideIcon(topicIcon(t.id), size = 18.dp, tint = c.mut)
            Column {
                Text(t.label, color = c.fg, style = DkType.inter(13f, FontWeight.SemiBold, 1.3f))
                Text(number(index.counts[t.id] ?: 0) + " " + tr("words", "Wörter"), color = c.mut, style = DkType.inter(11.5f, line = 1.4f))
            }
        }
    }
}

/** One topic with its words (`viewCat()`). */
@Composable
fun TopicScreen(id: String) = Page {
    val app = LocalApp.current
    val c = Dk.c
    Row(Modifier.padding(top = 2.dp)) { DkButton({ app.back() }, small = true, icon = "arrow-left", text = tr("Dictionary", "Wörterbuch")) }
    WithDictionary { index ->
        val words by produceState<List<Headword>?>(null, index, id) { value = withContext(Dispatchers.Default) { index.wordsIn(id) } }
        var filter by rememberSaveable { mutableStateOf("") }
        var limit by rememberSaveable { mutableStateOf(60) }
        val all = words
        if (all == null) { Loading(); return@WithDictionary }
        val shown = remember(all, filter) { val f = com.deutschklinik.core.dictionary.DictText.fold(filter); if (f.isEmpty()) all else all.filter { f in com.deutschklinik.core.dictionary.DictText.fold(it.word) } }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Eyebrow(tr("Explore a little", "Ein bisschen entdecken"))
                Text(index.topic(id)?.label ?: id, Modifier.padding(vertical = 8.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(32f, line = 1.1f, tracking = -.03f))
                Text("${shown.size} " + tr("words", "Wörter"), color = c.mut, style = DkType.small)
            }
            SiteArt(topicArt(id), Modifier.widthIn(max = 118.dp))
        }
        DkField(filter, { filter = it; limit = 60 }, Modifier.padding(bottom = 16.dp), label = tr("Find a word in this collection", "Ein Wort in dieser Sammlung finden"), placeholder = tr("Find a word …", "Ein Wort finden …"),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search))
        if (shown.isEmpty()) Text(tr("No matching words.", "Keine passenden Wörter."), color = c.mut, style = DkType.sub)
        val g = LocalGraph.current; val name = index.topic(id)?.label ?: id
        if (!g.account.isOff(com.deutschklinik.app.state.Feature.Lists)) DkButton({ g.study.saveTopic(id, name, all.map { it.word }) }, Modifier.padding(bottom = 14.dp), small = true, icon = "list-plus", text = tr("Save collection", "Sammlung speichern"))
        Grid(shown.take(limit), if (LocalWide.current) 2 else 1, 9.dp) { e, m -> WordRow(e, m) { app.open(Route.Word(e.word), Tab.Words) } }
        if (shown.size > limit) DkButton({ limit += 60 }, Modifier.padding(top = 14.dp), text = tr("More words", "Weitere Wörter"))
    }
}

/** `.wrow`: a word with its article's colour. */
@Composable
fun WordRow(e: Headword, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Dk.c
    Row(
        modifier.fillMaxWidth().heightIn(min = 50.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(e.article, e.plain).filter { it.isNotEmpty() }.joinToString(" ") }.padding(horizontal = 15.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c.article(e.article)))
        Text(e.word, color = c.fg, style = DkType.news(17.5f, weight = FontWeight.Bold, line = 1.3f))
    }
}
