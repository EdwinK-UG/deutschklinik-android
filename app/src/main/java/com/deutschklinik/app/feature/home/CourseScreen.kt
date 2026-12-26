package com.deutschklinik.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.account.NeedsAccount
import com.deutschklinik.app.feature.grammar.dashed
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.RetryBox
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.CourseStats
import com.deutschklinik.core.grammar.readyChapters

/** One CEFR level: all its vocabulary topics and grammar chapters (`viewCourse(arg)`, `origin/main:konto.js:606-625`). */
@Composable
fun CourseScreen(routeLevel: String) = NeedsAccount(tr("Course", "Kurs")) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val store = g.grammar; val c = Dk.c; val wide = LocalWide.current
    var level by rememberSaveable(routeLevel) { mutableStateOf(Level.of(routeLevel) ?: account.level ?: Level.A1) }
    var again by remember { mutableIntStateOf(0) }

    LaunchedEffect(account.user?.id, again) { store.ensureCatalog(); store.refresh() }
    store.tick
    val cat = store.catalog
    if (cat == null) {
        Page {
            DkButton({ if (!app.back()) app.popToRoot(Tab.Start) }, small = true, icon = "arrow-left", text = tr("My home", "Startseite"))
            Spacer(Modifier.height(10.dp))
            if (store.failed) RetryBox(tr("The lessons could not be loaded. Please check your connection and try again.", "Die Kapitel konnten nicht geladen werden. Bitte prüfe die Verbindung und versuche es erneut.")) { again++ }
            else Loading(text = tr("Loading …", "Wird geladen …"))
        }
        return@NeedsAccount
    }

    val open = account.canOpen(level)
    val pending = account.isPending(level)
    val chs = remember(cat, level) { cat.readyChapters().filter { it.level == level.name } }
    val voc = remember(chs) { chs.filter { it.vocab } }
    val gram = remember(chs) { chs.filter { !it.vocab } }
    val best = remember(store.tick, store.results.attempts) { CourseStats.bestByExercise(store.results.attempts) }
    val pm = account.passMark

    Page {
        DkButton({ if (!app.back()) app.popToRoot(Tab.Start) }, small = true, icon = "arrow-left", text = tr("My home", "Startseite"))
        Spacer(Modifier.height(8.dp))
        LevelBadge(level.name)
        PageTitle(tr("German", "Deutsch") + " ${level.name} · ${level.title(app.lang)}", Modifier.padding(top = 6.dp, bottom = 10.dp))

        // Level tabs (`.kd-lvtabs`)
        ChipRow(Modifier.padding(bottom = 16.dp), gap = 6.dp) {
            for (x in Level.entries) {
                val on = x == level
                val xOpen = account.canOpen(x)
                Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    Row(
                        Modifier.alpha(if (xOpen || on) 1f else .65f).clip(CircleShape)
                            .background(if (on) c.primary else c.card)
                            .border(1.dp, if (on) c.primary else c.line, CircleShape)
                            .clickable(role = Role.Tab) { level = x }
                            .semantics { selected = on }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!xOpen) LucideIcon("lock", size = 12.dp, tint = if (on) c.onPrimary else c.mut)
                        Text(x.name, color = if (on) c.onPrimary else c.mut, style = DkType.inter(13.2f, FontWeight.Bold, 1.3f))
                    }
                }
            }
        }

        // Locked / Pending banner (`.kd-locked`)
        if (!open) {
            val isSchool = account.profile?.orgId != null
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(DkShapeLg).background(c.panel).dashed(c.line, 18.dp).padding(15.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                LucideIcon(if (pending) "hourglass" else "lock", size = 22.dp, tint = c.mut)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (pending) tr("Waiting for your teacher", "Wartet auf deine Lehrkraft") else tr("You are not enrolled in this level", "Du bist für dieses Niveau nicht eingeschrieben"), color = c.fg, style = DkType.bodySemi)
                    Text(if (pending) tr("You asked for this level. Your teacher will unlock it.", "Du hast dieses Niveau angefragt. Deine Lehrkraft schaltet es frei.") else tr("Enroll to open the topics below.", "Schreib dich ein, um die Themen unten zu öffnen."), color = c.mut, style = DkType.small)
                    if (!pending) {
                        Spacer(Modifier.height(4.dp))
                        DkButton({ account.locked = level }, kind = BtnKind.Primary, small = true, text = if (isSchool) tr("Ask my teacher", "Lehrkraft fragen") else tr("Enroll", "Einschreiben") + " " + level.name)
                    }
                }
            }
        }

        if (chs.isEmpty()) {
            Text(tr("The topics for this level are being written.", "Die Themen für dieses Niveau sind in Arbeit."), color = c.mut, style = DkType.sub)
        } else {
            @Composable fun column(icon: String, title: String, list: List<ChapterMeta>, modifier: Modifier) = Column(modifier) {
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    LucideIcon(icon, size = 18.dp, tint = c.fg)
                    Text(title, Modifier.semantics { heading() }, color = c.fg, style = DkType.inter(17f, FontWeight.Bold, 1.3f))
                    Text("${list.size}", color = c.mut, style = DkType.smallSemi)
                }
                for (m in list) {
                    val row = CourseStats.chapterRow(m.n, best, pm)
                    CourseChapterRow(m, row, open) { app.open(Route.Chapter(m.n), if (m.vocab) Tab.Vocab else Tab.Grammar) }
                }
            }
            val dim = Modifier.alpha(if (open) 1f else .5f)
            if (wide && voc.isNotEmpty() && gram.isNotEmpty()) {
                Row(dim.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    column("book-a", tr("Vocabulary", "Wortschatz"), voc, Modifier.weight(1f))
                    column("book-open-text", tr("Grammar", "Grammatik"), gram, Modifier.weight(1f))
                }
            } else Column(dim.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (voc.isNotEmpty()) column("book-a", tr("Vocabulary", "Wortschatz"), voc, Modifier.fillMaxWidth())
                if (gram.isNotEmpty()) column("book-open-text", tr("Grammar", "Grammatik"), gram, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CourseChapterRow(m: ChapterMeta, row: CourseStats.ChapterRowSummary, enabled: Boolean, onClick: () -> Unit) {
    val c = Dk.c
    Row(
        Modifier.fillMaxWidth().padding(bottom = 7.dp).heightIn(min = 52.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.widthIn(min = 28.dp).heightIn(min = 28.dp).clip(RoundedCornerShape(8.dp))
                .background(if (row.tried) c.acSoft else c.panel).padding(horizontal = 5.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(m.displayNo, color = if (row.tried) c.ac else c.fg, style = DkType.inter(12.8f, FontWeight.Bold, 1.1f), textAlign = TextAlign.Center)
        }
        Column(Modifier.weight(1f)) {
            Text(m.title, color = c.fg, style = DkType.inter(14.4f, FontWeight.Bold, 1.3f))
            if (m.kicker.isNotEmpty()) Text(m.kicker, color = c.mut, style = DkType.inter(12.2f, line = 1.35f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (row.tried) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${row.passed}", color = c.mut, style = DkType.inter(12.5f, FontWeight.Medium))
            LucideIcon("circle-check", size = 14.dp, tint = c.mut)
            row.avg?.let { Text("· $it %", color = c.mut, style = DkType.inter(12.5f, FontWeight.Medium)) }
        } else {
            Text(tr("new", "neu"), color = c.mut, style = DkType.inter(12.5f))
        }
    }
}
