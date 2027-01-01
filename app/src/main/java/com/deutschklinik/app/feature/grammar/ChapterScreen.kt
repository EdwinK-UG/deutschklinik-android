package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.film.HeroFilmSection
import com.deutschklinik.app.feature.film.OpeningVideoCard
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.feature.vocabulary.TopicPage
import com.deutschklinik.app.feature.vocabulary.WorldPage
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkSelect
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalReducedMotion
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.RetryBox
import com.deutschklinik.app.ui.ScrollToTopEffect
import com.deutschklinik.app.ui.SiteFooter
import com.deutschklinik.app.ui.SvgImage
import com.deutschklinik.app.ui.pageBackground
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.JsText
import com.deutschklinik.core.grammar.Block
import com.deutschklinik.core.grammar.Chapter
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.Grader
import com.deutschklinik.core.grammar.Markup
import com.deutschklinik.core.grammar.SpeakSection
import kotlinx.coroutines.launch

/** One piece of a long page. A chapter is a list of these, so only what is on screen gets drawn. */
class Piece(val key: String, val sticky: Boolean = false, val content: @Composable () -> Unit)

@Composable
fun ChapterScreen(route: Route.Chapter) {
    val g = LocalGraph.current; val app = LocalApp.current; val store = g.grammar; val n = route.n
    var o by remember(n) { mutableStateOf(store.kept(n)) }; var problem by remember(n) { mutableStateOf<LessonProblem.Kind?>(null) }; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(n, g.account.user?.id, g.account.profile?.unlocked, g.site.openAccess, again) {
        problem = null; if (store.kept(n) == null) o = null
        if (!store.ensureCatalog()) { problem = LessonProblem.Kind.Unavailable; return@LaunchedEffect }
        try { o = store.chapter(n); store.note(n, route.part); g.grammar.refresh() } catch (e: LessonProblem) { problem = e.kind; o = null }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Grammar", "chapter $n", e); problem = LessonProblem.Kind.Unavailable }
    }
    val m = store.catalog?.chapters?.get(n); val open = o
    if (open != null) { if (open.chapter.isVocab) VocabScreen(open, m, route.part) else ChapterPage(open, m, route.part) }
    else if (problem == null) Page(footer = false) { BackLink(m?.vocab == true); Loading(text = tr("Loading lesson …", "Kapitel wird geladen …")) }
    else ChapterProblem(m, n, problem!!) { again++ }
}

@Composable
fun BackLink(vocab: Boolean, words: LessonWords? = null) {
    val app = LocalApp.current
    DkButton({ if (!app.back()) app.tab = Tab.Start }, small = true, icon = "arrow-left", text = if (vocab) "Wortschatz" else (words?.invoke("Grammatik") ?: "Grammatik"))
}

@Composable
private fun ChapterProblem(m: ChapterMeta?, n: Int, kind: LessonProblem.Kind, retry: () -> Unit) = Page {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c; val vocab = m?.vocab == true; val l = m?.level.orEmpty()
    BackLink(vocab)
    if (kind == LessonProblem.Kind.Unavailable) { Spacer(Modifier.height(14.dp)); RetryBox(tr("The lesson could not be loaded. Please check your connection and try again.", "Das Kapitel konnte nicht geladen werden. Bitte prüfe die Verbindung und versuche es erneut."), onRetry = retry); return@Page }
    Column(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(56.dp).clip(DkShapeLg).background(c.acSoft), contentAlignment = Alignment.Center) { LucideIcon(if (kind == LessonProblem.Kind.NotReady) "hourglass" else "lock", size = 26.dp, tint = c.ac) }
        val school = g.account.profile?.orgId != null
        Text(when (kind) {
            LessonProblem.Kind.NotReady -> tr(if (vocab) "This topic is coming soon" else "Chapter $n is coming soon", if (vocab) "Dieses Thema kommt bald" else "Kapitel $n kommt bald")
            LessonProblem.Kind.Locked -> if (g.account.signedIn) tr("Level $l is locked", "Niveau $l ist gesperrt") else tr("Sign in to continue", "Bitte anmelden")
            else -> tr("This lesson is locked", "Dieses Kapitel ist gesperrt")
        }, Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(25f), textAlign = TextAlign.Center)
        Text(when {
            kind == LessonProblem.Kind.NotReady -> tr("We are working on it.", "Daran wird gerade gearbeitet.")
            !g.account.signedIn || kind == LessonProblem.Kind.Refused -> tr("Sign in and enrol in this level to open the lesson.", "Bitte anmelden und für dieses Niveau einschreiben.")
            school -> tr("Your teacher unlocks new levels for you.", "Neue Niveaus schaltet deine Lehrkraft für dich frei.")
            else -> tr("Enroll in $l to open this ${if (vocab) "topic" else "chapter"}.", "Schreib dich für $l ein, um dieses ${if (vocab) "Thema" else "Kapitel"} zu öffnen.")
        }, color = c.mut, style = DkType.sub, textAlign = TextAlign.Center)
        when {
            kind == LessonProblem.Kind.NotReady -> {}
            !g.account.signedIn -> DkButton({ app.presentSheet(SheetMode.SignIn) }, kind = BtnKind.Primary, text = tr("Sign in", "Anmelden"))
            kind == LessonProblem.Kind.Locked -> DkButton({ g.account.locked = Level.of(l) ?: Level.A1 }, kind = BtnKind.Primary, icon = "lock", text = if (school) tr("Ask my teacher", "Lehrkraft fragen") else tr("Enroll", "Einschreiben") + " " + l)
            else -> DkButton(retry, icon = "rotate-ccw", text = tr("Try again", "Erneut versuchen"))
        }
    }
}

