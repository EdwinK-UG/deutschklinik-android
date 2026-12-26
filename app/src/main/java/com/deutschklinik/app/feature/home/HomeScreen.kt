package com.deutschklinik.app.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.account.Role as AccountRole
import com.deutschklinik.app.feature.grammar.PlaceCard
import com.deutschklinik.app.state.CourseCounts
import com.deutschklinik.app.state.Feature
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.WordsSection
import com.deutschklinik.app.ui.Accordion
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.Screen
import com.deutschklinik.app.ui.SectionTitle
import com.deutschklinik.app.ui.SiteArt
import com.deutschklinik.app.ui.TextLink
import com.deutschklinik.app.ui.tr
import kotlinx.coroutines.launch

/** Home (`viewStart()`, `konto.js:1185-1192`): visitor welcome page, or learner/staff/founder home when signed in. */
@Composable
fun HomeScreen() {
    val g = LocalGraph.current; val account = g.account; val app = LocalApp.current
    if (!account.signedIn) { VisitorHome(); return }
    val p = account.profile
    if (p == null) {
        Page {
            if (account.unavailable) {
                PageTitle(tr("Home", "Start"))
                Text(tr("Your account could not be loaded.", "Dein Konto konnte nicht geladen werden."), Modifier.padding(vertical = 12.dp), color = Dk.c.mut, style = DkType.sub)
                ChipRow(gap = 8.dp) {
                    DkButton({ g.scope.launch { account.load() } }, icon = "rotate-ccw", busy = account.loading, text = tr("Retry connection", "Verbindung erneut versuchen"))
                    DkButton({ app.openWords(WordsSection.Search) }, text = tr("Dictionary", "Wörterbuch"))
                }
            } else Loading(text = tr("Loading …", "Wird geladen …"))
        }
        return
    }
    when {
        p.role == AccountRole.Founder -> Screen(Route.Founder)
        p.isStaff -> Screen(Route.Classes())
        else -> LearnerHomeScreen(p)
    }
}

/** The visitor's home page (`viewWelcome()`, `konto.js:1132-1151`). */
@Composable
private fun VisitorHome() {
    val g = LocalGraph.current
    val hasPlace = g.grammar.places.current != null
    LaunchedEffect(hasPlace) { if (hasPlace) g.grammar.ensureCatalog() }
    Page {
        val wide = LocalWide.current
        if (wide) Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1.1f)) { Hero() }
            SiteArt("welcome-learn", Modifier.weight(1f).widthIn(max = 440.dp))
        } else {
            Hero()
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SiteArt("welcome-learn", Modifier.widthIn(max = 280.dp)) }
            Spacer(Modifier.height(14.dp))
        }
        if (hasPlace) PlaceCard(null, Modifier.padding(bottom = 14.dp))
        TryGerman()
        LiveClassesTeaser(wide)
        More()
    }
}

@Composable
private fun Hero() {
    val app = LocalApp.current
    val site = LocalGraph.current.site.settings
    Eyebrow(tr("A new language. New possibilities.", "Eine neue Sprache. Neue Möglichkeiten."), Modifier.padding(top = 10.dp), color = Dk.c.fg)
    Text(site.headline(app.lang), Modifier.padding(vertical = 13.dp).widthIn(max = 420.dp).semantics { heading() }, color = Dk.c.fg, style = DkType.hero)
    Text(site.message(app.lang), Modifier.widthIn(max = 380.dp).padding(bottom = 16.dp), color = Dk.c.mut, style = DkType.body)
    DkButton({ app.presentSheet(SheetMode.SignUp) }, kind = BtnKind.Primary, trailingIcon = "arrow-right", text = tr("Start learning for free", "Kostenlos loslegen"))
}

