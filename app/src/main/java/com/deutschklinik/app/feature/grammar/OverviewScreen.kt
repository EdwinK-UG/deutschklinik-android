package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Chip
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.RetryBox
import com.deutschklinik.app.ui.SiteFooter
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.JsText
import com.deutschklinik.core.grammar.Attempt
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.ExerciseMeta
import com.deutschklinik.core.grammar.Group
import java.text.Normalizer

private val ACCENTS = Regex("[\\u0300-\\u036f]")
private fun fold(s: String) = ACCENTS.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), "")

/** `exLabel()`: "Übung 3", or "Extra 1" for the additional ones of a topic. */
fun exerciseLabel(all: List<ExerciseMeta>, vocab: Boolean, id: String): String {
    val x = all.firstOrNull { it.id == id } ?: return ""
    if (!vocab) return "Übung ${all.indexOf(x) + 1}"
    return (if (x.isMore) "Extra " else "Übung ") + (all.filter { it.isMore == x.isMore }.indexOf(x) + 1)
}

private val SECTIONS = mapOf("grs-v" to "Verstehen", "grs-b" to "Beispiele", "grs-u" to "Üben", "grs-s" to "Sprechen", "grs-l" to "Wortliste", "grs-t" to "Tipps", "grs-m" to "Mehr üben")

/** "Weitermachen": the exercise or section where the learner stopped, on this phone, on the website or on the iPhone. [vocab] null: whichever it is. */
@Composable
fun PlaceCard(vocab: Boolean?, modifier: Modifier = Modifier): Boolean {
    val g = LocalGraph.current; val app = LocalApp.current; g.grammar.tick; val cat = g.grammar.catalog ?: return false
    val p = g.grammar.places.current ?: return false; val m = cat.chapters[p.ch]?.takeIf { it.ready && !it.ref && (vocab == null || it.vocab == vocab) } ?: return false
    val xs = cat.exercises(p.ch); val x = p.part?.removePrefix("ue-")?.let { id -> xs.firstOrNull { it.id == id } }
    val where = if (x != null) exerciseLabel(xs, m.vocab, x.id) + " · " + x.title else SECTIONS[p.part] ?: m.kicker
    FeatureCard(m.level, "Weitermachen", (if (m.vocab) "Thema " else "Kapitel ") + m.displayNo + ": " + m.title, where, m.vocab, modifier) { app.openFresh(Route.Chapter(p.ch, p.part), if (m.vocab) Tab.Vocab else Tab.Grammar) }
    return true
}

@Composable
private fun FeatureCard(level: String, eyebrow: String, title: String, text: String, vocab: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Dk.c; val shape = RoundedCornerShape(19.dp)
    Row(modifier.fillMaxWidth().clip(shape).background(c.card).border(1.dp, c.line, shape).clickable(role = Role.Button, onClick = onClick).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(58.dp).clip(DkShapeMd).background(c.acSoft), contentAlignment = Alignment.Center) { LucideIcon(if (vocab) "book-a" else "book-open-text", size = 26.dp, tint = c.ac) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { LevelBadge(level); Eyebrow(eyebrow, color = c.mut) }
            Text(title, Modifier.padding(top = 5.dp, bottom = 2.dp), color = c.fg, style = DkType.fraunces(19.5f, line = 1.2f))
            if (text.isNotEmpty()) Text(text, color = c.mut, style = DkType.inter(14.4f, line = 1.45f))
        }
    }
}

/** The list of all chapters or topics (`overview()`). */
@Composable
fun OverviewScreen(vocab: Boolean) {
    val g = LocalGraph.current; val store = g.grammar; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(g.account.user?.id, again) { store.ensureCatalog(); store.refresh() }
    val cat = store.catalog
    if (cat == null) { Page { if (store.failed) RetryBox(tr("The lessons could not be loaded. Please check your connection and try again.", "Die Kapitel konnten nicht geladen werden. Bitte prüfe die Verbindung und versuche es erneut.")) { again++ } else Loading(text = tr("Loading …", "Wird geladen …")) }; return }
    var level by rememberSaveable { mutableStateOf("") }; var query by rememberSaveable { mutableStateOf("") }
    PieceList(overviewPieces(cat, vocab, level, query, { level = it }, { query = it }), null) {}
}