/** A page made of [Piece]s: scrolls, keeps the jump row in view, and can go to any piece by its key. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PieceList(pieces: List<Piece>, target: String?, onTarget: () -> Unit) {
    val list = rememberLazyListState(); val reduced = LocalReducedMotion.current; val bar = with(LocalDensity.current) { 66.dp.roundToPx() }; val c = Dk.c
    ScrollToTopEffect { list.animateScrollToItem(0) }
    LaunchedEffect(target, pieces.size) {
        val i = pieces.indexOfFirst { it.key == target }; if (target == null || i < 0) return@LaunchedEffect
        val stickyIdx = pieces.indexOfFirst { it.sticky }
        val off = if (stickyIdx in 0 until i) -bar else 0
        if (reduced || kotlin.math.abs(i - list.firstVisibleItemIndex) > 12) list.scrollToItem(i, off) else list.animateScrollToItem(i, off)
        list.scrollToItem(i, off); onTarget()                                      // pictures above may have moved it meanwhile
    }
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 8.dp, bottom = 12.dp)) {
        @Composable fun frame(x: Piece) = Box(Modifier.fillMaxWidth().then(if (x.sticky) Modifier.background(c.bg) else Modifier), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = 920.dp).fillMaxWidth().padding(horizontal = 16.dp)) { x.content() } }
        for (x in pieces) if (x.sticky) stickyHeader(x.key) { frame(x) } else item(x.key) { frame(x) }
    }
}

@Composable
private fun ChapterPage(o: OpenChapter, m: ChapterMeta?, part: String?) {
    val g = LocalGraph.current; val app = LocalApp.current; val store = g.grammar; val scope = rememberCoroutineScope(); val c = o.chapter; val help = store.help
    val u = remember(help, c.uiLang) { LessonWords(help, c.uiLang) }; var tapped by remember { mutableStateOf<TappedWord?>(null) }; var target by rememberSaveable { mutableStateOf(part) }
    var pauseOpening by remember(c.n) { mutableIntStateOf(0) }; var pauseHero by remember(c.n) { mutableIntStateOf(0) }
    fun jump(key: String) {
        val section = if (key.startsWith("ue-")) "grs-u" else key; o.closed.remove(section)
        if (c.exercisePaging && key.startsWith("ue-")) c.exercises.indexOfFirst { "ue-${it.id}" == key }.takeIf { it >= 0 }?.let { o.round = it }
        target = key
    }
    LaunchedEffect(Unit) { target?.let(::jump) }
    // another explanation language, chosen here or on another page
    LaunchedEffect(g.account.helpLang, c.helpEligible) { if (c.helpEligible && c.uiLang != g.account.helpLang) store.translate(o, g.account.helpLang) }
    val taps = remember(o) { LessonTaps({ w, at -> tapped = TappedWord(w, at) }, { l -> Regex("^#/[gv]/(\\d+)(?:/(.+))?$").find(l)?.let { app.open(Route.Chapter(it.groupValues[1].toInt(), it.groupValues[2].ifEmpty { null })) } }) }
    CompositionLocalProvider(LocalLessonWords provides u, LocalLessonTaps provides taps) {
        PieceList(chapterPieces(o, m, u, ::jump, { l -> scope.launch { g.account.setHelpLang(l) } }, pauseOpening, pauseHero, { pauseHero++ }, { pauseOpening++ }), target) { target = null }
        tapped?.let { WordPopup(it, c.lemmas) { tapped = null } }
    }
}

@Composable
private fun chapterPieces(
    o: OpenChapter,
    m: ChapterMeta?,
    u: LessonWords,
    jump: (String) -> Unit,
    speak: (String) -> Unit,
    pauseOpening: Int = 0,
    pauseHero: Int = 0,
    onOpeningWillPlay: () -> Unit = {},
    onHeroWillPlay: () -> Unit = {},
): List<Piece> {
    val g = LocalGraph.current; val c = o.chapter; val no = m?.displayNo ?: c.displayNo; val hasExamples = c.examples.isNotEmpty(); val hasSpeak = !c.speak?.items.isNullOrEmpty()
    val filmEntry = g.grammar.catalog?.films?.get(c.n.toString())
    val hasHeroFilm = g.films.hasHeroFilm(c.n)
    val sections = buildList { add(Triple("grs-v", "Verstehen", "lightbulb")); if (hasExamples) add(Triple("grs-b", "Beispiele", "quote")); add(Triple("grs-u", "Üben", "pencil")); if (hasSpeak) add(Triple("grs-s", "Sprechen", "mic")) }
    return buildList {
        fun p(key: String, sticky: Boolean = false, content: @Composable () -> Unit) { add(Piece(key, sticky, content)) }
        p("top") {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { BackLink(false, u); Spacer(Modifier.weight(1f)); if (c.helpEligible) LanguagePicker(c.uiLang, u, speak) }
                SyncNotice(); if (c.helpMissing) Hint(u("Die Übersetzung konnte nicht geladen werden. Die Erklärungen stehen auf Deutsch da."), "info")
            }
        }
        val hasTopMedia = filmEntry?.opening != null || hasHeroFilm
        if (hasTopMedia) {
            p("hero-head") { ChapterHeading(c, m, no, u) }
        }
        filmEntry?.opening?.let { opening ->
            p("opening") {
                OpeningVideoCard(c.n, opening, u, pauseSignal = pauseOpening, onWillPlay = onOpeningWillPlay) {
                    jump(if (hasHeroFilm) "hero-film" else "grs-v")
                }
            }
        }
        if (hasHeroFilm) {
            p("hero-film") {
                HeroFilmSection(
                    chapter = c,
                    fallbackTitle = filmEntry?.title?.ifEmpty { m?.title ?: c.title } ?: (m?.title ?: c.title),
                    fallbackText = filmEntry?.text.orEmpty(),
                    u = u,
                    pauseSignal = pauseHero,
                    onWillPlay = onHeroWillPlay,
                    onFocusHero = { jump("hero-film") },
                )
            }
        }
        p("hero") { Hero(c, m, no, u, hidePicture = hasHeroFilm, hideHeading = hasTopMedia) }
        p("toc", sticky = true) { Contents(sections, o, u, jump) }
        sections.forEachIndexed { i, (key, name, _) ->
            if (key == "grs-u" && c.n == 3 && com.deutschklinik.app.BuildConfig.LIV_VISUAL_PRACTICE) {
                p("liv-number-practice") { LivNumberCard(o) }
            }
            p(key) { SectionHead(i + 1, u(name), o.closed[key] == true) { if (o.closed[key] == true) o.closed.remove(key) else o.closed[key] = true } }
            if (o.closed[key] == true) return@forEachIndexed
            when (key) {
                "grs-v" -> c.understand.forEachIndexed { k, b -> if (b.type == "reflist") refList(k, b, o, u) else p("b$k") { LessonBlock(b, Modifier.padding(bottom = 14.dp)) } }
                "grs-b" -> {
                    p("legend") { CaseLegend(listOf('n' to u("Nominativ – wer?"), 'd' to u("Dativ – wem?"), 'a' to u("Akkusativ – was?")), Modifier.padding(bottom = 11.dp)) }
                    c.examples.forEachIndexed { k, s -> p("x$k") { Example(s) } }
                    p("xtip") { Hint(u("Tippe auf ein Wort, um es im Wörterbuch nachzuschlagen."), "mouse-pointer-click") }
                }
                "grs-u" -> {
                    p("pass") { PracticeIntro(c, u) }
                    if (c.exercisePaging && c.exercises.size > 1) p("rounds") { Rounds(o, u) }
                    c.exercises.forEachIndexed { k, x -> if (!c.exercisePaging || k == o.round.coerceIn(c.exercises.indices)) p("ue-${x.id}") { ExerciseCard(o, x, u("Übung") + " " + (k + 1), Modifier.padding(bottom = 15.dp)) } }
                }
                "grs-s" -> c.speak!!.let { s ->
                    p("sintro") { Text(Grader.unmark(s.intro), Modifier.padding(bottom = 13.dp), color = Dk.c.mut, style = DkType.sub) }
                    p("speak") { CardGrid(s.items.indices.toList(), if (LocalWide.current) 2 else 1, 11.dp) { k, mod -> SpeakCard(o, s, k, u, mod) } }
                }
            }
        }
        p("footer") { SiteFooter() }
    }
}

@Composable
fun SyncNotice() {
    val g = LocalGraph.current; val r = g.grammar.results; g.grammar.tick
    val text = when {
        r.unsaved -> tr("The device's storage is full: new results are kept only until the app is closed.", "Der Speicher des Geräts ist voll: Neue Ergebnisse bleiben nur, solange die App offen ist.")
        !g.account.signedIn -> null
        r.waiting > 0 -> if (r.failed) tr("Not synchronised yet. Results stay on this device.", "Noch nicht synchronisiert. Ergebnisse bleiben auf diesem Gerät.") else null
        r.failed -> tr("Results could not be updated.", "Ergebnisse konnten nicht aktualisiert werden.")
        else -> null
    } ?: return
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(DkShapeMd).background(Dk.c.panel).border(1.dp, Dk.c.line, DkShapeMd).padding(start = 13.dp, end = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 9.dp), color = Dk.c.mut, style = DkType.small)
        if (g.account.signedIn) IconBtn("rotate-ccw", tr("Try again", "Erneut versuchen"), { g.grammar.onForeground() }, size = 17.dp)
    }
}

@Composable
fun Hint(text: String, icon: String) = Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { LucideIcon(icon, size = 14.dp, tint = Dk.c.mut); Text(text, color = Dk.c.mut, style = DkType.inter(13.1f)) }

@Composable
private fun LanguagePicker(now: String, u: LessonWords, choose: (String) -> Unit) {
    val c = Dk.c; val help = LocalGraph.current.grammar.help ?: return; var open by remember { mutableStateOf(false) }; val name = { l: String -> if (l == "de") "Deutsch" else help.names[l] ?: l }; val label = u("Sprache der Erklärungen")
    Box {
        Row(Modifier.heightIn(min = 48.dp).clip(DkShapeMd).clickable(role = Role.DropdownList) { open = true }.semantics { contentDescription = label; stateDescription = name(now) }.padding(vertical = 5.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd).padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            LucideIcon("languages", size = 15.dp, tint = c.mut); Text(name(now), color = c.fg, style = DkType.buttonSmall); LucideIcon("chevron-down", size = 14.dp, tint = c.mut)
        }
        DropdownMenu(open, { open = false }, containerColor = c.card) { for (l in listOf("de") + help.langs) DropdownMenuItem({ Text(name(l), color = c.fg, style = if (l == now) DkType.bodySemi else DkType.body) }, { open = false; choose(l) }, trailingIcon = if (l == now) ({ LucideIcon("check", size = 16.dp, tint = c.ac) }) else null) }
    }
}

@Composable
private fun ChapterHeading(c: Chapter, m: ChapterMeta?, no: String, u: LessonWords) {
    val d = Dk.c; val wide = LocalWide.current
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Eyebrow(if (c.isRef) u("Nachschlagen und trainieren") else "${u("Kapitel")} $no · ${Grader.unmark(c.group)}", Modifier.weight(1f, fill = false), d.mut); LevelBadge(c.level)
        }
        Text(m?.title ?: c.title, Modifier.padding(top = 3.dp, bottom = 4.dp).semantics { heading() }, color = d.fg, style = DkType.fraunces(if (wide) 36f else 28.8f, FontWeight.Medium, 1.08f, -0.035f))
        c.helpTitle?.takeIf { it != c.title && it.isNotEmpty() }?.let { Text(Grader.unmark(it), Modifier.padding(bottom = 4.dp), color = d.mut, style = DkType.inter(16f)) }
    }
}

@Composable
private fun Hero(c: Chapter, m: ChapterMeta?, no: String, u: LessonWords, hidePicture: Boolean = false, hideHeading: Boolean = false) {
    val d = Dk.c; val app = LocalApp.current; val wide = LocalWide.current
    @Composable fun words(modifier: Modifier) = Column(modifier) {
        if (!hideHeading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow(if (c.isRef) u("Nachschlagen und trainieren") else "${u("Kapitel")} $no · ${Grader.unmark(c.group)}", Modifier.weight(1f, fill = false), d.mut); LevelBadge(c.level)
            }
            Text(m?.title ?: c.title, Modifier.padding(top = 3.dp, bottom = 7.dp).semantics { heading() }, color = d.fg, style = DkType.fraunces(if (wide) 36f else 28.8f, FontWeight.Medium, 1.08f, -0.035f))
            c.helpTitle?.takeIf { it != c.title && it.isNotEmpty() }?.let { Text(Grader.unmark(it), Modifier.padding(bottom = 5.dp), color = d.mut, style = DkType.inter(16f)) }
        }
        if (c.kicker.isNotEmpty()) Text(Grader.unmark(c.kicker), Modifier.padding(bottom = 10.dp), color = d.mut, style = DkType.news(21f, italic = true, line = 1.35f))
        MarkupText(remember(c.intro) { Markup.rich(c.intro) }, DkType.inter(16f, line = 1.55f), Modifier.padding(bottom = 14.dp))
        ChapterProgress(c.n, u)
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (c.hasWatch) DkButton({ app.open(if (c.watchIsFilm) Route.Film(c.n) else Route.Watch(c.n)) }, small = true, icon = "play", text = u(if (c.watchIsFilm) "Animation ansehen" else "Video ansehen"))
            DkButton({ app.practice(c.n, false) }, small = true, icon = "gamepad-2", text = u("Im Spiel üben"))
        }
    }
    @Composable fun picture(modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(22.dp)).background(d.cream).border(1.dp, d.creamLine, RoundedCornerShape(22.dp))) {
        c.heroSVG?.let { SvgImage(it, Modifier.fillMaxWidth()) }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { MarkupText(remember(c.hero) { Markup.fmt(c.hero) }, DkType.news(20.8f, line = 1.4f), Modifier.weight(1f, fill = false), align = TextAlign.Center); SayButton(c.hero) }
    }
    if (hidePicture) { words(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp)); return }
    if (wide) Row(Modifier.padding(top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) { words(Modifier.weight(1f)); picture(Modifier.weight(1.05f)) }
    else Column(Modifier.padding(top = 6.dp, bottom = 14.dp)) { picture(Modifier.fillMaxWidth()); Spacer(Modifier.height(18.dp)); words(Modifier.fillMaxWidth()) }
}

@Composable
fun ChapterProgress(n: Int, u: LessonWords) {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c; g.grammar.tick; val (done, all) = g.grammar.progress(n); val p = JsText.percent(done, all)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Ring(p)
        Column(Modifier.weight(1f)) {
            MarkupText(remember(done, all, u.lang) { Markup.rich(u("<b>%1 von %2</b> Übungen bestanden", done, all)) }, DkType.inter(13.8f), color = c.mut)
            when {
                all > 0 && done == all -> Text(u("Kapitel geschafft! 🎉"), color = c.mut, style = DkType.inter(13.8f))
                g.account.signedIn -> Text(u("Ergebnisse werden in deinem Konto gespeichert."), color = c.mut, style = DkType.inter(13.8f))
                else -> Text(u("Wo werden meine Ergebnisse gespeichert?"), Modifier.clickable(role = Role.Button) { app.open(Route.Progress(app.tab == Tab.Vocab)) }.padding(vertical = 4.dp), color = c.ac, style = DkType.inter(13.8f))
            }
        }
    }
}

@Composable
fun Ring(percent: Int, size: androidx.compose.ui.unit.Dp = 48.dp) {
    val c = Dk.c; val sweep by androidx.compose.animation.core.animateFloatAsState(percent * 3.6f, androidx.compose.animation.core.tween(if (LocalReducedMotion.current) 0 else 600), label = "ring")
    Box(Modifier.size(size).drawBehind { val w = 5.dp.toPx(); val at = Offset(w / 2, w / 2); val s = Size(this.size.width - w, this.size.height - w); drawArc(c.line, 0f, 360f, false, at, s, style = Stroke(w)); if (sweep > 0) drawArc(c.ok, -90f, sweep, false, at, s, style = Stroke(w, cap = StrokeCap.Round)) }, contentAlignment = Alignment.Center) {
        Text("$percent%", color = c.fg, style = DkType.inter(11.5f, FontWeight.Bold, 1f))
    }
}

@Composable
private fun Contents(sections: List<Triple<String, String, String>>, o: OpenChapter, u: LessonWords, jump: (String) -> Unit) {
    val c = Dk.c; val all = sections.all { o.closed[it.first] == true }
    Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((key, name, icon) in sections) PillButton(u(name), icon, { jump(key) })
            PillButton(u(if (all) "Alles aufklappen" else "Alles zuklappen"), if (all) "chevrons-up-down" else "chevrons-down-up", { for (s in sections) if (all) o.closed.remove(s.first) else o.closed[s.first] = true }, dashed = true)
        }
        Hairline(color = c.line)
    }
}

@Composable
fun PillButton(text: String, icon: String?, onClick: () -> Unit, dashed: Boolean = false) {
    val c = Dk.c
    Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 7.dp).clip(CircleShape).then(if (dashed) Modifier.dashed(c.line, 40.dp) else Modifier.background(c.card).border(1.dp, c.line, CircleShape)).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) LucideIcon(icon, size = 14.dp, tint = c.mut); Text(text, color = c.mut, style = DkType.inter(13.1f, FontWeight.SemiBold, 1.3f), maxLines = 1)
    }
}

@Composable
fun SectionHead(number: Int, name: String, closed: Boolean, note: String? = null, toggle: () -> Unit) {
    val c = Dk.c; val state = if (closed) tr("closed", "geschlossen") else tr("open", "geöffnet")
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp).heightIn(min = 48.dp).clip(DkShapeMd).clickable(role = Role.Button, onClick = toggle).semantics { heading(); stateDescription = state }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.fg), contentAlignment = Alignment.Center) { Text("$number", color = c.bg, style = DkType.inter(15.2f, FontWeight.Bold, 1f)) }
        Text(name, Modifier.weight(1f, fill = false), color = c.fg, style = DkType.fraunces(24.8f)); if (note != null) Text(note, color = c.mut, style = DkType.small); LucideIcon("chevron-down", Modifier.rotate(if (closed) -90f else 0f), size = 19.dp, tint = c.faint)
    }
}

@Composable
private fun Example(s: String) {
    val c = Dk.c
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd).padding(start = 13.dp, end = 5.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) { MarkupText(remember(s) { Markup.fmt(s) }, DkType.news(19.2f), Modifier.weight(1f)); SayButton(s) }
}

@Composable
private fun PracticeIntro(c: Chapter, u: LessonWords) {
    val d = Dk.c; val app = LocalApp.current; val pass = Math.round(LocalGraph.current.grammar.pass * 100).toInt()
    Column(Modifier.padding(bottom = 14.dp)) {
        Text(u("Bestanden ab %1 % richtigen Antworten. Die Lösung kannst du nach dem ersten Prüfen ansehen.", pass), Modifier.padding(bottom = 12.dp), color = d.mut, style = DkType.sub)
        PlayBox(u("Übe dieses Kapitel auch im Spiel:"), u("Allein spielen"), u("Live mit Gruppe"), c.n)
    }
}

@Composable
fun PlayBox(text: String, alone: String, group: String, n: Int) {
    val app = LocalApp.current; val d = Dk.c
    FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(d.acSoft).padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.padding(vertical = 4.dp, horizontal = 0.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { LucideIcon("gamepad-2", size = 16.dp, tint = d.fg); Text(text, color = d.fg, style = DkType.inter(14.4f, FontWeight.SemiBold)) }
        DkButton({ app.practice(n, false) }, kind = BtnKind.Primary, small = true, icon = "user-round", text = alone); DkButton({ app.practice(n, true) }, small = true, icon = "users", text = group)
    }
}

@Composable
private fun Rounds(o: OpenChapter, u: LessonWords) {
    val xs = o.chapter.exercises; val i = o.round.coerceIn(xs.indices)
    Column(Modifier.padding(bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DkSelect(u("Trainingsrunde"), i, xs.mapIndexed { k, x -> k to Grader.unmark(x.title) }, { o.round = it }, Modifier.weight(1f))
            IconBtn("arrow-left", u("Vorherige Trainingsrunde"), { o.round = i - 1 }, enabled = i > 0, border = true); IconBtn("arrow-right", u("Nächste Trainingsrunde"), { o.round = i + 1 }, enabled = i < xs.size - 1, border = true)
        }
        Text(u("Runde %1 von %2", i + 1, xs.size), Modifier.padding(top = 5.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Dk.c.mut, style = DkType.inter(13.6f))
    }
}

@Composable
fun SpeakCard(o: OpenChapter, s: SpeakSection, i: Int, u: LessonWords, modifier: Modifier) {
    val c = Dk.c; val g = LocalGraph.current; val it = s.items[i]; val shown = o.spoken[i]; val line = if (shown == 'a') it.alt.orEmpty() else it.say
    fun turn(k: Char, text: String) { o.spoken[i] = k; g.speaker.stop(); g.speaker.sentence(Grader.plain(text)); g.grammar.note(o.n, "grs-s") }
    Column(modifier.clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            for (q in it.cues) {
                if (q.kind == "arr") { LucideIcon("arrow-right", size = 15.dp, tint = c.faint); continue }
                val k = q.kind.firstOrNull()?.takeIf { q.kind in setOf("n", "d", "a", "e") }
                val bg = c.caseSoft(k) ?: when (q.kind) { "b" -> androidx.compose.ui.graphics.lerp(c.card, c.bad, .13f); "ok" -> androidx.compose.ui.graphics.lerp(c.card, c.ok, .13f); "v" -> c.fg; else -> c.line2 }
                val ink = c.case(k) ?: when (q.kind) { "b" -> c.bad; "ok" -> c.ok; "v" -> c.bg; else -> c.fg }
                Row(Modifier.clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { q.icon?.let { LucideIcon(it, size = 14.dp, tint = ink) }; Text(Grader.unmark(q.text.orEmpty()), color = ink, style = DkType.inter(13.8f, FontWeight.SemiBold, 1.4f)) }
            }
        }
        if (shown == null) Text(u("Erst laut sagen – dann aufdecken."), color = c.mut, style = DkType.inter(15.2f)) else MarkupText(remember(line) { Markup.fmt(line) }, DkType.news(18.4f), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            DkButton({ turn('s', it.say) }, small = true, icon = "eye", text = u("Lösung"))
            if (!it.alt.isNullOrEmpty()) DkButton({ turn('a', it.alt!!) }, small = true, icon = "replace", text = Grader.unmark(it.altLabel ?: s.altLabel ?: u("Mit Pronomen")))
        }
    }
}

/** One slice of a box that is too long to draw at once: together the slices look like one rounded card. */
@Composable
fun Slice(top: Boolean, bottom: Boolean, fill: Color, line: Color, inset: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    val r = 18.dp; val shape = RoundedCornerShape(if (top) r else 0.dp, if (top) r else 0.dp, if (bottom) r else 0.dp, if (bottom) r else 0.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(fill).drawBehind {
        // the outline of the whole box, of which this slice shows its part
        val w = 1.dp.toPx(); val q = r.toPx(); val up = if (top) 0f else -2 * q; val down = if (bottom) 0f else 2 * q
        drawRoundRect(line, Offset(w / 2, up + w / 2), Size(size.width - w, size.height - up + down - w), androidx.compose.ui.geometry.CornerRadius(q), style = Stroke(w))
    }.padding(horizontal = inset)) { content() }
}

