package com.deutschklinik.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.R
import com.deutschklinik.app.feature.account.AccountSheet
import com.deutschklinik.app.feature.account.LevelSheets
import com.deutschklinik.app.feature.study.StudySheets
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.ThemePref
import kotlinx.coroutines.delay

/** Header, the open tab's pages, bottom bar (phones) or header navigation (from 600 dp), toast. */
@Composable
fun Shell() {
    val app = LocalApp.current
    val c = Dk.c
    BoxWithConstraints(Modifier.fillMaxSize().pageBackground(c)) {
        val wide = maxWidth >= 600.dp
        CompositionLocalProvider(LocalWide provides wide) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                val full = app.stack(app.tab).lastOrNull().let { it is Route.Film || it is Route.Watch || it is Route.SawWorkshop }
                if (!full) BarText(if (wide) 1.5f else if (this@BoxWithConstraints.maxWidth < 350.dp) 1f else 1.25f) { Header(wide) }
                Box(Modifier.weight(1f).fillMaxWidth().imePadding()) { Pages() }
                val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                if (!wide && !keyboard && !full) BottomBar()
                else if (!keyboard && !full) Spacer(Modifier.navigationBarsPadding())
            }
        }
        AccountSheet()
        LevelSheets()
        StudySheets()
        Toast(Modifier.align(Alignment.BottomCenter))
    }
}

/** Every tab keeps its own pages, their scroll positions and fields while another tab is open. */
@Composable
private fun Pages() {
    val app = LocalApp.current
    val reduced = LocalReducedMotion.current
    BackHandler(app.stack(app.tab).size <= 1 && app.tab != Tab.Start) { app.back() }
    val entries: Map<Tab, List<NavEntry<NavKey>>> = Tab.entries.associateWith { tab ->
        key(tab) {
            rememberDecoratedNavEntries(
                backStack = app.stack(tab),
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                entryProvider = { route -> NavEntry(route, contentKey = "$tab:$route") { Box(Modifier.fillMaxSize()) { Screen(route as Route) } } },
            )
        }
    }
    val still = ContentTransform(EnterTransition.None, ExitTransition.None)
    key(app.tab) {
        NavDisplay(
            entries = entries.getValue(app.tab),
            onBack = { app.back() },
            transitionSpec = {
                if (reduced) still else (slideInHorizontally(tween(230)) { it / 10 } + fadeIn(tween(200))) togetherWith fadeOut(tween(140))
            },
            popTransitionSpec = {
                if (reduced) still else fadeIn(tween(200)) togetherWith (slideOutHorizontally(tween(230)) { it / 10 } + fadeOut(tween(160)))
            },
        )
    }
}

@Composable
private fun visibleTabs(): List<Tab> {
    val g = LocalGraph.current
    return tabsFor(g)
}

@Composable
private fun tabTitle(tab: Tab, member: Boolean): String = when (tab) {
    Tab.Start -> tr("Home", "Start")
    Tab.Words -> if (member) tr("Words", "Wörter") else tr("Search", "Suche")
    Tab.Vocab -> tr("Vocabulary", "Wortschatz")
    Tab.Grammar -> tr("Grammar", "Grammatik")
    Tab.Games -> tr("Games", "Spiele")
}