@Composable
private fun overviewPieces(cat: Catalog, vocab: Boolean, level: String, query: String, setLevel: (String) -> Unit, setQuery: (String) -> Unit): List<Piece> {
    val g = LocalGraph.current; val store = g.grammar; val app = LocalApp.current; store.tick
    val groups = remember(cat, vocab) { cat.groups.filter { it.vocab == vocab } }; val tab = if (vocab) "v:" else "g:"; val q = fold(JsText.trim(query)); val searching = q.isNotEmpty() || level.isNotEmpty()
    fun isOpen(x: Group) = searching || (store.folded(tab + x.title) ?: x.open)
    return buildList {
        add(Piece("top") { TopCard(cat, groups, vocab) })
        add(Piece("place") { if (!PlaceCard(vocab, Modifier.padding(bottom = 18.dp))) {
            if (vocab) FeatureCard("A1", "Hier anfangen", "Thema 1: Person", "Themen für A1, A2, B1 und C1 – mit Wortliste, Bildern, Aussprache und Übungen. Wählen Sie Wörter aus und machen Sie daraus mit einem Klick Lernkarten.", true, Modifier.padding(bottom = 18.dp)) { app.open(Route.Chapter(201)) }
            else FeatureCard("A1", "Hier anfangen", "Kapitel 1: Personalpronomen", "Kapitel von A1 bis C1 – mit Erklärungen, Beispielen, Übungen, Sprechtraining und Spiel. Dazu Verblisten mit Trainer.", false, Modifier.padding(bottom = 18.dp)) { app.open(Route.Chapter(1)) }
        } })
        add(Piece("filter") {
            Column(Modifier.padding(bottom = 12.dp)) {
                ChipRow { Chip("Alle", level.isEmpty(), { setLevel("") }); for (l in Level.entries) Chip(l.name, level == l.name, { setLevel(l.name) }, icon = if (g.account.canOpen(l)) null else "lock") }
                DkField(query, setQuery, Modifier.padding(top = 5.dp), placeholder = if (vocab) "Thema suchen, z. B. Familie" else "Thema suchen, z. B. Perfekt", shape = RoundedCornerShape(24.dp), trailing = if (query.isEmpty()) null else ({ IconBtn("x", app.t("Clear", "Löschen"), { setQuery("") }, size = 17.dp) }))
            }
        })
        add(Piece("bar") {
            FlowRow(Modifier.fillMaxWidth().padding(bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Inhalt", Modifier.weight(1f).semantics { heading() }, color = Dk.c.fg, style = DkType.fraunces(19.2f))
                fun all(open: Boolean) = store.fold(groups.associate { (tab + it.title) to open } + groups.flatMap { it.chapters }.associate { "c:${it.n}" to open })
                IconBtn("chevrons-up-down", "Alles aufklappen", { all(true) }, border = true, size = 17.dp); IconBtn("chevrons-down-up", "Alles zuklappen", { all(false) }, border = true, size = 17.dp)
            }
        })
        var shown = 0
        for (x in groups) {
            val cs = x.chapters.filter { (level.isEmpty() || it.level == level) && (q.isEmpty() || fold(it.title + " " + it.kicker + " " + x.title).contains(q)) }
            if (cs.isEmpty() && searching && !(x.soon && level == x.lv)) continue
            shown++
            val own = x.lv ?: x.chapters.map { it.level }.distinct().singleOrNull(); val lv = Level.of(own)
            if (lv != null && !x.soon && !g.account.canOpen(lv) && x.chapters.none(store::allowed)) { add(Piece("g:" + x.title) { LockedGroup(x, lv) }); continue }
            val open = isOpen(x)
            add(Piece("g:" + x.title) { Column { Slice(true, !open, Dk.c.card, Dk.c.line, 0.dp) { GroupHead(x, open) { store.fold(mapOf((tab + x.title) to !open)) } }; if (!open) Spacer(Modifier.height(10.dp)) } })
            if (!open) continue
            if (x.soon) add(Piece("s:" + x.title) { Text("Die Themen für ${x.lv} sind in Arbeit.", Modifier.padding(14.dp), color = Dk.c.mut, style = DkType.sub) })
            cs.forEach { m -> add(Piece("c:${m.n}") { Slice(false, false, Dk.c.card, Dk.c.line, 8.dp) { ChapterRow(cat, x, m) } }) }
            add(Piece("e:" + x.title) { Column { Slice(false, true, Dk.c.card, Dk.c.line, 0.dp) { Spacer(Modifier.height(11.dp)) }; Spacer(Modifier.height(10.dp)) } })
        }
        if (shown == 0) add(Piece("none") { Text("Kein Thema gefunden.", Modifier.padding(vertical = 14.dp), color = Dk.c.mut, style = DkType.sub) })
        add(Piece("footer") { SiteFooter() })
    }
}

@Composable
private fun TopCard(cat: Catalog, groups: List<Group>, vocab: Boolean) {
    val c = Dk.c; val g = LocalGraph.current; val app = LocalApp.current; val store = g.grammar; val chapters = groups.filter { !it.ref }.flatMap { it.chapters }
    store.tick; val done = store.results.attempts.filter { cat.chapters[it.ch]?.vocab == vocab && store.passed(it) }.distinctBy { "${it.ch}/${it.ex}" }.size
    @Composable fun words(m: Modifier) = Column(m) {
        Eyebrow("A1 · A2 · B1 · B2 · C1", color = c.creamInk)
        Text(if (vocab) "Wortschatz" else "Grammatik", Modifier.padding(top = 4.dp, bottom = 7.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(32f, FontWeight.Medium, 1.05f, -0.035f))
        Text(if (vocab) "Die Wörter für jedes Niveau, nach Themen geordnet – mit Wortliste, Bildern, Aussprache, echten Beispielsätzen auf Deutsch und Englisch und Übungen." else "Alle Themen von A1 bis C1 – mit Bildern, Beispielen zum Anhören und Übungen, die sofort sagen, was richtig ist.", Modifier.widthIn(max = 360.dp), color = c.creamInk, style = DkType.inter(15.2f, line = 1.65f))
        FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Stat(chapters.size, if (vocab) "Themen" else "Kapitel"); Stat(chapters.count { it.ready }, "schon fertig"); Stat(done, "Übungen bestanden →") { app.open(Route.Progress(vocab)) }
        }
    }
    val art = if (vocab) cat.vcoverSVG else cat.coverSVG
    Column(Modifier.padding(bottom = 18.dp)) {
        SyncNotice()
        if (LocalWide.current) Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) { words(Modifier.weight(1.25f)); art?.let { SvgImage(it, Modifier.weight(1f)) } }
        else Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp)) { art?.let { SvgImage(it, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 320.dp).fillMaxWidth()); Spacer(Modifier.height(16.dp)) }; words(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun Stat(n: Int, text: String, onClick: (() -> Unit)? = null) {
    val c = Dk.c
    Box(Modifier.heightIn(min = if (onClick != null) 48.dp else 0.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier), contentAlignment = Alignment.CenterStart) {
        Row(Modifier.clip(DkShapeMd).background(c.card).padding(horizontal = 11.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Text("$n", color = c.fg, style = DkType.inter(16f, FontWeight.Bold, 1.3f)); Text(text, color = c.mut, style = DkType.inter(12.8f, line = 1.3f)) }
    }
}

@Composable
private fun GroupBadge(x: Group, icon: String) { val c = Dk.c; Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(if (c.dark) c.hue(x.hue, .30f, .20f) else c.hue(x.hue, .70f, .94f)), contentAlignment = Alignment.Center) { LucideIcon(icon, size = 17.dp, tint = if (c.dark) c.hue(x.hue, .60f, .70f) else c.hue(x.hue, .55f, .42f)) } }

@Composable
private fun GroupHead(x: Group, open: Boolean, toggle: () -> Unit) {
    val c = Dk.c; val store = LocalGraph.current.grammar; store.tick; val state = if (open) tr("open", "geöffnet") else tr("closed", "geschlossen")
    val done = x.chapters.count { m -> m.ready && store.progress(m.n).let { it.second > 0 && it.first == it.second } }
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(role = Role.Button, onClick = toggle).semantics { stateDescription = state }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        GroupBadge(x, x.icon)
        Column(Modifier.weight(1f)) {
            Text(x.title, color = c.fg, style = DkType.fraunces(17.9f, line = 1.25f))
            Text(if (x.soon) "kommt bald" else "${x.chapters.size} ${if (x.vocab) "Themen" else "Kapitel"}" + if (done > 0) " · $done geschafft" else "", color = c.mut, style = DkType.inter(12.5f, line = 1.4f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { for (l in x.levels) LevelBadge(l) }
        LucideIcon("chevron-down", Modifier.rotate(if (open) 180f else 0f), size = 18.dp, tint = c.mut)
    }
}

@Composable
private fun LockedGroup(x: Group, l: Level) {
    val c = Dk.c; val g = LocalGraph.current; val pending = g.account.isPending(l)
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(DkShapeLg).background(c.panel).dashed(c.line, 18.dp).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        GroupBadge(x, "lock")
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { Text(x.title, Modifier.weight(1f, fill = false), color = c.mut, style = DkType.fraunces(17.9f, line = 1.25f)); LevelBadge(l.name) }
            Text("${x.chapters.size} ${if (x.vocab) "Themen" else "Kapitel"} · " + if (pending) tr("waiting for your teacher", "wartet auf Freischaltung") else tr("locked", "gesperrt"), color = c.mut, style = DkType.inter(12.8f, line = 1.4f))
        }
        if (!pending) DkButton({ g.account.locked = l }, small = true, text = if (g.account.profile?.orgId != null) tr("Ask", "Anfragen") else tr("Enroll", "Einschreiben"))
    }
}

@Composable
private fun ChapterRow(cat: Catalog, x: Group, m: ChapterMeta) {
    val c = Dk.c; val g = LocalGraph.current; val app = LocalApp.current; val store = g.grammar; store.tick; val ok = m.ready && cat.exercisesByChapter.containsKey(m.n.toString()); val may = store.allowed(m); val key = "c:${m.n}"; val open = ok && may && store.folded(key) == true
    val (done, all) = if (ok) store.progress(m.n) else (0 to 0); val shape = RoundedCornerShape(14.dp); val more = tr("Show contents", "Inhalt zeigen"); val state = if (open) tr("open", "geöffnet") else tr("closed", "geschlossen")
    Column(Modifier.padding(top = 6.dp).alpha(if (ok && may) 1f else .6f).clip(shape).background(c.card).border(1.dp, if (open) androidx.compose.ui.graphics.lerp(c.line, c.ac, .4f) else c.line, shape)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(enabled = ok, role = Role.Button) { if (may) app.open(Route.Chapter(m.n)) else g.account.locked = Level.of(m.level) ?: Level.A1 }.padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(m.displayNo, Modifier.widthIn(min = 30.dp), color = c.hue(x.hue, .55f, if (c.dark) .65f else .42f), style = DkType.fraunces(19.5f, FontWeight.Bold), textAlign = TextAlign.Center)
                Column(Modifier.weight(1f)) { Text(m.title, color = c.fg, style = DkType.inter(14.6f, FontWeight.Bold, 1.3f)); if (m.kicker.isNotEmpty()) Text(m.kicker, color = c.mut, style = DkType.inter(12.6f, line = 1.4f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    LevelBadge(m.level)
                    if (all > 0 && done == all) LucideIcon("circle-check", Modifier.semantics { contentDescription = "Alle Übungen bestanden" }, size = 16.dp, tint = c.ok) else if (done > 0) Text("$done/$all", color = c.ok, style = DkType.inter(12f, FontWeight.Bold, 1.3f)) else if (ok && !may) LucideIcon("lock", size = 14.dp, tint = c.mut)
                }
            }
            if (ok && may) IconBtn("chevron-down", more, { store.fold(mapOf(key to !open)) }, Modifier.semantics { stateDescription = state }.rotate(if (open) 180f else 0f), size = 17.dp) else Spacer(Modifier.width(8.dp))
        }
        if (open) ChapterContents(cat, m)
    }
}

@Composable
private fun ChapterContents(cat: Catalog, m: ChapterMeta) {
    val c = Dk.c; val app = LocalApp.current; val store = LocalGraph.current.grammar; val xs = cat.exercises(m.n)
    @Composable fun line(part: String, icon: String?, label: String?, text: String, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { app.open(Route.Chapter(m.n, part)) }.padding(horizontal = 9.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) LucideIcon(icon, size = 15.dp, tint = c.mut); if (label != null) Text(label, color = c.ac, style = DkType.inter(12f, FontWeight.Bold, 1.3f)); Text(text, Modifier.weight(1f), color = c.fg, style = DkType.inter(13.9f, line = 1.35f)); end()
    }
    Hairline(color = c.line)
    Column(Modifier.fillMaxWidth().background(c.panel).padding(horizontal = 6.dp, vertical = 5.dp)) {
        if (m.vocab) { line("grs-l", "list", null, "Wortliste"); line("grs-t", "lightbulb", null, "Tipps") } else { line("grs-v", "lightbulb", null, "Verstehen"); line("grs-b", "quote", null, "Beispiele") }
        for (x in xs) line("ue-${x.id}", null, exerciseLabel(xs, m.vocab, x.id), x.title) {
            val b = store.results.best(m.n, x.id)
            if (!x.isGraded) Text("ohne Note", color = c.mut, style = DkType.inter(12f)) else if (store.passed(b)) LucideIcon("circle-check", Modifier.semantics { contentDescription = "bestanden" }, size = 15.dp, tint = c.ok) else if (b != null) Text("${b.percent} %", color = c.mut, style = DkType.inter(12f))
        }
        line("grs-s", "mic", null, "Sprechen")
    }
}

/** "Mein Fortschritt" (`progressView()`): the best result of every exercise. */
@Composable
fun ProgressScreen(vocab: Boolean) {
    val g = LocalGraph.current; val store = g.grammar; val app = LocalApp.current; var ready by remember { mutableStateOf(false) }
    LaunchedEffect(g.account.user?.id) { store.ensureCatalog(); if (g.account.signedIn) { store.results.pull(); store.refresh() }; ready = true }
    val cat = store.catalog; store.tick
    if (cat == null || !ready) { Page { BackLink(vocab); Loading(text = tr("Loading results …", "Ergebnisse werden geladen …")) }; return }
    val mine = g.account.profile?.takeIf { !it.isStaff }?.level; val pass = Math.round(store.pass * 100).toInt(); val tries = remember(store.tick) { store.results.attempts.groupBy { "${it.ch}/${it.ex}" } }
    val pieces = buildList {
        add(Piece("top") { Column {
            BackLink(vocab); PageTitle("Mein Fortschritt · " + if (vocab) "Wortschatz" else "Grammatik", Modifier.padding(top = 8.dp, bottom = 8.dp)); SyncNotice()
            Text((if (g.account.signedIn) tr("Your results are saved in your account and available on all your devices.", "Deine Ergebnisse werden in deinem Konto gespeichert und sind auf allen Geräten da.") else tr("You are not signed in: results are stored only on this device. Sign in to save them in your account.", "Du bist nicht angemeldet: Die Ergebnisse sind nur auf diesem Gerät gespeichert. Melde dich an, dann werden sie in deinem Konto gesichert.")) + " " + tr("An exercise is passed from $pass % correct answers.", "Bestanden ist eine Übung ab $pass % richtigen Antworten."), color = Dk.c.mut, style = DkType.sub)
            if (!g.account.signedIn) DkButton({ app.presentSheet(SheetMode.SignIn) }, Modifier.padding(top = 9.dp), kind = BtnKind.Primary, icon = "user-round", text = tr("Sign in", "Anmelden"))
            if (mine != null) Text(tr("Your grade counts the ${if (vocab) "topics" else "chapters"} at your level ${mine.name} (and your teacher's assignments).", "Für deine Note zählen die ${if (vocab) "Themen" else "Kapitel"} auf deinem Niveau ${mine.name} (dazu die Aufgaben deiner Lehrkraft)."), Modifier.padding(top = 8.dp), color = Dk.c.mut, style = DkType.small)
            Spacer(Modifier.height(12.dp))
        } })
        for (m in cat.groups.filter { it.vocab == vocab }.flatMap { it.chapters }.filter { it.ready && (mine == null || it.level == mine.name || Level.of(it.level) == null) }) {
            val xs = cat.exercises(m.n).filter { it.isGraded }; if (xs.isEmpty()) continue
            add(Piece("h${m.n}") { Slice(true, false, Dk.c.panel, Dk.c.line, 0.dp) { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { app.open(Route.Chapter(m.n)) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text((if (m.vocab) "Thema ${m.displayNo}" else if (m.ref) "Nachschlagen" else "Kapitel ${m.displayNo}") + " · " + m.title, Modifier.weight(1f).semantics { heading() }, color = Dk.c.fg, style = DkType.inter(14f, FontWeight.Bold, 1.35f)); LevelBadge(m.level)
            } } })
            xs.forEachIndexed { i, x -> add(Piece("p${m.n}/${x.id}") { Column { Slice(false, i == xs.lastIndex, Dk.c.card, Dk.c.line, 0.dp) { ProgressRow(x, tries["${m.n}/${x.id}"].orEmpty(), pass, i == xs.lastIndex) { app.open(Route.Chapter(m.n, "ue-${x.id}")) } }; if (i == xs.lastIndex) Spacer(Modifier.height(11.dp)) } }) }
        }
        add(Piece("footer") { SiteFooter() })
    }
    PieceList(pieces, null) {}
}

@Composable
private fun ProgressRow(x: ExerciseMeta, tries: List<Attempt>, pass: Int, last: Boolean, onClick: () -> Unit) {
    val c = Dk.c; val store = LocalGraph.current.grammar; val b = tries.maxByOrNull { it.ratio }; val ok = store.passed(b); val latest = tries.maxOfOrNull { it.at }
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(x.title, Modifier.weight(1f), color = c.fg, style = DkType.inter(14.4f, line = 1.35f))
            if (b == null) Text("noch nicht geübt", color = c.mut, style = DkType.inter(12.5f)) else if (ok) Pill("bestanden", androidx.compose.ui.graphics.lerp(c.card, c.ok, .15f), c.ok, "check") else Pill("unter $pass %", androidx.compose.ui.graphics.lerp(c.card, c.warn, .15f), c.warn)
        }
        if (b != null) {
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(c.line2)) { Box(Modifier.fillMaxWidth(b.ratio.toFloat().coerceIn(0f, 1f)).height(7.dp).clip(CircleShape).background(if (ok) c.ok else c.warn)) }
            Text("${b.percent} % (${b.score}/${b.total}) · ${tries.size} ${if (tries.size == 1) "Versuch" else "Versuche"}" + (latest?.let { " · zuletzt " + java.text.SimpleDateFormat("d.M.yyyy", java.util.Locale.GERMANY).format(java.util.Date(it)) } ?: ""), color = c.mut, style = DkType.inter(12.5f))
        }
        if (!last) Hairline(color = c.line2)
    }
}
