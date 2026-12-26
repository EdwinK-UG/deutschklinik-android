package com.deutschklinik.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import coil3.compose.AsyncImage
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.account.Org
import com.deutschklinik.app.feature.account.Profile
import com.deutschklinik.app.feature.account.Role as AccountRole
import com.deutschklinik.app.feature.account.parseColor
import com.deutschklinik.app.feature.grammar.CardGrid
import com.deutschklinik.app.feature.grammar.PlaceCard
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.UiLang
import com.deutschklinik.app.state.WordsSection
import com.deutschklinik.app.ui.Accordion
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Disclose
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkCard
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.SiteArt
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.Iso
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.CourseStats
import com.deutschklinik.core.grammar.readyChapters
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal fun formatShortDate(raw: String?, lang: UiLang): String {
    if (raw.isNullOrBlank()) return "–"
    val ms = Iso.ms(raw) ?: attempt {
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(raw.take(10))?.time
    }.getOrNull() ?: return "–"
    return SimpleDateFormat("dd MMM yyyy", if (lang == UiLang.En) Locale.UK else Locale.GERMANY).format(Date(ms))
}

internal fun agoText(atMs: Long, nowMs: Long, lang: UiLang): String {
    val d = CourseStats.daysAgo(atMs, nowMs)
    return when {
        d <= 0L -> lang.t("today", "heute")
        d == 1L -> lang.t("yesterday", "gestern")
        else -> lang.t("$d days ago", "vor $d Tagen")
    }
}

internal fun chapterTitle(cat: Catalog?, n: Int, lang: UiLang): String =
    cat?.chapters?.get(n)?.title ?: lang.t("Chapter $n", "Kapitel $n")

private enum class LevelAccess { Open, Pending, Locked }
private data class LevelCardData(val level: Level, val state: LevelAccess, val stats: CourseStats.LevelSummary)