@Composable
private fun TryGerman() {
    val app = LocalApp.current
    val free = LocalGraph.current.site.settings.freeFeatures
    Hairline()
    if (free.isEmpty()) return
    var word by rememberSaveable { mutableStateOf("") }
    fun lookup() { app.pendingQuery = word.trim(); app.openWords(WordsSection.Search) }
    Column(Modifier.padding(top = 20.dp, bottom = 12.dp)) {
        SectionTitle(tr("Try a little German.", "Probiere ein bisschen Deutsch."))
        Text(tr("No account needed.", "Ohne Konto."), Modifier.padding(top = 3.dp, bottom = 12.dp), color = Dk.c.mut, style = DkType.small)
        if (Feature.Dict in free) DkField(
            word, { word = it }, Modifier.widthIn(max = 460.dp), placeholder = tr("Look up a word …", "Ein Wort nachschlagen …"),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { lookup() }),
            trailing = { IconBtn("search", tr("Search dictionary", "Wörterbuch durchsuchen"), { lookup() }, tint = Dk.c.onPrimary, size = 17.dp, background = Dk.c.primary) },
        )
        if (Feature.Games in free) TextLink(tr("Play a game", "Ein Spiel spielen"), { app.selectTab(Tab.Games) }, icon = "gamepad-2", trailingIcon = "arrow-up-right", color = Dk.c.fg)
    }
    Hairline()
}

@Composable
private fun LiveClassesTeaser(wide: Boolean) {
    val app = LocalApp.current
    @Composable fun text() {
        Eyebrow(tr("Learn together", "Gemeinsam lernen"), color = Dk.c.fg)
        Text(tr("A teacher. A class. Your next step.", "Eine Lehrkraft. Eine Klasse. Dein nächster Schritt."), Modifier.padding(vertical = 9.dp).semantics { heading() }, color = Dk.c.fg, style = DkType.fraunces(24.8f, line = 1.2f))
        Text(tr("Find a live German class that fits your level and schedule.", "Finde einen Deutsch-Live-Kurs, der zu deinem Niveau und Zeitplan passt."), color = Dk.c.mut, style = DkType.sub)
        TextLink(tr("Explore live classes", "Live-Kurse entdecken"), { app.open(Route.LiveClasses) }, trailingIcon = "arrow-right", color = Dk.c.fg)
    }
    if (wide) Row(Modifier.padding(vertical = 34.dp, horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        SiteArt("welcome-class", Modifier.widthIn(max = 230.dp)); Column(Modifier.weight(1f)) { text() }
    } else Column(Modifier.padding(vertical = 22.dp)) {
        Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), contentAlignment = Alignment.Center) { SiteArt("welcome-class", Modifier.widthIn(max = 180.dp)) }
        text()
    }
}

@Composable
private fun More() {
    val app = LocalApp.current
    var levels by rememberSaveable { mutableStateOf(false) }
    var teachers by rememberSaveable { mutableStateOf(false) }
    Hairline()
    Accordion(tr("Find your level", "Finde dein Niveau"), levels, { levels = !levels }) {
        for (l in Level.entries) {
            val n = CourseCounts.of(l, LocalGraph.current.grammar.catalog)
            Row(Modifier.padding(bottom = 15.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LevelBadge(l.name, Modifier.widthIn(min = 42.dp))
                Column {
                    Text(l.title(app.lang), color = Dk.c.fg, style = DkType.smallSemi.copy(fontSize = DkType.sub.fontSize))
                    Text(l.about(app.lang), Modifier.padding(vertical = 2.dp), color = Dk.c.mut, style = DkType.small)
                    val parts = listOfNotNull(
                        n.vocab.takeIf { it > 0 }?.let { "$it " + tr("vocabulary topics", "Wortschatz-Themen") },
                        n.grammar.takeIf { it > 0 }?.let { "$it " + tr("grammar chapters", "Grammatik-Kapitel") },
                    )
                    if (parts.isNotEmpty()) Text(parts.joinToString(" · "), color = Dk.c.mut, style = DkType.caption)
                }
            }
        }
    }
    Hairline()
    Accordion(tr("For teachers & schools", "Für Lehrkräfte & Schulen"), teachers, { teachers = !teachers }) {
        Text(tr("Start a term, invite your learners and follow their progress.", "Starte einen Kursdurchgang, lade Lernende ein und begleite ihren Fortschritt."), Modifier.padding(bottom = 10.dp), color = Dk.c.mut, style = DkType.sub)
        ChipRow {
            DkButton({ app.signUpRole = "teacher"; app.presentSheet(SheetMode.SignUp) }, small = true, text = tr("I am a teacher", "Ich bin Lehrkraft"))
            DkButton({ app.signUpRole = "school"; app.presentSheet(SheetMode.SignUp) }, small = true, text = tr("Register a school", "Schule registrieren"))
        }
    }
    Hairline()
}