/** A reference list, row by row: hundreds of verbs stay quick, and the search hides rows as on the site. */
private fun MutableList<Piece>.refList(k: Int, b: Block, o: OpenChapter, u: LessonWords) {
    val rows = b.textRows; val q = o.queries[k].orEmpty().trim().lowercase(); val head = b.head.orEmpty().map(Grader::unmark)
    val hit = rows.indices.filter { q.isEmpty() || rows[it].joinToString(" ") { x -> Grader.plain(x) }.lowercase().contains(q) }
    val columns = o.columns.getOrPut(k) { head.indices.map { i -> val t = rows.map { Grader.plain(it.getOrElse(i) { "" }) } + head[i].uppercase(); ListColumn(t.flatMap { it.split(' ') }.sortedByDescending { it.length }.take(3), t.sortedByDescending { it.length }.take(2)) } }
    @Composable fun side(top: Boolean = false, bottom: Boolean = false, content: @Composable () -> Unit) = Slice(top, bottom, Dk.c.cream, Dk.c.creamLine, 14.dp, content)
    add(Piece("b$k") {
        side(top = true) {
            Column(Modifier.padding(top = 16.dp, bottom = 10.dp)) {
                Text(Grader.unmark(b.title.orEmpty()), Modifier.padding(bottom = 8.dp).semantics { heading() }, color = Dk.c.creamInk, style = DkType.fraunces(18f, line = 1.3f)); Foot(b.intro, Modifier.padding(bottom = 9.dp))
                DkField(o.queries[k].orEmpty(), { o.queries[k] = it }, placeholder = u("Suchen …"), shape = RoundedCornerShape(24.dp))
                Columns(columns, Modifier.padding(top = 11.dp), narrow = {}) { head.forEach { h -> Text(h.uppercase(), color = Dk.c.mut, style = DkType.inter(11.5f, FontWeight.Bold, 1.3f, .05.em)) } }
            }
        }
    })
    for (r in hit) add(Piece("b$k.$r") { side { RefRow(rows[r], head, columns, r == hit.last()) } })
    add(Piece("b$k.end") { Box(Modifier.padding(bottom = 14.dp)) { side(bottom = true) { Text(u("%1 Einträge", hit.size), Modifier.padding(top = 9.dp, bottom = 13.dp), color = Dk.c.creamInk, style = DkType.inter(14.4f)) } } })
}