/** The signed-in learner's home page (`viewLearner()`, `origin/main:konto.js:565-599` & `js/site-design.js`). */
@Composable
fun LearnerHomeScreen(p: Profile) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val c = Dk.c; val wide = LocalWide.current
    var tasks by remember(p.userId, p.orgId) { mutableStateOf<List<CourseStats.LearnerTask>>(emptyList()) }
    var moreLevels by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(p.userId, p.orgId) {
        g.grammar.ensureCatalog()
        g.grammar.refresh()
        if (p.orgId != null) tasks = account.learnerAssignments()
    }
    // A learner on their own without a level: ask once (`konto.js:278`).
    LaunchedEffect(p.userId) {
        val key = "lvask_${p.userId}"
        if (p.role == AccountRole.Learner && p.level == null && p.orgId == null && p.requestedRole == null && !g.prefs.getBoolean(key, false)) {
            g.prefs.edit { putBoolean(key, true) }
            delay(900)
            if (app.sheet == null && !account.askGuestImport) account.askLevel = true
        }
    }

    g.grammar.tick
    val cat = g.grammar.catalog
    val readyChapters = remember(cat) { cat?.readyChapters().orEmpty() }
    val attempts = g.grammar.results.attempts
    val pm = account.passMark
    val cur = account.level
    val org = account.org
    val now = System.currentTimeMillis()
    val kpis = remember(attempts, pm, now / 60_000L) { CourseStats.kpis(attempts, pm, now) }
    val best = remember(attempts) { CourseStats.bestByExercise(attempts) }

    val allCards = remember(readyChapters, attempts, pm, p.unlocked, p.level, p.orgId, g.site.openAccess, account.isStaff) {
        Level.entries.map { l ->
            val st = when {
                account.canOpen(l) -> LevelAccess.Open
                account.isPending(l) -> LevelAccess.Pending
                else -> LevelAccess.Locked
            }
            LevelCardData(l, st, CourseStats.levelSummary(l.name, readyChapters, attempts, pm))
        }
    }
    val mine = allCards.filter { it.state == LevelAccess.Open && it.level in p.unlocked }
    val open = mine.ifEmpty { allCards.filter { it.state == LevelAccess.Open && it.stats.total > 0 } }
    val rest = allCards.filter { it !in open }

    fun openChapter(n: Int, part: String? = null) {
        val vocab = g.grammar.isVocabChapter(n) ?: (n in 201..299)
        app.open(Route.Chapter(n, part), if (vocab) Tab.Vocab else Tab.Grammar)
    }

    Page {
        LearnerHero(p, org, cur, wide)
        PlaceCard(null, Modifier.padding(bottom = 16.dp))
        if (org?.termName != null) TermCard(org)
        if (p.requestedRole != null) PendingTeachNote()

        // 4 KPIs (`.kd-kpis`)
        val kpiCols = if (wide) 4 else if (LocalDensity.current.fontScale > 1.5f) 1 else 2
        val kpiItems = listOf(
            KpiData("flame", "${kpis.streak}", tr("day streak", "Tage am Stück"), null),
            KpiData("dumbbell", "${kpis.week}", tr("exercises this week", "Übungen diese Woche"), null),
            KpiData(
                "history",
                kpis.lastAt?.let { agoText(it, now, app.lang) } ?: "–",
                tr("last practice", "zuletzt geübt"),
                kpis.lastChapter?.let { chapterTitle(cat, it, app.lang) },
            ),
            KpiData("trophy", "${kpis.passed}", tr("exercises passed", "Übungen bestanden"), tr("from $pm %", "ab $pm %")),
        )
        CardGrid(kpiItems, kpiCols, 10.dp, Modifier.padding(bottom = 18.dp)) { item, m -> KpiTile(item, m) }

        // Assignments (`.kd-tasks`)
        if (tasks.isNotEmpty()) {
            DashboardHeading("clipboard-list", tr("Assignments", "Aufgaben"))
            Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (task in tasks) {
                    val done = CourseStats.doneItems(task, best, pm) { ch -> cat?.exercises(ch).orEmpty().filter { it.isGraded }.map { it.id } }
                    val ok = task.items.isNotEmpty() && done == task.items.size
                    val late = CourseStats.isOverdue(task, ok, now)
                    TaskRow(task, cat, done, ok, late) { ch, ex -> openChapter(ch, ex?.let { "ue-$it" }) }
                }
            }
        }

        // My courses (`.kd-lvs`)
        DashboardHeading("graduation-cap", tr("My courses", "Meine Kurse"))
        if (open.isEmpty()) {
            Text(tr("No level unlocked yet.", "Noch kein Niveau freigeschaltet."), Modifier.padding(bottom = 12.dp), color = c.mut, style = DkType.sub)
        } else {
            CardGrid(open, if (wide) 2 else 1, 11.dp, Modifier.padding(bottom = 12.dp)) { card, m ->
                LevelCourseCard(card, cur, p.orgId != null, m, onOpenCourse = { app.open(Route.Course(card.level.name), Tab.Start) }, onContinue = { openChapter(it.n) }, onLock = { account.locked = card.level })
            }
        }
        if (rest.isNotEmpty()) {
            Hairline(Modifier.padding(top = 8.dp))
            Accordion(tr("Explore more levels", "Weitere Niveaus entdecken"), moreLevels, { moreLevels = !moreLevels }) {
                CardGrid(rest, if (wide) 2 else 1, 11.dp) { card, m ->
                    LevelCourseCard(card, cur, p.orgId != null, m, onOpenCourse = { app.open(Route.Course(card.level.name), Tab.Start) }, onContinue = { openChapter(it.n) }, onLock = { account.locked = card.level })
                }
            }
            Hairline()
        }

        // Tools (`.kd-tools`)
        DashboardHeading("sparkles", tr("Tools", "Werkzeuge"), Modifier.padding(top = 8.dp))
        val toolCols = if (wide) 4 else if (LocalDensity.current.fontScale > 1.6f) 1 else 2
        val tools = listOf(
            ToolData("search", tr("Dictionary", "Wörterbuch"), tr("look up any word", "jedes Wort nachschlagen")) { app.openWords(WordsSection.Search) },
            ToolData("layers", tr("Flashcards", "Lernkarten"), tr("review your words", "Wörter wiederholen")) { app.openWords(WordsSection.Cards) },
            ToolData("gamepad-2", tr("Games", "Spiele"), tr("quiz for your level", "Quiz für dein Niveau")) { app.selectTab(Tab.Games) },
            ToolData("settings", tr("Settings", "Einstellungen"), tr("name, language, levels", "Name, Sprache, Niveaus")) { app.open(Route.Settings(), Tab.Start) },
        )
        CardGrid(tools, toolCols, 10.dp) { tool, m -> ToolTile(tool, m) }
    }
}