@Composable
private fun Header(wide: Boolean) {
    val app = LocalApp.current
    val c = Dk.c
    val systemDark = isSystemInDarkTheme()
    Column(Modifier.fillMaxWidth().background(c.bg.copy(alpha = .92f)).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.heightIn(min = 48.dp).clip(DkShapeSm).clickable(role = Role.Button, onClickLabel = tr("Home", "Start")) { app.popToRoot(Tab.Start); app.tab = Tab.Start },
                contentAlignment = Alignment.CenterStart,
            ) {
                Image(
                    painterResource(if (c.dark) R.drawable.brand_lockup_dark else R.drawable.brand_lockup), "Deutschklinik",
                    Modifier.size(width = 155.dp, height = 26.dp),
                )
            }
            if (wide) {
                Spacer(Modifier.weight(1f))
                val tabs = visibleTabs()
                for (t in tabs) {
                    val on = app.tab == t
                    Row(
                        Modifier.heightIn(min = 48.dp).padding(vertical = 5.dp).clip(CircleShape).background(if (on) c.acSoft else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable(role = Role.Tab) { app.selectTab(t) }.semantics { selected = on }.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LucideIcon(t.icon, size = 16.dp, tint = if (on) c.fg else c.mut)
                        Text(tabTitle(t, tabs.size > 3), color = if (on) c.fg else c.mut, style = DkType.smallSemi, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            HeaderTools(systemDark)
        }
        Hairline()
    }
}

@Composable
private fun HeaderTools(systemDark: Boolean) {
    val app = LocalApp.current
    val c = Dk.c
    val account = headerAccount(LocalGraph.current)
    Row(
        Modifier.clip(CircleShape).background(c.card).border(1.dp, c.line, CircleShape).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = 40.dp, height = 44.dp).clip(CircleShape).clickable(role = Role.Button) { app.toggleTheme(systemDark) }
                .a11yLabel(tr("Switch colour theme", "Farbschema wechseln")),
            contentAlignment = Alignment.Center,
        ) { LucideIcon(if (c.dark) "moon" else "sun", size = 17.dp, tint = c.mut) }
        Row(
            Modifier.heightIn(min = 44.dp).clip(CircleShape)
                .clickable(role = Role.Button) { app.presentSheet(if (account != null) SheetMode.Me else SheetMode.SignIn) }
                .padding(vertical = 6.dp).clip(CircleShape).background(c.fg).padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (account != null) Text(account.take(1).uppercase(), color = c.bg, style = DkType.inter(12f, FontWeight.Bold, 1.2f))
            else LucideIcon("user", size = 15.dp, tint = c.bg)
            Text(if (account != null) tr("Account", "Konto") else tr("Sign in", "Anmelden"), color = c.bg, style = DkType.inter(12.5f, FontWeight.SemiBold, 1.2f), maxLines = 1)
        }
    }
}

/** The bars' labels follow the phone's text size only up to [most], so that all buttons still fit side by side; the pages below have no limit. */
@Composable
private fun BarText(most: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(most)), content = content)
}

@Composable
private fun BottomBar() {
    val app = LocalApp.current
    val c = Dk.c
    val tabs = visibleTabs()
    Column(Modifier.fillMaxWidth().background(c.card)) {
        Hairline()
        BarText(1.12f) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (t in tabs) {
                    val on = app.tab == t
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(if (on) c.acSoft else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable(role = Role.Tab) { app.selectTab(t) }.semantics { selected = on }.heightIn(min = 50.dp).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        LucideIcon(t.icon, size = 20.dp, tint = if (on) c.fg else c.mut)
                        Text(tabTitle(t, tabs.size > 3), color = if (on) c.fg else c.mut, style = DkType.tab, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Toast(modifier: Modifier) {
    val app = LocalApp.current
    val c = Dk.c
    val text = app.toast
    LaunchedEffect(app.toastId) { if (app.toast != null) { val id = app.toastId; delay(if ((app.toast?.length ?: 0) > 60) 4200 else 2600); app.clearToast(id) } }
    AnimatedVisibility(text != null, modifier.navigationBarsPadding().imePadding().padding(bottom = 76.dp).padding(horizontal = 24.dp), enter = fadeIn(), exit = fadeOut()) {
        Text(
            text.orEmpty(),
            Modifier.wrapContentHeight().shadow(8.dp, DkShapeMd).clip(DkShapeMd).background(c.fg).padding(horizontal = 16.dp, vertical = 11.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = c.bg, style = DkType.smallSemi,
        )
    }
}

@Composable
fun SiteFooter() {
    val app = LocalApp.current
    val c = Dk.c
    val uri = LocalUriHandler.current
    val graph = LocalGraph.current
    Column(Modifier.padding(top = 26.dp, bottom = 4.dp)) {
        Hairline()
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { app.popToRoot(Tab.Start); app.tab = Tab.Start },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Image(painterResource(R.drawable.brand_mark), null, Modifier.size(17.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c.fg))
                Text("Deutschklinik", color = c.fg, style = DkType.smallSemi)
            }
            FooterLink(tr("Privacy", "Datenschutz")) { app.open(Route.Privacy) }
            FooterLink(tr("Support", "Hilfe")) { runCatching { uri.openUri("mailto:${AppConfig.SUPPORT_EMAIL}") } }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { graph.account.toggleLang() }
                    .semantics { contentDescription = app.t("Oberfläche auf Deutsch", "Interface in English") },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (app.lang.code == "en") "DE" else "EN",
                    Modifier.clip(CircleShape).background(c.panel).border(1.dp, c.line, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                    color = c.mut, style = DkType.inter(11.5f, FontWeight.SemiBold, 1.4f),
                )
            }
        }
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
    Text(text, color = Dk.c.mut, style = DkType.small)
}