/** The longest words and texts of a column: enough to know its width without measuring hundreds of rows. */
class ListColumn(val words: List<String>, val texts: List<String>)

/** One row of a long list: every row gets the same column widths, so the rows line up although each is drawn on its own. [narrow]: when the words don't fit side by side. */
@Composable
private fun Columns(columns: List<ListColumn>, modifier: Modifier, narrow: @Composable () -> Unit, content: @Composable () -> Unit) {
    val measure = rememberTextMeasurer(); val style = DkType.news(16.8f, weight = FontWeight.Medium); val d = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 9.dp)) {
        val gap = with(d) { 9.dp.roundToPx() }; val room = constraints.maxWidth - gap * (columns.size - 1)
        val w = remember(columns, room, d) {
            fun wide(t: List<String>, extra: Int) = t.maxOfOrNull { measure.measure(it, style, softWrap = false).size.width }.let { (it ?: 0) + extra }
            val e = with(d) { 6.dp.roundToPx() }; val least = IntArray(columns.size) { wide(columns[it].words, e) }
            // the last column holds the example sentence; its long words may be hyphenated
            least[least.lastIndex] = minOf(least.last(), room * 2 / 5)
            if (least.sum() > room) null else widths(least, IntArray(columns.size) { maxOf(least[it], wide(columns[it].texts, 3 * e)) }, room)
        }
        if (w == null) narrow() else androidx.compose.ui.layout.Layout(content) { cells, _ ->
            val placed = cells.mapIndexed { i, m -> m.measure(androidx.compose.ui.unit.Constraints(maxWidth = w[i])) }
            layout(constraints.maxWidth, placed.maxOf { it.height }) { var x = 0; placed.forEachIndexed { i, p -> p.placeRelative(x, 0); x += w[i] + gap } }
        }
    }
}