@Composable
private fun LearnerHero(p: Profile, org: Org?, cur: Level?, wide: Boolean) {
    val app = LocalApp.current; val account = LocalGraph.current.account; val c = Dk.c
    val first = p.name.substringBefore(' ').trim()
    val hello = if (first.isNotEmpty()) tr("Hello $first!", "Hallo $first!") else tr("Hello!", "Hallo!")
    val rest = when {
        cur != null -> tr("You are learning German at level ${cur.name}.", "Du lernst Deutsch auf Niveau ${cur.name}.")
        p.orgId != null -> tr("Your teacher will unlock your level soon.", "Deine Lehrkraft schaltet dein Niveau bald frei.")
        else -> tr("Choose a level to start your course.", "Wähle ein Niveau, um mit deinem Kurs zu beginnen.")
    }
    val greeting = "$hello $rest"

    if (org != null && org.isSchool) {
        val brand = parseColor(org.theme) ?: c.ac
        val shape = RoundedCornerShape(if (wide) 27.dp else 24.dp)
        val tint = c.mix(brand, 7, c.card)
        val eyebrow = (org.orgType ?: tr("Your school", "Deine Schule")) + (org.className?.let { " · $it" } ?: "")

        @Composable fun logoBox() {
            if (org.logo != null) AsyncImage(
                org.logo, null,
                Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).border(1.dp, c.line, RoundedCornerShape(18.dp)).padding(5.dp),
                contentScale = ContentScale.Fit,
            ) else Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(org.name.take(1).uppercase(), color = brand, style = DkType.fraunces(30f, FontWeight.Medium, 1f)) }
        }

        @Composable fun copy() {
            Eyebrow(eyebrow, color = c.mut)
            Text(org.name, Modifier.padding(top = 8.dp, bottom = 8.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(if (wide) 36f else 28f, FontWeight.Medium, 1.08f, -.04f))
            Text(greeting, Modifier.padding(bottom = if (org.welcome != null) 10.dp else 16.dp), color = c.mut, style = DkType.sub)
            org.welcome?.let { w ->
                Text(w, Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(DkShapeMd).background(c.panel).border(1.dp, c.line, DkShapeMd).padding(horizontal = 12.dp, vertical = 9.dp), color = c.fg, style = DkType.small)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cur != null) HeroPillButton(tr("Go to my course", "Zu meinem Kurs"), "play", c.fg, c.bg, null) { app.open(Route.Course(cur.name), Tab.Start) }
                HeroPillButton(tr("School page", "Schulseite"), "school", Color.Transparent, c.fg, c.line) { app.open(Route.School(org.id), Tab.Start) }
            }
        }

        Box(
            Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(shape)
                .background(if (org.cover == "plain") Brush.linearGradient(listOf(c.card, c.card)) else Brush.linearGradient(listOf(c.card, tint)))
                .coverPattern(org.cover, brand.copy(alpha = if (c.dark) .12f else .08f))
                .border(1.dp, c.line, shape)
                .padding(if (wide) 28.dp else 20.dp),
        ) {
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { logoBox(); Spacer(Modifier.height(14.dp)); copy() }
                SiteArt("school", Modifier.widthIn(max = 210.dp))
            } else Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    logoBox()
                    SiteArt("school", Modifier.widthIn(max = 120.dp))
                }
                copy()
            }
        }
        return
    }

    // Independent learner or teacher org (`.kd-hero`)
    val bgHex = org?.theme ?: "#1f6feb"
    val bgColor = parseColor(org?.theme) ?: c.primary
    val ink = Color(CourseStats.contrastInkArgb(bgHex))
    val shape = RoundedCornerShape(22.dp)
    val eyebrow = if (org != null) (org.orgType ?: tr("Your teacher", "Deine Lehrkraft")) + (org.className?.let { " · $it" } ?: "") else tr("Welcome back", "Willkommen zurück")

    Box(
        Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(shape).background(bgColor)
            .coverPattern(org?.cover ?: "waves", Color.White.copy(alpha = .16f))
            .padding(if (wide) 28.dp else 20.dp),
    ) {
        val inner: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth()) {
                Eyebrow(eyebrow, color = ink.copy(alpha = .85f))
                if (org != null) Text(org.name, Modifier.padding(top = 4.dp, bottom = 6.dp).semantics { heading() }, color = ink, style = DkType.fraunces(if (wide) 32f else 26f, FontWeight.SemiBold, 1.12f))
                Text(greeting, Modifier.padding(top = if (org == null) 6.dp else 0.dp, bottom = if (org?.welcome != null) 10.dp else 14.dp), color = ink.copy(alpha = .95f), style = DkType.body)
                org?.welcome?.let { w ->
                    Text(w, Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(DkShapeMd).background(Color.White.copy(alpha = .16f)).padding(horizontal = 12.dp, vertical = 9.dp), color = ink, style = DkType.small)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (cur != null) HeroButton(tr("Go to my course", "Zu meinem Kurs"), "play", Color.White, Color(0xFF14202E), null) { app.open(Route.Course(cur.name), Tab.Start) }
                    else if (p.orgId == null) HeroButton(tr("Choose my level", "Niveau wählen"), null, Color.White, Color(0xFF14202E), null) { account.askLevel = true }
                    if (org != null) HeroButton(tr("Teacher page", "Seite der Lehrkraft"), "school", Color.White.copy(alpha = .14f), ink, Color.White.copy(alpha = .35f)) { app.open(Route.School(org.id), Tab.Start) }
                }
            }
        }
        if (wide && org?.logo != null) Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(org.logo, null, Modifier.size(76.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(6.dp), contentScale = ContentScale.Fit)
            Box(Modifier.weight(1f)) { inner() }
        } else Column {
            org?.logo?.let { AsyncImage(it, null, Modifier.padding(bottom = 12.dp).size(68.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(6.dp), contentScale = ContentScale.Fit) }
            inner()
        }
    }
}

private fun Modifier.coverPattern(cover: String, color: Color): Modifier = drawBehind {
    when (cover) {
        "dots" -> {
            val step = 16.dp.toPx(); val r = 1.4.dp.toPx()
            var y = step / 2; while (y < size.height) { var x = step / 2; while (x < size.width) { drawCircle(color, r, Offset(x, y)); x += step }; y += step }
        }
        "grid" -> {
            val step = 24.dp.toPx(); val w = 1.dp.toPx()
            var x = step; while (x < size.width) { drawLine(color, Offset(x, 0f), Offset(x, size.height), w); x += step }
            var y = step; while (y < size.height) { drawLine(color, Offset(0f, y), Offset(size.width, y), w); y += step }
        }
        "waves" -> {
            drawCircle(color, radius = size.width * .32f, center = Offset(size.width * 1.02f, -size.height * .08f))
            drawCircle(color.copy(alpha = color.alpha * .7f), radius = size.width * .38f, center = Offset(size.width * .75f, size.height * 1.35f))
        }
    }
}

@Composable
private fun HeroPillButton(text: String, icon: String?, bg: Color, fg: Color, border: Color?, onClick: () -> Unit) =
    HeroAction(text, icon, bg, fg, border, CircleShape, onClick)

@Composable
private fun HeroButton(text: String, icon: String?, bg: Color, fg: Color, border: Color?, onClick: () -> Unit) =
    HeroAction(text, icon, bg, fg, border, DkShapeMd, onClick)

@Composable
private fun HeroAction(text: String, icon: String?, bg: Color, fg: Color, border: Color?, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).padding(vertical = 2.dp).clip(shape).background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) LucideIcon(icon, size = 16.dp, tint = fg)
        Text(text, color = fg, style = DkType.button)
    }
}