@Composable
private fun RefRow(cells: List<String>, head: List<String>, columns: List<ListColumn>, last: Boolean) {
    val c = Dk.c; val first = Grader.plain(cells.getOrElse(0) { "" })
    val style = DkType.news(16.8f, line = 1.4f).copy(hyphens = androidx.compose.ui.text.style.Hyphens.Auto, localeList = androidx.compose.ui.text.intl.LocaleList("de-DE"))
    Columns(columns, Modifier.background(c.card).drawBehind { if (!last) drawRect(c.line2, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.padding(vertical = 8.dp), narrow = {
        Column {                                               // a phone has no room for five columns: the names stand before the values
            WholeWord(first, style.copy(fontWeight = FontWeight.Medium, fontSize = DkType.cardTitle.fontSize))
            for (i in 1 until head.size) if (cells.getOrElse(i) { "" }.isNotBlank()) Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Text(head[i], Modifier.width(96.dp).padding(top = 3.dp), color = c.mut, style = DkType.inter(12.2f, FontWeight.SemiBold, 1.35f)); MarkupText(remember(cells) { Markup.fmt(cells[i]) }, style, Modifier.weight(1f)) }
        }
    }) { WholeWord(first, style.copy(fontWeight = FontWeight.Medium)); for (i in 1 until head.size) MarkupText(remember(cells) { Markup.fmt(cells.getOrElse(i) { "" }) }, style) }
}

/** A vocabulary topic: A1–B1 with word list and exercises, C1 as a "Wortwelt". */
@Composable
private fun VocabScreen(o: OpenChapter, m: ChapterMeta?, part: String?) {
    val g = LocalGraph.current; var ready by remember(o) { mutableStateOf(g.vocabulary.topicState(o) != null || g.vocabulary.worldState(o) != null) }; var failed by remember(o) { mutableStateOf(false) }; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(o, again) { if (!ready) { failed = false; attempt { g.vocabulary.open(o) }.onSuccess { ready = true }.onFailure { android.util.Log.w("Grammar", "topic ${o.n}", it); failed = true } } }
    val topic = if (ready) g.vocabulary.topicState(o) else null; val world = if (ready) g.vocabulary.worldState(o) else null
    if (topic != null) TopicPage(o, topic, part) else if (world != null) WorldPage(o, world, part)
    else if (failed) ChapterProblem(m, o.n, LessonProblem.Kind.Unavailable) { again++ } else Page(footer = false) { BackLink(true); Loading(text = tr("Loading lesson …", "Kapitel wird geladen …")) }
}