@Composable
private fun TermCard(org: Org) {
    val app = LocalApp.current; val c = Dk.c
    var open by rememberSaveable { mutableStateOf(false) }
    DkCard(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Eyebrow(org.termName.orEmpty(), color = c.ac)
        if (!org.className.isNullOrEmpty()) Text(org.className, Modifier.padding(top = 4.dp, bottom = 4.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(23f, FontWeight.Medium, 1.2f))
        Text("${formatShortDate(org.startsOn, app.lang)} – ${formatShortDate(org.endsOn, app.lang)}", color = c.mut, style = DkType.small)
        org.schedule?.let { Text(it, Modifier.padding(top = 3.dp), color = c.mut, style = DkType.small) }
        org.meetingDetails?.let { details ->
            Disclose(tr("Joining details", "Teilnahmeinformationen"), open, { open = !open }, Modifier.padding(top = 6.dp)) {
                Text(details, Modifier.padding(top = 4.dp), color = c.fg, style = DkType.small)
            }
        }
    }
}

@Composable
private fun PendingTeachNote() {
    val c = Dk.c
    Row(
        Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(DkShapeMd).background(c.panel).border(1.dp, c.line, DkShapeMd).padding(horizontal = 13.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top,
    ) {
        LucideIcon("hourglass", Modifier.padding(top = 2.dp), size = 16.dp, tint = c.mut)
        Text(tr("Confirm your email to open your teaching space. It opens by itself as soon as you have confirmed.", "Bestätigen Sie Ihre E-Mail, um Ihren Unterrichtsbereich zu öffnen. Er öffnet sich von selbst, sobald Sie bestätigt haben."), color = c.fg, style = DkType.small)
    }
}

@Composable
private fun DashboardHeading(icon: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LucideIcon(icon, size = 18.dp, tint = Dk.c.fg)
        Text(text, Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.inter(17f, FontWeight.Bold, 1.3f))
    }
}

private data class KpiData(val icon: String, val value: String, val label: String, val note: String?)

@Composable
private fun KpiTile(k: KpiData, modifier: Modifier) {
    val c = Dk.c; val wide = LocalWide.current
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(14.dp))
            .padding(horizontal = if (wide) 13.dp else 11.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (wide) 36.dp else 30.dp).clip(RoundedCornerShape(10.dp)).background(c.acSoft), contentAlignment = Alignment.Center) {
            LucideIcon(k.icon, size = if (wide) 18.dp else 16.dp, tint = c.ac)
        }
        Column(Modifier.weight(1f)) {
            Text(k.value, color = c.fg, style = DkType.inter(if (wide) 21f else 18.5f, FontWeight.Bold, 1.15f))
            Text(k.label, color = c.mut, style = DkType.inter(12.2f, FontWeight.SemiBold, 1.3f))
            if (!k.note.isNullOrEmpty()) Text(k.note, color = c.faint, style = DkType.inter(11.5f, line = 1.3f), maxLines = if (wide) 1 else 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TaskRow(task: CourseStats.LearnerTask, cat: Catalog?, done: Int, ok: Boolean, late: Boolean, onOpen: (Int, String?) -> Unit) {
    val app = LocalApp.current; val c = Dk.c
    val icon = if (ok) "circle-check" else if (late) "alarm-clock" else "clipboard-list"
    val tint = if (ok) c.ok else if (late) c.bad else c.ac
    Row(
        Modifier.fillMaxWidth().clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd).padding(horizontal = 13.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top,
    ) {
        LucideIcon(icon, Modifier.padding(top = 2.dp), size = 18.dp, tint = tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.title, color = c.fg, style = DkType.bodySemi)
            if (task.items.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (it in task.items) {
                    Text(
                        chapterTitle(cat, it.ch, app.lang),
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { onOpen(it.ch, it.ex) }.padding(vertical = 4.dp),
                        color = c.ac, style = DkType.smallSemi,
                    )
                }
            }
            val status = if (ok) tr("done", "erledigt") else buildString {
                if (task.dueAt != null) append(tr("due ", "bis ") + formatShortDate(task.dueAt, app.lang) + " · ")
                append("$done/${task.items.size}")
            }
            Text(status, color = if (ok) c.ok else if (late) c.bad else c.mut, style = DkType.inter(12.5f, FontWeight.Medium, 1.35f))
        }
    }
}

@Composable
private fun LevelCourseCard(
    card: LevelCardData,
    cur: Level?,
    isSchoolLearner: Boolean,
    modifier: Modifier,
    onOpenCourse: () -> Unit,
    onContinue: (ChapterMeta) -> Unit,
    onLock: () -> Unit,
) {
    val app = LocalApp.current; val c = Dk.c; val l = card.level; val s = card.stats; val isCur = l == cur && card.state == LevelAccess.Open
    val shape = RoundedCornerShape(17.dp)
    val bg = if (card.state == LevelAccess.Open) c.card else c.panel
    val border = if (isCur) c.ac else c.line

    Column(
        modifier.clip(shape).background(bg).border(if (isCur) 1.5.dp else 1.dp, border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            LevelBadge(l.name)
            Text(l.title(app.lang), Modifier.weight(1f), color = if (card.state == LevelAccess.Locked) c.mut else c.fg, style = DkType.bodySemi)
            when {
                card.state != LevelAccess.Open -> LucideIcon(if (card.state == LevelAccess.Pending) "hourglass" else "lock", size = 16.dp, tint = c.faint)
                isCur -> Text(
                    tr("my course", "mein Kurs"),
                    Modifier.clip(CircleShape).background(c.acSoft).padding(horizontal = 9.dp, vertical = 3.dp),
                    color = c.ac, style = DkType.inter(11.2f, FontWeight.Bold, 1.3f), maxLines = 1,
                )
            }
        }

        val counts = if (s.total > 0) listOfNotNull(
            s.vocabCount.takeIf { it > 0 }?.let { "$it " + tr("vocabulary topics", "Wortschatz-Themen") },
            s.grammarCount.takeIf { it > 0 }?.let { "$it " + tr("grammar chapters", "Grammatik-Kapitel") },
        ).joinToString(" · ") else tr("Topics for this level are being written.", "Die Themen für dieses Niveau sind in Arbeit.")
        Text(counts, color = c.mut, style = DkType.small)

        if (card.state == LevelAccess.Open && s.total > 0) {
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(c.line2)) {
                if (s.progressPercent > 0) Box(Modifier.fillMaxWidth((s.progressPercent / 100f).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(c.ac))
            }
            Text(
                tr("${s.tried} of ${s.total} practised · ${s.passed} exercises passed", "${s.tried} von ${s.total} geübt · ${s.passed} Übungen bestanden") + (s.avg?.let { " · Ø $it %" } ?: ""),
                color = c.mut, style = DkType.small,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DkButton(onOpenCourse, kind = BtnKind.Primary, small = true, text = tr("Open course", "Kurs öffnen"))
                s.nextVocab?.let { next ->
                    DkButton({ onContinue(next) }, small = true, text = tr("Continue", "Weiter") + ": " + next.title)
                }
            }
        } else if (card.state == LevelAccess.Pending) {
            Text(tr("Waiting for your teacher to unlock it.", "Wartet auf Freischaltung durch deine Lehrkraft."), color = c.mut, style = DkType.small)
        } else if (card.state == LevelAccess.Locked) {
            DkButton(onLock, small = true, icon = if (isSchoolLearner) "hand" else "lock-open", text = if (isSchoolLearner) tr("Ask my teacher", "Lehrkraft fragen") else tr("Enroll", "Einschreiben"))
        }
    }
}

private data class ToolData(val icon: String, val title: String, val note: String, val onClick: () -> Unit)

@Composable
private fun ToolTile(tool: ToolData, modifier: Modifier) {
    val c = Dk.c
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = tool.onClick).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LucideIcon(tool.icon, size = 18.dp, tint = c.ac)
        Text(tool.title, color = c.fg, style = DkType.bodySemi)
        Text(tool.note, color = c.mut, style = DkType.inter(12.2f, line = 1.35f))
    }
}
